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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
    var moreOpen by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(true) }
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

    val points = remember(snap.version) { RecState.snapshotPoints() }
    val stats = remember(snap.version) { Stats.compute(points) }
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
    LaunchedEffect(offRoute) {
        if (offRoute) {
            Toast.makeText(ctx, "Sei fuori percorso", Toast.LENGTH_SHORT).show()
            try {
                @Suppress("DEPRECATION")
                val vib = ctx.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator
                if (Build.VERSION.SDK_INT >= 26)
                    vib?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
                else @Suppress("DEPRECATION") vib?.vibrate(longArrayOf(0, 300, 150, 300), -1)
            } catch (_: Exception) {}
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

    Column(Modifier.fillMaxSize()) {

        // ---------------------------------------------------------------- barra in alto
        Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, contentDescription = "Menu", tint = cs.onPrimaryContainer) }
                OutlinedButton(
                    onClick = { showStats = !showStats },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.onPrimaryContainer),
                    border = BorderStroke(1.dp, cs.onPrimaryContainer.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    GlyphIcon(Glyph.STATS, tint = cs.onPrimaryContainer, size = 18.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("STATISTICHE", fontSize = 12.sp, letterSpacing = 0.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {
                    if (idle) Toast.makeText(ctx, "Avvia la registrazione per aggiungere un punto", Toast.LENGTH_SHORT).show()
                    else showPoi = true
                }) { GlyphIcon(Glyph.PIN_PLUS, tint = cs.onPrimaryContainer) }
                Box {
                    IconButton(onClick = { layersOpen = true }) { GlyphIcon(Glyph.LAYERS, tint = cs.onPrimaryContainer) }
                    DropdownMenu(expanded = layersOpen, onDismissRequest = { layersOpen = false }) {
                        for ((key, label) in MAP_STYLES) {
                            DropdownMenuItem(
                                text = { Text(if (prefs.mapStyle == key) "✓ $label" else label) },
                                onClick = { prefs.updateMapStyle(key); layersOpen = false }
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { moreOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Altro", tint = cs.onPrimaryContainer) }
                    DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                        DropdownMenuItem(text = { Text("Tracce") }, onClick = { moreOpen = false; onTracks() })
                        DropdownMenuItem(text = { Text("Impostazioni") }, onClick = { moreOpen = false; onSettings() })
                    }
                }
            }
        }

        // ---------------------------------------------------------------- mappa
        Box(Modifier.weight(1f).fillMaxWidth()) {
            TrackMap(
                modifier = Modifier.fillMaxSize(),
                style = prefs.mapStyle,
                points = points,
                pois = pois,
                version = snap.version,
                myLat = myLat, myLon = myLon,
                follow = follow, rotate = prefs.rotateMap, bearing = bearing,
                scaleBar = true, imperial = prefs.units == "imperial",
                trackColor = prefs.trackColor, trackWidth = prefs.trackWidth,
                colorBy = prefs.colorBy, units = prefs.units, onLegendClick = { prefs.cycleColorBy() },
                night = rememberNightMap(prefs), nightMethod = prefs.nightMethod,
                guide = guideTrack?.points ?: emptyList(), guideKey = guideTrack?.id ?: 0L,
                legendTop = if (guideTrack != null) 64.dp else 0.dp,
                onMapReady = { mapRef = it },
                onUserMoved = { follow = false; touchTick++ }
            )

            // banner "segui traccia"
            val gt = guideTrack
            if (gt != null) {
                val arrived = fix != null && fix.remainingM <= 30.0
                Surface(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    color = if (offRoute) cs.errorContainer else cs.secondaryContainer,
                    contentColor = if (offRoute) cs.onErrorContainer else cs.onSecondaryContainer,
                    shadowElevation = 4.dp
                ) {
                    Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(gt.name, fontWeight = FontWeight.Medium, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(
                                when {
                                    fix == null -> "In attesa della posizione… · ${Format.distance(gt.points.let { FollowGuide(it).totalM }, prefs.units)}"
                                    arrived -> "Arrivato!"
                                    offRoute -> "Fuori percorso di ${Format.length(fix.offM, prefs.units)} · restano ${Format.distance(fix.remainingM, prefs.units)}"
                                    else -> "Sul percorso · restano ${Format.distance(fix.remainingM, prefs.units)}"
                                },
                                fontSize = 13.sp
                            )
                        }
                        IconButton(onClick = { prefs.updateFollowId(0L) }) { Text("✕", fontSize = 18.sp) }
                    }
                }
            }

            // zoom e mirino
            if (controlsVisible) Column(
                Modifier.align(Alignment.CenterEnd).padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (prefs.showZoom) {
                    MapButton(onClick = { mapRef?.controller?.zoomIn(); touchTick++ }) {
                        Text("+", fontSize = 26.sp, fontWeight = FontWeight.Medium)
                    }
                    MapButton(onClick = { mapRef?.controller?.zoomOut(); touchTick++ }) {
                        Text("−", fontSize = 26.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (prefs.showLocate) {
                    MapButton(onClick = {
                        follow = true
                        touchTick++
                        if (!myLat.isNaN() && !myLon.isNaN()) mapRef?.controller?.animateTo(GeoPoint(myLat, myLon))
                    }) { GlyphIcon(Glyph.LOCATE, tint = if (follow) cs.primary else cs.onSurface, size = 26.dp) }
                }
            }

            // pulsanti di registrazione
            Column(
                Modifier.align(Alignment.BottomEnd).padding(16.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (snap.status) {
                    RecStatus.IDLE -> RecFab(Glyph.REC) { requestAndStart() }
                    RecStatus.RECORDING -> {
                        MapButton(onClick = { RecordingService.send(ctx, RecordingService.ACTION_PAUSE) }) {
                            GlyphIcon(Glyph.PAUSE, tint = cs.onSurface, size = 26.dp)
                        }
                        RecFab(Glyph.STOP) { confirmStop = true }
                    }
                    RecStatus.PAUSED -> {
                        MapButton(onClick = { RecordingService.send(ctx, RecordingService.ACTION_RESUME) }) {
                            GlyphIcon(Glyph.PLAY, tint = cs.onSurface, size = 26.dp)
                        }
                        RecFab(Glyph.STOP) { confirmStop = true }
                    }
                }
            }

            // statistiche in tempo reale
            if (showStats) {
                LiveStats(snap, stats, prefs, Modifier.align(Alignment.TopCenter).padding(12.dp))
            }
        }

        // ---------------------------------------------------------------- pannello in basso
        Surface(color = cs.surfaceContainer, tonalElevation = 2.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(
                            if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                            contentDescription = if (expanded) "Comprimi" else "Espandi"
                        )
                    }
                    GpsChip(fixAt, satsUsed, satsTotal) { gpsInfo = true }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onTracks) { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Tracce") }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Impostazioni") }
                }
                if (expanded && prefs.showPanel) {
                    val sc = prefs.panelScale
                    if (prefs.panelSpeed || prefs.panelAltitude || prefs.panelBearing) {
                        Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp), verticalAlignment = Alignment.Bottom) {
                            if (prefs.panelSpeed) Column(Modifier.weight(1.4f)) {
                                Label(if (prefs.speedMode == "pace") "PASSO" else "VELOCITÀ")
                                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(Format.speedValue(speedMs, prefs.units), fontSize = (52 * sc).sp, fontWeight = FontWeight.Bold)
                                    Text(Format.speedUnit(prefs.units), style = MaterialTheme.typography.titleMedium,
                                        color = cs.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                                }
                            }
                            if (prefs.panelAltitude) Column(Modifier.weight(1f)) {
                                Label("ALTITUDINE")
                                Text(Format.altitude(altitude, prefs.units), fontSize = (22 * sc).sp,
                                    fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
                            }
                            if (prefs.panelBearing) Column(Modifier.weight(1f)) {
                                Label("AZIMUT")
                                Text(if (azimuth.isNaN()) "--°" else "${azimuth.toInt()}°",
                                    fontSize = (22 * sc).sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(bottom = 8.dp))
                            }
                        }
                    }
                    if (prefs.panelDistance || prefs.panelTime || prefs.panelAvg) {
                        Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                            if (prefs.panelDistance) Column(Modifier.weight(1f)) {
                                Label("DISTANZA")
                                Text(Format.distance(stats.distanceM, prefs.units), fontSize = (22 * sc).sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (prefs.panelTime) Column(Modifier.weight(1f)) {
                                Label("TEMPO")
                                Text(Format.duration(elapsedNow), fontSize = (22 * sc).sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (prefs.panelAvg) Column(Modifier.weight(1f)) {
                                Label("MEDIA")
                                Text(if (stats.hasTime) Format.speed(stats.avgSpeed, prefs.units) else "–",
                                    fontSize = (22 * sc).sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (prefs.panelCoords) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = cs.outlineVariant)
                        Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            GlyphIcon(Glyph.LOCATE, tint = cs.onSurfaceVariant, size = 18.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (myLat.isNaN()) "-- , --" else Format.coords(myLat, myLon),
                                style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant
                            )
                        }
                    }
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

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Tasto tondo sopra la mappa. */
@Composable
private fun MapButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 4.dp,
        modifier = Modifier.size(48.dp)
    ) { Box(contentAlignment = Alignment.Center) { content() } }
}

/** Tasto rosso grande: REC o Stop. */
@Composable
private fun RecFab(kind: Glyph, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = RecRed,
        shadowElevation = 6.dp,
        modifier = Modifier.size(64.dp)
    ) { Box(contentAlignment = Alignment.Center) { GlyphIcon(kind, tint = Color.White, size = 36.dp) } }
}

/** Pillola con lo stato del segnale: FIX / NESSUN FIX e satelliti in uso su visibili. */
@Composable
private fun GpsChip(fixAt: Long, used: Int, total: Int, onClick: () -> Unit) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1000) }
    }
    val fix = fixAt > 0 && now - fixAt < 15000
    val color = if (fix) Color(0xFF43A047) else Color(0xFFFB8C00)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.7f))
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (fix) "FIX" else "NESSUN FIX", color = color, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.width(10.dp))
            Text("$used/$total", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.Info, contentDescription = "Dettagli", tint = color, modifier = Modifier.size(18.dp))
        }
    }
}

