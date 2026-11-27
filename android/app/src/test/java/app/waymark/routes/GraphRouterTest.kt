package app.waymark.routes

import app.waymark.geo.LatLon
import kotlin.math.cos
import kotlin.math.hypot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the real router over the synthetic network from tools/pipeline/make_test_graph.py (4x4 paths, 300 m apart). */
class GraphRouterTest {
    private val router = GraphRouter.fromBytes(javaClass.getResourceAsStream("/test-graph.bin")!!.readBytes())
    private val lat0 = 54.40; private val lon0 = -3.20
    private fun pt(x: Double, y: Double) = LatLon(lat0 + y / 110540.0, lon0 + x / (111320.0 * cos(Math.toRadians(lat0))))
    private fun len(l: List<LatLon>) = l.zipWithNext { a, b -> a.distanceTo(b) }.sum()
    private fun route(a: LatLon, b: LatLon) = runBlocking { router.route(a, b) }
    /** distance in metres from p to the local point (x, y) */
    private fun near(p: LatLon, x: Double, y: Double) = p.distanceTo(pt(x, y))

    @Test fun graphLoadedAsBuilt() { assertEquals(26, router.nEdges); assertTrue(router.followsPaths) }

    @Test fun takesTheShorterDiagonalOverTheGrid() {
        val r = route(pt(0.0, 0.0), pt(900.0, 900.0))!!
        assertEquals(1278.0, len(r), 15.0)                         // not the 1800 m grid route
        assertTrue("passes the diagonal's kink", r.any { near(it, 320.0, 280.0) < 5.0 })
        assertEquals(0.0, near(r.first(), 0.0, 0.0), 0.01); assertEquals(0.0, near(r.last(), 900.0, 900.0), 0.01)
    }

    @Test fun snapsATapBesideThePathOntoIt() {
        val tap = pt(320.0 + 25.0, 280.0 - 25.0)                   // ~35 m off the diagonal
        val r = route(tap, pt(900.0, 900.0))!!
        assertEquals(tap, r.first())                               // the line starts at the tap
        assertTrue("then joins the path", near(r[1], 320.0, 280.0) < 40.0)
        // 35 m across to the path, then the rest of the diagonal from its kink: 35 + 428 + 425 = ~890 m
        assertEquals(890.0, len(r), 15.0)
    }

    @Test fun twoPointsOnTheSameStretchGoDirectly() {
        val a = pt(80.0, 70.0); val b = pt(240.0, 210.0)           // both on the diagonal's first leg
        val r = route(a, b)!!
        assertEquals(a.distanceTo(b), len(r), 4.0)
        assertTrue(r.size <= 4)
        val back = route(b, a)!!
        assertEquals(len(r), len(back), 1.0)
    }

    @Test fun routesAreSymmetric() {
        val ab = route(pt(0.0, 300.0), pt(900.0, 600.0))!!; val ba = route(pt(900.0, 600.0), pt(0.0, 300.0))!!
        assertEquals(len(ab), len(ba), 2.0)
    }

    @Test fun neverUsesMotorwaysOrFootNoPaths() {
        // the straight way between these corners is a motorway and a foot=no path; both must be ignored
        val r = route(pt(0.0, 900.0), pt(900.0, 0.0))!!
        assertTrue("took the real 1800 m path route, length ${len(r)}", len(r) in 1750.0..1900.0)
        assertTrue(r.none { p -> near(p, 450.0, 450.0) < 60.0 })
    }

    @Test fun prefersPathsToABusyRoad() {
        // along the bottom is a secondary road (x2.5); walking round by the paths is cheaper
        val r = route(pt(0.0, 0.0), pt(900.0, 0.0))!!
        val maxAway = r.maxOf { it.distanceTo(pt(0.0, 0.0)) }
        assertTrue("detoured off the road (route length ${len(r)})", len(r) in 1450.0..1650.0)
        assertTrue(r.any { p -> near(p, 450.0, 300.0) < 40.0 } || maxAway > 700)
    }

    @Test fun anIslandPathIsUnreachable() {
        assertNull(route(pt(0.0, 0.0), pt(5000.0, 250.0)))
        assertNotNull(route(pt(5000.0, 100.0), pt(5200.0, 500.0)))      // but is routable within itself
    }

    @Test fun aTapFarFromAnyPathCannotSnap() {
        assertNull(route(pt(0.0, 0.0), pt(0.0, -2000.0)))
        assertNull(route(pt(-1500.0, 400.0), pt(900.0, 900.0)))
    }

    @Test fun nodeToNodeFollowsTheGrid() {
        val r = route(pt(300.0, 300.0), pt(600.0, 600.0))!!
        assertEquals(600.0, len(r), 6.0)
    }

    @Test fun neverReturnsRepeatedPoints() {
        val r = route(pt(0.0, 0.0), pt(900.0, 900.0))!!
        for (i in 1 until r.size) assertTrue(r[i] != r[i - 1])
    }
}
