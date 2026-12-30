package com.marco.mltracker

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView

private fun hasLocationPermission(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Posizione e satelliti letti a vuoto (senza registrare). */
data class IdleGps(val loc: Location? = null, val used: Int = 0, val total: Int = 0)

@SuppressLint("MissingPermission")
@Composable
private fun rememberIdleGps(enabled: Boolean, granted: Boolean): State<IdleGps> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(IdleGps()) }
    DisposableEffect(enabled, granted) {
        var listener: LocationListener? = null
        var cb: GnssStatus.Callback? = null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (enabled && granted) {
            val l = object : LocationListener {
                override fun onLocationChanged(location: Location) { state.value = state.value.copy(loc = location) }
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            try {
                val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                state.value = state.value.copy(loc = last)
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, l, Looper.getMainLooper())
                listener = l
                val g = object : GnssStatus.Callback() {
                    override fun onSatelliteStatusChanged(status: GnssStatus) {
                        var used = 0
                        for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
                        state.value = state.value.copy(used = used, total = status.satelliteCount)
                    }
                }
                @Suppress("DEPRECATION")
                lm.registerGnssStatusCallback(g, Handler(Looper.getMainLooper()))
                cb = g
            } catch (_: Exception) {}
        }
        onDispose {
            listener?.let { try { lm.removeUpdates(it) } catch (_: Exception) {} }
            cb?.let { try { lm.unregisterGnssStatusCallback(it) } catch (_: Exception) {} }
        }
    }
    return state
}

/** Azimut della bussola del telefono (gradi, rispetto al nord geografico) o NaN se non disponibile. */
@Composable
private fun rememberCompass(enabled: Boolean, lat: Double, lon: Double, alt: Double): State<Float> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf(Float.NaN) }
    val place = remember { doubleArrayOf(0.0, 0.0, 0.0) }
    place[0] = if (lat.isNaN()) 0.0 else lat
    place[1] = if (lon.isNaN()) 0.0 else lon
    place[2] = if (alt.isNaN()) 0.0 else alt
    DisposableEffect(enabled) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
        val sensor = sm.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR)
        var l: android.hardware.SensorEventListener? = null
        if (enabled && sensor != null) {
            val rot = FloatArray(9)
            val ori = FloatArray(3)
            var lastUpdate = 0L
            val listener = object : android.hardware.SensorEventListener {
                override fun onSensorChanged(e: android.hardware.SensorEvent) {
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate < 200) return
                    lastUpdate = now
                    android.hardware.SensorManager.getRotationMatrixFromVector(rot, e.values)
                    android.hardware.SensorManager.getOrientation(rot, ori)
                    var az = Math.toDegrees(ori[0].toDouble()).toFloat()
                    val decl = android.hardware.GeomagneticField(
                        place[0].toFloat(), place[1].toFloat(), place[2].toFloat(), now
                    ).declination
                    az += decl
                    state.value = (az + 360f) % 360f
                }
                override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) {}
            }
            sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_UI)
            l = listener
        } else {
            state.value = Float.NaN
        }
        onDispose { l?.let { sm.unregisterListener(it) } }
    }
    return state
}

private val RecRed = Color(0xFFC62828)

