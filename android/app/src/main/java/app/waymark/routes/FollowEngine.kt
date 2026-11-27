package app.waymark.routes

import app.waymark.geo.LatLon
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Works out where someone is along a route they are following. The search is limited to a window just ahead
 * of the last match, so on a loop that starts and ends at the same place the position doesn't jump to the end
 * at the start; if they stray far off, it searches the whole route again to find where they rejoined.
 */
class FollowEngine(val line: List<LatLon>) {
    data class Fix(
        /** Metres travelled along the route to the nearest point. */
        val alongM: Double,
        /** Straight-line distance from the position to the route. */
        val offRouteM: Double,
        val nearest: LatLon,
        val remainingM: Double,
        val segment: Int,
    ) {
        val offRoute get() = offRouteM > OFF_ROUTE_M
    }

    private val cum = DoubleArray(line.size).also { for (i in 1 until line.size) it[i] = it[i - 1] + line[i - 1].distanceTo(line[i]) }
    val totalM get() = cum.lastOrNull() ?: 0.0
    private var lastSeg = 0

    fun reset() { lastSeg = 0 }

    fun update(p: LatLon): Fix? {
        if (line.size < 2) return null
        val window = bestInRange(p, max(0, lastSeg - 3), min(line.size - 2, lastSeg + 60))
        val best = if (window.offRouteM > FAR_M) bestInRange(p, 0, line.size - 2) else window
        lastSeg = best.segment
        return best
    }

    private fun bestInRange(p: LatLon, from: Int, to: Int): Fix {
        val cosLat = cos(Math.toRadians(p.lat))
        fun x(q: LatLon) = (q.lon - p.lon) * 111_320.0 * cosLat
        fun y(q: LatLon) = (q.lat - p.lat) * 110_540.0
        var bestD = Double.MAX_VALUE; var bestSeg = from; var bestT = 0.0
        for (i in from..to) {
            val ax = x(line[i]); val ay = y(line[i]); val bx = x(line[i + 1]); val by = y(line[i + 1])
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else ((-ax) * dx + (-ay) * dy).div(len2).coerceIn(0.0, 1.0)
            val d = hypot(ax + t * dx, ay + t * dy)
            if (d < bestD) { bestD = d; bestSeg = i; bestT = t }
        }
        val a = line[bestSeg]; val b = line[bestSeg + 1]
        val nearest = LatLon(a.lat + (b.lat - a.lat) * bestT, a.lon + (b.lon - a.lon) * bestT)
        val along = cum[bestSeg] + (cum[bestSeg + 1] - cum[bestSeg]) * bestT
        return Fix(along, bestD, nearest, totalM - along, bestSeg)
    }

    companion object {
        const val OFF_ROUTE_M = 40.0
        private const val FAR_M = 150.0
        const val ARRIVED_M = 30.0
    }
}
