package app.waymark.routes

import app.waymark.geo.LatLon
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Runs the router over the real whole-of-Great-Britain graph, if it is on this computer
 * (~/osmaps-data/packs/gb/routing.bin, or $WAYMARK_GB_GRAPH). Skipped otherwise, so it never breaks a fresh checkout.
 */
class GraphRouterGbTest {
    private val file = File(System.getenv("WAYMARK_GB_GRAPH") ?: (System.getProperty("user.home") + "/osmaps-data/packs/gb/routing.bin"))

    private fun len(l: List<LatLon>) = l.zipWithNext { a, b -> a.distanceTo(b) }.sum()

    private data class Case(val name: String, val from: LatLon, val to: LatLon, val maxRatio: Double = 2.2)

    @Test fun realRoutesAcrossBritain() {
        assumeTrue("GB graph not present", file.isFile)
        val router = GraphRouter.open(file)!!
        val cases = listOf(
            Case("Keswick to Friar's Crag", LatLon(54.6013, -3.1347), LatLon(54.5936, -3.1427), 4.0),
            Case("Keswick to Ambleside", LatLon(54.6013, -3.1347), LatLon(54.4318, -2.9610)),
            Case("Cambridge to Ely", LatLon(52.2053, 0.1218), LatLon(52.3989, 0.2622)),
            Case("Edinburgh Castle to Arthur's Seat", LatLon(55.9486, -3.1999), LatLon(55.9441, -3.1618), 3.0),
            Case("Llanberis to Snowdon summit", LatLon(53.1190, -4.1280), LatLon(53.0685, -4.0763)),
            Case("Ben Nevis visitor centre to the summit", LatLon(56.8190, -5.0710), LatLon(56.7969, -5.0036)),
            Case("Land's End to Penzance", LatLon(50.0663, -5.7148), LatLon(50.1186, -5.5371)),
            Case("Isle of Skye: Sligachan to Portree", LatLon(57.2900, -6.1700), LatLon(57.4129, -6.1936)),
        )
        for (c in cases) {
            val t0 = System.nanoTime()
            val r = runBlocking { router.route(c.from, c.to) }
            val ms = (System.nanoTime() - t0) / 1_000_000
            val straight = c.from.distanceTo(c.to)
            println("GB ROUTE ${c.name}: ${if (r == null) "no route" else "%.1f km vs %.1f km straight".format(len(r) / 1000, straight / 1000)} in $ms ms")
            assertTrue("${c.name}: no route found", r != null)
            assertTrue("${c.name}: starts at the requested point", r!!.first() == c.from && r.last() == c.to)
            assertTrue("${c.name}: ${len(r)} m for a ${straight.toInt()} m straight line", len(r) >= straight * 0.98 && len(r) <= straight * c.maxRatio + 300)
            assertTrue("${c.name}: took $ms ms", ms < 20_000)
        }
        // an absurdly long route must give up cleanly, not hang or run out of memory
        val t0 = System.nanoTime()
        val far = runBlocking { router.route(LatLon(50.0663, -5.7148), LatLon(58.6439, -3.0686)) }
        println("GB ROUTE Land's End to John o' Groats: ${if (far == null) "gave up (expected)" else "%.0f km".format(len(far) / 1000)} in ${(System.nanoTime() - t0) / 1_000_000} ms")
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 60_000)
        router.close()
    }
}
