package com.marco.mltracker

import kotlin.math.cos
import kotlin.math.hypot

/** Dove sono rispetto a una traccia che sto seguendo. */
data class FollowFix(
    /** Distanza dal percorso (m). */
    val offM: Double,
    /** Metri ancora da fare lungo il percorso. */
    val remainingM: Double,
    /** Metri già fatti lungo il percorso. */
    val doneM: Double
)

/** Calcola dove mi trovo rispetto ai punti di una traccia salvata. */
class FollowGuide(private val pts: List<TrackPoint>) {
    private val cum = DoubleArray(pts.size)
    val totalM: Double
    private var lastIdx = 0

    init {
        val d = FloatArray(1)
        for (i in 1 until pts.size) {
            android.location.Location.distanceBetween(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon, d)
            cum[i] = cum[i - 1] + d[0]
        }
        totalM = if (pts.isEmpty()) 0.0 else cum.last()
    }

    /** Segmento più vicino a (lat, lon) tra [from] e [to]; restituisce (distanza, metri fatti). */
    private fun search(lat: Double, lon: Double, from: Int, to: Int): Triple<Double, Double, Int> {
        val k = 111320.0 * cos(Math.toRadians(lat))
        val ky = 110540.0
        var best = Double.MAX_VALUE
        var bestDone = 0.0
        var bestIdx = from
        for (i in from until to) {
            val ax = (pts[i].lon - lon) * k; val ay = (pts[i].lat - lat) * ky
            val bx = (pts[i + 1].lon - lon) * k; val by = (pts[i + 1].lat - lat) * ky
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 < 1e-9) 0.0 else ((-ax * dx - ay * dy) / len2).coerceIn(0.0, 1.0)
            val dist = hypot(ax + t * dx, ay + t * dy)
            if (dist < best) {
                best = dist
                bestDone = cum[i] + t * (cum[i + 1] - cum[i])
                bestIdx = i
            }
        }
        return Triple(best, bestDone, bestIdx)
    }

    fun locate(lat: Double, lon: Double): FollowFix? {
        if (pts.size < 2 || lat.isNaN() || lon.isNaN()) return null
        val last = pts.size - 1
        // prima cerco vicino all'ultimo punto trovato (per non saltare su percorsi che si incrociano)
        val from = (lastIdx - 30).coerceIn(0, last - 1)
        val to = (lastIdx + 300).coerceIn(from + 1, last)
        var r = search(lat, lon, from, to)
        if (r.first > 100.0 && (from > 0 || to < last)) r = search(lat, lon, 0, last)
        lastIdx = r.third
        return FollowFix(r.first, (totalM - r.second).coerceAtLeast(0.0), r.second)
    }
}
