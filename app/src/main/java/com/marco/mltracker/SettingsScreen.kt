package com.marco.mltracker

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.marco.mltheme.MLChoiceRow
import com.marco.mltheme.MLDependent
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLSettingsScaffold
import com.marco.mltheme.MLSliderRow
import com.marco.mltheme.MLSwitchRow
import com.marco.mltheme.MLThemeSettingsGroup

private val TABS = listOf("Registrazione", "Posizione", "Interfaccia", "Dati", "Avanzate")

@Composable
fun SettingsScreen(prefs: AppPrefs, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    MLSettingsScaffold(title = "Impostazioni", onBack = onBack) {
        ScrollableTabRow(
            selectedTabIndex = tab,
            edgePadding = 8.dp,
            containerColor = androidx.compose.ui.graphics.Color.Transparent
        ) {
            TABS.forEachIndexed { i, name ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(name) })
            }
        }
        Spacer(Modifier.height(16.dp))
        when (tab) {
            0 -> RecordingTab(prefs)
            1 -> PositionTab(prefs)
            2 -> InterfaceTab(prefs)
            3 -> DataTab(prefs)
            else -> AdvancedTab(prefs)
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp)
    )
}

@Composable
private fun Confirm(title: String, text: String, label: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(label) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } }
    )
}

// ---------------------------------------------------------------- Registrazione

