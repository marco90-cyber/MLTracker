package com.marco.mltracker

import kotlin.math.abs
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

    /** Sotto questa velocità (m/s) si considera fermo. */
    private const val MOVING_MIN = 0.5

    /** Salita/discesa contano solo quando la quota cambia di almeno questi metri (toglie il rumore del GPS). */
    private const val ALT_STEP = 3.0

    fun compute(points: List<TrackPoint>): TrackStats {
        if (points.isEmpty()) return TrackStats()
        var dist = 0.0
        var dur = 0L
        var moving = 0L
        var maxSpeed = 0.0
        val hasTime = points.first().t > 0 && points.last().t > points.first().t

        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            if (a.seg != b.seg) continue
            val d = distance(a, b)
            dist += d
            if (hasTime && a.t > 0 && b.t > a.t) {
                val dt = b.t - a.t
                dur += dt
                val v = d / (dt / 1000.0)
                if (v >= MOVING_MIN) moving += dt
                val sp = if (b.speed >= 0) b.speed.toDouble() else v
                // scarta i picchi impossibili (salti del GPS)
                if (sp > maxSpeed && sp < 120) maxSpeed = sp
            }
        }

        // quota
        val alts = points.filter { !it.alt.isNaN() }
        val hasAlt = alts.size >= 2
        var minAlt = Double.NaN
        var maxAlt = Double.NaN
        var ascent = 0.0
        var descent = 0.0
        if (alts.isNotEmpty()) {
            minAlt = alts.minOf { it.alt }
            maxAlt = alts.maxOf { it.alt }
            var ref = alts.first().alt
            for (p in alts) {
                val diff = p.alt - ref
                if (diff >= ALT_STEP) { ascent += diff; ref = p.alt }
                else if (diff <= -ALT_STEP) { descent += -diff; ref = p.alt }
            }
        }

        // pendenza: finestre di almeno 30 m
        var gMin = 0.0
        var gMax = 0.0
        var gAvg = 0.0
        if (hasAlt && dist > 0) {
            var startIdx = 0
            var acc = 0.0
            var first = true
            for (i in 1 until points.size) {
                if (points[i].seg != points[i - 1].seg) { startIdx = i; acc = 0.0; continue }
                acc += distance(points[i - 1], points[i])
                if (acc >= 30.0) {
                    val a = points[startIdx].alt
                    val b = points[i].alt
                    if (!a.isNaN() && !b.isNaN()) {
                        val g = (b - a) / acc * 100.0
                        if (first) { gMin = g; gMax = g; first = false }
                        else { if (g < gMin) gMin = g; if (g > gMax) gMax = g }
                    }
                    startIdx = i
                    acc = 0.0
                }
            }
            gAvg = (alts.last().alt - alts.first().alt) / dist * 100.0
        }

        val avg = if (dur > 0) dist / (dur / 1000.0) else 0.0
        val avgMoving = if (moving > 0) dist / (moving / 1000.0) else 0.0
        return TrackStats(
            distanceM = dist, durationMs = dur, movingMs = moving,
            maxSpeed = maxSpeed, avgSpeed = avg, avgMovingSpeed = avgMoving,
            minAlt = minAlt, maxAlt = maxAlt, ascent = ascent, descent = descent,
            gradeMin = gMin, gradeMax = gMax, gradeAvg = gAvg,
            hasTime = hasTime, hasAlt = hasAlt
        )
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

    fun safeAbs(x: Double) = abs(x)
}
