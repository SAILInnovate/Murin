package app.waymark.routes

import app.waymark.geo.LatLon
import app.waymark.pack.PackInfo

/** Finds a line between two points. */
interface Router {
    /** A polyline from [from] to [to] (both included), or null if no way was found. */
    suspend fun route(from: LatLon, to: LatLon): List<LatLon>?
    val followsPaths: Boolean
}

/** Straight line between the points: what you get with "snap to paths" off, or when a pack has no path data. */
object StraightRouter : Router {
    override suspend fun route(from: LatLon, to: LatLon) = listOf(from, to)
    override val followsPaths = false
}

object Routers {
    private var cached: GraphRouter? = null
    private var cachedPath: String? = null

    /** The best router the pack can support. The graph file is opened once and reused between taps. */
    @Synchronized
    fun forPack(pack: PackInfo?, snap: Boolean): Router {
        if (!snap) return StraightRouter
        val f = pack?.graph
        if (f?.path != cachedPath) {
            cached?.close()
            cached = GraphRouter.open(f)
            cachedPath = f?.path
        }
        return cached ?: StraightRouter
    }
}
