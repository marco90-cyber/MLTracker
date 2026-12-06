package com.marco.mltracker

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Scala "tonda" per un asse: valore minimo, massimo e passo tra le linee. */
private data class Axis(val lo: Float, val hi: Float, val step: Float)

private fun niceAxis(minV: Float, maxV: Float): Axis {
    val range = (maxV - minV).coerceAtLeast(0.001f)
    val raw = range / 3f
    val mag = 10.0.pow(floor(log10(raw.toDouble()))).toFloat()
    val norm = raw / mag
    val step = (when {
        norm <= 1f -> 1f
        norm <= 2f -> 2f
        norm <= 5f -> 5f
        else -> 10f
    }) * mag
    val lo = floor(minV / step) * step
    var hi = ceil(maxV / step) * step
    if (hi <= lo) hi = lo + step
    return Axis(lo, hi, step)
}

private fun label(v: Float, step: Float): String =
    if (step >= 1f || abs(v - Math.round(v)) < 0.001f) String.format("%.0f", v) else String.format("%.1f", v)

/**
 * Grafico a linea con asse verticale (valori) e orizzontale (distanza in km).
 * [data] sono coppie (distanza in km, valore).
 */
@Composable
fun LineChart(
    title: String,
    data: List<Pair<Float, Float>>,
    modifier: Modifier = Modifier,
    xUnit: String = "km",
    cursorX: Float? = null,
    onCursorX: ((Float) -> Unit)? = null,
    compact: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val onCursor by rememberUpdatedState(onCursorX)
    Column(modifier.fillMaxWidth().padding(if (compact) androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp) else androidx.compose.foundation.layout.PaddingValues(16.dp))) {
        if (!compact) Text(title, style = MaterialTheme.typography.titleSmall, color = cs.primary)
        if (data.size < 2) {
            Text("Dati non disponibili", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp))
            return@Column
        }
        val axis = niceAxis(data.minOf { it.second }, data.maxOf { it.second })
        val maxX = data.maxOf { it.first }.coerceAtLeast(0.001f)
        val lineColor = cs.primary
        val gridColor = cs.outlineVariant
        val textColor = cs.onSurfaceVariant.toArgb()

        fun xAt(px: Float, width: Float, d: androidx.compose.ui.unit.Density): Float {
            val left = with(d) { 44.dp.toPx() }
            val pw = width - left - with(d) { 4.dp.toPx() }
            return ((px - left) / pw * maxX).coerceIn(0f, maxX)
        }
        Canvas(
            Modifier.fillMaxWidth().height(if (compact) 96.dp else 190.dp).padding(top = if (compact) 4.dp else 12.dp)
                .pointerInput(maxX) {
                    detectTapGestures { o -> onCursor?.invoke(xAt(o.x, size.width.toFloat(), this)) }
                }
                .pointerInput(maxX) {
                    detectHorizontalDragGestures { ch, _ -> ch.consume(); onCursor?.invoke(xAt(ch.position.x, size.width.toFloat(), this)) }
                }
        ) {
            val w = size.width
            val h = size.height
            val left = 44.dp.toPx()
            val bottom = 24.dp.toPx()
            val top = 8.dp.toPx()
            val pw = w - left - 4.dp.toPx()
            val ph = h - bottom - top

            val paint = Paint().apply {
                isAntiAlias = true
                color = textColor
                textSize = 11.sp.toPx()
            }
            val native = drawContext.canvas.nativeCanvas

            fun yOf(v: Float) = top + ph - (v - axis.lo) / (axis.hi - axis.lo) * ph
            fun xOf(x: Float) = left + x / maxX * pw

            // linee guida e valori dell'asse verticale
            paint.textAlign = Paint.Align.RIGHT
            var v = axis.lo
            var guard = 0
            while (v <= axis.hi + axis.step * 0.01f && guard < 12) {
                val y = yOf(v)
                drawLine(gridColor, Offset(left, y), Offset(left + pw, y), strokeWidth = 1f)
                native.drawText(label(v, axis.step), left - 8.dp.toPx(), y + paint.textSize * 0.35f, paint)
                v += axis.step
                guard++
            }

            // asse orizzontale: distanza
            val xLabel = { x: Float -> if (maxX < 1f) String.format("%.2f", x) else String.format("%.1f", x) }
            paint.textAlign = Paint.Align.LEFT
            native.drawText("0", left, h - 4.dp.toPx(), paint)
            paint.textAlign = Paint.Align.CENTER
            native.drawText(xLabel(maxX / 2f), xOf(maxX / 2f), h - 4.dp.toPx(), paint)
            paint.textAlign = Paint.Align.RIGHT
            native.drawText(xLabel(maxX) + " " + xUnit, left + pw, h - 4.dp.toPx(), paint)

            // linea e area sotto
            val path = Path()
            data.forEachIndexed { i, (x, value) ->
                val px = xOf(x)
                val py = yOf(value)
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            val area = Path()
            area.addPath(path)
            area.lineTo(xOf(data.last().first), top + ph)
            area.lineTo(xOf(data.first().first), top + ph)
            area.close()
            drawPath(
                area,
                Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent), startY = top, endY = top + ph)
            )
            drawPath(path, lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // cursore (slider della traccia)
            if (cursorX != null) {
                val cx = cursorX.coerceIn(0f, maxX)
                val orange = Color(0xFFFF6D00)
                drawLine(orange, Offset(xOf(cx), top), Offset(xOf(cx), top + ph), strokeWidth = 2.dp.toPx())
                var k = data.indexOfFirst { it.first >= cx }
                if (k < 0) k = data.lastIndex
                val b = data[k]
                val a = data[(k - 1).coerceAtLeast(0)]
                val yv = if (b.first - a.first < 1e-6f) b.second else a.second + (b.second - a.second) * (cx - a.first) / (b.first - a.first)
                drawCircle(orange, 5.dp.toPx(), Offset(xOf(cx), yOf(yv)))
            }
        }
    }
}
