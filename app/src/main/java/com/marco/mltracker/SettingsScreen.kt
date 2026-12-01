package com.marco.mltracker

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLChoiceRow
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLSettingsScaffold
import com.marco.mltheme.MLSliderRow
import com.marco.mltheme.MLSwitchRow
import com.marco.mltheme.MLThemeSettingsGroup

@Composable
fun SettingsScreen(prefs: AppPrefs, onBack: () -> Unit) {
    MLSettingsScaffold(title = "Impostazioni", onBack = onBack) {
        MLThemeSettingsGroup()
        Spacer(Modifier.height(16.dp))

        MLGroup("Registrazione") {
            MLSwitchRow(
                "Risparmio energia",
                "Un punto ogni 5 secondi o 10 metri. Vale dalla prossima registrazione.",
                prefs.saveEnergy
            ) { prefs.updateSaveEnergy(it) }
            MLSliderRow(
                "Precisione minima",
                "${prefs.maxAccuracy} m",
                prefs.maxAccuracy.toFloat(), 10f..100f, steps = 8
            ) { prefs.updateMaxAccuracy(it.toInt()) }
            MLSwitchRow(
                "Schermo sempre acceso",
                "Mentre guardi la schermata Registra",
                prefs.keepScreenOn
            ) { prefs.updateKeepScreenOn(it) }
        }
        Text(
            "I punti con una precisione peggiore di questo valore vengono scartati.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp)
        )
        Spacer(Modifier.height(16.dp))

        MLGroup("Mappa") {
            MLChoiceRow("Stile della mappa", MAP_STYLES, prefs.mapStyle) { prefs.updateMapStyle(it) }
            MLSwitchRow("Segui la mia posizione", "La mappa resta centrata su di te", prefs.followMe) { prefs.updateFollowMe(it) }
            MLSwitchRow("Ruota la mappa", "Modalità navigazione: la mappa gira nel senso di marcia", prefs.rotateMap) {
                prefs.updateRotateMap(it)
            }
        }
        Spacer(Modifier.height(16.dp))

        MLGroup("Unità di misura") {
            MLChoiceRow(
                "Unità",
                listOf("metric" to "Chilometri e metri", "imperial" to "Miglia e piedi"),
                prefs.units
            ) { prefs.updateUnits(it) }
        }
        Spacer(Modifier.height(16.dp))

        MLGroup("Informazioni") {
            MLSwitchRowInfo()
        }
        Text(
            "Le tracce restano sul telefono e non vengono inviate a nessun server. " +
                "Le mappe vengono scaricate da OpenStreetMap, OpenTopoMap ed Esri e restano salvate per l'uso senza rete.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp)
        )
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun MLSwitchRowInfo() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val v = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
    androidx.compose.material3.ListItem(
        headlineContent = { Text("MLTracker") },
        supportingContent = { Text("Versione $v") },
        colors = androidx.compose.material3.ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    )
}
