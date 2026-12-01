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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
    BackHandler(enabled = detailId == null && tab != 0) { tab = 0 }

    if (!prefs.onboarded) {
        WelcomeScreen(prefs)
        return
    }

    Column(Modifier.fillMaxSize()) {
        val showBar = detailId == null
        Box(
            Modifier.weight(1f).fillMaxSize().then(
                if (showBar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier
            )
        ) {
            val d = detailId
            if (d != null) {
                DetailScreen(
                    id = d, prefs = prefs, store = store,
                    onBack = { detailId = null },
                    onChanged = { listVersion++ }
                )
            } else when (tab) {
                0 -> RecordScreen(prefs, store)
                1 -> TracksScreen(
                    prefs = prefs, store = store, listVersion = listVersion,
                    onChanged = { listVersion++ },
                    onOpen = { detailId = it }
                )
                else -> SettingsScreen(prefs)
            }
        }
        if (showBar) {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Place, contentDescription = null) },
                    label = { Text(if (snap.status == RecStatus.IDLE) "Registra" else "In corso") }
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1; listVersion++ },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    label = { Text("Tracce") }
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Impostazioni") }
                )
            }
        }
    }
}
