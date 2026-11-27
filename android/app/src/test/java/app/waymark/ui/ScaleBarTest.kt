package app.waymark.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaleBarTest {
    @Test fun metricPicksRoundNumbersThatFit() {
        val (w, label) = scaleBarFor(10.0, false)!!         // 10 m per dp -> up to 1100 m
        assertEquals("1 km", label); assertEquals(100.0, w, 1e-9)
        assertEquals("500 m", scaleBarFor(5.0, false)!!.second)
        assertEquals("50 km", scaleBarFor(600.0, false)!!.second)
    }

    @Test fun barNeverExceedsMaximumWidth() {
        for (m in listOf(0.05, 0.3, 1.0, 7.7, 33.0, 250.0, 1500.0)) {
            for (imperial in listOf(false, true)) {
                val b = scaleBarFor(m, imperial) ?: continue
                assertTrue("bar ${b.first} too wide at $m", b.first <= 110.0 + 1e-9)
            }
        }
    }

    @Test fun imperialUsesFeetThenMiles() {
        assertEquals("200 ft", scaleBarFor(0.6, true)!!.second)
        assertEquals("5 mi", scaleBarFor(90.0, true)!!.second)
    }

    @Test fun badInputGivesNothing() {
        assertNull(scaleBarFor(0.0, false)); assertNull(scaleBarFor(Double.NaN, false))
    }
}
