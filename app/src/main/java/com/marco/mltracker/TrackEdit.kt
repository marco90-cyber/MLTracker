package com.marco.mltracker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

/** Il risultato di una modifica: una o più tracce nuove, con i loro punti di interesse. */
class EditResult(
    val parts: List<List<TrackPoint>>,
    val pois: List<List<Poi>>,
    val description: String
)

/** Le modifiche alle tracce (taglia, elimina un tratto, dividi). Non toccano mai la traccia originale. */
object TrackEdit {

    /** Tiene solo i punti da [from] a [to] (inclusi). */
    fun keep(points: List<TrackPoint>, pois: List<Poi>, from: Int, to: Int): EditResult {
        val part = points.subList(from, to + 1).toList()
        return EditResult(listOf(part), listOf(poisWithin(pois, part)), describe(listOf(part)))
    }

    /**
     * Toglie i punti da [from] a [to] (inclusi). Se il tratto è in mezzo, i punti dopo cambiano "tratto"
     * così la mappa non disegna una riga dritta sul buco.
     */
    fun remove(points: List<TrackPoint>, pois: List<Poi>, from: Int, to: Int): EditResult {
        val before = points.subList(0, from)
        val after = points.subList(to + 1, points.size)
        val bump = (points.maxOfOrNull { it.seg } ?: 0) + 1
        val joined = before + if (before.isEmpty()) after else after.map { it.copy(seg = it.seg + bump) }
        val tFrom = points[from].t
        val tTo = points[to].t
        val keptPois = if (tFrom > 0 && tTo > 0) pois.filter { it.t <= 0 || it.t < tFrom || it.t > tTo } else pois
        return EditResult(listOf(joined), listOf(keptPois), describe(listOf(joined)))
    }

    /** Divide la traccia: ogni indice in [cuts] è il primo punto di una nuova traccia. */
    fun split(points: List<TrackPoint>, pois: List<Poi>, cuts: List<Int>): EditResult {
        val bounds = (listOf(0) + cuts.sorted().distinct() + listOf(points.size))
        val parts = (0 until bounds.size - 1).map { points.subList(bounds[it], bounds[it + 1]).toList() }
        return EditResult(parts, parts.map { poisWithin(pois, it) }, describe(parts))
    }

    private fun poisWithin(pois: List<Poi>, part: List<TrackPoint>): List<Poi> {
        val t0 = part.firstOrNull { it.t > 0 }?.t ?: return pois
        val t1 = part.lastOrNull { it.t > 0 }?.t ?: return pois
        return pois.filter { it.t <= 0 || it.t in t0..t1 }
    }

    private fun describe(parts: List<List<TrackPoint>>): String =
        parts.mapIndexed { i, p ->
            val km = Stats.compute(p).distanceM / 1000.0
            (if (parts.size > 1) "${i + 1}) " else "") +
                String.format(java.util.Locale.getDefault(), "%d punti, %.2f km", p.size, km)
        }.joinToString("\n")
}

private fun pointText(scrub: TrackScrub, i: Int, units: String): String {
    val p = scrub.points[i]
    val time = if (p.t > 0) DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(p.t)) else "–"
    return "$time · ${Format.distance(scrub.distM[i], units)}"
}

/** Pannello dell'editor: si sceglie il punto con lo slider e poi si taglia, si elimina o si divide. */
@Composable
fun EditPanel(
    scrub: TrackScrub,
    cursor: Int,
    markA: Int,
    markB: Int,
    cuts: List<Int>,
    units: String,
    onDeleteBefore: () -> Unit,
    onDeleteAfter: () -> Unit,
    onMarkA: () -> Unit,
    onMarkB: () -> Unit,
    onDeleteSelection: () -> Unit,
    onKeepSelection: () -> Unit,
    onAddCut: () -> Unit,
    onClearCuts: () -> Unit,
    onApplySplit: () -> Unit,
    onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val none = cursor < 0
    val selOk = markA >= 0 && markB >= 0 && markA < markB
    val btn = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
    Surface(color = cs.surfaceContainerHigh, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Modifica traccia", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("Chiudi") }
            }
            Text(
                if (none) "Scegli un punto con lo slider o toccando la mappa, poi usa i pulsanti."
                else "Punto scelto: " + pointText(scrub, cursor, units),
                fontSize = 12.sp, color = cs.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDeleteBefore, enabled = !none && cursor > 0, contentPadding = btn, modifier = Modifier.weight(1f)) {
                    Text("Taglia l'inizio", fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(onClick = onDeleteAfter, enabled = !none && cursor < scrub.n - 1, contentPadding = btn, modifier = Modifier.weight(1f)) {
                    Text("Taglia la fine", fontSize = 12.sp, maxLines = 1)
                }
            }
            Text(
                "Tratto: " + (if (markA >= 0) pointText(scrub, markA, units) else "inizio ?") + "  →  " +
                    (if (markB >= 0) pointText(scrub, markB, units) else "fine ?"),
                fontSize = 12.sp, color = cs.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onMarkA, enabled = !none, contentPadding = btn, modifier = Modifier.weight(1f)) {
                    Text("Inizio tratto", fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(onClick = onMarkB, enabled = !none, contentPadding = btn, modifier = Modifier.weight(1f)) {
                    Text("Fine tratto", fontSize = 12.sp, maxLines = 1)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDeleteSelection, enabled = selOk, contentPadding = btn, modifier = Modifier.weight(1f)) {
                    Text("Elimina tratto", fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(onClick = onKeepSelection, enabled = selOk, contentPadding = btn, modifier = Modifier.weight(1f)) {
                    Text("Tieni solo tratto", fontSize = 12.sp, maxLines = 1)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAddCut, enabled = !none && cursor > 0 && cursor < scrub.n - 1 && cursor !in cuts,
                    contentPadding = btn, modifier = Modifier.weight(1f)) {
                    Text("Dividi qui" + if (cuts.isNotEmpty()) " (${cuts.size})" else "", fontSize = 12.sp, maxLines = 1)
                }
                OutlinedButton(onClick = onApplySplit, enabled = cuts.isNotEmpty(), contentPadding = btn, modifier = Modifier.weight(1f)) {
                    Text("Crea ${cuts.size + 1} tracce", fontSize = 12.sp, maxLines = 1)
                }
                if (cuts.isNotEmpty()) TextButton(onClick = onClearCuts, contentPadding = btn) { Text("Azzera", fontSize = 12.sp) }
            }
        }
    }
}
