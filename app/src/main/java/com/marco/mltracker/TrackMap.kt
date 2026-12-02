package com.marco.mltracker

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.ScaleBarOverlay
import java.io.File

/** Stili di mappa: nome interno e testo. */
val MAP_STYLES = listOf(
    "osm" to "OpenStreetMap",
    "topo" to "Topografica (OpenTopoMap)",
    "cycle" to "Ciclismo (CyclOSM)",
    "hot" to "Umanitaria (HOT)",
    "sat" to "Satellite (Esri)"
)

/** Colori della traccia: nome interno, testo, colore. */
val TRACK_COLORS = listOf(
    "blue" to "Blu",
    "red" to "Rosso",
    "green" to "Verde",
    "orange" to "Arancione",
    "purple" to "Viola",
    "pink" to "Rosa"
)

fun trackColorInt(name: String): Int = Color.parseColor(
    when (name) {
        "red" -> "#E53935"
        "green" -> "#43A047"
        "orange" -> "#FB8C00"
        "purple" -> "#8E24AA"
        "pink" -> "#D81B60"
        else -> "#1E88E5"
    }
)

private val TOPO: ITileSource = XYTileSource(
    "OpenTopoMap", 0, 17, 256, ".png",
    arrayOf(
        "https://a.tile.opentopomap.org/",
        "https://b.tile.opentopomap.org/",
        "https://c.tile.opentopomap.org/"
    ),
    "© OpenTopoMap (CC-BY-SA) · © OpenStreetMap"
)

private val CYCLE: ITileSource = XYTileSource(
    "CyclOSM", 0, 20, 256, ".png",
    arrayOf(
        "https://a.tile-cyclosm.openstreetmap.fr/cyclosm/",
        "https://b.tile-cyclosm.openstreetmap.fr/cyclosm/",
        "https://c.tile-cyclosm.openstreetmap.fr/cyclosm/"
    ),
    "© CyclOSM · © OpenStreetMap contributors"
)

private val HOT: ITileSource = XYTileSource(
    "OsmHumanitarian", 0, 19, 256, ".png",
    arrayOf(
        "https://a.tile.openstreetmap.fr/hot/",
        "https://b.tile.openstreetmap.fr/hot/",
        "https://c.tile.openstreetmap.fr/hot/"
    ),
    "© OpenStreetMap contributors · Humanitarian OSM Team"
)

private val SAT: ITileSource = object : OnlineTileSourceBase(
    "EsriWorldImagery", 0, 19, 256, ".jpg",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"),
    "© Esri, Maxar, Earthstar Geographics"
) {
    override fun getTileURLString(pMapTileIndex: Long): String =
        baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" +
            MapTileIndex.getY(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex)
}

fun tileSourceFor(style: String, night: Boolean = false, method: String = "invert"): ITileSource = when {
    else -> baseTileSource(style)
}

private fun baseTileSource(style: String): ITileSource = when (style) {
    "topo" -> TOPO
    "sat" -> SAT
    "cycle" -> CYCLE
    "hot" -> HOT
    else -> TileSourceFactory.MAPNIK
}

