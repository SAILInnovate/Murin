package app.waymark.geo

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor

/**
 * WGS84/ETRS89 <-> British National Grid using Ordnance Survey's OSTN15 transformation
 * (via the NTv2 form of the grid published by the PROJ project), which is what makes the
 * grid references match a paper OS map to a metre or so rather than the ~5 m a simple
 * Helmert shift gives.
 *
 * The grid is a regular lat/lon mesh of OSGB36 -> ETRS89 shifts in arc-seconds. To go the other
 * way we iterate, because the grid is indexed by OSGB36 coordinates.
 */
class Ostn15 private constructor(
    private val width: Int, private val height: Int,
    private val lon0: Double, private val lat0: Double,
    private val dLon: Double, private val dLat: Double,
    private val scale: Float,
    private val latOff: ShortArray, private val lonOff: ShortArray,
) {
    /** Bilinear shift at an OSGB36 position, in degrees (dLat, dLon). Null outside the grid. */
    private fun shiftAt(latDeg: Double, lonDeg: Double): DoubleArray? {
        val fx = (lonDeg - lon0) / dLon
        val fy = (latDeg - lat0) / dLat
        if (fx < 0 || fy < 0 || fx > width - 1 || fy > height - 1) return null
        val x0 = minOf(floor(fx).toInt(), width - 2); val y0 = minOf(floor(fy).toInt(), height - 2)
        val tx = fx - x0; val ty = fy - y0
        fun bil(a: ShortArray): Double {
            val v00 = a[y0 * width + x0]; val v10 = a[y0 * width + x0 + 1]
            val v01 = a[(y0 + 1) * width + x0]; val v11 = a[(y0 + 1) * width + x0 + 1]
            return (v00 * (1 - tx) * (1 - ty) + v10 * tx * (1 - ty) + v01 * (1 - tx) * ty + v11 * tx * ty)
        }
        val k = scale / 3600.0
        return doubleArrayOf(bil(latOff) * k, bil(lonOff) * k)
    }

    /** True if the position is covered by the OSTN15 grid. */
    fun covers(p: LatLon) = shiftAt(p.lat, p.lon) != null

    /** National Grid easting/northing for a WGS84 position. Null if the position is outside Great Britain's grid. */
    fun toEastNorth(p: LatLon): EastNorth? {
        // find OSGB36 lat/lon such that osgb + shift(osgb) == etrs
        var lat = p.lat; var lon = p.lon
        var s = shiftAt(lat, lon) ?: return null
        lat = p.lat - s[0]; lon = p.lon - s[1]
        repeat(6) {
            s = shiftAt(lat, lon) ?: return null
            val nLat = p.lat - s[0]; val nLon = p.lon - s[1]
            val done = abs(nLat - lat) < 1e-11 && abs(nLon - lon) < 1e-11
            lat = nLat; lon = nLon
            if (done) return@repeat
        }
        return NationalGrid.forward(lat.rad, lon.rad)
    }

    /** WGS84 position for a National Grid easting/northing. Null if outside the grid. */
    fun toLatLon(en: EastNorth): LatLon? {
        val (phi, lambda) = NationalGrid.inverse(en.easting, en.northing)
        val latO = Math.toDegrees(phi); val lonO = Math.toDegrees(lambda)
        val s = shiftAt(latO, lonO) ?: return null
        return LatLon(latO + s[0], lonO + s[1])
    }

    companion object {
        fun parse(bytes: ByteArray): Ostn15 {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { b.get(it) }
            require(String(magic, Charsets.US_ASCII) == "WMOS") { "not an OSTN15 asset" }
            require(b.int == 1) { "unsupported OSTN15 asset version" }
            val w = b.int; val h = b.int
            val lon0 = b.double; val lat0 = b.double; val dLon = b.double; val dLat = b.double
            val scale = b.float
            val n = w * h
            val lat = ShortArray(n).also { b.asShortBuffer().get(it); b.position(b.position() + n * 2) }
            val lon = ShortArray(n).also { b.asShortBuffer().get(it) }
            return Ostn15(w, h, lon0, lat0, dLon, dLat, scale, lat, lon)
        }
    }
}
