package app.waymark.geo

import kotlin.math.floor
import kotlin.math.pow

/**
 * British National Grid references: "SU 387 148", "TG5140913177", "NN 166 712" and so on.
 * Letter pairs identify a 100 km square; the digits are easting then northing, split evenly.
 */
object OsGrid {
    private const val LETTERS = "ABCDEFGHJKLMNOPQRSTUVWXYZ" // no I

    /** Format as e.g. "SU 38700 14800". [digits] is the number of digits per axis, 0..5 (5 = 1 m). */
    fun format(en: EastNorth, digits: Int = 5, spaced: Boolean = true): String? {
        require(digits in 0..5)
        if (en.easting < 0 || en.easting >= 700_000 || en.northing < 0 || en.northing >= 1_300_000) return null
        val e100 = floor(en.easting / 100_000).toInt()
        val n100 = floor(en.northing / 100_000).toInt()
        var l1 = (19 - n100) - (19 - n100) % 5 + floor((e100 + 10) / 5.0).toInt()
        var l2 = ((19 - n100) * 5) % 25 + e100 % 5
        if (l1 > 7) l1++
        if (l2 > 7) l2++
        if (l1 !in 0..25 || l2 !in 0..25) return null
        val letters = "${('A' + l1)}${('A' + l2)}"
        if (digits == 0) return letters
        val div = 10.0.pow(5 - digits)
        val e = floor((en.easting % 100_000) / div).toInt().toString().padStart(digits, '0')
        val n = floor((en.northing % 100_000) / div).toInt().toString().padStart(digits, '0')
        return if (spaced) "$letters $e $n" else "$letters$e$n"
    }

    /**
     * Parse a grid reference. Returns the *centre* of the square the reference names, so a 6-figure
     * reference lands in the middle of its 100 m square rather than its south-west corner. Null if it
     * isn't a valid reference. Accepts spaces/lowercase and an even number of digits (0..10).
     */
    fun parse(text: String): EastNorth? {
        val s = text.trim().uppercase().replace(" ", "").replace("-", "").replace(",", "")
        if (s.length < 2) return null
        val c1 = s[0]; val c2 = s[1]
        if (c1 !in LETTERS || c2 !in LETTERS) return null
        val rest = s.substring(2)
        if (rest.length % 2 != 0 || rest.length > 10 || !rest.all { it in '0'..'9' }) return null
        var l1 = c1 - 'A'; var l2 = c2 - 'A'
        if (l1 > 7) l1--
        if (l2 > 7) l2--
        val e100 = Math.floorMod(l1 - 2, 5) * 5 + l2 % 5
        val n100 = (19 - (l1 / 5) * 5) - l2 / 5
        if (e100 !in 0..6 || n100 !in 0..12) return null
        val half = rest.length / 2
        val size = 10.0.pow(5 - half) // metres per square side
        val e = if (half == 0) 0.0 else rest.substring(0, half).toDouble() * size
        val n = if (half == 0) 0.0 else rest.substring(half).toDouble() * size
        return EastNorth(e100 * 100_000 + e + size / 2, n100 * 100_000 + n + size / 2)
    }

    /** Looks like a grid reference (so search can try it first). */
    fun looksLikeGridRef(text: String): Boolean = parse(text) != null
}
