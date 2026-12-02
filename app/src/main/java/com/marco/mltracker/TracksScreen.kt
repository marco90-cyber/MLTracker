package com.marco.mltracker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLSettingsScaffold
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

@Composable
fun TracksScreen(prefs: AppPrefs, store: TrackStore, listVersion: Int, onBack: () -> Unit, onChanged: () -> Unit, onOpen: (Long) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val tracks by produceState(emptyList<TrackInfo>(), listVersion) {
        value = withContext(Dispatchers.IO) { store.list() }
    }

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

    MLSettingsScaffold(
        title = "Tracce",
        onBack = onBack,
        actions = {
            IconButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                Icon(Icons.Filled.Add, contentDescription = "Importa GPX, KML o KMZ")
            }
        }
    ) {
        if (tracks.isEmpty()) {
            Text(
                "Nessuna traccia. Registra un percorso, oppure importa un file GPX, KML o KMZ con il tasto +.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp)
            )
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in tracks) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(t.id) }
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(t.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            Format.date(t.startedAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(Format.distance(t.distanceM, prefs.units), style = MaterialTheme.typography.bodyMedium)
                            if (t.durationMs > 0) Text(Format.duration(t.durationMs), style = MaterialTheme.typography.bodyMedium)
                            Text("${t.points} punti", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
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
