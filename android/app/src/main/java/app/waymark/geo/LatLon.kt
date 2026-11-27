package app.waymark.geo

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A WGS84 / ETRS89 position in degrees. */
data class LatLon(val lat: Double, val lon: Double) {
    /** Great-circle distance in metres (haversine). */
    fun distanceTo(o: LatLon): Double {
        val p1 = Math.toRadians(lat); val p2 = Math.toRadians(o.lat)
        val dp = p2 - p1; val dl = Math.toRadians(o.lon - lon)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_RADIUS_M * asin(minOf(1.0, sqrt(a)))
    }

    /** Initial bearing to [o] in degrees clockwise from true north, 0..360. */
    fun bearingTo(o: LatLon): Double {
        val p1 = Math.toRadians(lat); val p2 = Math.toRadians(o.lat)
        val dl = Math.toRadians(o.lon - lon)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /** The point [distanceM] away along [bearingDeg]. */
    fun destination(bearingDeg: Double, distanceM: Double): LatLon {
        val d = distanceM / EARTH_RADIUS_M
        val b = Math.toRadians(bearingDeg)
        val p1 = Math.toRadians(lat); val l1 = Math.toRadians(lon)
        val p2 = asin(sin(p1) * cos(d) + cos(p1) * sin(d) * cos(b))
        val l2 = l1 + atan2(sin(b) * sin(d) * cos(p1), cos(d) - sin(p1) * sin(p2))
        return LatLon(Math.toDegrees(p2), ((Math.toDegrees(l2) + 540.0) % 360.0) - 180.0)
    }

    companion object {
        const val EARTH_RADIUS_M = 6_371_008.8
    }
}

/** Great Britain's rough bounding box, used to sanity-check input and to decide when the grid applies. */
object GbBounds {
    const val MIN_LAT = 49.8; const val MAX_LAT = 61.0
    const val MIN_LON = -8.8; const val MAX_LON = 1.95
    fun contains(p: LatLon) = p.lat in MIN_LAT..MAX_LAT && p.lon in MIN_LON..MAX_LON
}

internal val Double.rad get() = this * PI / 180.0
