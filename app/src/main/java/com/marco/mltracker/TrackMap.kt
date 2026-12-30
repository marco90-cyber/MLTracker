package com.marco.mltracker

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.views.overlay.MapEventsOverlay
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


internal const val SPEED_BUCKETS = 16

/** Modi di colorare la traccia: nome interno e testo. */
val COLOR_MODES = listOf(
    "off" to "Colore singolo",
    "speed" to "Velocità",
    "alt" to "Quota",
    "grade" to "Pendenza"
)

/**
 * Colore del gradino [b]: velocità dal rosso (lento) al verde (veloce);
 * quota dal blu (bassa) al rosso (alta); pendenza dal blu (discesa) al verde (piano) al rosso (salita).
 */
internal fun bucketColor(mode: String, b: Int): Int {
    val f = (b + 0.5f) / SPEED_BUCKETS
    val hue = if (mode == "speed") 120f * f else 220f * (1f - f)
    return Color.HSVToColor(floatArrayOf(hue, 0.85f, 0.92f))
}

/** Velocità (m/s) di ogni punto, levigata; NaN dove non si può sapere. */
internal fun pointSpeeds(points: List<TrackPoint>): FloatArray {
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
    return smooth(raw, 2)
}

/** Media mobile su [w] punti per lato, ignorando i NaN. */
private fun smooth(raw: FloatArray, w: Int): FloatArray {
    val out = FloatArray(raw.size) { Float.NaN }
    for (i in raw.indices) {
        var sum = 0f; var n = 0
        for (j in (i - w).coerceAtLeast(0)..(i + w).coerceAtMost(raw.lastIndex)) {
            if (!raw[j].isNaN()) { sum += raw[j]; n++ }
        }
        if (n > 0) out[i] = sum / n
    }
    return out
}

/** Quota levigata di ogni punto (m). */
private fun pointAlts(points: List<TrackPoint>): FloatArray =
    smooth(FloatArray(points.size) { points[it].alt.toFloat().let { a -> if (a.isNaN()) Float.NaN else a } }, 2)

/** Pendenza (%) di ogni punto: dislivello su ~30 m di percorso attorno al punto. */
internal fun pointGrades(points: List<TrackPoint>): FloatArray {
    val alts = pointAlts(points)
    val n = points.size
    val cum = DoubleArray(n)
    val d = FloatArray(1)
    for (i in 1 until n) {
        android.location.Location.distanceBetween(points[i - 1].lat, points[i - 1].lon, points[i].lat, points[i].lon, d)
        cum[i] = cum[i - 1] + d[0]
    }
    val out = FloatArray(n) { Float.NaN }
    var lo = 0; var hi = 0
    for (i in 0 until n) {
        while (lo < i && cum[i] - cum[lo] > 15.0) lo++
        if (hi < i) hi = i
        while (hi < n - 1 && cum[hi] - cum[i] < 15.0) hi++
        val run = cum[hi] - cum[lo]
        if (run >= 10.0 && !alts[hi].isNaN() && !alts[lo].isNaN()) out[i] = ((alts[hi] - alts[lo]) / run * 100.0).toFloat()
    }
    return smooth(out, 2)
}

internal fun pointValues(points: List<TrackPoint>, mode: String): FloatArray = when (mode) {
    "speed" -> pointSpeeds(points)
    "alt" -> pointAlts(points)
    "grade" -> pointGrades(points)
    else -> FloatArray(0)
}

/** Intervallo della legenda (5°–95° percentile; per la pendenza simmetrico), oppure null se non c'è nulla da mostrare. */
internal fun valueRange(values: FloatArray, mode: String): Pair<Float, Float>? {
    val v = values.filter { !it.isNaN() }.sorted()
    if (v.size < 2) return null
    val lo = v[(v.size * 0.05f).toInt().coerceIn(0, v.lastIndex)]
    val hi = v[(v.size * 0.95f).toInt().coerceIn(0, v.lastIndex)]
    return when (mode) {
        "grade" -> {
            val a = maxOf(Math.abs(lo), Math.abs(hi)).coerceAtLeast(3f)
            -a to a
        }
        "alt" -> if (hi - lo < 3f) null else lo to hi
        else -> if (hi - lo < 0.3f) null else lo to hi
    }
}

private class ColoredRun(val color: Int, val pts: List<GeoPoint>)

