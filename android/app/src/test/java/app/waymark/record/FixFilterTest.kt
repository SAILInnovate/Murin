package app.waymark.record

import app.waymark.geo.LatLon
import app.waymark.record.FixFilter.Fix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixFilterTest {
    private val lakes = LatLon(54.451, -3.211)
    private fun fix(p: LatLon, tSec: Int, acc: Float = 5f, age: Long = 500) = Fix(p, tSec * 1000L, acc, age)

    @Test fun walkingAddsDistance() {
        val f = FixFilter(); var pos = lakes; var total = 0.0; var kept = 0
        for (t in 0 until 30) {
            val d = f.consider(fix(pos, t), kept)
            if (d.accept) { total += d.addedM; kept++ }
            pos = pos.destination(45.0, 4.0)
        }
        assertEquals(29 * 4.0, total, 3.0); assertEquals(30, kept)
    }

    @Test fun aBadFirstFixIsDroppedOnceTheRealPositionRepeats() {
        // the emulator bug: first fix in California, then the real walk in the Lake District
        val f = FixFilter(); val california = LatLon(39.237, -123.150)
        assertTrue(f.consider(fix(california, 0), 0).accept)
        val d1 = f.consider(fix(lakes, 1), 1); assertFalse(d1.accept)          // looks like a glitch
        val d2 = f.consider(fix(lakes.destination(0.0, 4.0), 2), 1); assertFalse(d2.accept)
        val d3 = f.consider(fix(lakes.destination(0.0, 8.0), 3), 1)
        assertTrue("third consistent fix must be trusted", d3.accept)
        assertTrue("the 1-point California track must be discarded", d3.resetTrack)
        assertEquals(0.0, d3.addedM, 0.0)                                       // no 8,000 km of distance
        val d4 = f.consider(fix(lakes.destination(0.0, 12.0), 4), 1)
        assertTrue(d4.accept); assertEquals(4.0, d4.addedM, 0.5)
    }

    @Test fun aLongWalkIsNotThrownAwayByAJump() {
        val f = FixFilter(); var pos = lakes
        for (t in 0 until 50) { assertTrue(f.consider(fix(pos, t), t).accept); pos = pos.destination(0.0, 4.0) }
        val far = LatLon(55.0, -3.0)
        assertFalse(f.consider(fix(far, 50), 50).accept); assertFalse(f.consider(fix(far, 51), 50).accept)
        val d = f.consider(fix(far, 52), 50)
        assertTrue(d.accept); assertFalse("50 points are kept", d.resetTrack); assertEquals(0.0, d.addedM, 0.0)
    }

    @Test fun aSingleGlitchIsIgnoredAndWalkingContinues() {
        val f = FixFilter()
        assertTrue(f.consider(fix(lakes, 0), 0).accept)
        assertFalse(f.consider(fix(lakes.destination(90.0, 50_000.0), 1), 1).accept)   // one wild fix
        val ok = f.consider(fix(lakes.destination(0.0, 4.0), 2), 1)
        assertTrue(ok.accept); assertEquals(4.0, ok.addedM, 0.5)
    }

    @Test fun staleAndInaccurateFixesAreIgnored() {
        val f = FixFilter()
        assertFalse(f.consider(fix(lakes, 0, age = 60_000), 0).accept)    // a cached position from a minute ago
        assertFalse(f.consider(fix(lakes, 1, acc = 80f), 0).accept)       // poor accuracy
        assertTrue(f.consider(fix(lakes, 2), 0).accept)
    }

    @Test fun standingStillDoesNotInflateDistanceButTimePassesAreKept() {
        val f = FixFilter()
        assertTrue(f.consider(fix(lakes, 0), 0).accept)
        for (t in 1..20) assertFalse(f.consider(fix(lakes.destination(0.0, 1.0 + (t % 2)), t), 1).accept)  // 1-2 m wobble
        val after = f.consider(fix(lakes.destination(0.0, 1.0), 40), 1)       // 40 s later, same place: keep one point
        assertTrue(after.accept); assertEquals(1.0, after.addedM, 0.3)
    }

    @Test fun timeGoingBackwardsIsRejected() {
        val f = FixFilter()
        assertTrue(f.consider(fix(lakes, 10), 0).accept)
        assertFalse(f.consider(fix(lakes.destination(0.0, 10.0), 5), 1).accept)
    }

    @Test fun resetForgetsTheLastPosition() {
        val f = FixFilter()
        f.consider(fix(lakes, 0), 0); f.reset()
        // after a pause we may be anywhere: the first fix is simply accepted, no distance counted
        val d = f.consider(fix(LatLon(55.0, -3.0), 600), 0)
        assertTrue(d.accept); assertEquals(0.0, d.addedM, 0.0)
    }
}
