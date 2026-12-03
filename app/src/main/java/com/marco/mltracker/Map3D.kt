package com.marco.mltracker

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
                    webViewClient = object : WebViewClient() {
                        // la pagina e MapLibre arrivano dalle risorse dell'app
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            if (request.url.host != HOST) return null
                            val path = request.url.path?.removePrefix("/") ?: return null
                            return try {
                                val mime = when (path.substringAfterLast('.')) {
                                    "html" -> "text/html"; "js" -> "application/javascript"; "css" -> "text/css"; else -> "application/octet-stream"
                                }
                                WebResourceResponse(mime, "utf-8", c.assets.open(path))
                            } catch (_: Exception) { null }
                        }
                        override fun onPageFinished(view: WebView, url: String) { ready = true }
                    }
                    loadUrl("https://$HOST/map3d/index.html")
                    web = this
                }
            }
        )

        LaunchedEffect(ready, track.id, prefs.colorBy, prefs.trackColor) {
            if (ready) web?.evaluateJavascript("setTrack(" + buildTrackJson(track, scrub, prefs) + ")", null)
        }
        LaunchedEffect(ready, cursor) {
            if (ready) {
                val f = if (cursor < 0) -1.0 else (scrub.distM[cursor] / scrub.totalM.coerceAtLeast(1.0))
                web?.evaluateJavascript("setCursor(" + String.format(Locale.US, "%.6f", f) + ")", null)
            }
        }
        LaunchedEffect(ready, exag) { if (ready) web?.evaluateJavascript("setExag($exag)", null) }
        LaunchedEffect(ready, follow) { if (ready) web?.evaluateJavascript("setFollow($follow)", null) }

        Surface(
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(12.dp)),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        ) {
            Row {
                TextButton(onClick = {
                    exag = when (exag) { 1f -> 1.5f; 1.5f -> 2f; 2f -> 3f; else -> 1f }
                }) { Text("Rilievo ×" + String.format(Locale.US, "%.1f", exag).removeSuffix(".0")) }
                TextButton(onClick = { follow = !follow }) { Text(if (follow) "Segui ✓" else "Segui") }
            }
        }
    }
}
