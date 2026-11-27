package app.waymark.data

import app.waymark.geo.LatLon
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinsTest {
    @Test fun categoryFromOurOwnIdsRoundTrips() {
        for (c in PinCategory.entries) assertEquals(c, PinCategory.fromGpx(c.id, "whatever"))
        assertEquals(PinCategory.PLACE, PinCategory.byId(null)); assertEquals(PinCategory.PLACE, PinCategory.byId("nonsense"))
        assertEquals(PinCategory.GATE, PinCategory.byId("gate"))
    }

    @Test fun categoryGuessedFromOtherAppsFreeText() {
        assertEquals(PinCategory.PARKING, PinCategory.fromGpx("Parking Area", null))
        assertEquals(PinCategory.VIEWPOINT, PinCategory.fromGpx("Summit", "Helvellyn"))
        assertEquals(PinCategory.WATER, PinCategory.fromGpx("Drinking Water", null))
        assertEquals(PinCategory.GATE, PinCategory.fromGpx("Stile", null))
        assertEquals(PinCategory.HAZARD, PinCategory.fromGpx("Danger Area", null))
        assertEquals(PinCategory.CAMP, PinCategory.fromGpx("Campground", null))
        assertEquals(PinCategory.BUILDING, PinCategory.fromGpx("Lodge", null))
    }

    @Test fun symbolWinsOverNameAndNameIsTheFallback() {
        assertEquals(PinCategory.BUILDING, PinCategory.fromGpx("Building", "Water Tower"))     // symbol decides
        assertEquals(PinCategory.PARKING, PinCategory.fromGpx("Flag, Blue", "Car park"))        // symbol says nothing useful
        assertEquals(PinCategory.PLACE, PinCategory.fromGpx("Flag, Blue", "Bob's corner"))
        assertEquals(PinCategory.PLACE, PinCategory.fromGpx(null, null))
        assertEquals(PinCategory.PLACE, PinCategory.fromGpx("", ""))
    }

    @Test fun everyCategoryHasADistinctValidColour() {
        val colours = PinCategory.entries.map { it.colorHex }
        assertEquals(colours.size, colours.toSet().size)
        for (c in colours) assertTrue(c, Regex("#[0-9A-F]{6}").matches(c))
    }

    @Test fun autoNameUsesTheClockTime() {
        val t = 1_777_626_000_000L   // 2026-05-01T09:00:00Z
        assertEquals("Waypoint 09:00", Pins.autoName(t, TimeZone.getTimeZone("UTC")))
        assertEquals("Waypoint 10:00", Pins.autoName(t, TimeZone.getTimeZone("Europe/London")))   // BST
    }

    @Test fun duplicatesNeedTheSameNameAndBeClose() {
        val here = LatLon(54.4542, -3.2116)
        val have = listOf(PinEntity(1, "Top gate", lat = here.lat, lon = here.lon, createdAt = 0))
        assertTrue(Pins.isDuplicate(have, "top gate", here))                                     // case-insensitive
        assertTrue(Pins.isDuplicate(have, "Top gate", here.destination(0.0, 3.0)))               // 3 m away: same pin
        assertFalse(Pins.isDuplicate(have, "Top gate", here.destination(0.0, 40.0)))             // a different gate with the same name
        assertFalse(Pins.isDuplicate(have, "Bottom gate", here))
        assertFalse(Pins.isDuplicate(emptyList(), "Top gate", here))
    }
}
