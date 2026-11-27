package app.waymark.pack

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.waymark.Prefs
import java.io.File
import java.io.FileNotFoundException
import org.json.JSONObject

/**
 * A "pack" is a folder of offline map data for one region (or all of Great Britain):
 *
 *   basemap.pmtiles   OS Open Zoomstack vector tiles (required)
 *   paths.pmtiles     OpenStreetMap footpaths / bridleways / tracks
 *   places.db         names + postcodes search database
 *   dem.bin           elevation grid for profiles
 *   manifest.json     name, build date, bounding box, attributions
 *
 * Packs live in the app's own external files folder, so no storage permission is needed and the
 * files can be put there with `adb push`, a USB cable, or the in-app importer.
 */
data class PackManifest(
    val name: String,
    val builtAt: String?,
    /** minLon, minLat, maxLon, maxLat */
    val bbox: DoubleArray?,
    val attribution: String?,
    /** file name to expected size in bytes, if the manifest lists them */
    val files: Map<String, Long>? = null,
)

data class PackInfo(
    val id: String,
    val dir: File,
    val basemap: File?,
    val paths: File?,
    val places: File?,
    val dem: File?,
    val manifest: PackManifest?,
    val graph: File? = null,
) {
    /** Copy problems found by comparing file sizes with the manifest. Empty means the pack looks complete. */
    val problems: List<String> by lazy {
        manifest?.files?.let { want -> PackCheck.problems(want) { n -> File(dir, n).takeIf { it.isFile }?.length() } } ?: emptyList()
    }
    val usable get() = basemap != null && problems.none { it.startsWith("basemap") }
    val title get() = manifest?.name ?: id
    val sizeBytes get() = listOfNotNull(basemap, paths, places, dem, graph).sumOf { it.length() }
}

class PackManager(private val context: Context, private val prefs: Prefs) {
    val root: File = (context.getExternalFilesDir("packs") ?: File(context.filesDir, "packs")).also { it.mkdirs() }

    fun list(): List<PackInfo> =
        (root.listFiles { f -> f.isDirectory } ?: emptyArray()).sortedBy { it.name }.map { read(it) }

    private fun read(dir: File): PackInfo {
        fun f(n: String) = File(dir, n).takeIf { it.isFile && it.length() > 0 }
        val manifest = f("manifest.json")?.let {
            runCatching {
                val j = JSONObject(it.readText())
                PackManifest(
                    j.optString("name", dir.name), j.optString("builtAt").ifBlank { null },
                    j.optJSONArray("bbox")?.let { a -> DoubleArray(a.length()) { i -> a.getDouble(i) } },
                    j.optString("attribution").ifBlank { null },
                    j.optJSONObject("files")?.let { o -> o.keys().asSequence().associateWith { k -> o.getLong(k) } },
                )
            }.getOrNull()
        }
        return PackInfo(dir.name, dir, f("basemap.pmtiles"), f("paths.pmtiles"), f("places.db"), f("dem.bin"), manifest, f("routing.bin"))
    }

    /** The pack the app should use: the user's choice if it still exists, else the biggest usable one. */
    fun active(): PackInfo? {
        val all = list().filter { it.usable }
        return all.firstOrNull { it.id == prefs.activePack } ?: all.maxByOrNull { it.sizeBytes }
    }

    fun setActive(id: String) { prefs.activePack = id }

    fun delete(id: String) {
        File(root, id).takeIf { it.parentFile == root }?.deleteRecursively()
        if (prefs.activePack == id) prefs.activePack = null
    }

    /** Copies a file the user picked (Files app, USB drive, cloud) into a pack folder, reporting progress. */
    fun importFile(uri: Uri, packId: String, onProgress: (copied: Long, total: Long) -> Unit): String {
        val resolver = context.contentResolver
        var name = "file"
        var size = -1L
        resolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
            }
        }
        // only accept the file names the app understands; never write outside the pack folder
        val target = when {
            name.endsWith("basemap.pmtiles") -> "basemap.pmtiles"
            name.endsWith("paths.pmtiles") -> "paths.pmtiles"
            name.endsWith("places.db") -> "places.db"
            name.endsWith("dem.bin") -> "dem.bin"
            name.endsWith("routing.bin") -> "routing.bin"
            name.endsWith("manifest.json") -> "manifest.json"
            else -> throw IllegalArgumentException("Not a Murin pack file: $name")
        }
        val dir = File(root, packId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifBlank { "pack" }).also { it.mkdirs() }
        val tmp = File(dir, "$target.part")
        val input = resolver.openInputStream(uri) ?: throw FileNotFoundException(name)
        input.use { ins ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(1 shl 20)
                var copied = 0L
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    copied += n
                    onProgress(copied, size)
                }
            }
        }
        val dest = File(dir, target)
        dest.delete()
        check(tmp.renameTo(dest)) { "Could not finish writing $target" }
        return target
    }

    fun freeSpaceBytes(): Long = root.usableSpace
}
