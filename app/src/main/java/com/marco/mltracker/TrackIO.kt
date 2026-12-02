package com.marco.mltracker

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlSerializer
import java.io.InputStream
import java.io.OutputStream
import java.io.StringWriter
import java.time.Instant
import java.time.OffsetDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Risultato di una importazione. */
data class Imported(val name: String?, val points: List<TrackPoint>, val pois: List<Poi>)

/** Importazione ed esportazione in GPX, KML e KMZ. */
object TrackIO {

    // ---------------------------------------------------------------- esportazione

    private fun iso(t: Long): String = Instant.ofEpochMilli(t).toString()

    private fun XmlSerializer.text(tag: String, value: String, ns: String? = null) {
        startTag(ns, tag); text(value); endTag(ns, tag)
    }

    private fun segments(points: List<TrackPoint>): List<List<TrackPoint>> {
        val out = ArrayList<List<TrackPoint>>()
        var cur = ArrayList<TrackPoint>()
        var seg = points.firstOrNull()?.seg ?: 0
        for (p in points) {
            if (p.seg != seg) { if (cur.isNotEmpty()) out.add(cur); cur = ArrayList(); seg = p.seg }
            cur.add(p)
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    fun writeGpx(track: Track, out: OutputStream, extended: Boolean = false) {
        val s = Xml.newSerializer()
        s.setOutput(out, "UTF-8")
        s.startDocument("UTF-8", true)
        s.setFeature("http://xmlpull.org/v1/doc/features.html#indent-output", true)
        s.startTag(null, "gpx")
        s.attribute(null, "version", "1.1")
        s.attribute(null, "creator", "MLTracker")
        s.attribute(null, "xmlns", "http://www.topografix.com/GPX/1/1")
        for (p in track.pois) {
            s.startTag(null, "wpt")
            s.attribute(null, "lat", p.lat.toString())
            s.attribute(null, "lon", p.lon.toString())
            if (p.t > 0) s.text("time", iso(p.t))
            s.text("name", p.name)
            s.endTag(null, "wpt")
        }
        s.startTag(null, "trk")
        s.text("name", track.name)
        for (seg in segments(track.points)) {
            s.startTag(null, "trkseg")
            for (p in seg) {
                s.startTag(null, "trkpt")
                s.attribute(null, "lat", p.lat.toString())
                s.attribute(null, "lon", p.lon.toString())
                if (!p.alt.isNaN()) s.text("ele", String.format(java.util.Locale.US, "%.1f", p.alt))
                if (p.t > 0) s.text("time", iso(p.t))
                if (extended && (p.speed >= 0 || p.acc >= 0)) {
                    s.startTag(null, "extensions")
                    if (p.speed >= 0) s.text("speed", String.format(java.util.Locale.US, "%.2f", p.speed))
                    if (p.acc >= 0) s.text("hdop", String.format(java.util.Locale.US, "%.1f", p.acc))
                    s.endTag(null, "extensions")
                }
                s.endTag(null, "trkpt")
            }
            s.endTag(null, "trkseg")
        }
        s.endTag(null, "trk")
        s.endTag(null, "gpx")
        s.endDocument()
        s.flush()
    }

    fun kmlString(track: Track): String {
        val w = StringWriter()
        val s = Xml.newSerializer()
        s.setOutput(w)
        s.startDocument("UTF-8", true)
        s.setFeature("http://xmlpull.org/v1/doc/features.html#indent-output", true)
        s.startTag(null, "kml")
        s.attribute(null, "xmlns", "http://www.opengis.net/kml/2.2")
        s.attribute(null, "xmlns:gx", "http://www.google.com/kml/ext/2.2")
        s.startTag(null, "Document")
        s.text("name", track.name)
        for (p in track.pois) {
            s.startTag(null, "Placemark")
            s.text("name", p.name)
            s.startTag(null, "Point")
            s.text("coordinates", "${p.lon},${p.lat},0")
            s.endTag(null, "Point")
            s.endTag(null, "Placemark")
        }
        for ((i, seg) in segments(track.points).withIndex()) {
            s.startTag(null, "Placemark")
            s.text("name", if (i == 0) track.name else "${track.name} (${i + 1})")
            s.startTag(null, "gx:Track")
            for (p in seg) if (p.t > 0) s.text("when", iso(p.t))
            for (p in seg) {
                val alt = if (p.alt.isNaN()) 0.0 else p.alt
                s.text("gx:coord", "${p.lon} ${p.lat} $alt")
            }
            s.endTag(null, "gx:Track")
            s.endTag(null, "Placemark")
        }
        s.endTag(null, "Document")
        s.endTag(null, "kml")
        s.endDocument()
        s.flush()
        return w.toString()
    }

    fun writeKml(track: Track, out: OutputStream) {
        out.write(kmlString(track).toByteArray(Charsets.UTF_8))
        out.flush()
    }

    fun writeKmz(track: Track, out: OutputStream) {
        val z = ZipOutputStream(out)
        z.putNextEntry(ZipEntry("doc.kml"))
        z.write(kmlString(track).toByteArray(Charsets.UTF_8))
        z.closeEntry()
        z.finish()
        z.flush()
    }

    // ---------------------------------------------------------------- importazione

    private fun parseTime(s: String): Long = try {
        OffsetDateTime.parse(s.trim()).toInstant().toEpochMilli()
    } catch (_: Exception) {
        try { Instant.parse(s.trim()).toEpochMilli() } catch (_: Exception) { 0L }
    }

    private fun local(name: String?): String = (name ?: "").substringAfter(':')

    /** Legge GPX, KML o KMZ: il tipo si riconosce dal contenuto. */
    fun read(input: InputStream): Imported {
        val bytes = input.readBytes()
        // KMZ = file zip (inizia con "PK")
        if (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            ZipInputStream(bytes.inputStream()).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    if (e.name.endsWith(".kml", ignoreCase = true)) return readXml(z.readBytes().inputStream())
                    e = z.nextEntry
                }
            }
            throw IllegalArgumentException("Il KMZ non contiene un file KML")
        }
        return readXml(bytes.inputStream())
    }