/** Prepara osmdroid: le tessere restano salvate sul telefono, così le zone già viste si vedono anche senza rete. */
fun initOsmdroid(ctx: Context) {
    val c = Configuration.getInstance()
    c.load(ctx, ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
    c.userAgentValue = ctx.packageName
    val base = File(ctx.filesDir, "osmdroid")
    c.osmdroidBasePath = base
    c.osmdroidTileCache = File(base, "tiles")
    Backup.applyCacheLimit(AppPrefs.get(ctx).mapCacheMb)
}

private fun dot(color: Int, sizePx: Int): GradientDrawable {
    val d = GradientDrawable()
    d.shape = GradientDrawable.OVAL
    d.setColor(color)
    d.setStroke(sizePx / 6 + 1, Color.WHITE)
    d.setSize(sizePx, sizePx)
    return d
}

/** Divide i punti nei tratti (uno per pausa) e ne tiene al massimo ~[limit] per il disegno. */
private fun drawSegments(points: List<TrackPoint>, limit: Int = 6000): List<List<GeoPoint>> {
    if (points.isEmpty()) return emptyList()
    val step = (points.size / limit).coerceAtLeast(1)
    val out = ArrayList<List<GeoPoint>>()
    var cur = ArrayList<GeoPoint>()
    var seg = points.first().seg
    for ((i, p) in points.withIndex()) {
        if (p.seg != seg) {
            if (cur.isNotEmpty()) out.add(cur)
            cur = ArrayList(); seg = p.seg
        }
        if (i % step == 0 || i == points.lastIndex) cur.add(GeoPoint(p.lat, p.lon))
    }
    if (cur.isNotEmpty()) out.add(cur)
    return out
}


private const val SPEED_BUCKETS = 16

/** Colore del gradino [b]: dal rosso (lento) al verde (veloce). */
private fun speedBucketColor(b: Int): Int =
    Color.HSVToColor(floatArrayOf(120f * (b + 0.5f) / SPEED_BUCKETS, 0.85f, 0.92f))

/** Velocità (m/s) di ogni punto, levigata; NaN dove non si può sapere. */
private fun pointSpeeds(points: List<TrackPoint>): FloatArray {
    val raw = FloatArray(points.size) { Float.NaN }
    val d = FloatArray(1)
    for (i in points.indices) {
        val p = points[i]
        if (p.speed >= 0f) { raw[i] = p.speed; continue }
        if (i == 0) continue
        val q = points[i - 1]
        if (q.seg != p.seg || p.t <= 0L || q.t <= 0L || p.t <= q.t) continue
        android.location.Location.distanceBetween(q.lat, q.lon, p.lat, p.lon, d)
        raw[i] = d[0] / ((p.t - q.t) / 1000f)
    }
    val out = FloatArray(points.size) { Float.NaN }
    for (i in raw.indices) {
        var sum = 0f; var n = 0
        for (j in (i - 2).coerceAtLeast(0)..(i + 2).coerceAtMost(raw.lastIndex)) {
            if (!raw[j].isNaN()) { sum += raw[j]; n++ }
        }
        if (n > 0) out[i] = sum / n
    }
    return out
}

/** Intervallo di velocità della legenda (5°–95° percentile), oppure null se la traccia non ha velocità. */
private fun speedRange(speeds: FloatArray): Pair<Float, Float>? {
    val v = speeds.filter { !it.isNaN() }.sorted()
    if (v.size < 2) return null
    val lo = v[(v.size * 0.05f).toInt().coerceIn(0, v.lastIndex)]
    val hi = v[(v.size * 0.95f).toInt().coerceIn(0, v.lastIndex)]
    return if (hi - lo < 0.3f) null else lo to hi
}

private class ColoredRun(val color: Int, val pts: List<GeoPoint>)

/** Tratti di traccia già colorati in base alla velocità (a gradini, per non avere troppi disegni). */
private fun coloredRuns(
    points: List<TrackPoint>, speeds: FloatArray, lo: Float, hi: Float, limit: Int = 6000
): List<ColoredRun> {
    if (points.isEmpty()) return emptyList()
    val step = (points.size / limit).coerceAtLeast(1)
    val out = ArrayList<ColoredRun>()
    var cur = ArrayList<GeoPoint>()
    var seg = points.first().seg
    var bucket = -1
    for (i in points.indices) {
        if (!(i % step == 0 || i == points.lastIndex)) continue
        val p = points[i]
        val gp = GeoPoint(p.lat, p.lon)
        if (p.seg != seg) {
            if (cur.size >= 2) out.add(ColoredRun(speedBucketColor(bucket.coerceAtLeast(0)), cur))
            cur = ArrayList(); seg = p.seg; bucket = -1
        }
        val s = speeds[i]
        val b = if (s.isNaN()) (if (bucket < 0) SPEED_BUCKETS / 2 else bucket)
        else (((s - lo) / (hi - lo)) * SPEED_BUCKETS).toInt().coerceIn(0, SPEED_BUCKETS - 1)
        if (bucket >= 0 && b != bucket) {
            cur.add(gp)
            if (cur.size >= 2) out.add(ColoredRun(speedBucketColor(bucket), cur))
            cur = ArrayList()
        }
        bucket = b
        cur.add(gp)
    }
    if (cur.size >= 2) out.add(ColoredRun(speedBucketColor(bucket.coerceAtLeast(0)), cur))
    return out
}

/** Legenda dei colori della velocità. */
@Composable
private fun SpeedLegend(lo: Float, hi: Float, units: String, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val brush = Brush.horizontalGradient(List(SPEED_BUCKETS) { androidx.compose.ui.graphics.Color(speedBucketColor(it)) })
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(cs.surface.copy(alpha = 0.88f))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            if (Format.speedMode == "pace") "Passo" else "Velocità",
            fontSize = 11.sp, color = cs.onSurfaceVariant
        )
        Box(Modifier.padding(top = 4.dp).width(130.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(brush))
        Row(Modifier.padding(top = 3.dp).width(130.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
            Text(Format.speedValue(lo.toDouble(), units), fontSize = 11.sp, color = cs.onSurface)
            Text(Format.speedValue(hi.toDouble(), units), fontSize = 11.sp, color = cs.onSurface)
        }
        Text(Format.speedUnit(units), fontSize = 10.sp, color = cs.onSurfaceVariant)
    }
}

/**
 * Mappa con la traccia, i punti di interesse e (facoltativa) la mia posizione.
 * [version] cambia quando la traccia cresce, così la mappa si ridisegna.
 */
@Composable
fun TrackMap(
    modifier: Modifier,
    style: String,
    points: List<TrackPoint>,
    pois: List<Poi>,
    version: Int,
    myLat: Double = Double.NaN,
    myLon: Double = Double.NaN,
    follow: Boolean = false,
    rotate: Boolean = false,
    bearing: Float = Float.NaN,
    fitTrack: Boolean = false,
    showEnds: Boolean = false,
    scaleBar: Boolean = false,
    imperial: Boolean = false,
    trackColor: String = "blue",
    trackWidth: Int = 5,
    speedColors: Boolean = false,
    units: String = "metric",
    night: Boolean = false,
    nightMethod: String = "invert",
    onMapReady: ((MapView) -> Unit)? = null,
    onUserMoved: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val density = ctx.resources.displayMetrics.density
    val map = remember {
        MapView(ctx).apply {
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            maxZoomLevel = 19.0
            controller.setZoom(5.0)
            controller.setCenter(GeoPoint(42.0, 12.5))
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        }
    }
    // la mappa segue il ciclo di vita della schermata
    val owner = ctx as? LifecycleOwner
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> {}
            }
        }
        owner?.lifecycle?.addObserver(obs)
        map.onResume()
        onDispose {
            owner?.lifecycle?.removeObserver(obs)
            map.onPause()
            map.onDetach()
        }
    }

    // velocità dei punti: si ricalcola solo quando la traccia cambia
    val speeds = remember(version, points.size, speedColors) {
        if (speedColors) pointSpeeds(points) else FloatArray(0)
    }
    val range = remember(speeds) { if (speeds.isEmpty()) null else speedRange(speeds) }

    val fitted = remember { booleanArrayOf(false) }
    val zoomed = remember { booleanArrayOf(false) }

    Box(modifier) {
    AndroidView(
        // senza il taglio la mappa, trascinata, disegna sopra la barra in alto e il pannello
        modifier = Modifier.fillMaxSize().clipToBounds(),
        factory = {
            map.setOnTouchListener { v, ev ->
                if (ev.action == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
                if (ev.action == MotionEvent.ACTION_MOVE) onUserMoved?.invoke()
                false
            }
            onMapReady?.invoke(map)
            map
        },
        update = { m ->
            val src = tileSourceFor(style, night, nightMethod)
            if (m.tileProvider.tileSource.name() != src.name()) m.setTileSource(src)
            val invert = night && style != "sat"
            m.overlayManager.tilesOverlay.setColorFilter(
                if (invert) org.osmdroid.views.overlay.TilesOverlay.INVERT_COLORS else null
            )
            m.overlays.clear()

            if (range != null) {
                for (run in coloredRuns(points, speeds, range.first, range.second)) {
                    val line = Polyline()
                    line.setPoints(run.pts)
                    line.outlinePaint.color = run.color
                    line.outlinePaint.strokeWidth = trackWidth * density
                    line.outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                    m.overlays.add(line)
                }
            } else for (seg in drawSegments(points)) {
                if (seg.size < 2) continue
                val line = Polyline()
                line.setPoints(seg)
                line.outlinePaint.color = trackColorInt(trackColor)
                line.outlinePaint.strokeWidth = trackWidth * density
                line.outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                m.overlays.add(line)
            }
            if (showEnds && points.isNotEmpty()) {
                val s = Marker(m)
                s.position = GeoPoint(points.first().lat, points.first().lon)
                s.icon = dot(Color.parseColor("#43A047"), (18 * density).toInt())
                s.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                s.title = "Partenza"
                m.overlays.add(s)
                val e = Marker(m)
                e.position = GeoPoint(points.last().lat, points.last().lon)
                e.icon = dot(Color.parseColor("#E53935"), (18 * density).toInt())
                e.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                e.title = "Arrivo"
                m.overlays.add(e)
            }
            for (p in pois) {
                val mk = Marker(m)
                mk.position = GeoPoint(p.lat, p.lon)
                mk.title = p.name.ifBlank { "Punto" }
                mk.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                m.overlays.add(mk)
            }
            if (!myLat.isNaN() && !myLon.isNaN()) {
                val me = Marker(m)
                me.position = GeoPoint(myLat, myLon)
                me.icon = dot(Color.parseColor("#2962FF"), (22 * density).toInt())
                me.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                me.setInfoWindow(null)
                m.overlays.add(me)
                if (!zoomed[0] && !fitTrack) {
                    zoomed[0] = true
                    m.controller.setZoom(16.0)
                    m.controller.setCenter(GeoPoint(myLat, myLon))
                }
                if (follow) m.controller.setCenter(GeoPoint(myLat, myLon))
            }
            if (scaleBar) {
                val sb = ScaleBarOverlay(m)
                sb.setAlignBottom(true)
                sb.setScaleBarOffset((12 * density).toInt(), (12 * density).toInt())
                sb.setUnitsOfMeasure(
                    if (imperial) ScaleBarOverlay.UnitsOfMeasure.imperial else ScaleBarOverlay.UnitsOfMeasure.metric
                )
                m.overlays.add(sb)
            }
            m.mapOrientation = if (rotate && !bearing.isNaN()) -bearing else 0f

            if (fitTrack && !fitted[0] && points.isNotEmpty()) {
                fitted[0] = true
                val box = BoundingBox.fromGeoPoints(points.map { GeoPoint(it.lat, it.lon) })
                val doFit = {
                    try { m.zoomToBoundingBox(box, false, (48 * density).toInt()) } catch (_: Exception) {}
                }
                if (m.width > 0 && m.height > 0) doFit() else m.addOnFirstLayoutListener { _, _, _, _, _ -> doFit() }
            }
            m.invalidate()
        }
    )
    if (range != null) SpeedLegend(range.first, range.second, units, Modifier.align(Alignment.TopStart).padding(12.dp))
    }
}

/** Vero se la mappa deve essere notturna: acceso, oppure "segue il tema" con tema scuro. */
@Composable
fun rememberNightMap(prefs: AppPrefs): Boolean = when (prefs.nightMap) {
    "on" -> true
    "off" -> false
    else -> androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() < 0.5f
}
