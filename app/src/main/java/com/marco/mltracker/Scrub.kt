package com.marco.mltracker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

/** Dati di ogni punto di una traccia, per lo slider e il cursore sui grafici. */
class TrackScrub(val points: List<TrackPoint>) {
    val n = points.size
    val distM = DoubleArray(n)
    val activeMs = LongArray(n)
    val speedMs: FloatArray = pointSpeeds(points)
    val gradePct: FloatArray = pointGrades(points)
    private val t0: Long = points.firstOrNull { it.t > 0 }?.t ?: 0L

    init {
        val d = FloatArray(1)
        for (i in 1 until n) {
            distM[i] = distM[i - 1]; activeMs[i] = activeMs[i - 1]
            if (points[i].seg == points[i - 1].seg) {
                android.location.Location.distanceBetween(points[i - 1].lat, points[i - 1].lon, points[i].lat, points[i].lon, d)
                distM[i] += d[0]
                if (points[i].t > 0 && points[i - 1].t > 0) activeMs[i] += (points[i].t - points[i - 1].t).coerceAtLeast(0)
            }
        }
    }

    val totalM: Double get() = if (n == 0) 0.0 else distM[n - 1]
    val hasTime: Boolean get() = t0 > 0

    /** Valore sull'asse x dei grafici (km o minuti, come in Stats.series) per il punto [i]. */
    fun xFor(i: Int, mode: String): Float = when (mode) {
        "clock" -> if (points[i].t > 0 && t0 > 0) ((points[i].t - t0) / 60000.0).toFloat() else Float.NaN
        "stopwatch" -> (activeMs[i] / 60000.0).toFloat()
        else -> (distM[i] / 1000.0).toFloat()
    }

    /** Punto più vicino al valore [x] dell'asse dei grafici. */
    fun indexForX(x: Float, mode: String): Int {
        var best = 0
        var bestD = Float.MAX_VALUE
        for (i in 0 until n) {
            val v = xFor(i, mode)
            if (v.isNaN()) continue
            val dd = Math.abs(v - x)
            if (dd < bestD) { bestD = dd; best = i }
        }
        return best
    }
}

@Composable
private fun Cell(label: String, value: String, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier) {
        Text(label, fontSize = 11.sp, color = cs.onSurfaceVariant, maxLines = 1)
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Slider per scorrere la traccia, riproduzione e dati del punto scelto. */
@Composable
fun ScrubPanel(
    scrub: TrackScrub,
    index: Int,
    position: Float,
    units: String,
    playing: Boolean,
    mul: Float,
    onSeek: (Float) -> Unit,
    onPlay: () -> Unit,
    onMul: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val i = index.coerceIn(0, scrub.n - 1)
    val p = scrub.points[i]
    val sp = scrub.speedMs[i]
    val gr = scrub.gradePct[i]
    Surface(color = cs.surfaceContainer, tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.IconButton(
                    onClick = onPlay,
                    modifier = Modifier.semantics { contentDescription = if (playing) "Pausa" else "Riproduci" }
                ) { GlyphIcon(if (playing) Glyph.PAUSE else Glyph.PLAY, tint = cs.primary, size = 28.dp) }
                Slider(
                    value = position.coerceIn(0f, (scrub.n - 1).toFloat()),
                    onValueChange = onSeek,
                    valueRange = 0f..(scrub.n - 1).coerceAtLeast(1).toFloat(),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onMul) { Text("×" + (if (mul % 1f == 0f) mul.toInt().toString() else mul.toString().replace('.', ',')), fontSize = 14.sp) }
            }
            if (index >= 0) {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Cell("Ora", if (p.t > 0) DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(p.t)) else "–", Modifier.weight(1f))
                    Cell("Trascorso", if (scrub.hasTime) Format.duration(scrub.activeMs[i]) else "–", Modifier.weight(1f))
                    Cell("Fatti / restano", Format.distance(scrub.distM[i], units) + " / " +
                        Format.distance((scrub.totalM - scrub.distM[i]).coerceAtLeast(0.0), units), Modifier.weight(1.4f))
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Cell(if (Format.speedMode == "pace") "Passo" else "Velocità",
                        if (sp.isNaN()) "–" else Format.speed(sp.toDouble(), units), Modifier.weight(1f))
                    Cell("Quota", Format.altitude(p.alt, units), Modifier.weight(1f))
                    Cell("Pendenza", if (gr.isNaN()) "–" else Format.grade(gr.toDouble()), Modifier.weight(1.4f))
                }
            } else {
                Text("Trascina lo slider o tocca il percorso sulla mappa", fontSize = 12.sp, color = cs.onSurfaceVariant)
            }
        }
    }
}