@Composable
private fun RecordingTab(prefs: AppPrefs) {
    val ctx = LocalContext.current
    MLGroup("Punti") {
        MLChoiceRow(
            "Un punto ogni",
            listOf("1" to "1 secondo", "3" to "3 secondi", "5" to "5 secondi", "10" to "10 secondi"),
            prefs.recInterval.toString()
        ) { prefs.updateRecInterval(it.toInt()) }
        MLSliderRow(
            "Distanza minima tra due punti",
            if (prefs.minDistance == 0) "Nessuna" else "${prefs.minDistance} m",
            prefs.minDistance.toFloat(), 0f..50f, steps = 9
        ) { prefs.updateMinDistance(it.toInt()) }
        MLSliderRow(
            "Precisione minima",
            "${prefs.maxAccuracy} m",
            prefs.maxAccuracy.toFloat(), 10f..100f, steps = 8
        ) { prefs.updateMaxAccuracy(it.toInt()) }
        MLSwitchRow(
            "Risparmio energia",
            "Almeno 5 secondi o 10 metri tra i punti",
            prefs.saveEnergy
        ) { prefs.updateSaveEnergy(it) }
    }
    Note("Le modifiche valgono dalla prossima registrazione. I punti meno precisi del limite vengono scartati.")
    Spacer(Modifier.height(16.dp))

    MLGroup("Durante la registrazione") {
        MLSwitchRow(
            "Pausa automatica",
            "Si ferma da sola quando stai fermo e riparte quando ti muovi",
            prefs.autoPause
        ) { prefs.updateAutoPause(it) }
        MLSwitchRow(
            "Segna le fermate",
            "Aggiunge un punto «Sosta» dopo un minuto fermo",
            prefs.markStops
        ) { prefs.updateMarkStops(it) }
        MLSwitchRow(
            "Avviso a ogni chilometro",
            "Una notifica a ogni km (o miglio) percorso",
            prefs.kmAlerts
        ) { prefs.updateKmAlerts(it) }
        MLDependent(prefs.kmAlerts) {
            MLSwitchRow(
                "Avviso vocale",
                "Legge ad alta voce distanza e tempo",
                prefs.voiceAlerts
            ) { prefs.updateVoiceAlerts(it) }
        }
        MLSwitchRow(
            "Schermo sempre acceso",
            "Mentre guardi la schermata Registra",
            prefs.keepScreenOn
        ) { prefs.updateKeepScreenOn(it) }
    }
    Spacer(Modifier.height(16.dp))

    MLGroup("Nome delle tracce") {
        MLChoiceRow(
            "Nome predefinito",
            listOf("datetime" to "Testo, data e ora", "date" to "Testo e data", "custom" to "Solo testo"),
            prefs.nameMode
        ) { prefs.updateNameMode(it) }
        OutlinedTextField(
            value = prefs.namePrefix,
            onValueChange = { prefs.updateNamePrefix(it.take(40)) },
            label = { Text("Testo") },
            singleLine = true,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
    Spacer(Modifier.height(16.dp))

    MLGroup("Batteria") {
        MLNavRow(
            title = "Ignora l'ottimizzazione della batteria",
            subtitle = "Evita che Android fermi la registrazione a schermo spento",
            onClick = { openBatterySettings(ctx) }
        )
    }
}

private fun openBatterySettings(ctx: Context) {
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
    try {
        if (pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
            Toast.makeText(ctx, "Già attivo per MLTracker", Toast.LENGTH_SHORT).show()
        } else {
            ctx.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    } catch (_: Exception) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {}
    }
}

// ---------------------------------------------------------------- Posizione

@SuppressLint("MissingPermission")
@Composable
private fun PositionTab(prefs: AppPrefs) {
    val ctx = LocalContext.current
    var btGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 31 ||
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        )
    }
    val btLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { btGranted = it }
    var askReset by remember { mutableStateOf(false) }

    MLGroup("Sorgente della posizione") {
        MLChoiceRow(
            "Sorgente",
            listOf("device" to "GPS del telefono", "bluetooth" to "Ricevitore GNSS Bluetooth"),
            prefs.gnssSource
        ) { prefs.updateGnssSource(it) }
        if (prefs.gnssSource == "bluetooth") {
            if (!btGranted) {
                MLNavRow(
                    title = "Consenti l'accesso al Bluetooth",
                    subtitle = "Serve per vedere i ricevitori già abbinati",
                    onClick = { btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) }
                )
            } else {
                val devices = remember {
                    try {
                        val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
                        mgr.adapter?.bondedDevices?.map { it.address to (it.name ?: it.address) } ?: emptyList()
                    } catch (_: Exception) { emptyList<Pair<String, String>>() }
                }
                if (devices.isEmpty()) {
                    Note("Nessun dispositivo abbinato: abbina prima il ricevitore dalle impostazioni Bluetooth di Android.")
                } else {
                    MLChoiceRow(
                        "Ricevitore",
                        listOf("" to "Nessuno") + devices,
                        prefs.gnssDevice
                    ) { prefs.updateGnssDevice(it) }
                }
            }
        }
    }
    Note("Il ricevitore Bluetooth deve inviare frasi NMEA (profilo seriale SPP).")
    Spacer(Modifier.height(16.dp))

    MLGroup("Quota") {
        MLChoiceRow(
            "Riferimento della quota",
            listOf("msl" to "Livello del mare (MSL)", "wgs84" to "Ellissoide (WGS84)"),
            prefs.altBase
        ) { prefs.updateAltBase(it) }
        MLSliderRow(
            "Correzione della quota",
            (if (prefs.altOffset > 0) "+" else "") + "${prefs.altOffset} m",
            prefs.altOffset.toFloat(), -100f..100f, steps = 199
        ) { prefs.updateAltOffset(it.toInt()) }
    }
    Note("Il livello del mare è disponibile da Android 14; prima si usa la quota del GPS.")
    Spacer(Modifier.height(16.dp))

    MLGroup("Bussola e GPS") {
        MLSwitchRow(
            "Bussola",
            "Usa il sensore del telefono per l'azimut quando sei fermo",
            prefs.useCompass
        ) { prefs.updateUseCompass(it) }
        MLNavRow(
            title = "Azzera i dati A-GPS",
            subtitle = "Utile se il GPS impiega troppo a trovare i satelliti",
            onClick = { askReset = true }
        )
        MLNavRow(
            title = "Permessi di posizione",
            subtitle = "Apre le impostazioni di Android per MLTracker",
            onClick = {
                ctx.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        )
    }

    if (askReset) {
        Confirm(
            "Azzerare i dati A-GPS?",
            "Il prossimo avvio del GPS sarà più lento, poi i dati vengono scaricati di nuovo.",
            "Azzera",
            onConfirm = {
                askReset = false
                val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val ok = try { lm.sendExtraCommand(LocationManager.GPS_PROVIDER, "delete_aiding_data", null) } catch (_: Exception) { false }
                Toast.makeText(
                    ctx,
                    if (ok) "Dati A-GPS azzerati" else "Il telefono non permette di azzerarli",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDismiss = { askReset = false }
        )
    }
}

// ---------------------------------------------------------------- Interfaccia

@Composable
private fun InterfaceTab(prefs: AppPrefs) {
    MLThemeSettingsGroup()
    Spacer(Modifier.height(16.dp))

    MLGroup("Unità e formati") {
        MLChoiceRow(
            "Unità",
            listOf("metric" to "Chilometri e metri", "imperial" to "Miglia e piedi"),
            prefs.units
        ) { prefs.updateUnits(it) }
        MLChoiceRow(
            "Velocità",
            listOf("speed" to "Velocità (km/h)", "pace" to "Passo (min/km)"),
            prefs.speedMode
        ) { prefs.updateSpeedMode(it) }
        MLChoiceRow(
            "Coordinate",
            listOf("dd" to "Gradi decimali", "dms" to "Gradi, primi, secondi", "ddm" to "Gradi e primi decimali"),
            prefs.coordFormat
        ) { prefs.updateCoordFormat(it) }
    }
    Spacer(Modifier.height(16.dp))

    MLGroup("Mappa") {
        MLChoiceRow("Stile della mappa", MAP_STYLES, prefs.mapStyle) { prefs.updateMapStyle(it) }
        MLChoiceRow(
            "Mappa notturna",
            listOf("auto" to "Segue il tema", "on" to "Sempre", "off" to "Mai"),
            prefs.nightMap
        ) { prefs.updateNightMap(it) }
        MLSwitchRow("Segui la mia posizione", "La mappa resta centrata su di te", prefs.followMe) { prefs.updateFollowMe(it) }
        MLSwitchRow("Ruota la mappa", "La mappa gira nel senso di marcia", prefs.rotateMap) { prefs.updateRotateMap(it) }
    }
    Note("La mappa notturna inverte i colori della mappa. Il satellite non cambia.")
    Spacer(Modifier.height(16.dp))

    MLGroup("Traccia sulla mappa") {
        MLChoiceRow("Colora per", COLOR_MODES, prefs.colorBy) { prefs.updateColorBy(it) }
        MLChoiceRow("Colore", TRACK_COLORS, prefs.trackColor) { prefs.updateTrackColor(it) }
        MLSliderRow(
            "Spessore", "${prefs.trackWidth}",
            prefs.trackWidth.toFloat(), 2f..10f, steps = 7
        ) { prefs.updateTrackWidth(it.toInt()) }
    }
    Note("Con un colore per velocità, quota o pendenza la legenda compare sulla mappa; toccandola si passa al modo successivo.")
    Spacer(Modifier.height(16.dp))

    MLGroup("Segui una traccia") {
        MLSliderRow(
            "Avviso fuori percorso", "${prefs.offRouteM} m",
            prefs.offRouteM.toFloat(), 20f..200f, steps = 8
        ) { prefs.updateOffRouteM(((it / 10f).toInt() * 10)) }
    }
    Note("Mentre registri l'avviso arriva anche a schermo spento, con vibrazione e notifica.")
    Spacer(Modifier.height(16.dp))

    MLGroup("Controlli sulla mappa") {
        MLSwitchRow("Zoom + e −", null, prefs.showZoom) { prefs.updateShowZoom(it) }
        MLSwitchRow("Tasto «La mia posizione»", null, prefs.showLocate) { prefs.updateShowLocate(it) }
        MLSwitchRow("Pannello in basso", "Velocità, distanza, tempo e altri dati", prefs.showPanel) { prefs.updateShowPanel(it) }
        MLSwitchRow(
            "Nascondi i controlli",
            "Spariscono dopo 5 secondi e tornano quando sposti la mappa",
            prefs.autoHideControls
        ) { prefs.updateAutoHideControls(it) }
    }
    Spacer(Modifier.height(16.dp))

    MLGroup("Pannello in basso") {
        MLSwitchRow("Velocità", null, prefs.panelSpeed) { prefs.updatePanelSpeed(it) }
        MLSwitchRow("Altitudine", null, prefs.panelAltitude) { prefs.updatePanelAltitude(it) }
        MLSwitchRow("Azimut", null, prefs.panelBearing) { prefs.updatePanelBearing(it) }
        MLSwitchRow("Distanza", null, prefs.panelDistance) { prefs.updatePanelDistance(it) }
        MLSwitchRow("Tempo", null, prefs.panelTime) { prefs.updatePanelTime(it) }
        MLSwitchRow("Velocità media", null, prefs.panelAvg) { prefs.updatePanelAvg(it) }
        MLSwitchRow("Coordinate", null, prefs.panelCoords) { prefs.updatePanelCoords(it) }
        MLSliderRow(
            "Dimensione dei numeri",
            String.format(java.util.Locale.getDefault(), "%.0f %%", prefs.panelScale * 100),
            prefs.panelScale, 0.8f..1.4f, steps = 5
        ) { prefs.updatePanelScale(Math.round(it * 10f) / 10f) }
    }
    Spacer(Modifier.height(16.dp))

    MLGroup("Grafici") {
        MLChoiceRow(
            "Asse orizzontale",
            listOf("distance" to "Distanza", "time" to "Durata"),
            prefs.chartAxis
        ) { prefs.updateChartAxis(it) }
    }
}

// ---------------------------------------------------------------- Dati

@Composable
private fun DataTab(prefs: AppPrefs) {
    val ctx = LocalContext.current
    var cacheBytes by remember { mutableStateOf(Backup.mapCacheBytes(ctx)) }
    var askClear by remember { mutableStateOf(false) }
    val tracks = remember { TrackStore.get(ctx).list().size }
    val tracksBytes = remember { Backup.tracksBytes(ctx) }

    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {}
            prefs.updateExportFolder(uri.toString())
            prefs.updateAutoExport(true)
        }
    }

    MLGroup("Esportazione") {
        MLChoiceRow(
            "Formato predefinito",
            listOf("gpx" to "GPX", "kml" to "KML", "kmz" to "KMZ"),
            prefs.exportFormat
        ) { prefs.updateExportFormat(it) }
        MLSwitchRow(
            "Dati estesi nel GPX",
            "Aggiunge velocità e precisione a ogni punto",
            prefs.extendedExport
        ) { prefs.updateExtendedExport(it) }
        MLSwitchRow(
            "Esporta alla fine della registrazione",
            if (prefs.exportFolder.isEmpty()) "Scegli prima una cartella" else "Il file viene salvato da solo nella cartella scelta",
            prefs.autoExport && prefs.exportFolder.isNotEmpty()
        ) { on ->
            if (on && prefs.exportFolder.isEmpty()) folderLauncher.launch(null) else prefs.updateAutoExport(on)
        }
        MLNavRow(
            title = "Cartella di esportazione",
            subtitle = if (prefs.exportFolder.isEmpty()) "Non scelta" else Uri.parse(prefs.exportFolder).lastPathSegment ?: "Scelta",
            onClick = { folderLauncher.launch(null) }
        )
    }
    Spacer(Modifier.height(16.dp))

    MLGroup("Mappe offline") {
        MLChoiceRow(
            "Spazio massimo",
            listOf("256" to "256 MB", "512" to "512 MB", "1024" to "1 GB", "2048" to "2 GB", "5000" to "5 GB"),
            prefs.mapCacheMb.toString()
        ) {
            prefs.updateMapCacheMb(it.toInt())
            Backup.applyCacheLimit(it.toInt())
        }
        MLNavRow(
            title = "Svuota le mappe salvate",
            subtitle = "Occupano ${Backup.readable(cacheBytes)}",
            onClick = { askClear = true }
        )
    }
    Note("Le zone che guardi vengono salvate da sole e si vedono anche senza rete. Quando si supera il limite, le più vecchie vengono eliminate.")
    Spacer(Modifier.height(16.dp))

    MLGroup("Tracce salvate") {
        MLNavRow(
            title = "$tracks tracce",
            subtitle = "Occupano ${Backup.readable(tracksBytes)} sul telefono",
            onClick = {}
        )
    }

    if (askClear) {
        Confirm(
            "Svuotare le mappe salvate?",
            "Le mappe vengono scaricate di nuovo quando servono. Le tracce non vengono toccate.",
            "Svuota",
            onConfirm = {
                askClear = false
                Backup.clearMapCache(ctx)
                cacheBytes = Backup.mapCacheBytes(ctx)
            },
            onDismiss = { askClear = false }
        )
    }
}

