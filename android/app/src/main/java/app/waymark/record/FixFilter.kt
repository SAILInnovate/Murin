package app.waymark.record

import app.waymark.geo.LatLon

/**
 * Decides which GPS fixes become part of a recorded track. Pure logic so it can be tested without a phone.
 *
 *  - fixes with poor accuracy, or that are stale cached positions, are ignored
 *  - one fix that implies an impossible speed is a glitch and is ignored
 *  - three in a row mean the device really is somewhere else (a bad first fix, or a long gap): the filter
 *    stops trusting its old position, and if the track is still tiny, asks for it to be thrown away
 *  - standing still doesn't add distance, so GPS jitter doesn't inflate it
 */
class FixFilter {
    data class Fix(val pos: LatLon, val timeMs: Long, val accuracyM: Float, val ageMs: Long)
    data class Decision(val accept: Boolean, val addedM: Double = 0.0, val resetTrack: Boolean = false)

    private var last: Fix? = null
    private var jumpStreak = 0

    fun reset() { last = null; jumpStreak = 0 }

    /** [recordedPoints] is how many points the track has so far. */
    fun consider(f: Fix, recordedPoints: Int): Decision {
        if (f.accuracyM > MAX_ACCURACY_M) return REJECT
        if (f.ageMs > MAX_AGE_MS) return REJECT
        val prev = last
        if (prev == null) { last = f; return Decision(true) }
        val dt = (f.timeMs - prev.timeMs) / 1000.0
        if (dt <= 0) return REJECT
        val d = prev.pos.distanceTo(f.pos)
        if (d / dt > MAX_SPEED_MS) {
            if (++jumpStreak < 3) return REJECT
            jumpStreak = 0
            last = f
            return Decision(accept = true, addedM = 0.0, resetTrack = recordedPoints < SMALL_TRACK)
        }
        jumpStreak = 0
        if (d < MIN_STEP_M && dt < 30) return REJECT
        last = f
        return Decision(true, d)
    }

    companion object {
        const val MAX_ACCURACY_M = 35f
        const val MAX_AGE_MS = 15_000L
        /** Faster than this between two fixes is a glitch, not a person (even a cyclist or a train is slower). */
        const val MAX_SPEED_MS = 60.0
        const val MIN_STEP_M = 3.0
        const val SMALL_TRACK = 10
        private val REJECT = Decision(false)
    }
}
