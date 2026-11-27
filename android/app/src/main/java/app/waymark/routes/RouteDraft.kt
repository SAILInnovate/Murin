package app.waymark.routes

import app.waymark.geo.LatLon

/**
 * A route being planned: the points the user tapped (anchors) and the line between each consecutive pair (legs).
 * It is immutable; each edit returns a new draft, which makes undo trivial and keeps it safe to share with the UI.
 */
data class RouteDraft(
    val anchors: List<LatLon> = emptyList(),
    /** legs[i] joins anchors[i] to anchors[i + 1]; each includes both end points. */
    val legs: List<List<LatLon>> = emptyList(),
    val snapped: Boolean = false,
) {
    init { require(legs.size == maxOf(0, anchors.size - 1)) { "legs must be anchors - 1" } }

    val isEmpty get() = anchors.isEmpty()

    /** The whole line, with the shared end point of each leg only once. */
    val line: List<LatLon>
        get() {
            if (anchors.size == 1) return anchors
            val out = ArrayList<LatLon>(legs.sumOf { it.size })
            legs.forEachIndexed { i, leg -> out.addAll(if (i == 0) leg else leg.drop(1)) }
            return out
        }

    fun withFirst(p: LatLon) = RouteDraft(listOf(p), emptyList(), snapped)
    fun withLeg(p: LatLon, leg: List<LatLon>) = copy(anchors = anchors + p, legs = legs + listOf(leg))

    fun undo(): RouteDraft = when (anchors.size) {
        0 -> this
        1 -> RouteDraft(snapped = snapped)
        else -> copy(anchors = anchors.dropLast(1), legs = legs.dropLast(1))
    }

    fun reversed() = copy(anchors = anchors.reversed(), legs = legs.reversed().map { it.reversed() })

    /** Index into [line] of each anchor, so the saved route can remember which vertices the user placed. */
    fun anchorIndices(): List<Int> {
        if (anchors.isEmpty()) return emptyList()
        val idx = ArrayList<Int>(anchors.size)
        var at = 0
        idx += 0
        legs.forEach { leg -> at += leg.size - 1; idx += at }
        return idx
    }

    companion object {
        /** Rebuilds a draft from a saved line and the indices of its anchors. */
        fun fromLine(line: List<LatLon>, anchorIdx: List<Int>, snapped: Boolean): RouteDraft {
            val idx = anchorIdx.filter { it in line.indices }.distinct().sorted().ifEmpty { listOfNotNull(0, line.lastIndex.takeIf { it > 0 }) }
            if (line.isEmpty()) return RouteDraft(snapped = snapped)
            val anchors = idx.map { line[it] }
            val legs = (0 until idx.size - 1).map { line.subList(idx[it], idx[it + 1] + 1) }
            return RouteDraft(anchors, legs, snapped)
        }
    }
}
