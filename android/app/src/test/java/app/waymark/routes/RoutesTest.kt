package app.waymark.routes

import app.waymark.geo.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutesTest {
    private val a = LatLon(54.0, -3.0)
    private fun north(m: Double) = a.destination(0.0, m)

    @Test fun profileSamplesEveryStepAndKeepsTotalLength() {
        val line = listOf(a, north(1000.0), north(1000.0).destination(90.0, 500.0))
        val p = Profile.build(line, 25.0) { 100.0 + it.lat }
        assertEquals(1500.0, p.totalM, 2.0)
        assertTrue(p.pos.size >= 60)
        for (i in 1 until p.dist.size) assertTrue("steps must be <= 25.01 m", p.dist[i] - p.dist[i - 1] <= 25.01)
        assertEquals(line.first().lat, p.pos.first().lat, 0.0); assertEquals(line.last().lon, p.pos.last().lon, 0.0)
    }

    @Test fun profileClimbAndPositionLookup() {
        val line = listOf(a, north(2000.0))
        val p = Profile.build(line, 25.0) { 200.0 + (it.lat - a.lat) / (north(2000.0).lat - a.lat) * 150.0 }  // 150 m uphill
        assertEquals(150.0, p.ascentM, 4.0); assertEquals(0.0, p.descentM, 3.0)
        assertEquals(200.0, p.minM!!, 0.5); assertEquals(350.0, p.maxM!!, 0.5)
        assertEquals(a.destination(0.0, 700.0).lat, p.posAt(700.0).lat, 1e-5)
        assertEquals(p.pos.last(), p.posAt(99_999.0)); assertEquals(p.pos.first(), p.posAt(-5.0))
    }

    @Test fun missingHeightsAreSkippedNotZero() {
        val p = Profile.build(listOf(a, north(500.0))) { null }
        assertFalse(p.hasHeights); assertEquals(0.0, p.ascentM, 0.0); assertTrue(p.minM == null)
    }

    @Test fun draftEditsUndoAndReverse() {
        val b = north(500.0); val c = north(1000.0)
        var d = RouteDraft().withFirst(a)
        assertEquals(listOf(a), d.line)
        d = d.withLeg(b, listOf(a, north(250.0), b)).withLeg(c, listOf(b, north(750.0), c))
        assertEquals(5, d.line.size)                       // shared joint not duplicated
        assertEquals(listOf(0, 2, 4), d.anchorIndices())
        val r = d.reversed()
        assertEquals(d.line.reversed(), r.line)
        assertEquals(listOf(c, b, a), r.anchors)
        assertEquals(listOf(a, b), d.undo().anchors); assertTrue(d.undo().undo().undo().isEmpty)
    }

    @Test fun draftRoundTripsThroughASavedLine() {
        val b = north(500.0); val c = north(1000.0)
        val d = RouteDraft().withFirst(a).withLeg(b, listOf(a, north(250.0), b)).withLeg(c, listOf(b, north(750.0), c))
        val back = RouteDraft.fromLine(d.line, d.anchorIndices(), false)
        assertEquals(d.anchors, back.anchors); assertEquals(d.legs, back.legs)
    }

    @Test fun followingTracksProgressAndOffRoute() {
        val line = listOf(a, north(1000.0), north(1000.0).destination(90.0, 1000.0))
        val f = FollowEngine(line)
        val on = f.update(north(400.0))!!
        assertEquals(400.0, on.alongM, 1.0); assertEquals(1600.0, on.remainingM, 2.0); assertFalse(on.offRoute)
        val side = f.update(north(400.0).destination(90.0, 30.0))!!
        assertEquals(30.0, side.offRouteM, 1.5); assertFalse(side.offRoute)
        val lost = f.update(north(400.0).destination(270.0, 120.0))!!
        assertTrue(lost.offRoute); assertEquals(120.0, lost.offRouteM, 3.0)
        assertEquals(2000.0, f.totalM, 3.0)
    }

    @Test fun loopDoesNotJumpToTheEndAtTheStart() {
        // out 1 km north, east 1 km, back south, west to the start: the first and last points coincide
        val n = north(1000.0); val ne = n.destination(90.0, 1000.0); val e = a.destination(90.0, 1000.0)
        val f = FollowEngine(listOf(a, n, ne, e, a))
        val atStart = f.update(north(30.0))!!
        assertEquals(30.0, atStart.alongM, 2.0)           // not ~4000 m
        val onReturn = f.update(a.destination(90.0, 400.0))!!   // truly on the last leg
        assertTrue("window search should not reach the last leg before it's close: along=${onReturn.alongM}", onReturn.alongM > 3000.0 || onReturn.offRouteM < 10.0)
    }

    @Test fun rejoiningAfterAShortcutFindsTheRightPlace() {
        val line = listOf(a, north(3000.0), north(3000.0).destination(90.0, 3000.0))
        val f = FollowEngine(line)
        f.update(north(100.0))
        val rejoin = f.update(north(3000.0).destination(90.0, 1500.0))!!   // far ahead, beyond the search window
        assertEquals(4500.0, rejoin.alongM, 5.0); assertFalse(rejoin.offRoute)
    }

    @Test fun degenerateRoutes() {
        assertEquals(null, FollowEngine(listOf(a)).update(a))
        val same = FollowEngine(listOf(a, a)).update(north(10.0))!!
        assertEquals(10.0, same.offRouteM, 1.0)
    }
}
