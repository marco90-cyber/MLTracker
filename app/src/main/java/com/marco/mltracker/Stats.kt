package com.marco.mltracker

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Stats {

    /** Distanza in metri tra due coordinate (formula di haversine). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371008.8
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    fun distance(a: TrackPoint, b: TrackPoint) = distance(a.lat, a.lon, b.lat, b.lon)

    fun compute(points: List<TrackPoint>): TrackStats {
        val acc = StatsAccumulator()
        for (p in points) acc.add(p)
        return acc.result()
    }

    /**
     * Tempi per ogni chilometro (o miglio, con [unitM] = 1609,344). Le pause non contano.
     * L'ultimo tratto, se più corto, ha [Split.full] falso.
     */
    fun splits(points: List<TrackPoint>, unitM: Double = 1000.0): List<Split> {
        val out = ArrayList<Split>()
        var dist = 0.0
        var ms = 0.0
        var up = 0.0
        var down = 0.0
        var ref = Double.NaN
        for (i in points.indices) {
            val b = points[i]
            if (i > 0 && points[i - 1].seg == b.seg) {
                val a = points[i - 1]
                var d = distance(a, b)
                var dt = if (a.t > 0 && b.t > a.t) (b.t - a.t).toDouble() else 0.0
                // un tratto lungo può attraversare anche più di un chilometro
                while (d > 0 && dist + d >= unitM) {
                    val f = (unitM - dist) / d
                    out.add(Split(out.size + 1, unitM, (ms + dt * f).toLong(), up, down, true))
                    d -= unitM - dist
                    dt -= dt * f
                    dist = 0.0; ms = 0.0; up = 0.0; down = 0.0
                }
                dist += d
                ms += dt
            }
            if (!b.alt.isNaN()) {
                if (ref.isNaN()) ref = b.alt
                val diff = b.alt - ref
                if (diff >= ALT_STEP) { up += diff; ref = b.alt }
                else if (diff <= -ALT_STEP) { down -= diff; ref = b.alt }
            }
        }
        if (dist >= 10.0) out.add(Split(out.size + 1, dist, ms.toLong(), up, down, false))
        return out
    }

    /** Tempo (ms) del chilometro intero più veloce, 0 se non c'è. */
    fun bestSplitMs(points: List<TrackPoint>, unitM: Double): Long =
        splits(points, unitM).filter { it.full && it.ms > 0 }.minOfOrNull { it.ms } ?: 0L

    /**
     * Sagoma del percorso per la miniatura: coppie x,y tra 0 e 1 (y verso il basso), centrata
     * e senza deformarla. Una coppia di NaN separa due tratti.
     */
    fun shape(points: List<TrackPoint>, max: Int = 90): FloatArray {
        if (points.size < 2) return FloatArray(0)
        val k = cos(Math.toRadians((points.minOf { it.lat } + points.maxOf { it.lat }) / 2))
        val minX = points.minOf { it.lon } * k
        val maxX = points.maxOf { it.lon } * k
        val minY = points.minOf { it.lat }
        val maxY = points.maxOf { it.lat }
        val span = maxOf(maxX - minX, maxY - minY)
        if (span < 1e-7) return FloatArray(0)
        val offX = (span - (maxX - minX)) / 2
        val offY = (span - (maxY - minY)) / 2
        val step = (points.size / max).coerceAtLeast(1)
        val out = ArrayList<Float>()
        var seg = points.first().seg
        for (i in points.indices) {
            val p = points[i]
            val cut = p.seg != seg
            if (cut) { out.add(Float.NaN); out.add(Float.NaN); seg = p.seg }
            if (!cut && i % step != 0 && i != points.lastIndex) continue
            out.add(((p.lon * k - minX + offX) / span).toFloat())
            out.add(((maxY - p.lat + offY) / span).toFloat())
        }
        return out.toFloatArray()
    }

    /** Grafico velocità/quota: valori (km/h o m) contro la distanza (km), ridotti a circa [max] punti. */
    fun series(points: List<TrackPoint>, speed: Boolean, max: Int = 300, mode: String = "distance"): List<Pair<Float, Float>> {
        val t0 = points.firstOrNull { it.t > 0 }?.t ?: 0L
        val out = ArrayList<Pair<Float, Float>>()
        var dist = 0.0
        var active = 0L
        val step = (points.size / max).coerceAtLeast(1)
        for (i in points.indices) {
            if (i > 0 && points[i].seg == points[i - 1].seg) {
                dist += distance(points[i - 1], points[i])
                if (points[i].t > 0 && points[i - 1].t > 0) active += (points[i].t - points[i - 1].t).coerceAtLeast(0)
            }
            if (i % step != 0) continue
            val p = points[i]
            val v = if (speed) {
                if (p.speed >= 0) p.speed * 3.6f else continue
            } else {
                if (p.alt.isNaN()) continue else p.alt.toFloat()
            }
            if (mode == "clock") {
                if (p.t <= 0 || t0 <= 0) continue
                out.add(((p.t - t0) / 60000.0).toFloat() to v)
            } else if (mode == "stopwatch") {
                out.add((active / 60000.0).toFloat() to v)
            } else {
                out.add((dist / 1000.0).toFloat() to v)
            }
        }
        return out
    }
}