// ---------------------------------------------------------------- Avanzate

@Composable
private fun AdvancedTab(prefs: AppPrefs) {
    val ctx = LocalContext.current
    var askDelete by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            try {
                val n = Backup.export(ctx, uri)
                Toast.makeText(ctx, "Copia salvata: $n tracce", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(ctx, "Copia non riuscita", Toast.LENGTH_LONG).show()
            }
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) restoreUri = uri
    }

    MLGroup("Copia di sicurezza") {
        MLNavRow(
            title = "Salva tutte le tracce",
            subtitle = "Crea un file zip con tracce e punti di interesse",
            onClick = { exportLauncher.launch("MLTracker-backup.zip") }
        )
        MLNavRow(
            title = "Ripristina da una copia",
            subtitle = "Aggiunge le tracce di un file zip salvato prima",
            onClick = { restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
        )
    }
    Spacer(Modifier.height(16.dp))

    MLGroup("Diagnostica") {
        MLNavRow(
            title = "Registro vista 3D",
            subtitle = "Dettagli tecnici per capire cosa non va; puoi copiarli e mandarmeli",
            onClick = { showLog = true }
        )
    }
    Spacer(Modifier.height(16.dp))

    MLGroup("Elimina") {
        MLNavRow(
            title = "Elimina tutte le tracce",
            subtitle = "Non si può annullare: fai prima una copia",
            onClick = { askDelete = true }
        )
    }

    if (showLog) {
        val logText = DiagLog.version.let { DiagLog.text() }
        AlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text("Registro vista 3D") },
            text = {
                androidx.compose.foundation.layout.Box(
                    Modifier.height(380.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                    Text(
                        if (logText.isEmpty()) "Vuoto: apri prima una traccia in Vista 3D." else logText,
                        fontSize = 10.sp, lineHeight = 13.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("MLTracker 3D", logText))
                    Toast.makeText(ctx, "Registro copiato", Toast.LENGTH_SHORT).show()
                }) { Text("Copia") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { DiagLog.clear() }) { Text("Cancella") }
                    TextButton(onClick = { showLog = false }) { Text("Chiudi") }
                }
            }
        )
    }

    if (askDelete) {
        Confirm(
            "Eliminare tutte le tracce?",
            "Tutte le tracce e i punti di interesse vengono cancellati dal telefono.",
            "Elimina tutto",
            onConfirm = {
                askDelete = false
                Backup.deleteAll(ctx)
                Toast.makeText(ctx, "Tracce eliminate", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { askDelete = false }
        )
    }
    restoreUri?.let { uri ->
        Confirm(
            "Ripristinare la copia?",
            "Le tracce nella copia vengono aggiunte; quelle già presenti con lo stesso identificativo vengono sostituite.",
            "Ripristina",
            onConfirm = {
                restoreUri = null
                try {
                    val n = Backup.restore(ctx, uri)
                    Toast.makeText(ctx, "Ripristinate $n tracce", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(ctx, "File non valido", Toast.LENGTH_LONG).show()
                }
            },
            onDismiss = { restoreUri = null }
        )
    }

    Spacer(Modifier.height(16.dp))
    val updScope = androidx.compose.runtime.rememberCoroutineScope()
    var updInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var checking by remember { mutableStateOf(false) }
    MLGroup("Aggiornamenti") {
        MLNavRow(
            title = "Controlla aggiornamenti",
            subtitle = if (checking) "Controllo in corso…" else "Versione installata: ${Updater.currentVersion(ctx)}",
            onClick = {
                if (!checking) {
                    checking = true
                    updScope.launch {
                        val r = withContext(Dispatchers.IO) { Updater.check(ctx) }
                        checking = false
                        if (r == null) Toast.makeText(ctx, "Sei già alla versione più recente", Toast.LENGTH_SHORT).show()
                        else updInfo = r
                    }
                }
            }
        )
        MLSwitchRow(
            "Controlla all'avvio",
            "Ti avvisa quando c'è una nuova versione",
            prefs.autoUpdate
        ) { prefs.updateAutoUpdate(it) }
    }
    updInfo?.let { UpdateDialog(it) { updInfo = null } }
    Spacer(Modifier.height(16.dp))
    MLGroup("Informazioni") {
        val v = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Exception) { "" }
        androidx.compose.material3.ListItem(
            headlineContent = { Text("MLTracker") },
            supportingContent = { Text("Versione $v") },
            colors = androidx.compose.material3.ListItemDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        )
    }
    Note(
        "Le tracce restano sul telefono e non vengono inviate a nessun server. " +
            "Le mappe vengono scaricate da OpenStreetMap, OpenTopoMap, CARTO ed Esri."
    )
}
