package app.waymark.geo

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Easting/northing on the British National Grid (EPSG:27700), metres. */
data class EastNorth(val easting: Double, val northing: Double)

/**
 * Transverse Mercator projection for the British National Grid on the Airy 1830 ellipsoid,
 * using the series from Ordnance Survey's "A guide to coordinate systems in Great Britain".
 * Input and output latitudes/longitudes are OSGB36 geodetic *radians*; the datum shift to
 * WGS84/ETRS89 happens in [Ostn15].
 */
internal object NationalGrid {
    private const val A = 6377563.396
    private const val B = 6356256.909
    private const val F0 = 0.9996012717
    private val PHI0 = 49.0.rad
    private val LAMBDA0 = (-2.0).rad
    private const val E0 = 400000.0
    private const val N0 = -100000.0
    private val E2 = 1 - (B * B) / (A * A)
    private val N = (A - B) / (A + B)

    private fun meridianArc(phi: Double): Double {
        val dp = phi - PHI0; val sp = phi + PHI0
        return B * F0 * (
            (1 + N + 1.25 * N * N + 1.25 * N.pow(3)) * dp -
                (3 * N + 3 * N * N + 21.0 / 8 * N.pow(3)) * sin(dp) * cos(sp) +
                (15.0 / 8 * N * N + 15.0 / 8 * N.pow(3)) * sin(2 * dp) * cos(2 * sp) -
                35.0 / 24 * N.pow(3) * sin(3 * dp) * cos(3 * sp)
            )
    }

    fun forward(phi: Double, lambda: Double): EastNorth {
        val s = sin(phi); val c = cos(phi); val t = tan(phi)
        val nu = A * F0 / sqrt(1 - E2 * s * s)
        val rho = A * F0 * (1 - E2) / (1 - E2 * s * s).pow(1.5)
        val eta2 = nu / rho - 1
        val dl = lambda - LAMBDA0
        val i = meridianArc(phi) + N0
        val ii = nu / 2 * s * c
        val iii = nu / 24 * s * c.pow(3) * (5 - t * t + 9 * eta2)
        val iiia = nu / 720 * s * c.pow(5) * (61 - 58 * t * t + t.pow(4))
        val iv = nu * c
        val v = nu / 6 * c.pow(3) * (nu / rho - t * t)
        val vi = nu / 120 * c.pow(5) * (5 - 18 * t * t + t.pow(4) + 14 * eta2 - 58 * t * t * eta2)
        return EastNorth(
            E0 + iv * dl + v * dl.pow(3) + vi * dl.pow(5),
            i + ii * dl.pow(2) + iii * dl.pow(4) + iiia * dl.pow(6),
        )
    }

    /** Returns (phi, lambda) in radians. */
    fun inverse(e: Double, n: Double): Pair<Double, Double> {
        var phi = (n - N0) / (A * F0) + PHI0
        var m = 0.0
        var guard = 0
        do {
            phi += (n - N0 - m) / (A * F0)
            m = meridianArc(phi)
            guard++
        } while (abs(n - N0 - m) >= 1e-5 && guard < 50)
        val s = sin(phi); val c = cos(phi); val t = tan(phi); val sec = 1 / c
        val nu = A * F0 / sqrt(1 - E2 * s * s)
        val rho = A * F0 * (1 - E2) / (1 - E2 * s * s).pow(1.5)
        val eta2 = nu / rho - 1
        val vii = t / (2 * rho * nu)
        val viii = t / (24 * rho * nu.pow(3)) * (5 + 3 * t * t + eta2 - 9 * t * t * eta2)
        val ix = t / (720 * rho * nu.pow(5)) * (61 + 90 * t * t + 45 * t.pow(4))
        val x = sec / nu
        val xi = sec / (6 * nu.pow(3)) * (nu / rho + 2 * t * t)
        val xii = sec / (120 * nu.pow(5)) * (5 + 28 * t * t + 24 * t.pow(4))
        val xiia = sec / (5040 * nu.pow(7)) * (61 + 662 * t * t + 1320 * t.pow(4) + 720 * t.pow(6))
        val de = e - E0
        val lat = phi - vii * de.pow(2) + viii * de.pow(4) - ix * de.pow(6)
        val lon = LAMBDA0 + x * de - xi * de.pow(3) + xii * de.pow(5) - xiia * de.pow(7)
        return lat to lon
    }
}