/** Tratti di traccia già colorati in base alla velocità (a gradini, per non avere troppi disegni). */
private fun coloredRuns(
    points: List<TrackPoint>, speeds: FloatArray, mode: String, lo: Float, hi: Float, limit: Int = 6000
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
            if (cur.size >= 2) out.add(ColoredRun(bucketColor(mode, bucket.coerceAtLeast(0)), cur))
            cur = ArrayList(); seg = p.seg; bucket = -1
        }
        val s = speeds[i]
        val b = if (s.isNaN()) (if (bucket < 0) SPEED_BUCKETS / 2 else bucket)
        else (((s - lo) / (hi - lo)) * SPEED_BUCKETS).toInt().coerceIn(0, SPEED_BUCKETS - 1)
        if (bucket >= 0 && b != bucket) {
            cur.add(gp)
            if (cur.size >= 2) out.add(ColoredRun(bucketColor(mode, bucket), cur))
            cur = ArrayList()
        }
        bucket = b
        cur.add(gp)
    }
    if (cur.size >= 2) out.add(ColoredRun(bucketColor(mode, bucket.coerceAtLeast(0)), cur))
    return out
}

private fun trackLine(pts: List<GeoPoint>, color: Int, width: Float): Polyline {
    val l = Polyline()
    l.setPoints(pts)
    l.outlinePaint.color = color
    l.outlinePaint.strokeWidth = width
    l.outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
    l.setOnClickListener { _, _, _ -> false }
    return l
}

/** Le linee della traccia. Con lo slider ([doneIndex]) la parte già fatta è a colori, il resto sbiadito. */
private fun trackLines(
    points: List<TrackPoint>, values: FloatArray, range: Pair<Float, Float>?, mode: String,
    color: Int, width: Float, doneIndex: Int
): List<Polyline> {
    val out = ArrayList<Polyline>()
    val done = if (doneIndex in points.indices) points.subList(0, doneIndex + 1) else points
    if (doneIndex in 0 until points.size - 1) {
        for (seg in drawSegments(points.subList(doneIndex, points.size)))
            if (seg.size >= 2) out.add(trackLine(seg, Color.parseColor("#80909090"), width))
    }
    if (range != null) {
        for (run in coloredRuns(done, values, mode, range.first, range.second)) out.add(trackLine(run.pts, run.color, width))
    } else {
        for (seg in drawSegments(done)) if (seg.size >= 2) out.add(trackLine(seg, color, width))
    }
    return out
}