/** Riquadro "Statistiche" sopra la mappa, aggiornato mentre registri. */
@Composable
private fun LiveStats(snap: RecSnapshot, stats: TrackStats, prefs: AppPrefs, modifier: Modifier) {
    val elapsed by produceState(snap.elapsedMs(), snap.status, snap.accumMs, snap.resumedAt) {
        while (true) { value = snap.elapsedMs(); delay(500) }
    }
    val u = prefs.units
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Cell("Distanza", Format.distance(stats.distanceM, u))
                Cell("Tempo", Format.duration(elapsed))
                Cell("In movimento", if (stats.hasTime) Format.duration(stats.movingMs) else "–")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Cell("Vel. max", if (stats.hasTime) Format.speed(stats.maxSpeed, u) else "–")
                Cell("Vel. media", if (stats.hasTime) Format.speed(stats.avgSpeed, u) else "–")
                Cell("Media mov.", if (stats.hasTime) Format.speed(stats.avgMovingSpeed, u) else "–")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Cell("Quota min", Format.altitude(stats.minAlt, u))
                Cell("Quota max", Format.altitude(stats.maxAlt, u))
                Cell("Salita / discesa", Format.length(stats.ascent, u) + " / " + Format.length(stats.descent, u))
            }
        }
    }
}

@Composable
private fun Cell(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}
