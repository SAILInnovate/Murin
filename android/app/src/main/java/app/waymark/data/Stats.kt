package app.waymark.data

import app.waymark.geo.LatLon

data class TrackPt(val pos: LatLon, val ele: Double?, val timeMs: Long?)

data class Stats(val distanceM: Double, val ascentM: Double, val descentM: Double, val movingMs: Long, val elapsedMs: Long, val maxEleM: Double?, val minEleM: Double?)

object StatsCalc {
    /** Total ascent and descent of a height series, ignoring wiggles smaller than [threshold] metres (noise). */
    fun ascentDescent(eles: List<Double>, threshold: Double = 3.0): Pair<Double, Double> {
        if (eles.isEmpty()) return 0.0 to 0.0
        var ref = eles[0]; var up = 0.0; var down = 0.0
        for (e in eles) {
            val d = e - ref
            if (d >= threshold) { up += d; ref = e } else if (d <= -threshold) { down += -d; ref = e }
        }
        return up to down
    }

    /** Below this speed we call the walker stationary (about 1 km/h). */
    const val MOVING_MS = 0.3

    fun of(points: List<TrackPt>): Stats {
        var dist = 0.0; var moving = 0L
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            val d = a.pos.distanceTo(b.pos)
            dist += d
            val dt = if (a.timeMs != null && b.timeMs != null) b.timeMs - a.timeMs else null
            if (dt != null && dt > 0 && d / (dt / 1000.0) >= MOVING_MS) moving += dt
        }
        val eles = points.mapNotNull { it.ele }
        val (up, down) = ascentDescent(eles)
        val t0 = points.firstOrNull()?.timeMs; val t1 = points.lastOrNull()?.timeMs
        return Stats(dist, up, down, moving, if (t0 != null && t1 != null) t1 - t0 else 0L, eles.maxOrNull(), eles.minOrNull())
    }

    /** Naismith's rule with Tranter's correction left out: 5 km/h plus 1 minute per 10 m climbed. */
    fun naismithMinutes(distanceM: Double, ascentM: Double): Double = distanceM / 1000.0 / 5.0 * 60.0 + ascentM / 10.0
}

/** Incremental version of [StatsCalc.ascentDescent] for live recording: feed heights one by one. */
class AscentTracker(private val threshold: Double = 3.0) {
    private var ref: Double? = null
    var ascent = 0.0; private set
    var descent = 0.0; private set
    fun add(e: Double) {
        val r = ref
        if (r == null) { ref = e; return }
        val d = e - r
        if (d >= threshold) { ascent += d; ref = e } else if (d <= -threshold) { descent += -d; ref = e }
    }
}
