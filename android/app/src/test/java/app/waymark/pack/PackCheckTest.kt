package app.waymark.pack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackCheckTest {
    private val want = mapOf("basemap.pmtiles" to 2_640_000_000L, "paths.pmtiles" to 423_000_000L, "places.db" to 69_000_000L)

    @Test fun completePackHasNoProblems() {
        assertTrue(PackCheck.problems(want) { want[it] }.isEmpty())
    }

    @Test fun truncatedCopyIsReportedWithSizes() {
        val have = want + ("basemap.pmtiles" to 1_200_000_000L)
        val p = PackCheck.problems(want) { have[it] }
        assertEquals(1, p.size)
        assertTrue(p[0], p[0].startsWith("basemap.pmtiles is incomplete (1200 MB of 2640 MB)"))
    }

    @Test fun missingAndOversizedFilesAreReported() {
        val have = mapOf("basemap.pmtiles" to 2_640_000_000L, "places.db" to 99_000_000L)
        val p = PackCheck.problems(want) { have[it] }
        assertEquals(2, p.size)
        assertTrue(p.any { it.startsWith("paths.pmtiles is missing") })
        assertTrue(p.any { it.startsWith("places.db is larger than expected") })
    }

    @Test fun noManifestMeansNothingToCheck() {
        assertTrue(PackCheck.problems(emptyMap()) { null }.isEmpty())
    }
}
