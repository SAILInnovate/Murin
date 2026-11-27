package app.waymark.routes

import app.waymark.data.StatsCalc
import app.waymark.geo.LatLon
import kotlin.math.ceil

/** A route sampled every few metres with cumulative distance and ground height: the data behind the elevation chart. */
class Profile(val pos: List<LatLon>, val dist: DoubleArray, val ele: DoubleArray) {
    val totalM: Double get() = dist.lastOrNull() ?: 0.0
    private val known: List<Double> = ele.filter { !it.isNaN() }
    val hasHeights get() = known.size >= 2
    val minM: Double? get() = known.minOrNull()
    val maxM: Double? get() = known.maxOrNull()
    val ascentM: Double
    val descentM: Double

    init {
        val (u, d) = StatsCalc.ascentDescent(known, 3.0)
        ascentM = u; descentM = d
    }

    /** Position after travelling [d] metres along the route. */
    fun posAt(d: Double): LatLon {
        if (pos.isEmpty()) return LatLon(0.0, 0.0)
        if (d <= 0) return pos.first()
        if (d >= totalM) return pos.last()
        var lo = 0; var hi = dist.lastIndex
        while (hi - lo > 1) { val mid = (lo + hi) / 2; if (dist[mid] <= d) lo = mid else hi = mid }
        val span = dist[hi] - dist[lo]
        val t = if (span > 0) (d - dist[lo]) / span else 0.0
        return LatLon(pos[lo].lat + (pos[hi].lat - pos[lo].lat) * t, pos[lo].lon + (pos[hi].lon - pos[lo].lon) * t)
    }

    companion object {
        /**
         * Resamples [line] so no two points are further apart than [stepM], then looks up each height.
         * Heights that can't be found stay NaN (the chart skips them).
         */
        fun build(line: List<LatLon>, stepM: Double = 25.0, height: (LatLon) -> Double?): Profile {
            if (line.isEmpty()) return Profile(emptyList(), DoubleArray(0), DoubleArray(0))
            val pts = ArrayList<LatLon>(line.size)
            val dists = ArrayList<Double>(line.size)
            var total = 0.0
            pts += line[0]; dists += 0.0
            for (i in 1 until line.size) {
                val a = line[i - 1]; val b = line[i]
                val d = a.distanceTo(b)
                val n = maxOf(1, ceil(d / stepM).toInt())
                for (k in 1..n) {
                    val t = k.toDouble() / n
                    pts += if (k == n) b else LatLon(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
                    dists += total + d * t
                }
                total += d
            }
            return Profile(pts, dists.toDoubleArray(), DoubleArray(pts.size) { height(pts[it]) ?: Double.NaN })
        }
    }
}
