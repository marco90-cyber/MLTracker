package com.marco.mltracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Grafico a linea semplice: [data] sono coppie (distanza in km, valore).
 * [format] scrive i valori minimo e massimo.
 */
@Composable
fun LineChart(
    title: String,
    data: List<Pair<Float, Float>>,
    format: (Float) -> String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = cs.primary)
        if (data.size < 2) {
            Text("Dati non disponibili", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp))
            return@Column
        }
        val minV = data.minOf { it.second }
        val maxV = data.maxOf { it.second }
        val maxX = data.maxOf { it.first }.coerceAtLeast(0.001f)
        val range = (maxV - minV).coerceAtLeast(0.001f)
        val line = cs.primary
        val grid = cs.outlineVariant
        Canvas(Modifier.fillMaxWidth().height(120.dp).padding(top = 8.dp, bottom = 4.dp)) {
            val w = size.width
            val h = size.height
            // linee guida
            for (i in 0..2) {
                val y = h * i / 2f
                drawLine(grid, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }
            val path = Path()
            data.forEachIndexed { i, (x, v) ->
                val px = x / maxX * w
                val py = h - (v - minV) / range * h
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, line, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("min ${format(minV)}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            Text(String.format("%.1f km", maxX), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            Text("max ${format(maxV)}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }
    }
}
