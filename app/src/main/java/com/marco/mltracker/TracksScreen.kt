package com.marco.mltracker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marco.mltheme.MLSearchField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Legge un file GPX/KML/KMZ e lo salva come nuova traccia. Ritorna l'id, o null se non va. */
suspend fun importUri(ctx: Context, store: TrackStore, uri: Uri): Long? = withContext(Dispatchers.IO) {
    try {
        val imp = ctx.contentResolver.openInputStream(uri)?.use { TrackIO.read(it) } ?: return@withContext null
        val fileName = try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && i >= 0) c.getString(i)?.substringBeforeLast('.') else null
            }
        } catch (_: Exception) { null }
        val id = store.create(imp.name ?: fileName)
        store.writeAll(id, imp.points)
        store.setPois(id, imp.pois)
        id
    } catch (e: Exception) {
        null
    }
}

/** Ricerca, ordine e posizione dell'elenco: restano quando si apre una traccia e si torna indietro. */
class TracksUi {
    var query by mutableStateOf("")
    var sort by mutableStateOf("date")
    val list = LazyListState()
}

private val SORTS = listOf(
    "date" to "Più recenti",
    "distance" to "Più lunghe",
    "time" to "Più tempo",
    "name" to "Nome"
)

private fun sorted(all: List<TrackInfo>, query: String, sort: String): List<TrackInfo> {
    val q = query.trim()
    val f = if (q.isEmpty()) all else all.filter { it.name.contains(q, ignoreCase = true) || Format.date(it.startedAt).contains(q, ignoreCase = true) }
    return when (sort) {
        "distance" -> f.sortedByDescending { it.distanceM }
        "time" -> f.sortedByDescending { it.durationMs }
        "name" -> f.sortedBy { it.name.lowercase() }
        else -> f
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TracksScreen(
    prefs: AppPrefs,
    store: TrackStore,
    ui: TracksUi,
    listVersion: Int,
    onBack: () -> Unit,
    onChanged: () -> Unit,
    onSummary: () -> Unit,
    onOpen: (Long) -> Unit
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val tracks by produceState<List<TrackInfo>?>(null, listVersion) {
        value = withContext(Dispatchers.IO) { store.list() }
    }
    val rec by RecState.state.collectAsState()
    val recId = if (rec.status == RecStatus.IDLE) 0L else rec.trackId
    var sortOpen by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val id = importUri(ctx, store, uri)
            if (id != null) {
                Toast.makeText(ctx, "Traccia importata", Toast.LENGTH_SHORT).show()
                onChanged()
                onOpen(id)
            } else {
                Toast.makeText(ctx, "Non riesco a leggere questo file", Toast.LENGTH_LONG).show()
            }
        }
    }

    val bar = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        containerColor = cs.surface,
        modifier = Modifier.nestedScroll(bar.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Tracce", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro") }
                },
                actions = {
                    IconButton(onClick = onSummary, modifier = Modifier.semantics { contentDescription = "Riepilogo e record" }) {
                        GlyphIcon(Glyph.STATS)
                    }
                    Box {
                        IconButton(onClick = { sortOpen = true }, modifier = Modifier.semantics { contentDescription = "Ordina" }) {
                            GlyphIcon(Glyph.SORT)
                        }
                        DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                            for ((key, label) in SORTS) DropdownMenuItem(
                                text = { Text(if (ui.sort == key) "✓ $label" else label) },
                                onClick = { ui.sort = key; sortOpen = false; scope.launch { ui.list.scrollToItem(0) } }
                            )
                        }
                    }
                    IconButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Filled.Add, contentDescription = "Importa GPX, KML o KMZ")
                    }
                },
                scrollBehavior = bar,
                colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = cs.surface, scrolledContainerColor = cs.surface)
            )
        }
    ) { pad ->
        val all = tracks
        if (all == null || all.isEmpty()) {
            Text(
                if (all == null) "Carico…"
                else "Nessuna traccia. Registra un percorso, oppure importa un file GPX, KML o KMZ con il tasto +.",
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(pad).padding(24.dp)
            )
            return@Scaffold
        }
        val shown = remember(all, ui.query, ui.sort) { sorted(all, ui.query, ui.sort) }
        // in ordine di data le tracce si dividono per mese
        val groups = remember(shown, ui.sort) {
            if (ui.sort == "date") shown.groupBy { Periods.monthTitle(Periods.dateOf(it.startedAt)) }.toList()
            else listOf("" to shown)
        }
        LazyColumn(
            state = ui.list,
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "search") { MLSearchField(ui.query, { ui.query = it }, placeholder = "Cerca per nome o data") }
            if (shown.isEmpty()) item(key = "none") {
                Text("Nessuna traccia con «${ui.query.trim()}».", color = cs.onSurfaceVariant, modifier = Modifier.padding(24.dp))
            }
            for ((title, list) in groups) {
                if (title.isNotEmpty()) item(key = "m$title") {
                    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp), verticalAlignment = Alignment.Bottom) {
                        SectionTitle(title, Modifier.weight(1f))
                        Text(Format.distance(list.sumOf { it.distanceM }, prefs.units), color = cs.onSurfaceVariant)
                    }
                }
                items(list, key = { it.id }) { t -> TrackCard(t, prefs.units, t.id == recId) { onOpen(t.id) } }
            }
        }
    }
}

