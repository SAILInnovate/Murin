package app.waymark.routes

import app.waymark.geo.LatLon
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * "Snap to paths": walking routes over the pack's routing.bin graph (see tools/pipeline/build_routing.py).
 *
 * The graph is read straight from a memory-mapped file, so a whole-of-Great-Britain graph costs almost no RAM:
 * only the corridor a search actually touches is paged in. A tapped point is snapped to the nearest path
 * (not the nearest junction, which could be a kilometre away) and A* finds the cheapest way between the two
 * snapped points. Cost is distance times a per-class multiplier, so rights of way and paths are preferred
 * to roads, and big roads are avoided unless there is no alternative.
 */
class GraphRouter private constructor(
    private val nodes: ByteBuffer, private val adjIndex: ByteBuffer, private val adjList: ByteBuffer,
    private val edges: ByteBuffer, private val geom: ByteBuffer, private val gridIndex: ByteBuffer, private val gridEdges: ByteBuffer,
    private val nNodes: Int, val nEdges: Int, private val cols: Int, private val rows: Int,
    private val lat0: Double, private val lon0: Double, private val cellLat: Double, private val cellLon: Double,
    private val closer: () -> Unit,
) : Router {
    override val followsPaths = true

    // ---- raw access -------------------------------------------------------------------------------
    private fun nodeLat(n: Int) = nodes.getInt(n * 8) / 1e7
    private fun nodeLon(n: Int) = nodes.getInt(n * 8 + 4) / 1e7
    private fun eU(e: Int) = edges.getInt(e * 20)
    private fun eV(e: Int) = edges.getInt(e * 20 + 4)
    private fun eLen(e: Int) = edges.getFloat(e * 20 + 8)
    private fun eGeomOff(e: Int) = edges.getInt(e * 20 + 12)
    private fun eGeomN(e: Int) = edges.getShort(e * 20 + 16).toInt() and 0xffff
    private fun eClass(e: Int) = edges.get(e * 20 + 18).toInt() and 0xff
    private fun mult(e: Int) = MULT[eClass(e).coerceIn(0, MULT.lastIndex)]

    /** An edge's points from its first node to its second, as a flat array of lat, lon pairs. */
    private fun polyline(e: Int): DoubleArray {
        val n = eGeomN(e); val off = eGeomOff(e)
        val out = DoubleArray((n + 2) * 2)
        val u = eU(e); val v = eV(e)
        out[0] = nodeLat(u); out[1] = nodeLon(u)
        for (i in 0 until n) { out[2 + i * 2] = geom.getInt((off + i) * 8) / 1e7; out[3 + i * 2] = geom.getInt((off + i) * 8 + 4) / 1e7 }
        out[(n + 1) * 2] = nodeLat(v); out[(n + 1) * 2 + 1] = nodeLon(v)
        return out
    }

    // ---- snapping ---------------------------------------------------------------------------------
    private class Snap(val edge: Int, val point: LatLon, val alongM: Double, val totalM: Double, val distM: Double) {
        /** Position along the edge as 0..1, so slicing the edge never depends on a second length measurement. */
        val frac get() = if (totalM > 0) (alongM / totalM).coerceIn(0.0, 1.0) else 0.0
    }

    private fun metres(lat: Double, aLat: Double, aLon: Double, bLat: Double, bLon: Double, lonScale: Double) =
        hypot((bLat - aLat) * LAT_M, (bLon - aLon) * lonScale)

    private fun lengthOf(poly: DoubleArray, cosLat: Double): Double {
        var t = 0.0
        for (i in 0 until poly.size / 2 - 1) t += hypot((poly[i * 2 + 2] - poly[i * 2]) * LAT_M, (poly[i * 2 + 3] - poly[i * 2 + 1]) * LON_M * cosLat)
        return t
    }

    /** The nearest point on any path within [MAX_SNAP_M] of [p], or null. */
    private fun snap(p: LatLon): Snap? {
        val r0 = floor((p.lat - lat0) / cellLat).toInt()
        val c0 = floor((p.lon - lon0) / cellLon).toInt()
        val cosLat = cos(Math.toRadians(p.lat))
        val lonScale = LON_M * cosLat
        val seen = HashSet<Int>()
        var best: Snap? = null
        for (radius in 1..2) {
            for (r in (r0 - radius)..(r0 + radius)) for (c in (c0 - radius)..(c0 + radius)) {
                if (r !in 0 until rows || c !in 0 until cols) continue
                val cell = r * cols + c
                val from = gridIndex.getInt(cell * 4); val to = gridIndex.getInt(cell * 4 + 4)
                for (k in from until to) {
                    val e = gridEdges.getInt(k * 4)
                    if (!seen.add(e)) continue
                    val poly = polyline(e)
                    var run = 0.0
                    var bestHere = Double.MAX_VALUE; var bestAlong = 0.0; var bLat = 0.0; var bLon = 0.0
                    for (i in 0 until poly.size / 2 - 1) {
                        val aLat = poly[i * 2]; val aLon = poly[i * 2 + 1]; val bLa = poly[i * 2 + 2]; val bLo = poly[i * 2 + 3]
                        val ax = (aLon - p.lon) * lonScale; val ay = (aLat - p.lat) * LAT_M
                        val dx = (bLo - aLon) * lonScale; val dy = (bLa - aLat) * LAT_M
                        val len2 = dx * dx + dy * dy
                        val t = if (len2 == 0.0) 0.0 else ((-ax) * dx + (-ay) * dy).div(len2).coerceIn(0.0, 1.0)
                        val d = hypot(ax + t * dx, ay + t * dy)
                        if (d < bestHere) { bestHere = d; bestAlong = run + t * Math.sqrt(len2); bLat = aLat + (bLa - aLat) * t; bLon = aLon + (bLo - aLon) * t }
                        run += Math.sqrt(len2)
                    }
                    if (bestHere < (best?.distM ?: Double.MAX_VALUE)) best = Snap(e, LatLon(bLat, bLon), bestAlong, run, bestHere)
                }
            }
            val b = best
            // radius 1 already covers at least ~350 m in every direction; only widen if nothing close was found
            if (b != null && b.distM <= MAX_SNAP_M) return b
        }
        return best?.takeIf { it.distM <= MAX_SNAP_M }
    }

    // ---- search -----------------------------------------------------------------------------------
    /** Open-addressing node table: best cost so far, and how each node was reached. */
    private class Visited(capacityPow: Int) {
        val mask = (1 shl capacityPow) - 1
        val keys = IntArray(1 shl capacityPow) { -1 }
        val g = FloatArray(1 shl capacityPow)
        val viaEdge = IntArray(1 shl capacityPow)
        val viaNode = IntArray(1 shl capacityPow)
        var size = 0
        fun slot(n: Int): Int {
            var i = (n * -1640531527) ushr 8 and mask
            while (keys[i] != -1 && keys[i] != n) i = (i + 1) and mask
            return i
        }
        val full get() = size > (mask + 1) / 2
    }

    /** Binary min-heap of (priority, node) packed into a Long: positive float bits sort like the floats. */
    private class Heap {
        var a = LongArray(1024); var n = 0
        fun push(f: Float, node: Int) {
            if (n == a.size) a = a.copyOf(n * 2)
            var i = n++
            val v = (java.lang.Float.floatToRawIntBits(f).toLong() shl 32) or node.toLong()
            while (i > 0) { val p = (i - 1) / 2; if (a[p] <= v) break; a[i] = a[p]; i = p }
            a[i] = v
        }
        fun peekPriority() = java.lang.Float.intBitsToFloat((a[0] ushr 32).toInt())
        fun pop(): Int {
            val top = a[0]; val last = a[--n]
            var i = 0
            while (true) {
                var c = 2 * i + 1; if (c >= n) break
                if (c + 1 < n && a[c + 1] < a[c]) c++
                if (a[c] >= last) break
                a[i] = a[c]; i = c
            }
            if (n > 0) a[i] = last
            return (top and 0xffffffffL).toInt()
        }
        val isEmpty get() = n == 0
    }

    /** The part of an edge between two positions given as fractions (0..1) of its length, either order. */
    private fun sub(poly: DoubleArray, fromFrac: Double, toFrac: Double): List<LatLon> {
        val n = poly.size / 2
        val cosLat = cos(Math.toRadians(poly[0]))
        val seg = DoubleArray(n - 1) { i -> hypot((poly[i * 2 + 2] - poly[i * 2]) * LAT_M, (poly[i * 2 + 3] - poly[i * 2 + 1]) * LON_M * cosLat) }
        val total = seg.sum()
        val lo = min(fromFrac, toFrac).coerceIn(0.0, 1.0) * total
        val hi = max(fromFrac, toFrac).coerceIn(0.0, 1.0) * total
        fun at(i: Int) = LatLon(poly[i * 2], poly[i * 2 + 1])
        fun pointAt(d: Double): LatLon {
            var run = 0.0
            for (i in 0 until n - 1) {
                if (d <= run + seg[i] || i == n - 2) {
                    val t = if (seg[i] == 0.0) 0.0 else ((d - run) / seg[i]).coerceIn(0.0, 1.0)
                    val a = at(i); val b = at(i + 1)
                    return LatLon(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
                }
                run += seg[i]
            }
            return at(0)
        }
        val out = ArrayList<LatLon>()
        out += pointAt(lo)
        var run = 0.0
        for (i in 0 until n - 1) {
            run += seg[i]
            if (run > lo && run < hi) out += at(i + 1)        // original vertices strictly between the two ends
        }
        out += pointAt(hi)
        if (fromFrac > toFrac) out.reverse()
        return out
    }

    /** One search at a time: the search tables are per-call, but the memory-mapped buffers' positions are shared. */
    override suspend fun route(from: LatLon, to: LatLon): List<LatLon>? = synchronized(this) { search(from, to) }

    private fun search(from: LatLon, to: LatLon): List<LatLon>? {
        val s = snap(from) ?: return null
        val t = snap(to) ?: return null
        val cosLat = cos(Math.toRadians((from.lat + to.lat) / 2))   // for the A* heuristic only

        val sPoly = polyline(s.edge); val tPoly = polyline(t.edge)
        val sMult = mult(s.edge); val tMult = mult(t.edge)
        val tU = eU(t.edge); val tV = eV(t.edge)
        val tExtraU = t.alongM * tMult; val tExtraV = (t.totalM - t.alongM) * tMult

        var best = Double.MAX_VALUE
        var bestSink = -1
        if (s.edge == t.edge) best = abs(s.alongM - t.alongM) * sMult     // both on one stretch of path

        val vis = Visited(21); val heap = Heap()
        fun h(n: Int): Float = (metres(0.0, nodeLat(n), nodeLon(n), t.point.lat, t.point.lon, LON_M * cosLat) * MIN_MULT).toFloat()
        fun relax(n: Int, g: Float, viaE: Int, viaN: Int) {
            val i = vis.slot(n)
            if (vis.keys[i] == -1) { vis.keys[i] = n; vis.size++ } else if (vis.g[i] <= g) return
            vis.g[i] = g; vis.viaEdge[i] = viaE; vis.viaNode[i] = viaN
            heap.push(g + h(n), n)
        }
        relax(eU(s.edge), (s.alongM * sMult).toFloat(), -1, -1)
        relax(eV(s.edge), ((s.totalM - s.alongM) * sMult).toFloat(), -1, -1)

        var expanded = 0
        while (!heap.isEmpty) {
            if (heap.peekPriority() >= best) break
            val n = heap.pop()
            val gi = vis.slot(n); val g = vis.g[gi]
            if (n == tU || n == tV) {
                val total = g + if (n == tU) tExtraU else tExtraV
                if (total < best) { best = total; bestSink = n }
            }
            if (++expanded > MAX_EXPANDED || vis.full) return null
            val from0 = adjIndex.getInt(n * 4); val to0 = adjIndex.getInt(n * 4 + 4)
            for (k in from0 until to0) {
                val e = adjList.getInt(k * 4)
                val u = eU(e); val v = eV(e)
                val m = if (u == n) v else u
                relax(m, g + (eLen(e) * mult(e)).toFloat(), e, n)
            }
        }
        if (best == Double.MAX_VALUE) return null

        val out = ArrayList<LatLon>()
        out += from; out += s.point
        if (bestSink == -1) {
            out += sub(sPoly, s.frac, t.frac)                          // along the one edge
        } else {
            // walk back from the sink to a source, collecting edges
            val chain = ArrayList<Pair<Int, Int>>()                  // (edge, node we came from)
            var n = bestSink
            while (true) {
                val i = vis.slot(n)
                if (vis.viaEdge[i] == -1) break
                chain += vis.viaEdge[i] to vis.viaNode[i]
                n = vis.viaNode[i]
            }
            val source = n
            // from the snapped start along its own edge to the source node
            out += sub(sPoly, s.frac, if (source == eU(s.edge)) 0.0 else 1.0)
            for ((e, fromNode) in chain.asReversed()) {
                val p = polyline(e)
                val pts = ArrayList<LatLon>(p.size / 2)
                for (i in 0 until p.size / 2) pts += LatLon(p[i * 2], p[i * 2 + 1])
                out += if (eU(e) == fromNode) pts else pts.asReversed()
            }
            // and from the sink node along the target edge to the snapped end
            out += sub(tPoly, if (bestSink == tU) 0.0 else 1.0, t.frac)
        }
        out += t.point; out += to
        // drop repeats, including the few-millimetre ones left by floating point where two pieces meet
        val clean = ArrayList<LatLon>(out.size)
        for (p in out) if (clean.isEmpty() || clean.last().distanceTo(p) > 0.05) clean += p
        if (clean.size == 1) clean += to
        return clean
    }

    fun close() = closer()

    companion object {
        private const val LAT_M = 110_540.0
        private const val LON_M = 111_320.0
        /** A tap further than this from any path is "not on a path": the planner then draws a straight line. */
        const val MAX_SNAP_M = 300.0
        private const val MAX_EXPANDED = 1_500_000

        /** Walking cost multipliers by class code (must match build_routing.py): paths cheapest, big roads dearest. */
        private val MULT = doubleArrayOf(0.0, 0.85, 1.0, 1.4, 1.05, 1.5, 1.8, 2.5, 3.5, 6.0, 3.0)
        private val MIN_MULT = MULT.drop(1).min()

        /** Opens a pack's routing.bin by memory-mapping it, or returns null if it's missing/invalid. */
        fun open(file: File?): GraphRouter? {
            if (file == null || !file.isFile) return null
            return runCatching {
                val raf = RandomAccessFile(file, "r")
                val ch = raf.channel
                val r = parse(object : Source {
                    override fun header(): ByteBuffer = ch.map(FileChannel.MapMode.READ_ONLY, 0, 124).order(ByteOrder.LITTLE_ENDIAN)
                    override fun section(off: Long, len: Long): ByteBuffer = ch.map(FileChannel.MapMode.READ_ONLY, off, max(len, 1)).order(ByteOrder.LITTLE_ENDIAN)
                }, closer = { runCatching { raf.close() } })
                r
            }.getOrNull()
        }

        /** For tests: the same graph held in memory. */
        fun fromBytes(bytes: ByteArray): GraphRouter = parse(object : Source {
            private val all = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            override fun header(): ByteBuffer = all.duplicate().order(ByteOrder.LITTLE_ENDIAN).also { it.position(0); it.limit(124) }
            override fun section(off: Long, len: Long): ByteBuffer =
                all.duplicate().order(ByteOrder.LITTLE_ENDIAN).also { it.limit((off + len).toInt()); it.position(off.toInt()) }.slice().order(ByteOrder.LITTLE_ENDIAN)
        }, closer = {})

        private interface Source { fun header(): ByteBuffer; fun section(off: Long, len: Long): ByteBuffer }

        private fun parse(src: Source, closer: () -> Unit): GraphRouter {
            val h = src.header()
            val magic = ByteArray(4).also { h.get(it) }
            require(String(magic, Charsets.US_ASCII) == "WMRG") { "not a routing.bin" }
            require(h.int == 1) { "unsupported routing.bin version" }
            val nn = h.int; val ne = h.int; val ng = h.int; val cols = h.int; val rows = h.int
            val lat0 = h.double; val lon0 = h.double; val cLat = h.double; val cLon = h.double
            val off = LongArray(8) { h.long }
            fun sec(i: Int) = src.section(off[i], off[i + 1] - off[i])
            return GraphRouter(sec(0), sec(1), sec(2), sec(3), sec(4), sec(5), sec(6), nn, ne, cols, rows, lat0, lon0, cLat, cLon, closer)
        }
    }
}
