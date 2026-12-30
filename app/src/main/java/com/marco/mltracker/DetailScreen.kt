package com.marco.mltracker

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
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
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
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

/** Asse orizzontale del grafico: distanza, tempo senza pause o orario. */
private val AXES = listOf("distance" to "Distanza", "stopwatch" to "Durata", "clock" to "Con pause")

/** Tabella dei tempi per chilometro (o miglio), con una barra proporzionale alla velocità. */
@Composable
private fun SplitTable(splits: List<Split>, units: String) {
    val cs = MaterialTheme.colorScheme
    val unit = if (units == "imperial") "mi" else "km"
    val per = if (units == "imperial") 1609.344 else 1000.0
    val hasTime = splits.any { it.ms > 0 }
    val top = splits.maxOfOrNull { it.speed } ?: 0.0
    val best = if (splits.count { it.full && it.ms > 0 } > 1) splits.filter { it.full && it.ms > 0 }.minByOrNull { it.ms } else null
    val head = Modifier.padding(vertical = 4.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.padding(horizontal = 14.dp)) {
            Text(unit, head.weight(0.7f), fontSize = 13.sp, color = cs.onSurfaceVariant)
            Text("Passo", head.weight(1f), fontSize = 13.sp, color = cs.onSurfaceVariant)
            Text("Velocità", head.weight(1.3f), fontSize = 13.sp, color = cs.onSurfaceVariant)
            Text("Dislivello", head.weight(1.3f), fontSize = 13.sp, color = cs.onSurfaceVariant)
        }
        for (sp in splits) {
            val isBest = sp === best
            Surface(shape = RoundedCornerShape(16.dp), color = if (isBest) cs.primaryContainer else cs.surfaceContainer,
                contentColor = if (isBest) cs.onPrimaryContainer else cs.onSurface) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (sp.full) "${sp.index}" else String.format(java.util.Locale.getDefault(), "%.2f", sp.distM / per),
                            Modifier.weight(0.7f), fontWeight = FontWeight.Bold, maxLines = 1
                        )
                        Text(if (sp.ms > 0) Format.duration((sp.ms * per / sp.distM).toLong()) else "–",
                            Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(if (sp.ms > 0) Format.kmh(sp.speed, units) else "–", Modifier.weight(1.3f), maxLines = 1)
                        Text("+" + Format.length(sp.ascent, units).substringBefore(' ') + " / −" + Format.length(sp.descent, units),
                            Modifier.weight(1.3f), fontSize = 14.sp, maxLines = 1)
                    }
                    if (hasTime && top > 0) Box(
                        Modifier.padding(top = 8.dp).fillMaxWidth((sp.speed / top).toFloat().coerceIn(0.02f, 1f)).height(4.dp)
                            .background(cs.primary, RoundedCornerShape(2.dp))
                    )
                    if (isBest) Text("Il più veloce", fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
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
    val u = prefs.units
    val imp = u == "imperial"
    // i grafici nascono in km, km/h e metri: qui si passa a miglia, mph e piedi se serve
    fun xMul(axis: String) = if (imp && axis == "distance") 0.621371f else 1f
    val speedSeries = remember(t, axisSpeed, u) {
        Stats.series(t.points, speed = true, mode = axisSpeed).map { (x, y) -> x * xMul(axisSpeed) to y * (if (imp) 0.621371f else 1f) }
    }
    val altSeries = remember(t, axisAlt, u) {
        Stats.series(t.points, speed = false, mode = axisAlt).map { (x, y) -> x * xMul(axisAlt) to y * (if (imp) 3.28084f else 1f) }
    }
    val splits = remember(t, u) { Stats.splits(t.points, if (imp) 1609.344 else 1000.0) }
    var page by remember { mutableStateOf("stats") }
    var poiToDelete by remember { mutableIntStateOf(-1) }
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
    fun xUnit(axis: String) = if (axis != "distance") "min" else if (imp) "mi" else "km"
    @Composable
    fun Chart(speed: Boolean, compact: Boolean) {
        val axis = if (speed) axisSpeed else axisAlt
        LineChart(
            if (speed) "Velocità (${if (imp) "mph" else "km/h"})" else "Altitudine (${if (imp) "ft" else "m"})",
            if (speed) speedSeries else altSeries, xUnit = xUnit(axis),
            cursorX = if (cursor >= 0) scrub.xFor(cursor, axis).takeIf { !it.isNaN() }?.let { it * xMul(axis) } else null,
            onCursorX = { x -> cursorF = scrub.indexForX(x / xMul(axis), axis).toFloat(); playing = false },
            compact = compact
        )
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
        page = "stats"
        version++
        onChanged()
        Toast.makeText(ctx, if (r.parts.size > 1) "Create ${r.parts.size} tracce" else "Traccia modificata", Toast.LENGTH_SHORT).show()
    }

    // "indietro" con la mappa ingrandita torna alla traccia
    BackHandler(enabled = showMap && !editMode) { showMap = false; view3d = false }

    Column(Modifier.fillMaxSize().background(cs.surface)) {
        // ---------------------------------------------------------------- barra in alto
        Surface(color = cs.surface, contentColor = cs.onSurface) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (showMap && !editMode) { showMap = false; view3d = false } else onBack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro")
                }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(t.name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        (t.points.firstOrNull()?.t?.takeIf { it > 0 }?.let { Format.date(it) + " · " } ?: "") + "${t.points.size} punti",
                        fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 1
                    )
                }
                IconButton(onClick = { shareDialog = true }) { Icon(Icons.Filled.Share, contentDescription = "Condividi") }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Altro", tint = cs.onSurface)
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
                        DropdownMenuItem(text = { Text("Salva come file") }, onClick = { menuOpen = false; saveDialog = true })
                        DropdownMenuItem(text = { Text("Rinomina") }, onClick = { menuOpen = false; rename = true })
                        DropdownMenuItem(text = { Text("Elimina") }, onClick = {
                            menuOpen = false
                            val rec = RecState.state.value
                            if (rec.status != RecStatus.IDLE && rec.trackId == id)
                                Toast.makeText(ctx, "Ferma prima la registrazione", Toast.LENGTH_SHORT).show()
                            else confirmDelete = true
                        })
                    }
                }
            }
        }

        // ---------------------------------------------------------------- mappa: in alto, oppure ingrandita
        val mapH = (LocalConfiguration.current.screenHeightDp * 0.34f).dp
        Box(
            if (showMap) Modifier.weight(1f).fillMaxWidth()
            else Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(mapH).clip(RoundedCornerShape(28.dp))
        ) {
            if (view3d && showMap) Map3DView(Modifier.fillMaxSize(), t, scrub, prefs, cursor) else TrackMap(
                modifier = Modifier.fillMaxSize(),
                style = prefs.mapStyle,
                points = t.points,
                pois = t.pois,
                version = version,
                fitTrack = true,
                fitKey = if (showMap) 1 else 0,
                showEnds = true,
                scaleBar = true,
                imperial = imp,
                doneIndex = cursor,
                cursorLat = if (cursor >= 0) t.points[cursor].lat else Double.NaN,
                cursorLon = if (cursor >= 0) t.points[cursor].lon else Double.NaN,
                onTrackTap = { cursorF = it.toFloat(); playing = false },
                trackColor = prefs.trackColor, trackWidth = prefs.trackWidth,
                colorBy = prefs.colorBy, units = prefs.units, onLegendClick = { prefs.cycleColorBy() },
                night = rememberNightMap(prefs), nightMethod = prefs.nightMethod
            )
            if (!view3d) MapButton(
                if (showMap) "Riduci la mappa" else "Ingrandisci la mappa",
                { showMap = !showMap },
                Modifier.align(Alignment.TopEnd).padding(10.dp)
            ) { GlyphIcon(if (showMap) Glyph.COLLAPSE else Glyph.EXPAND, tint = cs.onSurface) }
        }

        if (!showMap) {
            Segmented(
                buildList {
                    add("stats" to "Dati"); add("charts" to "Grafici")
                    add("splits" to if (imp) "Miglia" else "Per km")
                    if (t.pois.isNotEmpty()) add("pois" to "Punti")
                },
                page, Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) { page = it }
            Column(
                // ogni scheda parte dall'alto
                Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.runtime.key(page) { rememberScrollState() })
                    .padding(horizontal = 12.dp)
            ) {
                when (page) {
                    "charts" -> {
                        Segmented(AXES, axisSpeed) { axisSpeed = it; axisAlt = it }
                        Chart(speed = true, compact = false)
                        Chart(speed = false, compact = false)
                    }
                    "splits" -> if (splits.isEmpty()) Text("La traccia è troppo corta.", Modifier.padding(12.dp), color = cs.onSurfaceVariant)
                    else SplitTable(splits, u)
                    "pois" -> MLGroup("Punti di interesse") {
                        t.pois.forEachIndexed { i, p ->
                            MLNavRow(
                                title = p.name.ifBlank { "Punto" },
                                subtitle = Format.coords(p.lat, p.lon),
                                icon = Icons.Filled.Place,
                                trailing = {
                                    IconButton(onClick = { poiToDelete = i }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Elimina il punto")
                                    }
                                }
                            ) { poiToDelete = i }
                        }
                    }
                    else -> {
                        fun time(v: String) = if (stats.hasTime) v else "–"
                        fun alt(v: String) = if (stats.hasAlt) v else "–"
                        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), color = cs.primaryContainer,
                            contentColor = cs.onPrimaryContainer) {
                            Column(Modifier.padding(20.dp)) {
                                Text("Distanza", fontSize = 14.sp)
                                Text(Format.distance(stats.distanceM, u), fontSize = 44.sp, lineHeight = 50.sp,
                                    fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        StatGrid(
                            listOf(
                                "Durata" to time(Format.duration(stats.durationMs)),
                                "In movimento" to time(Format.duration(stats.movingMs)),
                                "Velocità media" to time(Format.speed(stats.avgSpeed, u)),
                                "Media in movimento" to time(Format.speed(stats.avgMovingSpeed, u)),
                                "Velocità massima" to time(Format.speed(stats.maxSpeed, u)),
                                "Velocità verticale" to if (stats.hasAlt && stats.durationMs > 0) String.format(
                                    java.util.Locale.getDefault(), if (imp) "%.2f ft/s" else "%.2f m/s",
                                    stats.ascent / (stats.durationMs / 1000.0) * (if (imp) 3.28084 else 1.0)
                                ) else "–"
                            )
                        )
                        SectionTitle("Altitudine", Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp))
                        StatGrid(
                            listOf(
                                "Salita" to alt(Format.length(stats.ascent, u)),
                                "Discesa" to alt(Format.length(stats.descent, u)),
                                "Quota massima" to alt(Format.altitude(stats.maxAlt, u)),
                                "Quota minima" to alt(Format.altitude(stats.minAlt, u)),
                                "Differenza di quota" to alt(Format.altitude(stats.altDiff, u)),
                                "Salita più discesa" to alt(Format.length(stats.ascent + stats.descent, u)),
                                "Pendenza massima" to alt(Format.grade(stats.gradeMax)),
                                "Pendenza minima" to alt(Format.grade(stats.gradeMin))
                            )
                        )
                    }
                }
                Spacer(Modifier.height(24.dp).navigationBarsPadding())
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
                    Segmented(listOf("alt" to "Altitudine", "speed" to "Velocità"), mapChart, Modifier.padding(horizontal = 12.dp)) { mapChart = it }
                    Chart(speed = mapChart == "speed", compact = true)
                }
            }
        }

        // slider della traccia: sempre con la mappa ingrandita, nei grafici solo dopo aver scelto un punto
        if (scrub.n >= 2 && (showMap || page == "charts" && cursor >= 0)) {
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

    if (poiToDelete in t.pois.indices) {
        AlertDialog(
            onDismissRequest = { poiToDelete = -1 },
            title = { Text("Eliminare il punto?") },
            text = { Text("«${t.pois[poiToDelete].name.ifBlank { "Punto" }}» verrà tolto dalla traccia.") },
            confirmButton = {
                TextButton(onClick = {
                    if (t.pois.size == 1) page = "stats"
                    store.removePoi(id, poiToDelete)
                    poiToDelete = -1
                    version++
                }) { Text("Elimina") }
            },
            dismissButton = { TextButton(onClick = { poiToDelete = -1 }) { Text("Annulla") } }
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
