package app.waymark.geo

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/**
 * Ground height from the pack's dem.bin (OS Terrain 50: 50 m grid). Used for elevation profiles and
 * for ascent/descent, which are far steadier from a terrain model than from raw GPS altitude.
 * See tools/pipeline/build_dem.py for the file layout.
 */
class Elevation private constructor(
    private val raf: RandomAccessFile,
    private val tilesX: Int, private val tilesY: Int, private val cells: Int, private val cellSize: Double,
    private val offsets: LongArray, private val lengths: IntArray,
) {
    private val cache = object : LinkedHashMap<Int, ShortArray?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ShortArray?>?) = size > 16
    }

    /** Decimetre heights of one tile, rows north to south, or null if the tile is all sea / absent. */
    @Synchronized
    private fun tile(tx: Int, ty: Int): ShortArray? {
        if (tx !in 0 until tilesX || ty !in 0 until tilesY) return null
        val key = ty * tilesX + tx
        if (cache.containsKey(key)) return cache[key]
        val len = lengths[key]
        val tile: ShortArray? = if (len == 0) null else {
            val comp = ByteArray(len)
            raf.seek(offsets[key]); raf.readFully(comp)
            val raw = ByteArray(cells * cells * 2)
            val inf = Inflater()
            inf.setInput(comp)
            var n = 0
            while (n < raw.size && !inf.finished()) n += inf.inflate(raw, n, raw.size - n)
            inf.end()
            val sb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val out = ShortArray(cells * cells)
            sb.get(out)
            // undo the horizontal delta predictor
            for (r in 0 until cells) {
                var acc = 0
                for (c in 0 until cells) { acc += out[r * cells + c]; out[r * cells + c] = acc.toShort() }
            }
            out
        }
        cache[key] = tile
        return tile
    }

    /** Height of the global cell (gx, gy) in decimetres; gy counts northwards. Null when there is no data. */
    private fun cell(gx: Int, gy: Int): Int? {
        if (gx < 0 || gy < 0) return null
        val t = tile(gx / cells, gy / cells) ?: return null
        return t[(cells - 1 - gy % cells) * cells + gx % cells].toInt()
    }

    /** Ground height in metres at a National Grid position (bilinear between cell centres), or null off-grid. */
    fun at(e: Double, n: Double): Double? {
        val fx = e / cellSize - 0.5
        val fy = n / cellSize - 0.5
        val x0 = Math.floor(fx).toInt(); val y0 = Math.floor(fy).toInt()
        val tx = fx - x0; val ty = fy - y0
        val centre = cell(if (tx < 0.5) x0 else x0 + 1, if (ty < 0.5) y0 else y0 + 1) ?: return null
        fun v(x: Int, y: Int) = (cell(x, y) ?: centre) / 10.0
        val h = v(x0, y0) * (1 - tx) * (1 - ty) + v(x0 + 1, y0) * tx * (1 - ty) + v(x0, y0 + 1) * (1 - tx) * ty + v(x0 + 1, y0 + 1) * tx * ty
        return h
    }

    fun at(p: LatLon, ostn: Ostn15): Double? = ostn.toEastNorth(p)?.let { at(it.easting, it.northing) }

    fun close() = runCatching { raf.close() }

    companion object {
        fun open(file: File?): Elevation? {
            if (file == null || !file.isFile) return null
            return runCatching {
                val raf = RandomAccessFile(file, "r")
                val head = ByteArray(24); raf.readFully(head)
                val b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
                val magic = ByteArray(4).also { b.get(it) }
                require(String(magic, Charsets.US_ASCII) == "WMDM") { "not a dem.bin" }
                require(b.int == 1)
                val tx = b.int; val ty = b.int; val cells = b.int; val size = b.float.toDouble()
                val idx = ByteArray(tx * ty * 8); raf.readFully(idx)
                val ib = ByteBuffer.wrap(idx).order(ByteOrder.LITTLE_ENDIAN)
                val offs = LongArray(tx * ty); val lens = IntArray(tx * ty)
                for (i in 0 until tx * ty) { offs[i] = ib.int.toLong() and 0xffffffffL; lens[i] = ib.int }
                Elevation(raf, tx, ty, cells, size, offs, lens)
            }.getOrNull()
        }
    }
}
