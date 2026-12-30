package com.marco.mltracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Pezzi di grafica usati da più schermate

/** Tasto tondo sopra la mappa. */
@Composable
fun MapButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 4.dp,
        modifier = modifier.size(52.dp).semantics { contentDescription = description }
    ) { Box(contentAlignment = Alignment.Center) { content() } }
}

/** Scelta tra poche voci affiancate, con quella attiva piena. */
@Composable
fun Segmented(options: List<Pair<String, String>>, current: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = cs.surfaceContainerHigh) {
        Row(Modifier.padding(4.dp)) {
            for ((key, label) in options) {
                val sel = key == current
                Surface(
                    onClick = { onChange(key) },
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = if (sel) cs.primary else Color.Transparent,
                    contentColor = if (sel) cs.onPrimary else cs.onSurface
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Riquadro con un numero e la sua etichetta. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = cs.surfaceContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(label, fontSize = 13.sp, color = cs.onSurfaceVariant, maxLines = 2)
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Riquadri a due per riga, alti uguali. */
@Composable
fun StatGrid(items: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in items.chunked(2)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((l, v) in row) StatTile(l, v, Modifier.weight(1f).fillMaxHeight())
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Titolo di una sezione. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

/** Miniatura: la sagoma del percorso su un fondo del tema. */
@Composable
fun TrackThumb(shape: List<Float>, size: Dp = 76.dp) {
    val cs = MaterialTheme.colorScheme
    Surface(Modifier.size(size), shape = RoundedCornerShape(18.dp), color = cs.primaryContainer) {
        if (shape.size < 4) {
            Box(contentAlignment = Alignment.Center) {
                GlyphIcon(Glyph.LOCATE, tint = cs.onPrimaryContainer.copy(alpha = 0.6f), size = 28.dp)
            }
        } else Canvas(Modifier.padding(12.dp)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path()
            var pen = false
            var last = Offset.Zero
            for (i in 0 until shape.size / 2) {
                val x = shape[i * 2]
                val y = shape[i * 2 + 1]
                if (x.isNaN() || y.isNaN()) { pen = false; continue }
                last = Offset(x * w, y * h)
                if (pen) path.lineTo(last.x, last.y) else path.moveTo(last.x, last.y)
                pen = true
            }
            drawPath(path, cs.onPrimaryContainer, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(cs.primaryContainer, 5.dp.toPx(), last)
            drawCircle(cs.primary, 3.5.dp.toPx(), last)
        }
    }
}

/** Colonne del riepilogo: un tocco sceglie la colonna. */
@Composable
fun BarChart(bars: List<PeriodBar>, selected: Int, description: String, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val select by rememberUpdatedState(onSelect)
    val max = bars.maxOfOrNull { it.distM } ?: 0.0
    Canvas(
        modifier.fillMaxWidth().height(170.dp)
            .semantics { contentDescription = description }
            .pointerInput(bars.size) {
                detectTapGestures { o ->
                    if (bars.isNotEmpty()) select((o.x / (size.width.toFloat() / bars.size)).toInt().coerceIn(0, bars.lastIndex))
                }
            }
    ) {
        if (bars.isEmpty()) return@Canvas
        val slot = size.width / bars.size
        val base = size.height - 24.dp.toPx()
        val bw = minOf(slot - 2.dp.toPx(), 24.dp.toPx()).coerceAtLeast(2f)
        val r = CornerRadius(minOf(4.dp.toPx(), bw / 2))
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            textSize = 12.sp.toPx()
            textAlign = android.graphics.Paint.Align.CENTER
        }
        drawLine(cs.outlineVariant, Offset(0f, base), Offset(size.width, base), strokeWidth = 1.dp.toPx())
        bars.forEachIndexed { i, b ->
            val cx = slot * i + slot / 2
            if (b.distM > 0 && max > 0) {
                val h = ((base - 4.dp.toPx()) * (b.distM / max)).toFloat().coerceAtLeast(3.dp.toPx())
                val p = Path().apply {
                    addRoundRect(RoundRect(Rect(cx - bw / 2, base - h, cx + bw / 2, base), topLeft = r, topRight = r))
                }
                drawPath(p, if (selected < 0 || selected == i) cs.primary else cs.primary.copy(alpha = 0.35f))
            }
            if (b.label.isNotEmpty()) {
                paint.color = (if (selected == i) cs.onSurface else cs.onSurfaceVariant).toArgb()
                drawContext.canvas.nativeCanvas.drawText(b.label, cx, size.height - 6.dp.toPx(), paint)
            }
        }
    }
}
