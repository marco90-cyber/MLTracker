package com.marco.mltracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.DateFormat
import java.util.Date

/**
 * Le tracce stanno sul telefono, in files/tracks:
 *  - <id>.csv  una riga per punto: t,lat,lon,alt,speed,acc,seg
 *  - <id>.json nome e punti di interesse
 */
class TrackStore private constructor(private val ctx: Context) {

    private val dir = File(ctx.filesDir, "tracks").also { it.mkdirs() }
    /** Numeri già calcolati di ogni traccia, per non rileggere tutti i punti a ogni apertura dell'elenco. */
    private val sumDir = File(ctx.cacheDir, "summaries").also { it.mkdirs() }
    private var writer: BufferedWriter? = null
    private var writerId = -1L

    private fun csv(id: Long) = File(dir, "$id.csv")
    private fun meta(id: Long) = File(dir, "$id.json")

    @Synchronized
    fun create(name: String? = null, id: Long = System.currentTimeMillis()): Long {
        var useId = id
        while (csv(useId).exists() || meta(useId).exists()) useId++
        csv(useId).createNewFile()
        writeMeta(useId, name ?: defaultName(useId), emptyList())
        return useId
    }

    /** Crea una traccia nuova già con i suoi punti e punti di interesse (per l'editor). */
    @Synchronized
    fun createWith(name: String, points: List<TrackPoint>, pois: List<Poi>): Long {
        val id = create(name, points.firstOrNull { it.t > 0 }?.t ?: System.currentTimeMillis())
        writeAll(id, points)
        writeMeta(id, name, pois)
        return id
    }

