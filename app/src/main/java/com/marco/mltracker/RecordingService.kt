package com.marco.mltracker

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.DocumentsContract
import android.speech.tts.TextToSpeech
import java.util.Locale
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Registra la traccia anche a schermo spento: gira come servizio in primo piano con la notifica. */
class RecordingService : Service() {

    private lateinit var lm: LocationManager
    private lateinit var store: TrackStore
    private lateinit var prefs: AppPrefs
    private var wake: PowerManager.WakeLock? = null
    private var listening = false
    private var gnssCb: GnssStatus.Callback? = null

    private var seg = 0
    private var distance = 0.0
    private var last: TrackPoint? = null
    private var lastKeptT = 0L
    private var stillSince = 0L
    private var autoPaused = false
    private var stopMarked = false
    private var nextKm = 1
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var bt: BluetoothGnss? = null
    private var sessionSavedAt = 0L
    private var wakeAt = 0L

    // traccia salvata da seguire: l'avviso arriva da qui, così funziona anche a schermo spento
    private var guideId = 0L
    private var guide: FollowGuide? = null
    private var offRoute = false
    private var offAlertAt = 0L

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handle(location)
        }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        store = TrackStore.get(this)
        prefs = AppPrefs.get(this)
        val ch = NotificationChannel(CHANNEL, "Registrazione", NotificationManager.IMPORTANCE_LOW)
        ch.description = "Mostra che MLTracker sta registrando il percorso"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(ch)
        val kmCh = NotificationChannel(CHANNEL_KM, "Avvisi chilometri", NotificationManager.IMPORTANCE_DEFAULT)
        kmCh.description = "Un avviso a ogni chilometro (o miglio) percorso"
        nm.createNotificationChannel(kmCh)
        val offCh = NotificationChannel(CHANNEL_OFF, "Fuori percorso", NotificationManager.IMPORTANCE_HIGH)
        offCh.description = "Avvisa quando ti allontani dalla traccia che stai seguendo"
        offCh.enableVibration(false) // vibra il servizio, così funziona anche con le notifiche spente
        nm.createNotificationChannel(offCh)
        val stopCh = NotificationChannel(CHANNEL_STOPPED, "Registrazione interrotta", NotificationManager.IMPORTANCE_HIGH)
        stopCh.description = "Avvisa se Android ha chiuso l'app durante una registrazione"
        nm.createNotificationChannel(stopCh)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        // l'app era stata chiusa: prima si ritrova la registrazione, poi si esegue il comando
        if (action != ACTION_START && RecState.state.value.status == RecStatus.IDLE && !recover()) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (action) {
            ACTION_START -> start()
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_STOP -> stop()
            else -> goForeground()
        }
        // STICKY: se Android chiude il servizio mentre registra, prova a farlo ripartire
        return if (RecState.state.value.status == RecStatus.IDLE) START_NOT_STICKY else START_STICKY
    }

    /** Riprende la registrazione interrotta dalla chiusura dell'app. Falso se non c'è o se Android non lo permette. */
    private fun recover(): Boolean {
        val ses = RecSession.load(this) ?: return false
        if (!store.exists(ses.trackId)) { RecSession.clear(this); return false }
        val pts = store.points(ses.trackId)
        val paused = ses.paused || ses.stale
        RecState.reset(ses.trackId, pts)
        val st = RecState.stats()
        seg = (pts.maxOfOrNull { it.seg } ?: -1) + 1 // tratto nuovo: niente riga dritta sul buco
        distance = st.distanceM
        last = null
        lastKeptT = 0L
        stillSince = 0L
        autoPaused = false
        stopMarked = false
        nextKm = (distance / kmUnit()).toInt() + 1
        RecState.set {
            RecSnapshot(
                status = if (paused) RecStatus.PAUSED else RecStatus.RECORDING,
                trackId = ses.trackId, accumMs = ses.accumMs,
                resumedAt = if (paused) 0L else SystemClock.elapsedRealtime(),
                version = it.version + 1, pointsVersion = it.pointsVersion + 1,
                lastLat = pts.lastOrNull()?.lat ?: Double.NaN, lastLon = pts.lastOrNull()?.lon ?: Double.NaN
            )
        }
        try {
            goForeground()
        } catch (_: Exception) {
            // Android non lascia ripartire il GPS senza aprire l'app: lo chiediamo con una notifica
            RecState.clearPoints()
            RecState.set { RecSnapshot(version = it.version + 1) }
            notifyInterrupted()
            return false
        }
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_STOPPED)
        if (prefs.kmAlerts && prefs.voiceAlerts) initTts()
        acquireWake()
        if (!paused) listen()
        return true
    }

    private fun kmUnit() = if (prefs.units == "imperial") 1609.344 else 1000.0

    private fun saveSession() {
        val s = RecState.state.value
        if (s.status == RecStatus.IDLE) return
        sessionSavedAt = SystemClock.elapsedRealtime()
        RecSession.save(this, s)
        if (sessionSavedAt - wakeAt > 60 * 60 * 1000L) acquireWake() // il blocco dura 12 ore: lo rinnoviamo
    }

    private fun notifyInterrupted() {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CHANNEL_STOPPED)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Registrazione interrotta")
            .setContentText("Android ha chiuso l'app. Tocca per continuare la stessa traccia.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_STOPPED, n)
    }

    // ------------------------------------------------------------ comandi

    private fun start() {
        if (RecState.state.value.status != RecStatus.IDLE) return
        val id = store.create()
        seg = 0
        distance = 0.0
        last = null
        lastKeptT = 0L
        stillSince = 0L
        autoPaused = false
        stopMarked = false
        nextKm = 1
        if (prefs.kmAlerts && prefs.voiceAlerts) initTts()
        RecState.reset(id, emptyList())
        RecState.set {
            RecSnapshot(
                status = RecStatus.RECORDING, trackId = id, accumMs = 0,
                resumedAt = SystemClock.elapsedRealtime(), version = it.version + 1,
                pointsVersion = it.pointsVersion + 1
            )
        }
        offRoute = false
        goForeground()
        saveSession()
        acquireWake()
        listen()
    }

    private fun pause() {
        val s = RecState.state.value
        if (s.status != RecStatus.RECORDING) return
        val acc = s.elapsedMs()
        unlisten()
        RecState.set { it.copy(status = RecStatus.PAUSED, accumMs = acc, resumedAt = 0, version = it.version + 1) }
        saveSession()
        updateNotification()
    }

    private fun resume() {
        val s = RecState.state.value
        if (s.status != RecStatus.PAUSED) return
        seg++
        last = null
        stillSince = 0L
        autoPaused = false
        RecState.set {
            it.copy(status = RecStatus.RECORDING, resumedAt = SystemClock.elapsedRealtime(), version = it.version + 1)
        }
        saveSession()
        listen()
        updateNotification()
    }

    private fun stop() {
        val id = RecState.state.value.trackId
        unlisten()
        releaseWake()
        store.closeWriter()
        RecSession.clear(this)
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_OFF)
        if (id != 0L && store.points(id).isEmpty()) store.delete(id) // niente punti = niente traccia
        else if (id != 0L && prefs.autoExport) autoExport(id)
        RecState.clearPoints()
        RecState.set { RecSnapshot(version = it.version + 1) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        tts?.shutdown()
        tts = null
        unlisten()
        releaseWake()
        store.closeWriter()
        super.onDestroy()
    }

    // ------------------------------------------------------------ posizione

    @SuppressLint("MissingPermission")
    private fun listen() {
        if (listening) return
        if (prefs.gnssSource == "bluetooth" && prefs.gnssDevice.isNotEmpty()) {
            val b = BluetoothGnss(
                this, prefs.gnssDevice,
                onLocation = { l -> Handler(Looper.getMainLooper()).post { handle(l) } },
                onSats = { n -> RecState.set { it.copy(satsUsed = n, satsTotal = n) } }
            )
            bt = b
            b.start()
            listening = true
            return
        }
        try {
            val seconds = if (prefs.saveEnergy) maxOf(prefs.recInterval, 5) else maxOf(prefs.recInterval, 1)
            val minTime = seconds * 1000L
            val minDist = if (prefs.saveEnergy) 10f else 0f
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, minTime, minDist, listener, Looper.getMainLooper())
            listening = true
            val cb = object : GnssStatus.Callback() {
                override fun onSatelliteStatusChanged(status: GnssStatus) {
                    var used = 0
                    for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
                    val total = status.satelliteCount
                    RecState.set { it.copy(satsUsed = used, satsTotal = total) }
                }
            }
            gnssCb = cb
            @Suppress("DEPRECATION")
            lm.registerGnssStatusCallback(cb, Handler(Looper.getMainLooper()))
        } catch (_: SecurityException) {
            // permesso tolto mentre registravamo: ci fermiamo
            stop()
        } catch (_: Exception) {
            // GPS non disponibile: la schermata mostra "Nessun segnale"
        }
    }

    private fun unlisten() {
        bt?.stop()
        bt = null
        if (listening) {
            try { lm.removeUpdates(listener) } catch (_: Exception) {}
            listening = false
        }
        gnssCb?.let { try { lm.unregisterGnssStatusCallback(it) } catch (_: Exception) {} }
        gnssCb = null
    }

    private fun handle(loc: Location) {
        val s = RecState.state.value
        if (s.status != RecStatus.RECORDING) return
        val acc = if (loc.hasAccuracy()) loc.accuracy else -1f
        if (acc > prefs.maxAccuracy) {
            RecState.set { it.copy(lastAcc = acc, hasFix = true, lastFixAt = System.currentTimeMillis()) }
            return
        }
        var alt = when {
            prefs.altBase == "msl" && Build.VERSION.SDK_INT >= 34 && loc.hasMslAltitude() -> loc.mslAltitudeMeters
            loc.hasAltitude() -> loc.altitude
            else -> Double.NaN
        }
        if (!alt.isNaN()) alt += prefs.altOffset
        val p = TrackPoint(
            t = loc.time, lat = loc.latitude, lon = loc.longitude, alt = alt,
            speed = if (loc.hasSpeed()) loc.speed else -1f, acc = acc, seg = seg
        )
        val now = SystemClock.elapsedRealtime()
        if (now - sessionSavedAt > 5000) saveSession()
        checkRoute(p, now)
        val prev = last
        val moving = when {
            p.speed >= 0 -> p.speed >= 0.6f
            prev != null -> Stats.distance(prev, p) >= 3.0
            else -> true
        }
        if (moving) {
            stillSince = 0L
            stopMarked = false
            if (autoPaused) {
                autoPaused = false
                seg++
                last = null
                RecState.set { it.copy(resumedAt = now, version = it.version + 1) }
            }
        } else {
            if (stillSince == 0L) stillSince = now
            val still = now - stillSince
            if (prefs.markStops && !stopMarked && still > 60_000) {
                stopMarked = true
                store.addPoi(s.trackId, Poi(p.t, p.lat, p.lon, "Sosta"))
            }
            if (prefs.autoPause && !autoPaused && still > 10_000) {
                autoPaused = true
                val acc2 = RecState.state.value.elapsedMs()
                RecState.set { it.copy(accumMs = acc2, resumedAt = 0, version = it.version + 1) }
                updateNotification()
            }
        }
        if (autoPaused) {
            publishFix(p, loc, acc)
            return
        }
        // intervallo e distanza minima tra due punti
        if (lastKeptT != 0L && p.t - lastKeptT < prefs.recInterval * 1000L - 300L) {
            publishFix(p, loc, acc)
            return
        }
        val before = last
        if (before != null && prefs.minDistance > 0 && Stats.distance(before, p) < prefs.minDistance) {
            publishFix(p, loc, acc)
            return
        }
        lastKeptT = p.t
        before?.let { distance += Stats.distance(it, p) }
        last = p
        store.append(s.trackId, p)
        RecState.addPoint(p)
        publishFix(p, loc, acc)
        checkKm()
        updateNotification()
    }

    private fun publishFix(p: TrackPoint, loc: Location, acc: Float) {
        RecState.set {
            it.copy(
                version = it.version + 1,
                lastLat = p.lat, lastLon = p.lon,
                lastBearing = if (loc.hasBearing()) loc.bearing else it.lastBearing,
                lastSpeed = if (p.speed >= 0) p.speed else 0f,
                lastAcc = acc, hasFix = true, lastFixAt = System.currentTimeMillis()
            )
        }
    }

    // ------------------------------------------------------------ avvisi km

    private fun initTts() {
        if (tts != null) return
        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale.ITALIAN
                ttsReady = true
            }
        }
    }

    private fun checkKm() {
        if (!prefs.kmAlerts) return
        val unit = kmUnit()
        while (distance >= nextKm * unit) {
            val label = if (prefs.units == "imperial") "miglia" else "chilometri"
            val short = if (prefs.units == "imperial") "mi" else "km"
            val time = Format.duration(RecState.state.value.elapsedMs())
            val n = NotificationCompat.Builder(this, CHANNEL_KM)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("$nextKm $short percorsi")
                .setContentText("Tempo: $time")
                .setAutoCancel(true)
                .build()
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_KM, n)
            if (prefs.voiceAlerts && ttsReady) {
                tts?.speak("$nextKm $label percorsi. Tempo $time", TextToSpeech.QUEUE_ADD, null, "km$nextKm")
            }
            nextKm++
        }
    }

    // ------------------------------------------------------------ segui una traccia

    /** Avvisa quando mi allontano dalla traccia che sto seguendo (e di nuovo ogni 3 minuti se non rientro). */
    private fun checkRoute(p: TrackPoint, now: Long) {
        val id = prefs.followId
        if (id != guideId) {
            guideId = id
            guide = null
            offRoute = false
            if (id != 0L) Thread {
                val pts = store.points(id)
                Handler(Looper.getMainLooper()).post {
                    if (guideId == id && pts.size >= 2) guide = FollowGuide(pts)
                }
            }.start()
        }
        val fix = guide?.locate(p.lat, p.lon)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (fix == null) {
            if (offRoute) { offRoute = false; nm.cancel(NOTIF_OFF) }
            return
        }
        val limit = prefs.offRouteM.toDouble()
        if (offRoute && fix.offM < limit * 0.7) {
            offRoute = false
            nm.cancel(NOTIF_OFF)
        } else if (fix.offM > limit && fix.remainingM > 30.0 && (!offRoute || now - offAlertAt > 180_000L)) {
            offRoute = true
            offAlertAt = now
            vibrateAlert(this)
            val open = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            nm.notify(
                NOTIF_OFF,
                NotificationCompat.Builder(this, CHANNEL_OFF)
                    .setSmallIcon(R.drawable.ic_notif)
                    .setContentTitle("Sei fuori percorso")
                    .setContentText("Distanza dalla traccia: " + Format.length(fix.offM, prefs.units))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()
            )
        }
    }

    // ------------------------------------------------------------ export automatico

    private fun autoExport(id: Long) {
        try {
            val tree = android.net.Uri.parse(prefs.exportFolder)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val track = store.load(id)
            val fmt = prefs.exportFormat
            val safe = track.name.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifEmpty { "traccia" }
            val doc = DocumentsContract.createDocument(contentResolver, parent, mimeFor(fmt), "$safe.$fmt") ?: return
            contentResolver.openOutputStream(doc)?.use { writeFormat(track, fmt, it, prefs.extendedExport) }
        } catch (_: Exception) {
            // cartella non più disponibile: la traccia resta comunque salvata nell'app
        }
    }

    // ------------------------------------------------------------ notifica

    private fun goForeground() {
        val n = buildNotification()
        ServiceCompat.startForeground(
            this, NOTIF_ID, n,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        )
    }

    private fun updateNotification() {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, buildNotification())
    }

    private fun action(act: String, label: String): NotificationCompat.Action {
        val pi = PendingIntent.getService(
            this, act.hashCode(), Intent(this, RecordingService::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Action.Builder(0, label, pi).build()
    }

    private fun buildNotification(): Notification {
        val s = RecState.state.value
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val recording = s.status == RecStatus.RECORDING
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(
                if (!recording) "Registrazione in pausa"
                else if (autoPaused) "Pausa automatica"
                else "Registrazione in corso"
            )
            .setContentText(Format.distance(distance, prefs.units))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (recording) {
            b.setUsesChronometer(true)
            b.setWhen(System.currentTimeMillis() - s.elapsedMs())
            b.addAction(action(ACTION_PAUSE, "Pausa"))
        } else {
            b.setShowWhen(false)
            b.addAction(action(ACTION_RESUME, "Riprendi"))
        }
        b.addAction(action(ACTION_STOP, "Stop"))
        return b.build()
    }

    // ------------------------------------------------------------ batteria

    private fun acquireWake() {
        if (wake == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MLTracker:rec").also { it.setReferenceCounted(false) }
        }
        wakeAt = SystemClock.elapsedRealtime()
        wake?.acquire(12 * 60 * 60 * 1000L)
    }

    private fun releaseWake() {
        try { if (wake?.isHeld == true) wake?.release() } catch (_: Exception) {}
    }

    companion object {
        const val ACTION_START = "com.marco.mltracker.START"
        const val ACTION_PAUSE = "com.marco.mltracker.PAUSE"
        const val ACTION_RESUME = "com.marco.mltracker.RESUME"
        const val ACTION_STOP = "com.marco.mltracker.STOP"
        /** Riprende una registrazione interrotta dalla chiusura dell'app. */
        const val ACTION_RECOVER = "com.marco.mltracker.RECOVER"
        private const val CHANNEL = "rec"
        private const val CHANNEL_OFF = "offroute"
        private const val CHANNEL_STOPPED = "stopped"
        private const val CHANNEL_KM = "km"
        private const val NOTIF_ID = 1
        private const val NOTIF_KM = 2
        private const val NOTIF_OFF = 3
        private const val NOTIF_STOPPED = 4

        fun send(ctx: Context, action: String) {
            val i = Intent(ctx, RecordingService::class.java).setAction(action)
            if (action == ACTION_START || action == ACTION_RECOVER) ContextCompat.startForegroundService(ctx, i) else ctx.startService(i)
        }
    }
}

/** Due vibrazioni lunghe: avviso "fuori percorso". */
fun vibrateAlert(ctx: Context) {
    try {
        @Suppress("DEPRECATION")
        val vib = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator ?: return
        val attrs = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
            .build()
        @Suppress("DEPRECATION")
        vib.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1), attrs)
    } catch (_: Exception) {}
}