@Composable
fun RecordScreen(
    prefs: AppPrefs,
    store: TrackStore,
    onMenu: () -> Unit,
    onTracks: () -> Unit,
    onSettings: () -> Unit
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val snap by RecState.state.collectAsState()
    var granted by remember { mutableStateOf(hasLocationPermission(ctx)) }
    var pendingStart by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(prefs.followMe) }
    var showPoi by remember { mutableStateOf(false) }
    var poiVersion by remember { mutableIntStateOf(0) }
    var layersOpen by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var gpsInfo by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var mapRef by remember { mutableStateOf<MapView?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        granted = res[Manifest.permission.ACCESS_FINE_LOCATION] == true || hasLocationPermission(ctx)
        if (granted && pendingStart) RecordingService.send(ctx, RecordingService.ACTION_START)
        pendingStart = false
    }

    fun requestAndStart() {
        if (hasLocationPermission(ctx)) {
            RecordingService.send(ctx, RecordingService.ACTION_START)
        } else {
            pendingStart = true
            val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
            permLauncher.launch(perms.toTypedArray())
        }
    }

    var touchTick by remember { mutableIntStateOf(0) }
    var controlsVisible by remember { mutableStateOf(true) }
    LaunchedEffect(touchTick, prefs.autoHideControls) {
        controlsVisible = true
        if (prefs.autoHideControls) {
            delay(5000)
            controlsVisible = false
        }
    }
    val elapsedNow by produceState(snap.elapsedMs(), snap.status, snap.accumMs, snap.resumedAt) {
        while (true) { value = snap.elapsedMs(); delay(500) }
    }

    val idle = snap.status == RecStatus.IDLE
    val gps by rememberIdleGps(enabled = idle, granted = granted)
    val loc = gps.loc

    // si rilegge solo quando arriva un punto nuovo, non a ogni segnale GPS
    val points = remember(snap.pointsVersion, snap.trackId) { RecState.snapshotPoints() }
    val stats = remember(snap.pointsVersion, snap.trackId) { RecState.stats() }
    val pois = remember(snap.trackId, poiVersion) { if (snap.trackId != 0L) store.pois(snap.trackId) else emptyList() }

    // traccia salvata che sto seguendo
    val guideTrack by produceState<Track?>(null, prefs.followId) {
        value = if (prefs.followId != 0L)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { store.load(prefs.followId) }
        else null
    }
    val guide = remember(guideTrack) { guideTrack?.takeIf { it.points.size >= 2 }?.let { FollowGuide(it.points) } }
    LaunchedEffect(guideTrack?.id) { if (guideTrack != null) follow = false }

    val myLat = if (idle) loc?.latitude ?: Double.NaN else snap.lastLat
    val myLon = if (idle) loc?.longitude ?: Double.NaN else snap.lastLon
    val fix = remember(guide, myLat, myLon) { guide?.locate(myLat, myLon) }
    val offRoute = fix != null && fix.offM > prefs.offRouteM && fix.remainingM > 30.0
    // mentre registro avvisa il servizio (anche a schermo spento); qui solo se seguo senza registrare
    LaunchedEffect(offRoute) {
        if (offRoute && idle) {
            Toast.makeText(ctx, "Sei fuori percorso", Toast.LENGTH_SHORT).show()
            vibrateAlert(ctx)
        }
    }

    val bearing = if (idle) (if (loc != null && loc.hasBearing()) loc.bearing else Float.NaN) else snap.lastBearing
    val speedMs = if (idle) (if (loc != null && loc.hasSpeed()) loc.speed.toDouble() else 0.0) else snap.lastSpeed.toDouble()
    val accuracy = if (idle) (if (loc != null && loc.hasAccuracy()) loc.accuracy else -1f) else snap.lastAcc
    val altitude = if (idle) (if (loc != null && loc.hasAltitude()) loc.altitude else Double.NaN)
    else (points.lastOrNull()?.alt ?: Double.NaN)
    val compass by rememberCompass(prefs.useCompass, myLat, myLon, altitude)
    val azimuth = when {
        !bearing.isNaN() && speedMs > 1.0 -> bearing
        prefs.useCompass && !compass.isNaN() -> compass
        else -> bearing
    }
    val fixAt = if (idle) (loc?.time ?: 0L) else snap.lastFixAt
    val satsUsed = if (idle) gps.used else snap.satsUsed
    val satsTotal = if (idle) gps.total else snap.satsTotal

    val conf = LocalConfiguration.current
    val density = LocalDensity.current
    val wide = conf.screenWidthDp > conf.screenHeightDp // telefono di traverso o tablet: pannello di lato
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var panelPx by remember { mutableIntStateOf(0) }
    val mapBottom = if (wide) 0.dp else (with(density) { panelPx.toDp() } - PANEL_CORNER).coerceAtLeast(0.dp)
    val autoPaused = snap.status == RecStatus.RECORDING && snap.resumedAt == 0L

    Box(Modifier.fillMaxSize().background(cs.surface)) {

        // ---------------------------------------------------------------- mappa a tutto schermo
        TrackMap(
            modifier = Modifier.fillMaxSize().padding(bottom = mapBottom),
            style = prefs.mapStyle,
            points = points,
            pois = pois,
            version = snap.pointsVersion,
            myLat = myLat, myLon = myLon,
            follow = follow, rotate = prefs.rotateMap, bearing = bearing,
            scaleBar = true, scaleBottom = if (wide) 12 else 12 + PANEL_CORNER.value.toInt(),
            imperial = prefs.units == "imperial", live = true,
            trackColor = prefs.trackColor, trackWidth = prefs.trackWidth,
            colorBy = prefs.colorBy, units = prefs.units, onLegendClick = { prefs.cycleColorBy() },
            night = rememberNightMap(prefs), nightMethod = prefs.nightMethod,
            guide = guideTrack?.points ?: emptyList(), guideKey = guideTrack?.id ?: 0L,
            legendTop = statusBar + 64.dp + (if (guideTrack != null) 68.dp else 0.dp),
            onMapReady = { mapRef = it },
            onUserMoved = { follow = false; touchTick++ }
        )
        // velo dietro ora e batteria, per leggerle sopra la mappa
        Box(
            Modifier.fillMaxWidth().height(statusBar + 20.dp)
                .background(Brush.verticalGradient(listOf(cs.surface.copy(alpha = 0.85f), Color.Transparent)))
        )

        // ---------------------------------------------------------------- tasti in alto
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MapButton("Menu", onMenu) { Icon(Icons.Filled.Menu, contentDescription = null) }
                Spacer(Modifier.width(8.dp))
                GpsChip(fixAt, satsUsed, satsTotal, accuracy, prefs.units) { gpsInfo = true }
                Spacer(Modifier.weight(1f))
                Box {
                    MapButton("Tipo di mappa", { layersOpen = true }) { GlyphIcon(Glyph.LAYERS, tint = cs.onSurface) }
                    DropdownMenu(expanded = layersOpen, onDismissRequest = { layersOpen = false }) {
                        for ((key, label) in MAP_STYLES) {
                            DropdownMenuItem(
                                text = { Text(if (prefs.mapStyle == key) "✓ $label" else label) },
                                onClick = { prefs.updateMapStyle(key); layersOpen = false }
                            )
                        }
                    }
                }
            }
            // banner "segui traccia"
            val gt = guideTrack
            if (gt != null) {
                val arrived = fix != null && fix.remainingM <= 30.0
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = if (offRoute) cs.errorContainer else cs.secondaryContainer,
                    contentColor = if (offRoute) cs.onErrorContainer else cs.onSecondaryContainer,
                    shadowElevation = 4.dp
                ) {
                    Row(Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(gt.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                when {
                                    fix == null -> "In attesa della posizione… · ${Format.distance(guide?.totalM ?: 0.0, prefs.units)}"
                                    arrived -> "Arrivato!"
                                    offRoute -> "Fuori percorso di ${Format.length(fix.offM, prefs.units)} · restano ${Format.distance(fix.remainingM, prefs.units)}"
                                    else -> "Sul percorso · restano ${Format.distance(fix.remainingM, prefs.units)}"
                                },
                                fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { prefs.updateFollowId(0L) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Smetti di seguire")
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------------- zoom e mirino
        if (controlsVisible) Column(
            Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = if (wide) 0.dp else mapBottom + PANEL_CORNER + 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (prefs.showZoom) {
                MapButton("Ingrandisci", { mapRef?.controller?.zoomIn(); touchTick++ }) {
                    Text("+", fontSize = 28.sp, fontWeight = FontWeight.Medium)
                }
                MapButton("Rimpicciolisci", { mapRef?.controller?.zoomOut(); touchTick++ }) {
                    Text("−", fontSize = 28.sp, fontWeight = FontWeight.Medium)
                }
            }
            if (prefs.showLocate) {
                MapButton("La mia posizione", {
                    follow = true
                    touchTick++
                    if (!myLat.isNaN() && !myLon.isNaN()) mapRef?.controller?.animateTo(GeoPoint(myLat, myLon))
                }) { GlyphIcon(Glyph.LOCATE, tint = if (follow) cs.primary else cs.onSurface, size = 28.dp) }
            }
        }

        // ---------------------------------------------------------------- pannello
        Surface(
            modifier = Modifier.align(if (wide) Alignment.BottomStart else Alignment.BottomCenter)
                .then(if (wide) Modifier.padding(start = 12.dp).width(380.dp) else Modifier.fillMaxWidth())
                .onSizeChanged { panelPx = it.height },
            shape = RoundedCornerShape(topStart = PANEL_CORNER, topEnd = PANEL_CORNER),
            color = cs.surfaceContainerLow,
            contentColor = cs.onSurface,
            shadowElevation = 12.dp
        ) {
            Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 14.dp)) {
                // maniglia: si tocca o si trascina
                if (prefs.showPanel) Box(
                    Modifier.fillMaxWidth().height(28.dp)
                        .pointerInput(Unit) {
                            var dy = 0f
                            detectVerticalDragGestures(
                                onDragStart = { dy = 0f },
                                onDragEnd = { if (dy < -24f) expanded = true else if (dy > 24f) expanded = false }
                            ) { ch, d -> ch.consume(); dy += d }
                        }
                        .clickable(onClickLabel = if (expanded) "Mostra meno dati" else "Mostra tutti i dati") { expanded = !expanded },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(width = 40.dp, height = 5.dp).background(cs.outline, CircleShape))
                } else Spacer(Modifier.height(16.dp))

                if (!idle) {
                    val paused = snap.status == RecStatus.PAUSED || autoPaused
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(if (paused) cs.outline else RecRed, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (autoPaused) "Pausa automatica" else if (paused) "In pausa" else "Registrazione in corso",
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }

                if (prefs.showPanel) {
                    val sc = prefs.panelScale
                    val right = buildList {
                        if (prefs.panelDistance) add("Distanza" to Format.distance(stats.distanceM, prefs.units))
                        if (prefs.panelTime) add("Tempo" to Format.duration(elapsedNow))
                    }
                    if (prefs.panelSpeed) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1.15f)) {
                            Metric((if (prefs.speedMode == "pace") "Passo" else "Velocità") + " · " + Format.speedUnit(prefs.units),
                                Format.speedValue(speedMs, prefs.units), 56 * sc, FontWeight.Bold)
                        }
                        if (right.isNotEmpty()) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((l, v) in right) Metric(l, v, 26 * sc)
                        }
                    } else if (right.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
                        for ((l, v) in right) Column(Modifier.weight(1f)) { Metric(l, v, 32 * sc, FontWeight.Bold) }
                    }

                    AnimatedVisibility(expanded) {
                        val u = prefs.units
                        val more = buildList {
                            if (prefs.panelAltitude) add("Altitudine" to Format.altitude(altitude, u))
                            if (prefs.panelAvg || !idle) add("Vel. media" to if (stats.hasTime) Format.speed(stats.avgSpeed, u) else "–")
                            if (prefs.panelBearing) add("Azimut" to if (azimuth.isNaN()) "–" else "${azimuth.toInt()}°")
                            if (!idle) {
                                add("Vel. massima" to if (stats.hasTime) Format.speed(stats.maxSpeed, u) else "–")
                                add("In movimento" to if (stats.hasTime) Format.duration(stats.movingMs) else "–")
                                add("Media in mov." to if (stats.hasTime) Format.speed(stats.avgMovingSpeed, u) else "–")
                                add("Salita" to Format.length(stats.ascent, u))
                                add("Discesa" to Format.length(stats.descent, u))
                                add("Quota max" to Format.altitude(stats.maxAlt, u))
                            }
                        }
                        Column(
                            Modifier.fillMaxWidth()
                                .heightIn(max = (conf.screenHeightDp * if (wide) 0.30f else 0.36f).dp)
                                .verticalScroll(rememberScrollState())
                                .padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HorizontalDivider(color = cs.outlineVariant)
                            for (row in more.chunked(3)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((l, v) in row) Column(Modifier.weight(1f)) { Metric(l, v, 18 * sc) }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                            if (prefs.panelCoords) Metric("Coordinate", if (myLat.isNaN()) "–" else Format.coords(myLat, myLon), 16 * sc)
                        }
                    }
                }

                // ---------------------------------------------------------------- comandi
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (snap.status) {
                        RecStatus.IDLE -> PanelAction("Tracce", onTracks) { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) }
                        RecStatus.RECORDING -> PanelAction("Pausa", { RecordingService.send(ctx, RecordingService.ACTION_PAUSE) }) {
                            GlyphIcon(Glyph.PAUSE, size = 26.dp)
                        }
                        RecStatus.PAUSED -> PanelAction("Riprendi", { RecordingService.send(ctx, RecordingService.ACTION_RESUME) }, strong = true) {
                            GlyphIcon(Glyph.PLAY, size = 26.dp)
                        }
                    }
                    RecFab(if (idle) Glyph.REC else Glyph.STOP, if (idle) "Avvia la registrazione" else "Termina la registrazione") {
                        if (idle) requestAndStart() else confirmStop = true
                    }
                    if (idle) PanelAction("Impostazioni", onSettings) { Icon(Icons.Filled.Settings, contentDescription = null) }
                    else PanelAction("Punto", { showPoi = true }) { GlyphIcon(Glyph.PIN_PLUS, size = 26.dp) }
                }
            }
        }
    }

    // ---------------------------------------------------------------- finestre
    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Terminare la registrazione?") },
            text = { Text("La traccia viene salvata e la trovi nell'elenco Tracce.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    RecordingService.send(ctx, RecordingService.ACTION_STOP)
                }) { Text("Termina") }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Continua a registrare") } }
        )
    }

    if (gpsInfo) {
        AlertDialog(
            onDismissRequest = { gpsInfo = false },
            title = { Text("Segnale GPS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (prefs.gnssSource == "bluetooth") "Fonte: ricevitore Bluetooth" else "Fonte: GPS del telefono")
                    Text(
                        if (accuracy >= 0) "Precisione: ±" + Format.length(accuracy.toDouble(), prefs.units)
                        else "Precisione: non disponibile"
                    )
                    Text("Satelliti: $satsUsed in uso su $satsTotal visibili")
                    if (!granted) Text("Manca il permesso di posizione: attivalo dalle impostazioni di Android.")
                }
            },
            confirmButton = { TextButton(onClick = { gpsInfo = false }) { Text("Chiudi") } }
        )
    }

    if (showPoi) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPoi = false },
            title = { Text("Nuovo punto di interesse") },
            text = {
                Column {
                    Text(
                        if (snap.lastLat.isNaN()) "Aspetto la posizione GPS…" else Format.coords(snap.lastLat, snap.lastLon),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("Nome") }, singleLine = true,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !snap.lastLat.isNaN(),
                    onClick = {
                        store.addPoi(snap.trackId, Poi(System.currentTimeMillis(), snap.lastLat, snap.lastLon,
                            name.ifBlank { "Punto" }))
                        poiVersion++
                        showPoi = false
                    }
                ) { Text("Aggiungi") }
            },
            dismissButton = { TextButton(onClick = { showPoi = false }) { Text("Annulla") } }
        )
    }
}

