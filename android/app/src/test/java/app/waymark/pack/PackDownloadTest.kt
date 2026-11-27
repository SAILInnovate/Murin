package app.waymark.pack

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackDownloadTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun parsesReleaseCatalogWithSplitBasemap() {
        val json = """
            {
              "id": "gb",
              "name": "Great Britain",
              "builtAt": "2026-11-27",
              "totalBytes": 4169750163,
              "files": [
                {
                  "target": "basemap.pmtiles",
                  "size": 2639724210,
                  "parts": [
                    { "asset": "basemap.pmtiles.part1", "size": 1400000000 },
                    { "asset": "basemap.pmtiles.part2", "size": 1239724210 }
                  ]
                },
                {
                  "target": "places.db",
                  "size": 69316608,
                  "parts": [
                    { "asset": "places.db", "size": 69316608 }
                  ]
                }
              ]
            }
        """.trimIndent()
        val c = PackDownloadPlan.parseCatalog(json)
        assertEquals("gb", c.id)
        assertEquals("Great Britain", c.name)
        assertEquals(4169750163L, c.totalBytes)
        assertEquals(2, c.files.size)
        assertEquals(2, c.files[0].parts.size)
        assertEquals("Map tiles & contours", c.files[0].friendlyLabel)
    }

    @Test fun computesExactResumeOffsetsAcrossSplitParts() {
        val parts = listOf(
            ReleasePart("basemap.pmtiles.part1", 1000L),
            ReleasePart("basemap.pmtiles.part2", 600L),
        )

        // Fresh start
        val fresh = PackDownloadPlan.remainingParts(0L, parts)
        assertEquals(2, fresh.size)
        assertEquals(0L, fresh[0].targetOffset); assertEquals(0L, fresh[0].partResumeOffset)
        assertEquals(1000L, fresh[1].targetOffset); assertEquals(0L, fresh[1].partResumeOffset)

        // Halfway through part 1
        val mid1 = PackDownloadPlan.remainingParts(450L, parts)
        assertEquals(2, mid1.size)
        assertEquals(0L, mid1[0].targetOffset); assertEquals(450L, mid1[0].partResumeOffset)
        assertEquals(1000L, mid1[1].targetOffset); assertEquals(0L, mid1[1].partResumeOffset)

        // Exactly finished part 1 -> skips part 1 completely
        val after1 = PackDownloadPlan.remainingParts(1000L, parts)
        assertEquals(1, after1.size)
        assertEquals("basemap.pmtiles.part2", after1[0].part.asset)
        assertEquals(1000L, after1[0].targetOffset); assertEquals(0L, after1[0].partResumeOffset)

        // Halfway through part 2
        val mid2 = PackDownloadPlan.remainingParts(1250L, parts)
        assertEquals(1, mid2.size)
        assertEquals(1000L, mid2[0].targetOffset); assertEquals(250L, mid2[0].partResumeOffset)

        // Completely downloaded
        assertTrue(PackDownloadPlan.remainingParts(1600L, parts).isEmpty())
    }

    @Test fun existingBytesCountsCompletedAndPartialFiles() {
        val dir = tmp.newFolder("gb")
        File(dir, "places.db").writeBytes(ByteArray(100))
        File(dir, "basemap.pmtiles.part").writeBytes(ByteArray(250))

        val catalog = ReleaseCatalog(
            id = "gb",
            name = "Great Britain",
            builtAt = null,
            totalBytes = 1100L,
            files = listOf(
                ReleaseFile("places.db", 100L, listOf(ReleasePart("places.db", 100L))),
                ReleaseFile("basemap.pmtiles", 1000L, listOf(ReleasePart("basemap.pmtiles.part1", 1000L))),
            ),
        )
        assertEquals(350L, PackDownloadPlan.existingBytes(catalog, dir))
    }
}