@Composable
private fun TrackCard(t: TrackInfo, units: String, recording: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(26.dp),
        color = cs.surfaceContainer,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TrackThumb(t.shape)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(t.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (recording) "In registrazione" else if (t.hasTime) Format.date(t.startedAt) else "Senza orario",
                    fontSize = 13.sp, maxLines = 1,
                    color = if (recording) cs.error else cs.onSurfaceVariant
                )
                Text(Format.distance(t.distanceM, units), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
                val extra = buildList {
                    if (t.durationMs > 0) add(Format.duration(t.durationMs))
                    if (t.ascent >= 1) add("↑ " + Format.length(t.ascent, units))
                }
                if (extra.isNotEmpty()) Text(extra.joinToString("  ·  "), fontSize = 14.sp, color = cs.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** Condivide un file della traccia con le altre app (Drive, WhatsApp, e-mail…). */
fun shareTrack(ctx: Context, track: Track, format: String) {
    val dir = java.io.File(ctx.cacheDir, "export").also { it.mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val safe = track.name.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifEmpty { "traccia" }
    val ext = format
    val f = java.io.File(dir, "$safe.$ext")
    f.outputStream().use { writeFormat(track, format, it, AppPrefs.get(ctx).extendedExport) }
    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
    val i = Intent(Intent.ACTION_SEND)
    i.type = mimeFor(format)
    i.putExtra(Intent.EXTRA_STREAM, uri)
    i.putExtra(Intent.EXTRA_SUBJECT, track.name)
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, "Condividi traccia").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun mimeFor(format: String) = when (format) {
    "kml" -> "application/vnd.google-earth.kml+xml"
    "kmz" -> "application/vnd.google-earth.kmz"
    else -> "application/gpx+xml"
}

fun writeFormat(track: Track, format: String, out: java.io.OutputStream, extended: Boolean = false) {
    when (format) {
        "kml" -> TrackIO.writeKml(track, out)
        "kmz" -> TrackIO.writeKmz(track, out)
        else -> TrackIO.writeGpx(track, out, extended)
    }
}

/**
 * Apre il percorso in Google Maps come itinerario: partenza, arrivo e fino a 8 tappe intermedie
 * prese lungo la traccia. Google Maps lo aggancia alle strade, quindi è un'approssimazione:
 * per la traccia esatta si usa l'esportazione KML/GPX.
 */
fun openInGoogleMaps(ctx: Context, track: Track, walking: Boolean) {
    val pts = track.points
    if (pts.size < 2) {
        Toast.makeText(ctx, "La traccia ha troppo pochi punti", Toast.LENGTH_SHORT).show()
        return
    }
    fun c(p: TrackPoint) = String.format(java.util.Locale.US, "%.6f,%.6f", p.lat, p.lon)
    val mids = 8
    val way = (1..mids).map { pts[(it * (pts.size - 1)) / (mids + 1)] }
        .distinctBy { c(it) }
        .filter { c(it) != c(pts.first()) && c(it) != c(pts.last()) }
    val sb = StringBuilder("https://www.google.com/maps/dir/?api=1")
    sb.append("&origin=").append(c(pts.first()))
    sb.append("&destination=").append(c(pts.last()))
    if (way.isNotEmpty()) sb.append("&waypoints=").append(way.joinToString("%7C") { c(it) })
    sb.append("&travelmode=").append(if (walking) "walking" else "driving")
    val uri = Uri.parse(sb.toString())
    val i = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(Intent(i).setPackage("com.google.android.apps.maps"))
    } catch (_: Exception) {
        try { ctx.startActivity(i) } catch (_: Exception) {
            Toast.makeText(ctx, "Nessuna app può aprire Google Maps", Toast.LENGTH_LONG).show()
        }
    }
}
