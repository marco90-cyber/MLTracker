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
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start()
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_STOP -> stop()
            else -> if (RecState.state.value.status == RecStatus.IDLE) stopSelf()
        }
        return START_NOT_STICKY
    }

    // ------------------------------------------------------------ comandi

    private fun start() {
        if (RecState.state.value.status != RecStatus.IDLE) return
        val id = store.create()
        seg = 0
        distance = 0.0
        last = null
        RecState.reset(id, emptyList())
        RecState.set {
            RecSnapshot(
                status = RecStatus.RECORDING, trackId = id, accumMs = 0,
                resumedAt = SystemClock.elapsedRealtime(), version = it.version + 1
            )
        }
        goForeground()
        acquireWake()
        listen()
    }

    private fun pause() {
        val s = RecState.state.value
        if (s.status != RecStatus.RECORDING) return
        val acc = s.elapsedMs()
        unlisten()
        RecState.set { it.copy(status = RecStatus.PAUSED, accumMs = acc, resumedAt = 0, version = it.version + 1) }
        updateNotification()
    }

    private fun resume() {
        val s = RecState.state.value
        if (s.status != RecStatus.PAUSED) return
        seg++
        last = null
        RecState.set {
            it.copy(status = RecStatus.RECORDING, resumedAt = SystemClock.elapsedRealtime(), version = it.version + 1)
        }
        listen()
        updateNotification()
    }

    private fun stop() {
        val id = RecState.state.value.trackId
        unlisten()
        releaseWake()
        store.closeWriter()
        if (id != 0L && store.points(id).isEmpty()) store.delete(id) // niente punti = niente traccia
        RecState.clearPoints()
        RecState.set { RecSnapshot(version = it.version + 1) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        unlisten()
        releaseWake()
        store.closeWriter()
        super.onDestroy()
    }

    // ------------------------------------------------------------ posizione

    @SuppressLint("MissingPermission")
    private fun listen() {
        if (listening) return
        try {
            val minTime = if (prefs.saveEnergy) 5000L else 1000L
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
        val alt = when {
            Build.VERSION.SDK_INT >= 34 && loc.hasMslAltitude() -> loc.mslAltitudeMeters
            loc.hasAltitude() -> loc.altitude
            else -> Double.NaN
        }
        val p = TrackPoint(
            t = loc.time, lat = loc.latitude, lon = loc.longitude, alt = alt,
            speed = if (loc.hasSpeed()) loc.speed else -1f, acc = acc, seg = seg
        )
        last?.let { distance += Stats.distance(it, p) }
        last = p
        store.append(s.trackId, p)
        RecState.addPoint(p)
        RecState.set {
            it.copy(
                version = it.version + 1,
                lastLat = p.lat, lastLon = p.lon,
                lastBearing = if (loc.hasBearing()) loc.bearing else it.lastBearing,
                lastSpeed = if (p.speed >= 0) p.speed else 0f,
                lastAcc = acc, hasFix = true, lastFixAt = System.currentTimeMillis()
            )
        }
        updateNotification()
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
            .setContentTitle(if (recording) "Registrazione in corso" else "Registrazione in pausa")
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
        private const val CHANNEL = "rec"
        private const val NOTIF_ID = 1

        fun send(ctx: Context, action: String) {
            val i = Intent(ctx, RecordingService::class.java).setAction(action)
            if (action == ACTION_START) ContextCompat.startForegroundService(ctx, i) else ctx.startService(i)
        }
    }
}
