package com.marco.mltracker

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private const val HOST = "appassets.local"

private fun hex(c: Int) = String.format(Locale.US, "#%06X", c and 0xFFFFFF)

/** Dati della traccia per la pagina 3D: punti, frazione di percorso e colori a tratti. */
private fun buildTrackJson(track: Track, scrub: TrackScrub, prefs: AppPrefs): String {
    val pts = track.points
    val n = pts.size
    val step = (n / 1500).coerceAtLeast(1)
    val idx = ArrayList<Int>()
    for (i in 0 until n) if (i % step == 0 || i == n - 1) idx.add(i)

    val values = pointValues(pts, prefs.colorBy)
    val range = if (values.isEmpty()) null else valueRange(values, prefs.colorBy)
    val total = scrub.totalM.coerceAtLeast(1.0)

    val coords = JSONArray()
    val fr = JSONArray()
    val stops = JSONArray()
    var lastBucket = -1
    var lastFrac = -1.0
    for (i in idx) {
        coords.put(JSONArray().put(pts[i].lon).put(pts[i].lat))
        val f = (scrub.distM[i] / total).coerceIn(0.0, 1.0)
        fr.put(f)
        if (range != null) {
            val s = values[i]
            val b = if (s.isNaN()) (if (lastBucket < 0) SPEED_BUCKETS / 2 else lastBucket)
            else (((s - range.first) / (range.second - range.first)) * SPEED_BUCKETS).toInt().coerceIn(0, SPEED_BUCKETS - 1)
            if (b != lastBucket && f > lastFrac) {
                stops.put(JSONArray().put(if (lastBucket < 0) 0.0 else f).put(hex(bucketColor(prefs.colorBy, b))))
                lastBucket = b; lastFrac = f
            }
        }
    }
    if (stops.length() == 0) {
        val col = hex(trackColorInt(prefs.trackColor))
        stops.put(JSONArray().put(0.0).put(col)).put(JSONArray().put(1.0).put(col))
    }
    val base = when (prefs.mapStyle) { "sat" -> "sat"; "topo" -> "topo"; else -> "osm" }
    return JSONObject()
        .put("base", if (prefs.mapStyle == "sat" || prefs.mapStyle == "topo") base else "sat")
        .put("exag", 1.5)
        .put("coords", coords).put("fr", fr).put("stops", stops)
        .toString()
}

/**
 * Vista 3D: satellite (o mappa) sul terreno in rilievo, con la traccia e il puntino dello slider.
 * Usa MapLibre GL JS dentro una WebView; serve la rete per tessere e quote.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Map3DView(
    modifier: Modifier,
    track: Track,
    scrub: TrackScrub,
    prefs: AppPrefs,
    cursor: Int
) {
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var exag by remember { mutableStateOf(1.5f) }
    var follow by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("Carico la vista 3D…") }

    DisposableEffect(Unit) { onDispose { web?.destroy(); web = null } }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.matchParentSize(),
            factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    setBackgroundColor(0xFF101820.toInt())
                    // pagina, stile e MapLibre sono incollati in un unico documento: niente richieste da intercettare
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) { ready = true; DiagLog.add("WV", "pagina caricata") }
                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                            DiagLog.add("WV", "errore " + request.url + " : " + error.description)
                            if (request.isForMainFrame) status = "Errore pagina: " + error.description
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(cm: ConsoleMessage): Boolean {
                            DiagLog.add("JS", cm.message() + " [" + cm.messageLevel().name.first() + ":" + cm.lineNumber() + "]")
                            if (cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR)
                                status = cm.message().take(160) + " (riga " + cm.lineNumber() + ")"
                            else if (cm.message().startsWith("3D:")) info = cm.message()
                            return true
                        }
                    }
                    try {
                        val a = c.assets
                        val page = a.open("map3d/index.html").bufferedReader().use { it.readText() }
                            .replace("<link rel=\"stylesheet\" href=\"maplibre-gl.css\">",
                                "<style>" + a.open("map3d/maplibre-gl.css").bufferedReader().use { it.readText() } + "</style>")
                            .replace("<script src=\"maplibre-gl.js\"></script>",
                                "<script>" + a.open("map3d/maplibre-gl.js").bufferedReader().use { it.readText() } + "</script>")
                        DiagLog.add("APP", "avvio vista 3D, android " + android.os.Build.VERSION.SDK_INT + " " + android.os.Build.MODEL +
                            ", WebView " + (try { WebView.getCurrentWebViewPackage()?.versionName } catch (_: Exception) { "?" }) + ", pagina " + page.length + " car.")
                        loadDataWithBaseURL("https://$HOST/", page, "text/html", "utf-8", null)
                    } catch (e: Exception) {
                        status = "Non riesco a leggere la pagina 3D: " + e.message
                    }
                    web = this
                }
            }
        )

        LaunchedEffect(ready, track.id, prefs.colorBy, prefs.trackColor) {
            if (ready) {
                val json = buildTrackJson(track, scrub, prefs)
                DiagLog.add("APP", "invio traccia: " + track.points.size + " punti, json " + json.length + " car., colora per " + prefs.colorBy + ", mappa " + prefs.mapStyle)
                web?.evaluateJavascript("setTrack($json)") { DiagLog.add("APP", "setTrack eseguito -> " + it) }
            }
        }
        LaunchedEffect(ready, cursor) {
            if (ready) {
                val f = if (cursor < 0) -1.0 else (scrub.distM[cursor] / scrub.totalM.coerceAtLeast(1.0))
                web?.evaluateJavascript("setCursor(" + String.format(Locale.US, "%.6f", f) + ")", null)
            }
        }
        LaunchedEffect(ready, exag) { if (ready) web?.evaluateJavascript("setExag($exag)", null) }
        LaunchedEffect(ready, follow) { if (ready) web?.evaluateJavascript("setFollow($follow)", null) }

        Text(
            info, fontSize = 11.sp, color = androidx.compose.ui.graphics.Color(0xFFB0BEC5),
            modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
        )
        if (status.isNotEmpty()) {
            Text(
                status, fontSize = 11.sp, color = androidx.compose.ui.graphics.Color(0xFFFF8A80),
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
            )
        }

        Surface(
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(12.dp)),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        ) {
            Row {
                TextButton(onClick = {
                    exag = when (exag) { 1f -> 1.5f; 1.5f -> 2f; 2f -> 3f; 3f -> 0f; else -> 1f }
                }) { Text(if (exag <= 0f) "Rilievo off" else "Rilievo ×" + String.format(Locale.US, "%.1f", exag).removeSuffix(".0")) }
                TextButton(onClick = { follow = !follow }) { Text(if (follow) "Segui ✓" else "Segui") }
            }
        }
    }
}
