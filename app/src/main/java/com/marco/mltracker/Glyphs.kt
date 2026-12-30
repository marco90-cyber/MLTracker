package com.marco.mltracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Icone disegnate a mano (Material "core" non ha grafico, livelli, mirino o REC). */
enum class Glyph { STATS, LAYERS, PIN_PLUS, LOCATE, REC, STOP, PAUSE, PLAY, DOWNLOAD, SORT, EXPAND, COLLAPSE }

@Composable
fun GlyphIcon(kind: Glyph, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val sw = w * 0.09f
        val line = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            Glyph.STATS -> {
                val bw = w * 0.2f
                val xs = listOf(0.12f, 0.40f, 0.68f)
                val hs = listOf(0.45f, 0.85f, 0.62f)
                for (i in 0..2) {
                    val h = w * hs[i]
                    drawRoundRect(tint, Offset(w * xs[i], w * 0.92f - h), Size(bw, h), CornerRadius(bw * 0.2f))
                }
            }
            Glyph.DOWNLOAD -> {
                drawLine(tint, Offset(w * 0.5f, w * 0.12f), Offset(w * 0.5f, w * 0.64f), strokeWidth = line.width, cap = StrokeCap.Round)
                val arrow = Path().apply {
                    moveTo(w * 0.28f, w * 0.44f); lineTo(w * 0.5f, w * 0.66f); lineTo(w * 0.72f, w * 0.44f)
                }
                drawPath(arrow, tint, style = line)
                drawLine(tint, Offset(w * 0.18f, w * 0.88f), Offset(w * 0.82f, w * 0.88f), strokeWidth = line.width, cap = StrokeCap.Round)
            }
            Glyph.LAYERS -> {
                val top = Path().apply {
                    moveTo(w * 0.5f, w * 0.10f); lineTo(w * 0.94f, w * 0.34f)
                    lineTo(w * 0.5f, w * 0.58f); lineTo(w * 0.06f, w * 0.34f); close()
                }
                drawPath(top, tint, style = line)
                val low = Path().apply {
                    moveTo(w * 0.06f, w * 0.55f); lineTo(w * 0.5f, w * 0.79f); lineTo(w * 0.94f, w * 0.55f)
                }
                drawPath(low, tint, style = line)
                val low2 = Path().apply {
                    moveTo(w * 0.06f, w * 0.74f); lineTo(w * 0.5f, w * 0.98f); lineTo(w * 0.94f, w * 0.74f)
                }
                drawPath(low2, tint, style = line)
            }
            Glyph.PIN_PLUS -> {
                val c = Offset(w * 0.5f, w * 0.38f)
                val r = w * 0.30f
                val p = Path().apply {
                    moveTo(w * 0.5f - r * 0.86f, w * 0.38f + r * 0.5f)
                    lineTo(w * 0.5f, w * 0.96f)
                    lineTo(w * 0.5f + r * 0.86f, w * 0.38f + r * 0.5f)
                }
                drawPath(p, tint, style = line)
                drawArc(tint, startAngle = 150f, sweepAngle = 240f, useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = line)
                drawLine(tint, Offset(c.x - r * 0.45f, c.y), Offset(c.x + r * 0.45f, c.y), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(c.x, c.y - r * 0.45f), Offset(c.x, c.y + r * 0.45f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            Glyph.LOCATE -> {
                val c = Offset(w * 0.5f, w * 0.5f)
                drawCircle(tint, radius = w * 0.20f, center = c, style = line)
                drawCircle(tint, radius = w * 0.36f, center = c, style = line)
                drawLine(tint, Offset(c.x, w * 0.04f), Offset(c.x, w * 0.20f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(c.x, w * 0.80f), Offset(c.x, w * 0.96f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.04f, c.y), Offset(w * 0.20f, c.y), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.80f, c.y), Offset(w * 0.96f, c.y), strokeWidth = sw, cap = StrokeCap.Round)
            }
            Glyph.SORT -> {
                for ((y, x) in listOf(0.24f to 0.88f, 0.5f to 0.66f, 0.76f to 0.44f))
                    drawLine(tint, Offset(w * 0.12f, w * y), Offset(w * x, w * y), strokeWidth = sw, cap = StrokeCap.Round)
            }
            Glyph.EXPAND, Glyph.COLLAPSE -> {
                // quattro angoli: verso fuori (ingrandisci) o verso dentro (riduci)
                val near = if (kind == Glyph.EXPAND) 0.14f else 0.38f
                val far = if (kind == Glyph.EXPAND) 0.38f else 0.14f
                for (sx in 0..1) for (sy in 0..1) {
                    fun x(v: Float) = w * (if (sx == 0) v else 1f - v)
                    fun y(v: Float) = w * (if (sy == 0) v else 1f - v)
                    val p = Path().apply { moveTo(x(far), y(near)); lineTo(x(near), y(near)); lineTo(x(near), y(far)) }
                    drawPath(p, tint, style = line)
                }
            }
            Glyph.REC -> drawCircle(tint, radius = w * 0.34f, center = Offset(w / 2, w / 2))
            Glyph.STOP -> drawRoundRect(tint, Offset(w * 0.2f, w * 0.2f), Size(w * 0.6f, w * 0.6f), CornerRadius(w * 0.08f))
            Glyph.PAUSE -> pauseBars(tint, w)
            Glyph.PLAY -> {
                val p = Path().apply {
                    moveTo(w * 0.28f, w * 0.18f); lineTo(w * 0.82f, w * 0.5f); lineTo(w * 0.28f, w * 0.82f); close()
                }
                drawPath(p, tint)
            }
        }
    }
}

private fun DrawScope.pauseBars(tint: Color, w: Float) {
    drawRoundRect(tint, Offset(w * 0.24f, w * 0.18f), Size(w * 0.2f, w * 0.64f), CornerRadius(w * 0.05f))
    drawRoundRect(tint, Offset(w * 0.56f, w * 0.18f), Size(w * 0.2f, w * 0.64f), CornerRadius(w * 0.05f))
}
