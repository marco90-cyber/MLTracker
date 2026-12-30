package com.marco.mltracker

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** File GPX/KML/KMZ aperto da un'altra app: lo importiamo. */
    private var incoming by mutableStateOf<android.net.Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        initOsmdroid(this)
        incoming = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data
        setContent {
            MLTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    MLTrackerApp(incoming) { incoming = null }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) incoming = intent.data
    }
}

@Composable
private fun MLTrackerApp(incoming: android.net.Uri?, onIncomingHandled: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { AppPrefs.get(ctx) }
    val store = remember { TrackStore.get(ctx) }
    val scope = rememberCoroutineScope()
    val snap by RecState.state.collectAsState()

    var tab by remember { mutableIntStateOf(0) }
    var detailId by remember { mutableStateOf<Long?>(null) }
    var listVersion by remember { mutableIntStateOf(0) }

    var summaryFrom by remember { mutableIntStateOf(0) }
    val tracksUi = remember { TracksUi() }

    // se Android aveva chiuso l'app durante una registrazione, si continua la stessa traccia
    LaunchedEffect(Unit) {
        val ses = RecSession.load(ctx)
        val allowed = androidx.core.content.ContextCompat.checkSelfPermission(
            ctx, android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (ses != null && allowed && RecState.state.value.status == RecStatus.IDLE && store.exists(ses.trackId)) {
            try {
                RecordingService.send(ctx, RecordingService.ACTION_RECOVER)
                Toast.makeText(
                    ctx,
                    if (ses.paused || ses.stale) "Registrazione ritrovata: è in pausa" else "Registrazione ripresa da dove si era interrotta",
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: Exception) {}
        }
    }

    // file ricevuto da un'altra app
    LaunchedEffect(incoming) {
        if (incoming != null) {
            val id = importUri(ctx, store, incoming)
            if (id != null) {
                listVersion++
                tab = 1
                detailId = id
                Toast.makeText(ctx, "Traccia importata", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(ctx, "Non riesco a leggere questo file", Toast.LENGTH_LONG).show()
            }
            onIncomingHandled()
        }
    }

    // schermo acceso mentre guardo la schermata Registra
    val activity = ctx as? ComponentActivity
    val keepOn = prefs.keepScreenOn && tab == 0 && detailId == null
    DisposableEffect(keepOn) {
        if (keepOn) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    BackHandler(enabled = detailId != null) { detailId = null }
    BackHandler(enabled = detailId == null && tab != 0) { tab = if (tab == 3) summaryFrom else 0 }

    if (!prefs.onboarded) {
        WelcomeScreen(prefs)
        return
    }
    UpdateHost(prefs)

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // il trascinamento dal bordo è tolto: sulla mappa darebbe fastidio, si apre dal tasto menu
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    "MLTracker",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp)
                )
                NavigationDrawerItem(
                    label = { Text(if (snap.status == RecStatus.IDLE) "Registra" else "Registrazione in corso") },
                    icon = { Icon(Icons.Filled.Place, contentDescription = null) },
                    selected = tab == 0 && detailId == null,
                    onClick = { tab = 0; detailId = null; scope.launch { drawerState.close() } },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Tracce") },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    selected = tab == 1 && detailId == null,
                    onClick = { tab = 1; detailId = null; listVersion++; scope.launch { drawerState.close() } },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Riepilogo") },
                    icon = { GlyphIcon(Glyph.STATS) },
                    selected = tab == 3 && detailId == null,
                    onClick = { summaryFrom = 0; tab = 3; detailId = null; listVersion++; scope.launch { drawerState.close() } },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                NavigationDrawerItem(
                    label = { Text("Impostazioni") },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    selected = tab == 2 && detailId == null,
                    onClick = { tab = 2; detailId = null; scope.launch { drawerState.close() } },
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            val d = detailId
            if (d != null) {
                DetailScreen(
                    id = d, prefs = prefs, store = store,
                    onBack = { detailId = null },
                    onChanged = { listVersion++ },
                    onFollow = { detailId = null; tab = 0 }
                )
            } else when (tab) {
                0 -> RecordScreen(
                    prefs, store,
                    onMenu = { scope.launch { drawerState.open() } },
                    onTracks = { tab = 1; listVersion++ },
                    onSettings = { tab = 2 }
                )
                1 -> TracksScreen(
                    prefs = prefs, store = store, ui = tracksUi, listVersion = listVersion,
                    onBack = { tab = 0 },
                    onChanged = { listVersion++ },
                    onSummary = { summaryFrom = 1; tab = 3 },
                    onOpen = { detailId = it }
                )
                3 -> SummaryScreen(
                    prefs = prefs, store = store, listVersion = listVersion,
                    onBack = { tab = summaryFrom },
                    onOpen = { detailId = it }
                )
                else -> SettingsScreen(prefs, onBack = { tab = 0 })
            }
        }
    }
}
