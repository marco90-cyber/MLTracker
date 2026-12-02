package com.marco.mltracker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val version: String, val url: String, val size: Long)

/** Aggiornamenti dalle Release di GitHub del repo. */
object Updater {
    private const val API = "https://api.github.com/repos/marco90-cyber/MLTracker/releases/latest"

    fun currentVersion(ctx: Context): String =
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0" } catch (_: Exception) { "0" }

    private fun parts(v: String) = v.trim().removePrefix("v").split('.').map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }

    fun isNewer(remote: String, local: String): Boolean {
        val a = parts(remote)
        val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Restituisce l'aggiornamento se c'è una versione più nuova, altrimenti null (anche se manca la rete). */
    fun check(ctx: Context): UpdateInfo? {
        return try {
            val c = URL(API).openConnection() as HttpURLConnection
            c.connectTimeout = 10000
            c.readTimeout = 10000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "MLTracker")
            if (c.responseCode != 200) return null
            val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val tag = json.optString("tag_name")
            val assets = json.optJSONArray("assets") ?: return null
            var url = ""
            var size = 0L
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith(".apk")) {
                    url = a.optString("browser_download_url")
                    size = a.optLong("size")
                    break
                }
            }
            if (tag.isEmpty() || url.isEmpty()) null
            else if (isNewer(tag, currentVersion(ctx))) UpdateInfo(tag.removePrefix("v"), url, size)
            else null
        } catch (_: Exception) {
            null
        }
    }

    /** Scarica l'APK nella cache; progress va da 0 a 1. */
    fun download(ctx: Context, info: UpdateInfo, progress: (Float) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates").also { it.mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "MLTracker-${info.version}.apk")
        val c = URL(info.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "MLTracker")
        val total = if (c.contentLengthLong > 0) c.contentLengthLong else info.size
        c.inputStream.use { input ->
            out.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    done += n
                    if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                }
            }
        }
        return out
    }

    /** Apre l'installazione; se manca il permesso "installa app sconosciute" apre prima quella schermata. */
    fun install(ctx: Context, apk: File) {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(ctx, "Consenti a MLTracker di installare app, poi torna e riprova", Toast.LENGTH_LONG).show()
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** Finestra con la nuova versione: scarica e installa. */
@Composable
fun UpdateDialog(info: UpdateInfo, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Aggiornamento disponibile") },
        text = {
            Column {
                Text("MLTracker ${info.version} (hai la ${Updater.currentVersion(ctx)}).")
                if (info.size > 0) Text("Dimensione: ${Backup.readable(info.size)}")
                if (busy) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(progress = { progress })
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val f = withContext(Dispatchers.IO) { Updater.download(ctx, info) { progress = it } }
                        Updater.install(ctx, f)
                        onClose()
                    } catch (_: Exception) {
                        busy = false
                        Toast.makeText(ctx, "Download non riuscito", Toast.LENGTH_LONG).show()
                    }
                }
            }) { Text(if (busy) "Scarico…" else "Scarica e installa") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Più tardi") } }
    )
}

/** Controllo automatico all'avvio (se attivo nelle impostazioni). */
@Composable
fun UpdateHost(prefs: AppPrefs) {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        if (prefs.autoUpdate) info = withContext(Dispatchers.IO) { Updater.check(ctx) }
    }
    info?.let { UpdateDialog(it) { info = null } }
}
