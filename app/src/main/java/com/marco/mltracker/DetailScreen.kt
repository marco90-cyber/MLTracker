package com.marco.mltracker

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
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

/** Un numero grande con la sua unità piccola e l'etichetta sotto. */
@Composable
private fun BigStat(label: String, text: String, small: Boolean, modifier: Modifier) {
    val value = text.substringBeforeLast(' ', text)
    val unit = if (text.contains(' ')) text.substringAfterLast(' ') else ""
    Column(modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, fontSize = if (small) 32.sp else 44.sp, fontWeight = FontWeight.Normal)
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                Text(unit, fontSize = 18.sp, modifier = Modifier.padding(bottom = if (small) 5.dp else 8.dp))
            }
        }
        Text(label.uppercase(), fontSize = 11.sp, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Pair2(l1: String, v1: String, l2: String, v2: String, small: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        BigStat(l1, v1, small, Modifier.weight(1f))
        BigStat(l2, v2, small, Modifier.weight(1f))
    }
}

/** Selettore dell'asse orizzontale del grafico: distanza, durata (cronometro) o durata (orologio). */
@Composable
private fun AxisSelector(current: String, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerHigh
    ) {
        Row(Modifier.padding(4.dp)) {
            for ((key, label) in listOf("distance" to "DISTANZA", "stopwatch" to "DURATA (S)", "clock" to "DURATA (C)")) {
                val sel = key == current
                Surface(
                    onClick = { onChange(key) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = if (sel) cs.primary else Color.Transparent,
                    contentColor = if (sel) cs.onPrimary else cs.onSurface
                ) {
                    Box(Modifier.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text(label, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun DetailScreen(
    id: Long,
    prefs: AppPrefs,
    store: TrackStore,
    onBack: () -> Unit,
    onChanged: () -> Unit,
    onFollow: () -> Unit = {}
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
    var axisSpeed by remember { mutableStateOf(if (prefs.chartAxis == "time") "stopwatch" else "distance") }
    var axisAlt by remember { mutableStateOf(if (prefs.chartAxis == "time") "stopwatch" else "distance") }
    val speedSeries = remember(t, axisSpeed) { Stats.series(t.points, speed = true, mode = axisSpeed) }
    val altSeries = remember(t, axisAlt) { Stats.series(t.points, speed = false, mode = axisAlt) }
    val u = prefs.units
    val cs = MaterialTheme.colorScheme
    var showMap by remember { mutableStateOf(false) }
    var view3d by remember { mutableStateOf(false) }
    var mapChart by remember { mutableStateOf("alt") }

    // slider per scorrere la traccia
    val scrub = remember(t) { TrackScrub(t.points) }
    var cursorF by remember(t) { mutableFloatStateOf(-1f) }
    var playing by remember { mutableStateOf(false) }
    var playMul by remember { mutableFloatStateOf(1f) }
    val cursor = if (cursorF < 0f || scrub.n == 0) -1 else cursorF.roundToInt().coerceIn(0, scrub.n - 1)
    LaunchedEffect(playing, playMul) {
        while (playing && scrub.n > 1) {
            delay(50)
            // x1 = tutta la traccia in circa 40 secondi
            val next = cursorF.coerceAtLeast(0f) + scrub.n / (40f * 20f) * playMul
            if (next >= scrub.n - 1) { cursorF = (scrub.n - 1).toFloat(); playing = false } else cursorF = next
        }
    }
    var menuOpen by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }

    // editor della traccia
    var editMode by remember { mutableStateOf(false) }
    var markA by remember(t) { mutableIntStateOf(-1) }
    var markB by remember(t) { mutableIntStateOf(-1) }
    var cuts by remember(t) { mutableStateOf(listOf<Int>()) }
    var pending by remember { mutableStateOf<EditResult?>(null) }

    fun propose(r: EditResult) {
        if (r.parts.any { it.size < 2 }) {
            Toast.makeText(ctx, "Ogni traccia deve avere almeno 2 punti", Toast.LENGTH_SHORT).show()
        } else pending = r
    }

    fun applyEdit(r: EditResult, overwrite: Boolean) {
        r.parts.forEachIndexed { i, part ->
            if (overwrite && i == 0) {
                store.writeAll(id, part)
                store.setPois(id, r.pois[i])
            } else {
                val nm = if (r.parts.size > 1) "${t.name} (${i + 1})" else "${t.name} (modificata)"
                store.createWith(nm, part, r.pois[i])
            }
        }
        pending = null
        markA = -1; markB = -1; cuts = emptyList(); cursorF = -1f; playing = false
        version++
        onChanged()
        Toast.makeText(ctx, if (r.parts.size > 1) "Create ${r.parts.size} tracce" else "Traccia modificata", Toast.LENGTH_SHORT).show()
    }

    Column(Modifier.fillMaxSize().background(cs.background)) {
        // ---------------------------------------------------------------- barra in alto
        Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro", tint = cs.onPrimaryContainer)
                }
                OutlinedButton(
                    onClick = { showMap = !showMap },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = cs.onPrimaryContainer),
                    border = BorderStroke(1.dp, cs.onPrimaryContainer.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    Text(
                        if (showMap) "STATISTICHE" else "MAPPA",
                        fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium, maxLines = 1
                    )
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Altro", tint = cs.onPrimaryContainer)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text(if (view3d) "Vista 2D" else "Vista 3D") },
                            onClick = { menuOpen = false; view3d = !view3d; if (view3d) showMap = true })
                        DropdownMenuItem(text = { Text("Segui questa traccia") },
                            onClick = { menuOpen = false; prefs.updateFollowId(t.id); onFollow() })
                        DropdownMenuItem(text = { Text("Google Maps (a piedi)") },
                            onClick = { menuOpen = false; openInGoogleMaps(ctx, t, walking = true) })
                        DropdownMenuItem(text = { Text("Google Maps (auto)") },
                            onClick = { menuOpen = false; openInGoogleMaps(ctx, t, walking = false) })
                        DropdownMenuItem(text = { Text("Modifica traccia (taglia, dividi)") }, onClick = {
                            menuOpen = false
                            val rec = RecState.state.value
                            if (rec.status != RecStatus.IDLE && rec.trackId == id) {
                                Toast.makeText(ctx, "Ferma prima la registrazione", Toast.LENGTH_SHORT).show()
                            } else { editMode = true; showMap = true; view3d = false; playing = false }
                        })
                        DropdownMenuItem(text = { Text("Rinomina") }, onClick = { menuOpen = false; rename = true })
                        DropdownMenuItem(text = { Text("Elimina") }, onClick = { menuOpen = false; confirmDelete = true })
                    }
                }
            }
        }

        if (showMap) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (view3d) Map3DView(Modifier.fillMaxSize(), t, scrub, prefs, cursor) else TrackMap(
                    modifier = Modifier.fillMaxSize(),
                    style = prefs.mapStyle,
                    points = t.points,
                    pois = t.pois,
                    version = version,
                    fitTrack = true,
                    showEnds = true,
                    scaleBar = true,
                    imperial = u == "imperial",
                    doneIndex = cursor,
                    cursorLat = if (cursor >= 0) t.points[cursor].lat else Double.NaN,
                    cursorLon = if (cursor >= 0) t.points[cursor].lon else Double.NaN,
                    onTrackTap = { cursorF = it.toFloat(); playing = false },
                    trackColor = prefs.trackColor, trackWidth = prefs.trackWidth,
                colorBy = prefs.colorBy, units = prefs.units, onLegendClick = { prefs.cycleColorBy() },
                    night = rememberNightMap(prefs), nightMethod = prefs.nightMethod
                )
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                // titolo e azioni
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(t.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Numero di punti: ${t.points.size}", style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant)
                    }
                    IconButton(onClick = { shareDialog = true }) { Icon(Icons.Filled.Share, contentDescription = "Condividi") }
                    IconButton(onClick = { saveDialog = true }) { GlyphIcon(Glyph.DOWNLOAD, tint = cs.onSurface) }
                }
                HorizontalDivider(color = cs.outlineVariant)

                Pair2("Lunghezza percorso", Format.distance(stats.distanceM, u),
                    "Velocità max", if (stats.hasTime) Format.speed(stats.maxSpeed, u) else "--- km/h")
                HorizontalDivider(color = cs.outlineVariant)
                Pair2("Durata registrazione", if (stats.hasTime) Format.duration(stats.durationMs) else "--",
                    "Velocità media", if (stats.hasTime) Format.speed(stats.avgSpeed, u) else "--- km/h", small = true)
                Pair2("Durata in movimento", if (stats.hasTime) Format.duration(stats.movingMs) else "--",
                    "Velocità med. in movimento", if (stats.hasTime) Format.speed(stats.avgMovingSpeed, u) else "--- km/h", small = true)
                HorizontalDivider(color = cs.outlineVariant)

                LineChart("Grafico velocità", speedSeries, xUnit = if (axisSpeed == "distance") "km" else "min",
                    cursorX = if (cursor >= 0) scrub.xFor(cursor, axisSpeed).takeIf { !it.isNaN() } else null,
                    onCursorX = { x -> cursorF = scrub.indexForX(x, axisSpeed).toFloat(); playing = false })
                AxisSelector(axisSpeed) { axisSpeed = it }
                HorizontalDivider(Modifier.padding(top = 12.dp), color = cs.outlineVariant)

                val vertSpeed = if (stats.hasAlt && stats.durationMs > 0)
                    String.format(java.util.Locale.getDefault(), "%.2f m/s", stats.ascent / (stats.durationMs / 1000.0)) else "--- m/s"
                Pair2("Differenza di altitudine", if (stats.hasAlt) Format.altitude(stats.altDiff, u) else "--- m",
                    "Salita verticale", if (stats.hasAlt) Format.altitude(stats.ascent, u) else "--- m", small = true)
                Pair2("Max altitudine", if (stats.hasAlt) Format.altitude(stats.maxAlt, u) else "--- m",
                    "Distanza verticale", if (stats.hasAlt) Format.altitude(stats.ascent + stats.descent, u) else "--- m", small = true)
                Pair2("Min altitudine", if (stats.hasAlt) Format.altitude(stats.minAlt, u) else "--- m",
                    "Velocità verticale", vertSpeed, small = true)
                HorizontalDivider(color = cs.outlineVariant)

                LineChart("Grafico altitudine", altSeries, xUnit = if (axisAlt == "distance") "km" else "min",
                    cursorX = if (cursor >= 0) scrub.xFor(cursor, axisAlt).takeIf { !it.isNaN() } else null,
                    onCursorX = { x -> cursorF = scrub.indexForX(x, axisAlt).toFloat(); playing = false })
                AxisSelector(axisAlt) { axisAlt = it }
                HorizontalDivider(Modifier.padding(top = 12.dp), color = cs.outlineVariant)

                if (t.pois.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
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
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(32.dp))
            }
        }

        if (editMode && scrub.n >= 2) {
            EditPanel(
                scrub = scrub, cursor = cursor, markA = markA, markB = markB, cuts = cuts, units = u,
                onDeleteBefore = { propose(TrackEdit.keep(t.points, t.pois, cursor, scrub.n - 1)) },
                onDeleteAfter = { propose(TrackEdit.keep(t.points, t.pois, 0, cursor)) },
                onMarkA = { markA = cursor },
                onMarkB = { markB = cursor },
                onDeleteSelection = { propose(TrackEdit.remove(t.points, t.pois, markA, markB)) },
                onKeepSelection = { propose(TrackEdit.keep(t.points, t.pois, markA, markB)) },
                onAddCut = { cuts = (cuts + cursor).sorted() },
                onClearCuts = { cuts = emptyList() },
                onApplySplit = { propose(TrackEdit.split(t.points, t.pois, cuts)) },
                onClose = { editMode = false; markA = -1; markB = -1; cuts = emptyList() }
            )
        }

        // grafico sulla mappa: altitudine o velocità, con il cursore dello slider
        if (showMap && !editMode && scrub.n >= 2) {
            Surface(color = cs.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((key, label) in listOf("alt" to "ALTITUDINE", "speed" to "VELOCITÀ")) {
                            val sel = key == mapChart
                            Surface(
                                onClick = { mapChart = key },
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) cs.primary else cs.surfaceContainerHigh,
                                contentColor = if (sel) cs.onPrimary else cs.onSurface
                            ) {
                                Text(label, fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                            }
                        }
                    }
                    if (mapChart == "alt") LineChart("Altitudine", altSeries, xUnit = if (axisAlt == "distance") "km" else "min",
                        cursorX = if (cursor >= 0) scrub.xFor(cursor, axisAlt).takeIf { !it.isNaN() } else null,
                        onCursorX = { x -> cursorF = scrub.indexForX(x, axisAlt).toFloat(); playing = false }, compact = true)
                    else LineChart("Velocità", speedSeries, xUnit = if (axisSpeed == "distance") "km" else "min",
                        cursorX = if (cursor >= 0) scrub.xFor(cursor, axisSpeed).takeIf { !it.isNaN() } else null,
                        onCursorX = { x -> cursorF = scrub.indexForX(x, axisSpeed).toFloat(); playing = false }, compact = true)
                }
            }
        }

        // slider della traccia: sempre sulla mappa, nelle statistiche solo dopo aver scelto un punto
        if (scrub.n >= 2 && (showMap || cursor >= 0)) {
            ScrubPanel(
                scrub = scrub, index = cursor, position = cursorF, units = u,
                playing = playing, mul = playMul,
                onSeek = { cursorF = it; playing = false },
                onPlay = {
                    if (!playing && cursorF >= scrub.n - 1) cursorF = 0f
                    playing = !playing
                },
                onMul = { playMul = when {
                    playMul < 0.4f -> 0.5f
                    playMul < 0.9f -> 1f
                    playMul < 1.5f -> 2f
                    playMul < 3f -> 4f
                    playMul < 6f -> 8f
                    else -> 0.3f
                } }
            )
        }
    }

    pending?.let { r ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Salvare la modifica?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Risultato:\n" + r.description)
                    TextButton(onClick = { applyEdit(r, overwrite = true) }) {
                        Text(if (r.parts.size > 1) "Sostituisci l'originale (parte 1) e crea le altre" else "Sovrascrivi l'originale")
                    }
                    TextButton(onClick = { applyEdit(r, overwrite = false) }) {
                        Text(if (r.parts.size > 1) "Salva come nuove tracce (originale intatto)" else "Salva come nuova traccia (originale intatto)")
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Annulla") } }
        )
    }

    if (saveDialog) {
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("Salva come…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { saveDialog = false; saveGpx.launch(t.name.safeFile() + ".gpx") }) { Text("GPX") }
                    TextButton(onClick = { saveDialog = false; saveKml.launch(t.name.safeFile() + ".kml") }) { Text("KML (Google Earth)") }
                    TextButton(onClick = { saveDialog = false; saveKmz.launch(t.name.safeFile() + ".kmz") }) { Text("KMZ") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("Annulla") } }
        )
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