    private fun readXml(input: InputStream): Imported {
        val parser = Xml.newPullParser()
        parser.setInput(input, null)
        val points = ArrayList<TrackPoint>()
        val pois = ArrayList<Poi>()
        var title: String? = null
        var seg = 0

        // GPX
        var inTrkpt = false
        var inWpt = false
        var lat = 0.0
        var lon = 0.0
        var ele = Double.NaN
        var time = 0L
        var wptName = ""

        // KML
        var inPlacemark = false
        var placemarkName = ""
        var inPoint = false
        var inLine = false
        var inGxTrack = false
        val whens = ArrayList<Long>()
        val coords = ArrayList<DoubleArray>()

        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (local(parser.name)) {
                        "trkseg" -> seg++
                        "trkpt" -> {
                            inTrkpt = true
                            lat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                            lon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                            ele = Double.NaN; time = 0L
                        }
                        "wpt" -> {
                            inWpt = true
                            lat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                            lon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                            time = 0L; wptName = ""
                        }
                        "ele" -> if (inTrkpt) ele = parser.nextText().toDoubleOrNull() ?: Double.NaN
                        "time" -> if (inTrkpt || inWpt) time = parseTime(parser.nextText())
                        "name" -> {
                            val n = parser.nextText().trim()
                            when {
                                inWpt -> wptName = n
                                inPlacemark -> placemarkName = n
                                title == null && n.isNotEmpty() -> title = n
                            }
                        }
                        "Placemark" -> { inPlacemark = true; placemarkName = ""; inPoint = false; inLine = false }
                        "Point" -> if (inPlacemark) inPoint = true
                        "LineString" -> if (inPlacemark) inLine = true
                        "Track" -> if (inPlacemark) { inGxTrack = true; whens.clear(); coords.clear() }
                        "when" -> if (inGxTrack) whens.add(parseTime(parser.nextText()))
                        "coord" -> if (inGxTrack) {
                            val v = parser.nextText().trim().split(Regex("\\s+")).mapNotNull { it.toDoubleOrNull() }
                            if (v.size >= 2) coords.add(doubleArrayOf(v[0], v[1], v.getOrElse(2) { Double.NaN }))
                        }
                        "coordinates" -> if (inPlacemark) {
                            val txt = parser.nextText().trim()
                            val list = txt.split(Regex("\\s+")).mapNotNull { c ->
                                val v = c.split(",").mapNotNull { it.toDoubleOrNull() }
                                if (v.size >= 2) doubleArrayOf(v[0], v[1], v.getOrElse(2) { Double.NaN }) else null
                            }
                            if (inPoint && list.isNotEmpty()) {
                                pois.add(Poi(0, list[0][1], list[0][0], placemarkName))
                            } else if (inLine) {
                                seg++
                                for (c in list) {
                                    points.add(TrackPoint(0, c[1], c[0], c[2], -1f, -1f, seg))
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (local(parser.name)) {
                        "trkpt" -> {
                            if (inTrkpt) points.add(TrackPoint(time, lat, lon, ele, -1f, -1f, seg))
                            inTrkpt = false
                        }
                        "wpt" -> {
                            if (inWpt) pois.add(Poi(time, lat, lon, wptName))
                            inWpt = false
                        }
                        "Placemark" -> { inPlacemark = false; inPoint = false; inLine = false }
                        "Point" -> inPoint = false
                        "LineString" -> inLine = false
                        "Track" -> if (inGxTrack) {
                            seg++
                            for ((i, c) in coords.withIndex()) {
                                val t = whens.getOrElse(i) { 0L }
                                points.add(TrackPoint(t, c[1], c[0], c[2].let { a -> if (a == 0.0) Double.NaN else a }, -1f, -1f, seg))
                            }
                            inGxTrack = false
                        }
                    }
                }
            }
            ev = parser.next()
        }
        if (points.isEmpty() && pois.isEmpty()) throw IllegalArgumentException("Nessuna traccia nel file")
        return Imported(title, withSpeeds(points), pois)
    }

    /** Dopo l'importazione calcola la velocità dai tempi e dalla distanza. */
    private fun withSpeeds(points: List<TrackPoint>): List<TrackPoint> {
        if (points.isEmpty()) return points
        val out = ArrayList<TrackPoint>(points.size)
        for (i in points.indices) {
            val p = points[i]
            var v = -1f
            if (i > 0) {
                val a = points[i - 1]
                if (a.seg == p.seg && a.t > 0 && p.t > a.t) {
                    v = (Stats.distance(a, p) / ((p.t - a.t) / 1000.0)).toFloat()
                }
            }
            out.add(p.copy(speed = v))
        }
        return out
    }
}