/** Legenda dei colori; un tocco passa al modo successivo. */
@Composable
private fun ColorLegend(
    mode: String, lo: Float, hi: Float, units: String, modifier: Modifier, onClick: (() -> Unit)?
) {
    val cs = MaterialTheme.colorScheme
    val brush = Brush.horizontalGradient(List(SPEED_BUCKETS) {
        androidx.compose.ui.graphics.Color(bucketColor(mode, it))
    })
    val title = when (mode) {
        "alt" -> "Quota"
        "grade" -> "Pendenza"
        else -> if (Format.speedMode == "pace") "Passo" else "Velocità"
    }
    fun label(v: Float): String = when (mode) {
        "alt" -> Format.altitude(v.toDouble(), units)
        "grade" -> Format.grade(v.toDouble())
        else -> Format.speedValue(v.toDouble(), units)
    }
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(cs.surface.copy(alpha = 0.88f))
            .let { if (onClick != null) it.clickable { onClick() } else it }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(title, fontSize = 11.sp, color = cs.onSurfaceVariant)
        Box(Modifier.padding(top = 4.dp).width(130.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(brush))
        Row(
            Modifier.padding(top = 3.dp).width(130.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
        ) {
            Text(label(lo), fontSize = 11.sp, color = cs.onSurface)
            Text(label(hi), fontSize = 11.sp, color = cs.onSurface)
        }
        if (mode == "speed") Text(Format.speedUnit(units), fontSize = 10.sp, color = cs.onSurfaceVariant)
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
    /** Quanto alzare la scala dal bordo in basso (dp), se un pannello copre la mappa. */
    scaleBottom: Int = 12,
    /** Traccia che sta crescendo: il disegno si aggiorna a gruppi di punti, per restare fluido. */
    live: Boolean = false,
    /** Quando cambia, la traccia viene inquadrata di nuovo (es. mappa ingrandita). */
    fitKey: Int = 0,
    imperial: Boolean = false,
    trackColor: String = "blue",
    trackWidth: Int = 5,
    colorBy: String = "off",
    units: String = "metric",
    onLegendClick: (() -> Unit)? = null,
    legendTop: androidx.compose.ui.unit.Dp = 0.dp,
    doneIndex: Int = -1,
    cursorLat: Double = Double.NaN,
    cursorLon: Double = Double.NaN,
    onTrackTap: ((Int) -> Unit)? = null,
    guide: List<TrackPoint> = emptyList(),
    guideKey: Long = 0L,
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
    val batch = if (!live || points.size < 600) 1 else if (points.size < 3000) 5 else 20
    val lineN = points.size / batch * batch
    val lineKey = if (live) points.firstOrNull()?.t ?: 0L else System.identityHashCode(points).toLong()
    val speeds = remember(lineKey, lineN, colorBy) {
        pointValues(if (lineN == points.size) points else points.subList(0, lineN), colorBy)
    }
    val range = remember(speeds, colorBy) { if (speeds.isEmpty()) null else valueRange(speeds, colorBy) }

    val lines = remember(lineKey, lineN, range, colorBy, trackColor, trackWidth, doneIndex) {
        trackLines(
            if (lineN == points.size) points else points.subList(0, lineN),
            speeds, range, colorBy, trackColorInt(trackColor), trackWidth * density, doneIndex
        )
    }

    val fitted = remember { booleanArrayOf(false) }
    val lastFit = remember { intArrayOf(fitKey) }
    val zoomed = remember { booleanArrayOf(false) }
    val fittedGuide = remember { longArrayOf(0L) }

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
            if (onTrackTap != null && points.size >= 2) {
                // un tocco sul percorso sceglie il punto più vicino (entro ~36 dp)
                m.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                        if (p == null) return false
                        val pr = m.projection
                        val tap = pr.toPixels(p, null)
                        val tmp = android.graphics.Point()
                        var best = -1
                        var bestD = Double.MAX_VALUE
                        val gp = GeoPoint(0.0, 0.0)
                        for (i in points.indices) {
                            gp.setCoords(points[i].lat, points[i].lon)
                            pr.toPixels(gp, tmp)
                            val dx = (tmp.x - tap.x).toDouble(); val dy = (tmp.y - tap.y).toDouble()
                            val d2 = dx * dx + dy * dy
                            if (d2 < bestD) { bestD = d2; best = i }
                        }
                        val lim = 36 * density
                        if (best >= 0 && bestD <= lim * lim) { onTrackTap(best); return true }
                        return false
                    }
                    override fun longPressHelper(p: GeoPoint?): Boolean = false
                }))
            }

            if (guide.size >= 2) {
                val g = Polyline()
                g.setPoints(drawSegments(guide).flatten())
                g.outlinePaint.color = Color.parseColor("#B07E57C2")
                g.outlinePaint.strokeWidth = (trackWidth + 3) * density
                g.outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                g.outlinePaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(18f * density, 10f * density), 0f)
                m.overlays.add(g)
            }
            for (l in lines) m.overlays.add(l)
            // gli ultimi punti, non ancora nel disegno a gruppi
            if (lineN < points.size && lineN > 0) {
                for (seg in drawSegments(points.subList(lineN - 1, points.size))) {
                    if (seg.size >= 2) m.overlays.add(
                        trackLine(seg, lines.lastOrNull()?.outlinePaint?.color ?: trackColorInt(trackColor), trackWidth * density)
                    )
                }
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
            if (!cursorLat.isNaN() && !cursorLon.isNaN()) {
                val c = Marker(m)
                c.position = GeoPoint(cursorLat, cursorLon)
                c.icon = dot(Color.parseColor("#FF6D00"), (24 * density).toInt())
                c.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                c.setInfoWindow(null)
                c.setOnMarkerClickListener { _, _ -> true }
                m.overlays.add(c)
                m.controller.setCenter(c.position)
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
                sb.setScaleBarOffset((12 * density).toInt(), (scaleBottom * density).toInt())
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
            if (fitTrack && fitKey != lastFit[0] && points.isNotEmpty()) {
                lastFit[0] = fitKey
                val box = BoundingBox.fromGeoPoints(points.map { GeoPoint(it.lat, it.lon) })
                // un attimo dopo: prima la mappa deve prendere la nuova misura
                m.postDelayed({
                    try { m.zoomToBoundingBox(box, false, (48 * density).toInt()) } catch (_: Exception) {}
                }, 150)
            }
            if (guide.isNotEmpty() && guideKey != fittedGuide[0]) {
                fittedGuide[0] = guideKey
                val box = BoundingBox.fromGeoPoints(guide.map { GeoPoint(it.lat, it.lon) })
                val doFit = {
                    try { m.zoomToBoundingBox(box, false, (64 * density).toInt()) } catch (_: Exception) {}
                }
                if (m.width > 0 && m.height > 0) doFit() else m.addOnFirstLayoutListener { _, _, _, _, _ -> doFit() }
            }
            m.invalidate()
        }
    )
    if (range != null) ColorLegend(colorBy, range.first, range.second, units,
        Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 12.dp + legendTop), onLegendClick)
    }
}

/** Vero se la mappa deve essere notturna: acceso, oppure "segue il tema" con tema scuro. */
@Composable
fun rememberNightMap(prefs: AppPrefs): Boolean = when (prefs.nightMap) {
    "on" -> true
    "off" -> false
    else -> androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() < 0.5f
}
