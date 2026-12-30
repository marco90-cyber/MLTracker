package com.marco.mltracker

import android.content.Context
import android.net.Uri
import org.osmdroid.config.Configuration
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Copia di sicurezza di tutte le tracce in un file zip, e ripristino. Anche gestione dello spazio dei dati. */
object Backup {
    private fun tracksDir(ctx: Context) = File(ctx.filesDir, "tracks")

    /** Scrive tutte le tracce nello zip; restituisce quante. */
    fun export(ctx: Context, uri: Uri): Int {
        TrackStore.get(ctx).closeWriter()
        var n = 0
        ctx.contentResolver.openOutputStream(uri)?.use { raw ->
            ZipOutputStream(raw.buffered()).use { zip ->
                val files = tracksDir(ctx).listFiles { f -> f.isFile && (f.name.endsWith(".csv") || f.name.endsWith(".json")) }
                    ?: emptyArray()
                for (f in files) {
                    zip.putNextEntry(ZipEntry(f.name))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    if (f.name.endsWith(".csv")) n++
                }
            }
        }
        return n
    }

    /** Ripristina dallo zip (le tracce con lo stesso id vengono sostituite); restituisce quante. */
    fun restore(ctx: Context, uri: Uri): Int {
        val dir = tracksDir(ctx).also { it.mkdirs() }
        var n = 0
        ctx.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val name = File(e.name).name
                    val ok = !e.isDirectory && Regex("[0-9]+\\.(csv|json)").matches(name)
                    if (ok) {
                        File(dir, name).outputStream().use { zip.copyTo(it) }
                        if (name.endsWith(".csv")) n++
                    }
                    zip.closeEntry()
                }
            }
        }
        return n
    }

    fun deleteAll(ctx: Context) {
        val store = TrackStore.get(ctx)
        val recording = RecState.state.value.trackId // quella in corso non si tocca
        for (t in store.list()) if (t.id != recording) store.delete(t.id)
    }

    fun tracksBytes(ctx: Context): Long = sizeOf(tracksDir(ctx))

    fun mapCacheBytes(ctx: Context): Long = sizeOf(File(ctx.filesDir, "osmdroid"))

    fun clearMapCache(ctx: Context) {
        try {
            org.osmdroid.tileprovider.modules.SqlTileWriter().purgeCache()
        } catch (_: Throwable) {
            // se non si può svuotare la cache con osmdroid, non tocchiamo i file
        }
    }

    /** Applica il limite della cache delle mappe (in MB). */
    fun applyCacheLimit(mb: Int) {
        val c = Configuration.getInstance()
        c.tileFileSystemCacheMaxBytes = mb * 1024L * 1024L
        c.tileFileSystemCacheTrimBytes = (mb * 0.9).toLong() * 1024L * 1024L
    }

    fun sizeOf(f: File): Long =
        if (f.isFile) f.length() else (f.listFiles()?.sumOf { sizeOf(it) } ?: 0L)

    fun readable(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.getDefault(), "%.0f KB", bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> String.format(java.util.Locale.getDefault(), "%.1f MB", bytes / 1048576.0)
        else -> String.format(java.util.Locale.getDefault(), "%.2f GB", bytes / 1073741824.0)
    }
}
