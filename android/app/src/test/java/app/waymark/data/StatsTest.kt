package app.waymark.data

import app.waymark.geo.LatLon
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsTest {
    @Test fun noiseBelowThresholdIsNotClimbing() {
        val wobble = List(200) { 500.0 + if (it % 2 == 0) 1.0 else -1.0 }
        val (up, down) = StatsCalc.ascentDescent(wobble)
        assertEquals(0.0, up, 0.0); assertEquals(0.0, down, 0.0)
    }

    @Test fun realClimbCountsWithNoiseOnTop() {
        // 0 -> 100 m with +-1 m noise, then back down to 40 m
        val up = (0..100).map { it + if (it % 2 == 0) 1.0 else -1.0 }
        val down = (1..60).map { 100.0 - it + if (it % 2 == 0) 1.0 else -1.0 }
        val (a, d) = StatsCalc.ascentDescent(up + down)
        assertEquals(100.0, a, 4.0)
        assertEquals(60.0, d, 4.0)
    }

    @Test fun incrementalMatchesBatch() {
        val h = List(500) { 300 + 80 * Math.sin(it / 20.0) + (it % 3) }
        val t = AscentTracker()
        h.forEach(t::add)
        val (a, d) = StatsCalc.ascentDescent(h)
        assertEquals(a, t.ascent, 1e-9); assertEquals(d, t.descent, 1e-9)
    }

    @Test fun distanceAndMovingTime() {
        // 1 km due north at 1 m/s, then 60 s standing still
        val start = LatLon(54.0, -3.0)
        val pts = ArrayList<TrackPt>()
        for (i in 0..10) pts += TrackPt(start.destination(0.0, i * 100.0), 100.0 + i, i * 100_000L)
        pts += TrackPt(pts.last().pos, 110.0, 1_060_000L)
        val s = StatsCalc.of(pts)
        assertEquals(1000.0, s.distanceM, 1.0)
        assertEquals(1_000_000L, s.movingMs)
        assertEquals(1_060_000L, s.elapsedMs)
        assertEquals(110.0, s.maxEleM!!, 0.0)
    }

    @Test fun emptyAndSinglePointAreSafe() {
        assertEquals(0.0, StatsCalc.of(emptyList()).distanceM, 0.0)
        assertEquals(0.0, StatsCalc.of(listOf(TrackPt(LatLon(54.0, -3.0), 1.0, 0L))).distanceM, 0.0)
    }

    @Test fun naismith() {
        assertEquals(170.0, StatsCalc.naismithMinutes(10_000.0, 500.0), 1e-9)
    }
}
