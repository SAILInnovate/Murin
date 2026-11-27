package app.waymark.gpx

import app.waymark.geo.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GpxTest {
    @Test fun roundTripKeepsPointsHeightsAndTimes() {
        val pts = listOf(
            GpxPoint(LatLon(54.4542, -3.2116), 978.1, 1_764_250_000_000),
            GpxPoint(LatLon(54.4550123, -3.2101999), 960.4, 1_764_250_030_000),
            GpxPoint(LatLon(54.4561, -3.2090), null, null),
        )
        val xml = GpxWriter.write("Scafell & \"Pike\" <loop>", pts, "a description")
        val back = GpxParser.parse(xml.byteInputStream())
        assertEquals("Scafell & \"Pike\" <loop>", back.name)
        assertEquals(1, back.tracks.size)
        val got = back.tracks[0].segments[0]
        assertEquals(3, got.size)
        for (i in pts.indices) {
            assertEquals(pts[i].pos.lat, got[i].pos.lat, 1e-7)
            assertEquals(pts[i].pos.lon, got[i].pos.lon, 1e-7)
            assertEquals(pts[i].timeMs, got[i].timeMs)
        }
        assertEquals(978.1, got[0].ele!!, 0.051)
        assertNull(got[2].ele)
    }

    @Test fun parsesRoutesWaypointsAndForeignNamespaces() {
        val xml = """<?xml version="1.0"?>
            <gpx version="1.1" creator="Garmin" xmlns="http://www.topografix.com/GPX/1/1" xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">
              <metadata><name>Day out</name></metadata>
              <wpt lat="54.5" lon="-3.1"><name>Car park</name></wpt>
              <rte><name>Planned</name><rtept lat="54.1" lon="-3.0"><ele>10</ele></rtept><rtept lat="54.2" lon="-3.1"/></rte>
              <trk><name>Done</name><trkseg>
                <trkpt lat="54.3" lon="-3.2"><ele>100.5</ele><time>2026-05-01T09:00:00Z</time>
                  <extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>120</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions></trkpt>
                <trkpt lat="54.31" lon="-3.21"><time>2026-05-01T09:01:00.500+01:00</time></trkpt>
              </trkseg><trkseg><trkpt lat="54.4" lon="-3.3"/></trkseg></trk>
            </gpx>"""
        val f = GpxParser.parse(xml.byteInputStream())
        assertEquals("Day out", f.name)
        assertEquals(1, f.waypoints.size); assertEquals("Car park", f.waypoints[0].name)
        assertEquals(1, f.routes.size); assertEquals(2, f.routes[0].points.size); assertEquals(10.0, f.routes[0].points[0].ele!!, 0.0)
        assertEquals(1, f.tracks.size); assertEquals(2, f.tracks[0].segments.size)
        val t = f.tracks[0].segments[0]
        assertEquals(1_777_626_000_000, t[0].timeMs)           // 2026-05-01T09:00:00Z
        assertEquals(1_777_622_460_500, t[1].timeMs)           // 09:01:00.5 at +01:00 is 08:01:00.5Z
        assertEquals(2, f.allLines().size)
    }

    @Test fun skipsPointsWithoutCoordinates() {
        val f = GpxParser.parse("""<gpx><trk><trkseg><trkpt lat="x" lon="1"/><trkpt lat="54" lon="-3"/></trkseg></trk></gpx>""".byteInputStream())
        assertEquals(1, f.tracks[0].segments[0].size)
    }

    @Test fun refusesDoctypeSoHostileFilesCannotReadLocalFiles() {
        val evil = """<?xml version="1.0"?><!DOCTYPE gpx [<!ENTITY x SYSTEM "file:///etc/passwd">]><gpx><metadata><name>&x;</name></metadata></gpx>"""
        try {
            val f = GpxParser.parse(evil.byteInputStream())
            assertTrue("entity must not resolve to file contents", f.name.isNullOrBlank() || !f.name!!.contains("root:"))
        } catch (e: Exception) {
            assertNotNull(e) // rejected outright is the best outcome
        }
    }

    @Test fun notGpxIsAnError() {
        try { GpxParser.parse("this is not xml".byteInputStream()); fail("should throw") } catch (_: Exception) {}
    }

    @Test fun parseTimeHandlesCommonForms() {
        assertEquals(1_777_626_000_000, GpxParser.parseTime("2026-05-01T09:00:00Z"))
        assertEquals(1_777_626_000_123, GpxParser.parseTime("2026-05-01T09:00:00.123Z"))
        assertNull(GpxParser.parseTime("yesterday"))
    }

    @Test fun waypointsRoundTripWithNotesAndSymbols() {
        val w = listOf(
            GpxWaypoint("Top gate & stile", GpxPoint(LatLon(54.4542, -3.2116), 450.5, 1_764_250_000_000), "Padlocked <after> dusk", "gate"),
            GpxWaypoint("Car park", GpxPoint(LatLon(54.4400, -3.2000))),
        )
        val back = GpxParser.parse(GpxWriter.writeWaypoints("My pins", w).byteInputStream())
        assertEquals("My pins", back.name)
        assertEquals(2, back.waypoints.size)
        val a = back.waypoints[0]
        assertEquals("Top gate & stile", a.name); assertEquals("Padlocked <after> dusk", a.desc); assertEquals("gate", a.sym)
        assertEquals(54.4542, a.point.pos.lat, 1e-7); assertEquals(450.5, a.point.ele!!, 0.051); assertEquals(1_764_250_000_000, a.point.timeMs)
        assertEquals("Car park", back.waypoints[1].name); assertNull(back.waypoints[1].desc); assertNull(back.waypoints[1].sym)
        assertTrue(back.tracks.isEmpty() && back.routes.isEmpty())
    }

    @Test fun waypointCommentIsUsedWhenThereIsNoDescription() {
        val f = GpxParser.parse("""<gpx><wpt lat="54.1" lon="-3.1"><name>X</name><cmt>from the comment</cmt><sym>Summit</sym></wpt>
            <wpt lat="54.2" lon="-3.2"><name>Y</name><cmt>ignored</cmt><desc>the description</desc></wpt></gpx>""".byteInputStream())
        assertEquals("from the comment", f.waypoints[0].desc); assertEquals("Summit", f.waypoints[0].sym)
        assertEquals("the description", f.waypoints[1].desc)
    }

    @Test fun trackDescriptionIsNotMistakenForAWaypointOne() {
        val f = GpxParser.parse("""<gpx><trk><name>T</name><desc>about the track</desc><trkseg><trkpt lat="54" lon="-3"/></trkseg></trk>
            <wpt lat="54.1" lon="-3.1"><name>W</name></wpt></gpx>""".byteInputStream())
        assertNull(f.waypoints[0].desc)
    }
}