/** Sotto questa velocità (m/s) si considera fermo. */
private const val MOVING_MIN = 0.5

/** Salita/discesa contano solo quando la quota cambia di almeno questi metri (toglie il rumore del GPS). */
private const val ALT_STEP = 3.0

/**
 * Statistiche che crescono un punto alla volta: mentre si registra non serve rileggere tutta la traccia.
 */
class StatsAccumulator {
    private var first: TrackPoint? = null
    private var prev: TrackPoint? = null
    private var dist = 0.0
    private var dur = 0L
    private var moving = 0L
    private var maxSpeed = 0.0

    private var altCount = 0
    private var firstAlt = 0.0
    private var lastAlt = 0.0
    private var minAlt = Double.NaN
    private var maxAlt = Double.NaN
    private var ref = 0.0
    private var ascent = 0.0
    private var descent = 0.0

    private var gradeStart: TrackPoint? = null
    private var gradeDist = 0.0
    private var hasGrade = false
    private var gMin = 0.0
    private var gMax = 0.0

    fun add(b: TrackPoint) {
        val a = prev
        if (a == null) {
            first = b
            gradeStart = b
        } else if (a.seg != b.seg) {
            gradeStart = b
            gradeDist = 0.0
        } else {
            val d = Stats.distance(a, b)
            dist += d
            if (a.t > 0 && b.t > a.t) {
                val dt = b.t - a.t
                dur += dt
                val v = d / (dt / 1000.0)
                if (v >= MOVING_MIN) moving += dt
                val sp = if (b.speed >= 0) b.speed.toDouble() else v
                // scarta i picchi impossibili (salti del GPS)
                if (sp > maxSpeed && sp < 120) maxSpeed = sp
            }
            // pendenza: finestre di almeno 30 m
            gradeDist += d
            if (gradeDist >= 30.0) {
                val from = gradeStart?.alt ?: Double.NaN
                if (!from.isNaN() && !b.alt.isNaN()) {
                    val g = (b.alt - from) / gradeDist * 100.0
                    if (!hasGrade) { gMin = g; gMax = g; hasGrade = true }
                    else { if (g < gMin) gMin = g; if (g > gMax) gMax = g }
                }
                gradeStart = b
                gradeDist = 0.0
            }
        }
        if (!b.alt.isNaN()) {
            if (altCount == 0) { firstAlt = b.alt; ref = b.alt; minAlt = b.alt; maxAlt = b.alt }
            altCount++
            lastAlt = b.alt
            if (b.alt < minAlt) minAlt = b.alt
            if (b.alt > maxAlt) maxAlt = b.alt
            val diff = b.alt - ref
            if (diff >= ALT_STEP) { ascent += diff; ref = b.alt }
            else if (diff <= -ALT_STEP) { descent -= diff; ref = b.alt }
        }
        prev = b
    }

    fun result(): TrackStats {
        val f = first ?: return TrackStats()
        val l = prev ?: return TrackStats()
        val hasTime = f.t > 0 && l.t > f.t
        val hasAlt = altCount >= 2
        val du = if (hasTime) dur else 0L
        val mo = if (hasTime) moving else 0L
        return TrackStats(
            distanceM = dist, durationMs = du, movingMs = mo,
            maxSpeed = if (hasTime) maxSpeed else 0.0,
            avgSpeed = if (du > 0) dist / (du / 1000.0) else 0.0,
            avgMovingSpeed = if (mo > 0) dist / (mo / 1000.0) else 0.0,
            minAlt = minAlt, maxAlt = maxAlt, ascent = ascent, descent = descent,
            gradeMin = if (hasAlt) gMin else 0.0, gradeMax = if (hasAlt) gMax else 0.0,
            gradeAvg = if (hasAlt && dist > 0) (lastAlt - firstAlt) / dist * 100.0 else 0.0,
            hasTime = hasTime, hasAlt = hasAlt
        )
    }
}
