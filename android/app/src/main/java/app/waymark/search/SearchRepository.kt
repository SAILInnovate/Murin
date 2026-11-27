package app.waymark.search

import android.database.sqlite.SQLiteDatabase
import app.waymark.geo.EastNorth
import app.waymark.geo.LatLon
import app.waymark.geo.OsGrid
import app.waymark.geo.Ostn15
import java.io.File
import java.util.Locale

enum class ResultKind { PIN, GRID, COORD, POSTCODE, SETTLEMENT, HILL, WATER, WOOD, COAST, TRANSPORT, OTHER }

data class SearchResult(
    val title: String,
    val subtitle: String,
    val position: LatLon,
    val kind: ResultKind,
    /** A sensible zoom to show this result at. */
    val zoom: Double,
    /** Set when the result is one of the user's saved pins. */
    val pinId: Long? = null,
)

/**
 * Offline search over a pack's places.db: grid references, coordinates, postcodes and place names,
 * all answered locally. Names use an FTS4 prefix index, so "scaf pik" finds Scafell Pike.
 */
class SearchRepository(private val ostn: Ostn15) {
    private var db: SQLiteDatabase? = null
    private var openedPath: String? = null

    @Synchronized
    fun open(file: File?) {
        if (file?.path == openedPath) return
        db?.close()
        db = null
        openedPath = file?.path
        if (file != null && file.isFile) {
            db = runCatching { SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) }.getOrNull()
        }
    }

    @Synchronized
    fun search(raw: String): List<SearchResult> {
        val q = raw.trim()
        if (q.length < 2) return emptyList()
        val out = ArrayList<SearchResult>()

        gridRef(q)?.let { out += it }
        coordinates(q)?.let { out += it }

        val d = db ?: return out
        val compact = q.uppercase(Locale.UK).replace(" ", "")
        if (PC_PARTIAL.matches(compact)) out += postcodes(d, compact)
        if (q.any { it.isLetter() }) out += names(d, q)
        return out.distinctBy { it.title + it.position }
    }

    private fun gridRef(q: String): SearchResult? {
        val en = OsGrid.parse(q) ?: return null
        val pos = ostn.toLatLon(en) ?: return null
        val digits = q.count { it.isDigit() } / 2
        val shown = OsGrid.format(EastNorth(en.easting, en.northing), digits.coerceIn(0, 5)) ?: return null
        return SearchResult(shown, "Grid reference", pos, ResultKind.GRID, listOf(8.0, 10.0, 12.0, 14.0, 16.0, 17.0)[digits.coerceIn(0, 5)])
    }

    private fun coordinates(q: String): SearchResult? {
        val m = COORD.matchEntire(q) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return SearchResult("%.5f, %.5f".format(Locale.UK, lat, lon), "Latitude, longitude", LatLon(lat, lon), ResultKind.COORD, 15.0)
    }

    private fun postcodes(d: SQLiteDatabase, compact: String): List<SearchResult> {
        val res = ArrayList<SearchResult>()
        if (PC_FULL.matches(compact)) {
            d.rawQuery("SELECT e, n FROM postcodes WHERE pc = ?", arrayOf(compact)).use { c ->
                if (c.moveToFirst()) res += postcodeResult(pretty(compact), c.getDouble(0), c.getDouble(1), 16.0)
            }
        } else if (compact.length >= 4) {
            // partial: a postcode district ("LA22") first, then a handful of full postcodes that start with it
            if (PC_OUT.matches(compact)) {
                d.rawQuery("SELECT e, n FROM pc_districts WHERE od = ?", arrayOf(compact)).use { c ->
                    if (c.moveToFirst()) res += postcodeResult("$compact (postcode district)", c.getDouble(0), c.getDouble(1), 13.0)
                }
            }
            d.rawQuery("SELECT pc, e, n FROM postcodes WHERE pc >= ? AND pc < ? LIMIT 6", arrayOf(compact, compact + "￿")).use { c ->
                while (c.moveToNext()) res += postcodeResult(pretty(c.getString(0)), c.getDouble(1), c.getDouble(2), 16.0)
            }
        }
        return res
    }

    private fun postcodeResult(title: String, e: Double, n: Double, zoom: Double): SearchResult {
        val pos = ostn.toLatLon(EastNorth(e, n)) ?: LatLon(0.0, 0.0)
        return SearchResult(title, "Postcode", pos, ResultKind.POSTCODE, zoom)
    }

    private fun pretty(pc: String) = if (pc.length > 3) pc.dropLast(3) + " " + pc.takeLast(3) else pc

    private fun names(d: SQLiteDatabase, q: String): List<SearchResult> {
        val tokens = q.lowercase(Locale.UK).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        val match = tokens.joinToString(" ") { "$it*" }
        val res = ArrayList<SearchResult>()
        runCatching {
            d.rawQuery(
                """SELECT p.name, p.name2, p.kind, p.local_type, p.sub, p.e, p.n
                   FROM places_fts f JOIN places p ON p.id = f.docid
                   WHERE places_fts MATCH ?
                   ORDER BY (lower(p.name) = ?) DESC, p.rank, length(p.name) LIMIT 40""",
                arrayOf(match, q.lowercase(Locale.UK).trim()),
            ).use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0)
                    val alt = c.getString(1)
                    val kind = kindOf(c.getInt(2))
                    val pos = ostn.toLatLon(EastNorth(c.getDouble(5), c.getDouble(6))) ?: continue
                    val sub = listOfNotNull(c.getString(3), c.getString(4)).joinToString(" · ")
                    val title = if (!alt.isNullOrBlank() && !name.equals(alt, true)) "$name / $alt" else name
                    res += SearchResult(title, sub, pos, kind, zoomFor(c.getString(3)))
                }
            }
        }
        return res
    }

    private fun kindOf(k: Int) = when (k) {
        0 -> ResultKind.SETTLEMENT; 1 -> ResultKind.HILL; 2 -> ResultKind.WATER; 3 -> ResultKind.WOOD
        4 -> ResultKind.COAST; 5 -> ResultKind.TRANSPORT; else -> ResultKind.OTHER
    }

    private fun zoomFor(localType: String?) = when (localType) {
        "City" -> 11.0; "Town" -> 12.5; "Village" -> 13.5; "Hamlet" -> 14.5
        "Hill Or Mountain" -> 14.0; else -> 14.0
    }

    companion object {
        private val PC_FULL = Regex("^[A-Z]{1,2}[0-9][A-Z0-9]?[0-9][A-Z]{2}$")
        private val PC_OUT = Regex("^[A-Z]{1,2}[0-9][A-Z0-9]?$")
        private val PC_PARTIAL = Regex("^[A-Z]{1,2}[0-9][A-Z0-9]?([0-9][A-Z]{0,2})?$")
        private val COORD = Regex("^\\s*(-?\\d{1,2}(?:\\.\\d+)?)\\s*[,;\\s]\\s*(-?\\d{1,3}(?:\\.\\d+)?)\\s*$")
    }
}
