package com.marco.mltracker

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLSettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun StatRow(label: String, value: String) {
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = { Text(value, style = MaterialTheme.typography.titleSmall) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    )
}

@Composable
fun DetailScreen(
    id: Long,
    prefs: AppPrefs,
    store: TrackStore,
    onBack: () -> Unit,
    onChanged: () -> Unit
) {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val track by produceState<Track?>(null, id, version) {
        value = withContext(Dispatchers.IO) { store.load(id) }
    }
    var rename by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var shareDialog by remember { mutableStateOf(false) }

    fun save(uri: android.net.Uri?, t: Track, format: String) {
        if (uri == null) return
        try {
            ctx.contentResolver.openOutputStream(uri)?.use { writeFormat(t, format, it, AppPrefs.get(ctx).extendedExport) }
            Toast.makeText(ctx, "File salvato", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(ctx, "Non riesco a salvare il file", Toast.LENGTH_LONG).show()
        }
    }

    val saveGpx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { track?.let { t -> save(it, t, "gpx") } }
    val saveKml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.google-earth.kml+xml")) { track?.let { t -> save(it, t, "kml") } }
    val saveKmz = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.google-earth.kmz")) { track?.let { t -> save(it, t, "kmz") } }

    val t = track
    if (t == null) {
        MLSettingsScaffold(title = "Traccia", onBack = onBack) {
            Text("Carico…", modifier = Modifier.padding(24.dp))
        }
        return
    }
    val stats = remember(t) { Stats.compute(t.points) }
    val byTime = prefs.chartAxis == "time"
    val speedSeries = remember(t, byTime) { Stats.series(t.points, speed = true, byTime = byTime) }
    val altSeries = remember(t, byTime) { Stats.series(t.points, speed = false, byTime = byTime) }
    val u = prefs.units

    MLSettingsScaffold(title = t.name, onBack = onBack) {
        Box(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(300.dp).clip(RoundedCornerShape(28.dp))
        ) {
            TrackMap(
                modifier = Modifier.fillMaxWidth().height(300.dp),
                style = prefs.mapStyle,
                points = t.points,
                pois = t.pois,
                version = version,
                fitTrack = true,
                showEnds = true,
                trackColor = prefs.trackColor, trackWidth = prefs.trackWidth,
                night = rememberNightMap(prefs), nightMethod = prefs.nightMethod
            )
        }
        Spacer(Modifier.height(16.dp))

        MLGroup("Riepilogo") {
            StatRow("Distanza", Format.distance(stats.distanceM, u))
            if (stats.hasTime) {
                StatRow("Tempo di registrazione", Format.duration(stats.durationMs))
                StatRow("Tempo in movimento", Format.duration(stats.movingMs))
                StatRow("Velocità massima", Format.speed(stats.maxSpeed, u))
                StatRow("Velocità media", Format.speed(stats.avgSpeed, u))
                StatRow("Velocità media in movimento", Format.speed(stats.avgMovingSpeed, u))
                StatRow("Inizio", Format.date(t.points.first().t))
            }
            if (stats.hasAlt) {
                StatRow("Quota minima", Format.altitude(stats.minAlt, u))
                StatRow("Quota massima", Format.altitude(stats.maxAlt, u))
                StatRow("Dislivello", Format.altitude(stats.altDiff, u))
                StatRow("Salita", Format.altitude(stats.ascent, u))
                StatRow("Discesa", Format.altitude(stats.descent, u))
                StatRow("Pendenza minima", Format.grade(stats.gradeMin))
                StatRow("Pendenza massima", Format.grade(stats.gradeMax))
                StatRow("Pendenza media", Format.grade(stats.gradeAvg))
            }
        }
        Spacer(Modifier.height(16.dp))

        Surface(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column {
                LineChart("Velocità (km/h)", speedSeries, xUnit = if (byTime) "min" else "km")
                LineChart("Quota (m)", altSeries, xUnit = if (byTime) "min" else "km")
            }
        }
        Spacer(Modifier.height(16.dp))

        if (t.pois.isNotEmpty()) {
            MLGroup("Punti di interesse") {
                t.pois.forEachIndexed { i, p ->
                    MLNavRow(
                        title = p.name.ifBlank { "Punto" },
                        subtitle = Format.coords(p.lat, p.lon),
                        icon = Icons.Filled.Place,
                        trailing = null
                    ) {
                        store.removePoi(id, i)
                        version++
                        Toast.makeText(ctx, "Punto eliminato", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            Text(
                "Tocca un punto per eliminarlo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp)
            )
            Spacer(Modifier.height(12.dp))
        }

        MLGroup("Azioni") {
            MLNavRow("Apri in Google Maps", "A piedi: partenza, arrivo e tappe lungo il percorso", icon = Icons.Filled.Place) {
                openInGoogleMaps(ctx, t, walking = true)
            }
            MLNavRow("Apri in Google Maps (auto)", "Stesso itinerario in modalità auto", icon = Icons.Filled.Place) {
                openInGoogleMaps(ctx, t, walking = false)
            }
            MLNavRow("Condividi…", "GPX, KML o KMZ con le altre app", icon = Icons.Filled.Share) { shareDialog = true }
            MLNavRow("Salva come GPX", "Scegli dove salvare il file", icon = Icons.Filled.Done) {
                saveGpx.launch(t.name.safeFile() + ".gpx")
            }
            MLNavRow("Salva come KML", "Traccia esatta, per Google Earth", icon = Icons.Filled.Done) {
                saveKml.launch(t.name.safeFile() + ".kml")
            }
            MLNavRow("Salva come KMZ", "KML compresso", icon = Icons.Filled.Done) {
                saveKmz.launch(t.name.safeFile() + ".kmz")
            }
            MLNavRow("Rinomina", null, icon = Icons.Filled.Edit) { rename = true }
            MLNavRow("Elimina", "Cancella la traccia dal telefono", icon = Icons.Filled.Delete) { confirmDelete = true }
        }
        Spacer(Modifier.height(32.dp))
    }

    if (rename) {
        var name by remember { mutableStateOf(t.name) }
        AlertDialog(
            onDismissRequest = { rename = false },
            title = { Text("Rinomina traccia") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    store.rename(id, name)
                    rename = false
                    version++
                    onChanged()
                }) { Text("Salva") }
            },
            dismissButton = { TextButton(onClick = { rename = false }) { Text("Annulla") } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminare la traccia?") },
            text = { Text("\"${t.name}\" verrà cancellata dal telefono. Non si può annullare.") },
            confirmButton = {
                TextButton(onClick = {
                    store.delete(id)
                    confirmDelete = false
                    onChanged()
                    onBack()
                }) { Text("Elimina") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annulla") } }
        )
    }

    if (shareDialog) {
        AlertDialog(
            onDismissRequest = { shareDialog = false },
            title = { Text("Condividi come…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { shareDialog = false; shareTrack(ctx, t, "gpx") }) { Text("GPX") }
                    TextButton(onClick = { shareDialog = false; shareTrack(ctx, t, "kml") }) { Text("KML") }
                    TextButton(onClick = { shareDialog = false; shareTrack(ctx, t, "kmz") }) { Text("KMZ") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { shareDialog = false }) { Text("Annulla") } }
        )
    }
}

private fun String.safeFile(): String = replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifEmpty { "traccia" }
