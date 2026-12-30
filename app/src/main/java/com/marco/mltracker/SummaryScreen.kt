package com.marco.mltracker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLSettingsScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Record tra tutte le tracce: titolo, valore e traccia che lo detiene. */
private class Record(val title: String, val value: String, val track: TrackInfo)

private fun records(all: List<TrackInfo>, u: String): List<Record> {
    val out = ArrayList<Record>()
    fun add(title: String, by: (TrackInfo) -> Double, text: (TrackInfo) -> String) {
        val t = all.filter { by(it) > 0 }.maxByOrNull(by) ?: return
        out.add(Record(title, text(t), t))
    }
    add("Percorso più lungo", { it.distanceM }) { Format.distance(it.distanceM, u) }
    add("Più tempo in movimento", { it.movingMs.toDouble() }) { Format.duration(it.movingMs) }
    // il più veloce è quello con meno tempo: si cerca il massimo di 1/tempo
    if (u == "imperial") add("Miglio più veloce", { if (it.bestMiMs > 0) 1.0 / it.bestMiMs else 0.0 }) { Format.duration(it.bestMiMs) }
    else add("Chilometro più veloce", { if (it.bestKmMs > 0) 1.0 / it.bestKmMs else 0.0 }) { Format.duration(it.bestKmMs) }
    add("Velocità massima", { it.maxSpeed }) { Format.speed(it.maxSpeed, u) }
    add("Più salita", { it.ascent }) { Format.length(it.ascent, u) }
    add("Quota più alta", { if (it.maxAlt.isNaN()) 0.0 else it.maxAlt }) { Format.altitude(it.maxAlt, u) }
    return out
}

/** Riepilogo per settimana, mese e anno, e record personali. */
@Composable
fun SummaryScreen(prefs: AppPrefs, store: TrackStore, listVersion: Int, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val u = prefs.units
    val tracks by produceState<List<TrackInfo>?>(null, listVersion) {
        value = withContext(Dispatchers.IO) { store.list() }
    }
    var mode by remember { mutableStateOf("week") }
    var back by remember { mutableIntStateOf(0) }
    var bar by remember { mutableIntStateOf(-1) }

    MLSettingsScaffold(title = "Riepilogo", onBack = onBack) {
        val all = tracks
        if (all == null) {
            Text("Carico…", modifier = Modifier.padding(24.dp))
            return@MLSettingsScaffold
        }
        if (all.isEmpty()) {
            Text(
                "Qui vedrai i chilometri per settimana, mese e anno e i tuoi record. Registra il primo percorso per cominciare.",
                color = cs.onSurfaceVariant, modifier = Modifier.padding(24.dp)
            )
            return@MLSettingsScaffold
        }
        val sum = remember(all, mode, back) { Periods.summary(all, mode, back) }

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Segmented(listOf("week" to "Settimana", "month" to "Mese", "year" to "Anno"), mode) { mode = it; back = 0; bar = -1 }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { back++; bar = -1 }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Periodo precedente")
                }
                Text(sum.title, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { back--; bar = -1 }, enabled = back > 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Periodo successivo")
                }
            }
            val sel = sum.bars.getOrNull(bar)
            Column {
                Text(Format.distance(sel?.distM ?: sum.distM, u), fontSize = 44.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold)
                Text(sel?.title ?: if (sum.count == 1) "in 1 traccia" else "in ${sum.count} tracce", color = cs.onSurfaceVariant)
            }
            BarChart(
                sum.bars, bar,
                description = "Distanza: " + sum.bars.filter { it.distM > 0 }.joinToString { it.title + " " + Format.distance(it.distM, u) }
                    .ifEmpty { "nessuna in questo periodo" }
            ) { bar = if (bar == it) -1 else it }
            StatGrid(
                listOf(
                    "Tempo in movimento" to Format.duration(sum.movingMs),
                    "Salita" to Format.length(sum.ascent, u)
                )
            )
            if (all.any { !it.hasTime }) Text(
                "I file importati senza orario non entrano in questi totali.",
                fontSize = 13.sp, color = cs.onSurfaceVariant
            )
        }

        val recs = remember(all, u, prefs.speedMode) { records(all, u) }
        if (recs.isNotEmpty()) MLGroup("I tuoi record") {
            for (r in recs) MLNavRow(
                title = r.title,
                subtitle = r.track.name,
                trailing = { Text(r.value, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = cs.primary) }
            ) { onOpen(r.track.id) }
        }
    }
}