    fun defaultName(t: Long): String {
        val p = AppPrefs.get(ctx)
        val prefix = p.namePrefix.trim().ifEmpty { "Traccia" }
        return when (p.nameMode) {
            "date" -> prefix + " " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t))
            "custom" -> prefix
            else -> prefix + " " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))
        }
    }

    // ---------- scrittura durante la registrazione ----------

    @Synchronized
    fun append(id: Long, p: TrackPoint) {
        if (writerId != id) {
            writer?.close()
            writer = BufferedWriter(FileWriter(csv(id), true))
            writerId = id
        }
        val w = writer ?: return
        w.write("${p.t},${p.lat},${p.lon},${p.alt},${p.speed},${p.acc},${p.seg}")
        w.newLine()
        w.flush()
    }

    fun exists(id: Long) = csv(id).exists()

    @Synchronized
    fun closeWriter() {
        writer?.close()
        writer = null
        writerId = -1
    }

    /** Sostituisce tutti i punti (per importazione). */
    @Synchronized
    fun writeAll(id: Long, points: List<TrackPoint>) {
        if (writerId == id) closeWriter()
        BufferedWriter(FileWriter(csv(id), false)).use { w ->
            for (p in points) {
                w.write("${p.t},${p.lat},${p.lon},${p.alt},${p.speed},${p.acc},${p.seg}")
                w.newLine()
            }
        }
    }

    // ---------- lettura ----------

    @Synchronized
    fun points(id: Long): List<TrackPoint> {
        val f = csv(id)
        if (!f.exists()) return emptyList()
        val out = ArrayList<TrackPoint>()
        f.forEachLine { line ->
            val s = line.split(",")
            if (s.size >= 6) {
                try {
                    out.add(
                        TrackPoint(
                            t = s[0].toLong(), lat = s[1].toDouble(), lon = s[2].toDouble(),
                            alt = s[3].toDouble(), speed = s[4].toFloat(), acc = s[5].toFloat(),
                            seg = if (s.size > 6) s[6].toInt() else 0
                        )
                    )
                } catch (_: Exception) {
                    // riga rovinata (es. telefono spento mentre scriveva): la saltiamo
                }
            }
        }
        return out
    }

    @Synchronized
    fun name(id: Long): String = readMeta(id).first

    @Synchronized
    fun pois(id: Long): List<Poi> = readMeta(id).second

    fun load(id: Long): Track {
        val m = readMeta(id)
        return Track(id, m.first, points(id), m.second)
    }

    private fun readMeta(id: Long): Pair<String, List<Poi>> {
        val f = meta(id)
        if (!f.exists()) return defaultName(id) to emptyList()
        return try {
            val o = JSONObject(f.readText())
            val arr = o.optJSONArray("pois") ?: JSONArray()
            val list = (0 until arr.length()).map {
                val p = arr.getJSONObject(it)
                Poi(p.optLong("t"), p.getDouble("lat"), p.getDouble("lon"), p.optString("name"))
            }
            o.optString("name", defaultName(id)) to list
        } catch (_: Exception) {
            defaultName(id) to emptyList()
        }
    }

    private fun writeMeta(id: Long, name: String, pois: List<Poi>) {
        val o = JSONObject()
        o.put("name", name)
        val arr = JSONArray()
        for (p in pois) {
            arr.put(JSONObject().put("t", p.t).put("lat", p.lat).put("lon", p.lon).put("name", p.name))
        }
        o.put("pois", arr)
        meta(id).writeText(o.toString())
    }

    @Synchronized
    fun rename(id: Long, name: String) {
        writeMeta(id, name.ifBlank { defaultName(id) }, pois(id))
    }

    @Synchronized
    fun addPoi(id: Long, poi: Poi) {
        writeMeta(id, name(id), pois(id) + poi)
    }

    @Synchronized
    fun setPois(id: Long, pois: List<Poi>) {
        writeMeta(id, name(id), pois)
    }

    @Synchronized
    fun removePoi(id: Long, index: Int) {
        val l = pois(id).toMutableList()
        if (index in l.indices) {
            l.removeAt(index)
            writeMeta(id, name(id), l)
        }
    }

    @Synchronized
    fun delete(id: Long) {
        if (writerId == id) closeWriter()
        csv(id).delete()
        meta(id).delete()
        File(sumDir, "$id.txt").delete()
    }

    /** Elenco di tutte le tracce, dalla più recente. Lento solo la prima volta: poi usa i numeri salvati. */
    fun list(): List<TrackInfo> {
        val ids = dir.listFiles { f -> f.extension == "csv" }
            ?.mapNotNull { it.nameWithoutExtension.toLongOrNull() } ?: emptyList()
        return ids.map { info(it) }.sortedByDescending { it.startedAt }
    }

    private fun info(id: Long): TrackInfo {
        val f = csv(id)
        // se il file cambia (registrazione, editor, ripristino) i numeri si rifanno
        val stamp = "2|${f.length()}|${f.lastModified()}"
        val cache = File(sumDir, "$id.txt")
        readInfo(id, cache, stamp)?.let { return it }
        val pts = points(id)
        val st = Stats.compute(pts)
        val i = TrackInfo(
            id = id,
            name = name(id),
            startedAt = pts.firstOrNull()?.t?.takeIf { it > 0 } ?: id,
            distanceM = st.distanceM,
            durationMs = st.durationMs,
            points = pts.size,
            movingMs = st.movingMs,
            ascent = st.ascent,
            maxSpeed = st.maxSpeed,
            maxAlt = st.maxAlt,
            hasTime = st.hasTime,
            bestKmMs = Stats.bestSplitMs(pts, 1000.0),
            bestMiMs = Stats.bestSplitMs(pts, 1609.344),
            shape = Stats.shape(pts).toList()
        )
        try {
            cache.writeText(
                listOf(
                    stamp, i.startedAt, i.distanceM, i.durationMs, i.points, i.movingMs, i.ascent, i.maxSpeed,
                    i.maxAlt, i.hasTime, i.bestKmMs, i.bestMiMs, i.shape.joinToString(" ")
                ).joinToString("\n")
            )
        } catch (_: Exception) {}
        return i
    }

    private fun readInfo(id: Long, cache: File, stamp: String): TrackInfo? = try {
        val l = if (cache.exists()) cache.readText().split("\n") else emptyList()
        if (l.size != 13 || l[0] != stamp) null
        else TrackInfo(
            id = id, name = name(id), startedAt = l[1].toLong(), distanceM = l[2].toDouble(),
            durationMs = l[3].toLong(), points = l[4].toInt(), movingMs = l[5].toLong(),
            ascent = l[6].toDouble(), maxSpeed = l[7].toDouble(), maxAlt = l[8].toDouble(),
            hasTime = l[9].toBoolean(), bestKmMs = l[10].toLong(), bestMiMs = l[11].toLong(),
            shape = if (l[12].isBlank()) emptyList() else l[12].split(" ").map { it.toFloat() }
        )
    } catch (_: Exception) {
        null
    }

    companion object {
        @Volatile private var instance: TrackStore? = null
        fun get(ctx: Context): TrackStore =
            instance ?: synchronized(this) {
                instance ?: TrackStore(ctx.applicationContext).also { instance = it }
            }
    }
}