/** Raggio degli angoli del pannello: la mappa ci passa sotto. */
private val PANEL_CORNER = 28.dp

/** Etichetta e numero, con il numero ben leggibile anche al sole. */
@Composable
private fun Metric(label: String, value: String, size: Float, weight: FontWeight = FontWeight.SemiBold) {
    Text(label, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, fontSize = size.sp, lineHeight = (size * 1.12f).sp, fontWeight = weight, maxLines = 1, softWrap = false)
}

/** Tasto del pannello: cerchio con icona e nome sotto. */
@Composable
private fun PanelAction(label: String, onClick: () -> Unit, strong: Boolean = false, icon: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (strong) cs.primary else cs.secondaryContainer,
            contentColor = if (strong) cs.onPrimary else cs.onSecondaryContainer,
            modifier = Modifier.size(56.dp).semantics { contentDescription = label }
        ) { Box(contentAlignment = Alignment.Center) { icon() } }
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Tasto rosso grande: REC o Stop. */
@Composable
private fun RecFab(kind: Glyph, description: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = RecRed,
        shadowElevation = 6.dp,
        modifier = Modifier.size(80.dp).semantics { contentDescription = description }
    ) { Box(contentAlignment = Alignment.Center) { GlyphIcon(kind, tint = Color.White, size = 42.dp) } }
}

/** Pillola con lo stato del segnale: precisione e satelliti in uso su visibili. */
@Composable
private fun GpsChip(fixAt: Long, used: Int, total: Int, accuracy: Float, units: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1000) }
    }
    val fix = fixAt > 0 && now - fixAt < 15000
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = cs.surfaceContainerHigh,
        contentColor = cs.onSurface,
        shadowElevation = 4.dp,
        modifier = Modifier.height(52.dp)
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(if (fix) Color(0xFF43A047) else Color(0xFFFB8C00), CircleShape))
            Spacer(Modifier.width(10.dp))
            Text(
                if (!fix) "Cerco il GPS" else if (accuracy >= 0) "±" + Format.length(accuracy.toDouble(), units) else "GPS attivo",
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
            )
            Spacer(Modifier.width(8.dp))
            Text("$used/$total", fontSize = 14.sp, color = cs.onSurfaceVariant, maxLines = 1)
        }
    }
}
