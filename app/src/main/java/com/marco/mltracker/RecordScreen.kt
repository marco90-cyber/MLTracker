package com.marco.mltracker

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

private fun hasLocationPermission(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Posizione "a vuoto" (senza registrare) per vedere dove sono sulla mappa. */
@SuppressLint("MissingPermission")
@Composable
private fun rememberIdleLocation(enabled: Boolean, granted: Boolean): androidx.compose.runtime.State<Location?> {
    val ctx = LocalContext.current
    val state = remember { mutableStateOf<Location?>(null) }
    DisposableEffect(enabled, granted) {
        var listener: LocationListener? = null
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (enabled && granted) {
            val l = object : LocationListener {
                override fun onLocationChanged(location: Location) { state.value = location }
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }
            try {
                state.value = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 0f, l, Looper.getMainLooper())
                listener = l
            } catch (_: Exception) {}
        }
        onDispose { listener?.let { try { lm.removeUpdates(it) } catch (_: Exception) {} } }
    }
    return state
}

@Composable
fun RecordScreen(prefs: AppPrefs, store: TrackStore) {
    val ctx = LocalContext.current
    val snap by RecState.state.collectAsState()
    var granted by remember { mutableStateOf(hasLocationPermission(ctx)) }
    var pendingStart by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(prefs.followMe) }
    var showPoi by remember { mutableStateOf(false) }
    var poiVersion by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var tick by remember { mutableLongStateOf(0L) }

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

    // il tempo scorre mentre registra
    LaunchedEffect(snap.status) {
        while (snap.status == RecStatus.RECORDING) {
            tick = SystemClock.elapsedRealtime()
            delay(500)
        }
    }

    val idle = snap.status == RecStatus.IDLE
    val idleLoc by rememberIdleLocation(enabled = idle, granted = granted)

    val points = remember(snap.version) { RecState.snapshotPoints() }
    val stats = remember(snap.version) { Stats.compute(points) }
    val pois = remember(snap.trackId, poiVersion) { if (snap.trackId != 0L) store.pois(snap.trackId) else emptyList() }

    val myLat = if (idle) idleLoc?.latitude ?: Double.NaN else snap.lastLat
    val myLon = if (idle) idleLoc?.longitude ?: Double.NaN else snap.lastLon
    val bearing = if (idle) (if (idleLoc?.hasBearing() == true) idleLoc!!.bearing else Float.NaN) else snap.lastBearing
    val speedMs = if (idle) (if (idleLoc?.hasSpeed() == true) idleLoc!!.speed.toDouble() else 0.0) else snap.lastSpeed.toDouble()
    val accuracy = if (idle) (if (idleLoc?.hasAccuracy() == true) idleLoc!!.accuracy else -1f) else snap.lastAcc

    Box(Modifier.fillMaxSize()) {
        TrackMap(
            modifier = Modifier.fillMaxSize(),
            style = prefs.mapStyle,
            points = points,
            pois = pois,
            version = snap.version,
            myLat = myLat, myLon = myLon,
            follow = follow, rotate = prefs.rotateMap, bearing = bearing,
            onUserMoved = { follow = false }
        )

        // in alto: stato del GPS e comandi della mappa
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    val gps = when {
                        !granted -> "Permesso posizione mancante"
                        accuracy >= 0 -> "GPS · ±" + Format.length(accuracy.toDouble(), prefs.units)
                        else -> "In attesa del segnale GPS…"
                    }
                    Text(gps, style = MaterialTheme.typography.labelLarge)
                    if (!idle && snap.satsTotal > 0) {
                        Text("Satelliti: ${snap.satsUsed}/${snap.satsTotal}", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    FilledTonalButton(onClick = { menuOpen = true }) { Text("Mappa") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        for ((key, label) in MAP_STYLES) {
                            DropdownMenuItem(
                                text = { Text(if (prefs.mapStyle == key) "✓ $label" else label) },
                                onClick = { prefs.updateMapStyle(key); menuOpen = false }
                            )
                        }
                    }
                }
                if (!follow) {
                    FilledTonalButton(onClick = { follow = true }) { Text("Centra") }
                }
            }
        }

        // in basso: velocità e comandi
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(Format.speedValue(speedMs, prefs.units), fontSize = 52.sp, fontWeight = FontWeight.Bold)
                    Text(Format.speedUnit(prefs.units), style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 10.dp))
                }
                // la lettura di "tick" fa ridisegnare il tempo ogni mezzo secondo
                @Suppress("UNUSED_VARIABLE") val t = tick
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Metric("Distanza", Format.distance(stats.distanceM, prefs.units))
                    Metric("Tempo", Format.duration(snap.elapsedMs()))
                    Metric("Media", if (stats.hasTime) Format.speed(stats.avgSpeed, prefs.units) else "–")
                    Metric("Quota", Format.altitude(points.lastOrNull()?.alt ?: Double.NaN, prefs.units))
                }
                when (snap.status) {
                    RecStatus.IDLE -> Button(
                        onClick = { requestAndStart() },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Avvia registrazione") }
                    RecStatus.RECORDING -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { RecordingService.send(ctx, RecordingService.ACTION_PAUSE) },
                            modifier = Modifier.weight(1f)) { Text("Pausa") }
                        OutlinedButton(onClick = { showPoi = true }, modifier = Modifier.weight(1f)) { Text("Punto") }
                        Button(onClick = { RecordingService.send(ctx, RecordingService.ACTION_STOP) },
                            modifier = Modifier.weight(1f)) { Text("Stop") }
                    }
                    RecStatus.PAUSED -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { RecordingService.send(ctx, RecordingService.ACTION_RESUME) },
                            modifier = Modifier.weight(1f)) { Text("Riprendi") }
                        OutlinedButton(onClick = { showPoi = true }, modifier = Modifier.weight(1f)) { Text("Punto") }
                        FilledTonalButton(onClick = { RecordingService.send(ctx, RecordingService.ACTION_STOP) },
                            modifier = Modifier.weight(1f)) { Text("Stop") }
                    }
                }
            }
        }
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
private fun Metric(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}
