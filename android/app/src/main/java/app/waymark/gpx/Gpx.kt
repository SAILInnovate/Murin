package app.waymark.gpx

import app.waymark.geo.LatLon
import java.io.InputStream
import java.time.Instant
import java.time.OffsetDateTime
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

data class GpxPoint(val pos: LatLon, val ele: Double? = null, val timeMs: Long? = null)
data class GpxTrack(val name: String?, val segments: List<List<GpxPoint>>)
data class GpxRoute(val name: String?, val points: List<GpxPoint>)
data class GpxWaypoint(val name: String?, val point: GpxPoint, val desc: String? = null, val sym: String? = null)
data class GpxFile(val name: String?, val tracks: List<GpxTrack>, val routes: List<GpxRoute>, val waypoints: List<GpxWaypoint>) {
    /** Every line in the file in order: routes first (they are what you planned), then tracks. */
    fun allLines(): List<Pair<String?, List<GpxPoint>>> =
        routes.map { it.name to it.points } + tracks.map { t -> t.name to t.segments.flatten() }
}

object GpxWriter {
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** A GPX 1.1 file with one `<trk>`. Routes are written as tracks too, because that is what other apps follow best. */
    fun write(name: String, points: List<GpxPoint>, description: String? = null, creator: String = "Murin"): String {
        val sb = StringBuilder(points.size * 90 + 600)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"").append(esc(creator)).append("\" xmlns=\"http://www.topografix.com/GPX/1/1\" ")
            .append("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
            .append("xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")
        sb.append("  <metadata><name>").append(esc(name)).append("</name>")
        points.firstOrNull { it.timeMs != null }?.let { sb.append("<time>").append(Instant.ofEpochMilli(it.timeMs!!)).append("</time>") }
        sb.append("</metadata>\n  <trk>\n    <name>").append(esc(name)).append("</name>\n")
        if (!description.isNullOrBlank()) sb.append("    <desc>").append(esc(description)).append("</desc>\n")
        sb.append("    <trkseg>\n")
        for (p in points) {
            sb.append("      <trkpt lat=\"").append("%.7f".format(java.util.Locale.ROOT, p.pos.lat)).append("\" lon=\"")
                .append("%.7f".format(java.util.Locale.ROOT, p.pos.lon)).append("\">")
            p.ele?.let { sb.append("<ele>").append("%.1f".format(java.util.Locale.ROOT, it)).append("</ele>") }
            p.timeMs?.let { sb.append("<time>").append(Instant.ofEpochMilli(it)).append("</time>") }
            sb.append("</trkpt>\n")
        }
        sb.append("    </trkseg>\n  </trk>\n</gpx>\n")
        return sb.toString()
    }

    /** A GPX 1.1 file holding only waypoints, e.g. a set of saved pins. */
    fun writeWaypoints(name: String, wpts: List<GpxWaypoint>, creator: String = "Murin"): String {
        val sb = StringBuilder(wpts.size * 200 + 400)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"").append(esc(creator)).append("\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        sb.append("  <metadata><name>").append(esc(name)).append("</name></metadata>\n")
        for (w in wpts) {
            sb.append("  <wpt lat=\"").append("%.7f".format(java.util.Locale.ROOT, w.point.pos.lat)).append("\" lon=\"")
                .append("%.7f".format(java.util.Locale.ROOT, w.point.pos.lon)).append("\">")
            w.point.ele?.let { sb.append("<ele>").append("%.1f".format(java.util.Locale.ROOT, it)).append("</ele>") }
            w.point.timeMs?.let { sb.append("<time>").append(Instant.ofEpochMilli(it)).append("</time>") }
            sb.append("<name>").append(esc(w.name ?: "Waypoint")).append("</name>")
            if (!w.desc.isNullOrBlank()) sb.append("<desc>").append(esc(w.desc)).append("</desc>")
            if (!w.sym.isNullOrBlank()) sb.append("<sym>").append(esc(w.sym)).append("</sym>")
            sb.append("</wpt>\n")
        }
        sb.append("</gpx>\n")
        return sb.toString()
    }
}

object GpxParser {
    fun parse(input: InputStream): GpxFile {
        val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = false }
        // GPX from the wild: refuse external entities / DTDs so a hostile file can't read local files
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        val h = Handler()
        factory.newSAXParser().parse(InputSource(input), h)
        return h.result()
    }

    fun parseTime(s: String): Long? = runCatching { Instant.parse(s.trim()).toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(s.trim()).toInstant().toEpochMilli() }.getOrNull()

    private class Handler : DefaultHandler() {
        private val text = StringBuilder()
        private val path = ArrayList<String>()
        private var fileName: String? = null
        private val tracks = ArrayList<GpxTrack>(); private val routes = ArrayList<GpxRoute>(); private val wpts = ArrayList<GpxWaypoint>()
        private var trkName: String? = null; private var segs = ArrayList<List<GpxPoint>>(); private var seg = ArrayList<GpxPoint>()
        private var rteName: String? = null; private var rte = ArrayList<GpxPoint>()
        private var wptName: String? = null; private var wptDesc: String? = null; private var wptSym: String? = null
        private var lat = Double.NaN; private var lon = Double.NaN; private var ele: Double? = null; private var time: Long? = null

        fun result() = GpxFile(fileName, tracks, routes, wpts)

        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
            val n = qName.substringAfter(':')
            path.add(n); text.setLength(0)
            when (n) {
                "trk" -> { trkName = null; segs = ArrayList() }
                "trkseg" -> seg = ArrayList()
                "rte" -> { rteName = null; rte = ArrayList() }
                "wpt" -> { wptName = null; wptDesc = null; wptSym = null }
            }
            if (n == "trkpt" || n == "rtept" || n == "wpt") {
                lat = a.getValue("lat")?.toDoubleOrNull() ?: Double.NaN
                lon = a.getValue("lon")?.toDoubleOrNull() ?: Double.NaN
                ele = null; time = null
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) { text.append(ch, start, length) }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            val n = qName.substringAfter(':')
            val t = text.toString().trim()
            val parent = path.getOrNull(path.size - 2)
            when (n) {
                "name" -> when (parent) {
                    "metadata", "gpx" -> if (fileName == null) fileName = t
                    "trk" -> trkName = t
                    "rte" -> rteName = t
                    "wpt" -> wptName = t
                }
                "desc" -> if (parent == "wpt") wptDesc = t.ifBlank { null }
                "cmt" -> if (parent == "wpt" && wptDesc == null) wptDesc = t.ifBlank { null }
                "sym" -> if (parent == "wpt") wptSym = t.ifBlank { null }
                "ele" -> ele = t.toDoubleOrNull()
                "time" -> if (parent == "trkpt" || parent == "rtept" || parent == "wpt") time = parseTime(t)
                "trkpt" -> if (!lat.isNaN() && !lon.isNaN()) seg.add(GpxPoint(LatLon(lat, lon), ele, time))
                "rtept" -> if (!lat.isNaN() && !lon.isNaN()) rte.add(GpxPoint(LatLon(lat, lon), ele, time))
                "wpt" -> if (!lat.isNaN() && !lon.isNaN()) wpts.add(GpxWaypoint(wptName, GpxPoint(LatLon(lat, lon), ele, time), wptDesc, wptSym))
                "trkseg" -> if (seg.isNotEmpty()) segs.add(seg)
                "trk" -> if (segs.isNotEmpty()) tracks.add(GpxTrack(trkName, segs))
                "rte" -> if (rte.isNotEmpty()) routes.add(GpxRoute(rteName, rte))
            }
            path.removeAt(path.size - 1)
            text.setLength(0)
        }
    }
}
