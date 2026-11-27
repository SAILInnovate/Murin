package app.waymark.pack

import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ReleasePart(val asset: String, val size: Long)

data class ReleaseFile(val target: String, val size: Long, val parts: List<ReleasePart>) {
    /** Friendly label shown to the user while downloading instead of raw file names. */
    val friendlyLabel: String
        get() = when (target) {
            "basemap.pmtiles" -> "Map tiles & contours"
            "paths.pmtiles" -> "Footpaths & bridleways"
            "routing.bin" -> "Walking route graph"
            "dem.bin" -> "Elevation & hill heights"
            "places.db" -> "Place & postcode search"
            "manifest.json" -> "Pack details"
            else -> target
        }
}

data class ReleaseCatalog(
    val id: String,
    val name: String,
    val builtAt: String?,
    val totalBytes: Long,
    val files: List<ReleaseFile>,
)

data class DownloadState(
    val status: Status = Status.IDLE,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = DEFAULT_GB_BYTES,
    val currentLabel: String = "",
    val error: String? = null,
) {
    enum class Status { IDLE, CHECKING, DOWNLOADING, DONE, ERROR, CANCELLED }

    val active get() = status == Status.CHECKING || status == Status.DOWNLOADING
    val fraction: Float get() = if (totalBytes > 0L) (downloadedBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f) else 0f

    companion object {
        const val DEFAULT_GB_BYTES = 4_169_750_163L
    }
}

/** Shared observable state for the foreground pack download service. */
object PackDownloadBus {
    private val _state = MutableStateFlow(DownloadState())
    val state: StateFlow<DownloadState> = _state.asStateFlow()

    internal fun update(block: (DownloadState) -> DownloadState) {
        _state.value = block(_state.value)
    }

    fun clearErrorOrDone() {
        val s = _state.value.status
        if (s == DownloadState.Status.ERROR || s == DownloadState.Status.CANCELLED || s == DownloadState.Status.DONE) {
            _state.value = DownloadState()
        }
    }
}

/** Pure helpers for catalog parsing and multi-part resume calculations (unit tested without Android). */
object PackDownloadPlan {
    const val RELEASE_BASE_URL = "https://github.com/SAILInnovate/Murin/releases/download/maps-gb/"
    const val CATALOG_ASSET = "gb-release.json"
    const val FREE_SPACE_HEADROOM_BYTES = 150_000_000L

    fun parseCatalog(jsonText: String): ReleaseCatalog {
        val j = JsonParser.parseString(jsonText).asJsonObject
        val arr = j.getAsJsonArray("files")
        val files = buildList {
            for (el in arr) {
                val fo = el.asJsonObject
                val pArr = fo.getAsJsonArray("parts")
                val parts = buildList {
                    for (pel in pArr) {
                        val po = pel.asJsonObject
                        add(ReleasePart(po.get("asset").asString, po.get("size").asLong))
                    }
                }
                add(ReleaseFile(fo.get("target").asString, fo.get("size").asLong, parts))
            }
        }
        val total = j.get("totalBytes")?.takeIf { !it.isJsonNull }?.asLong?.takeIf { it > 0L } ?: files.sumOf { it.size }
        val id = j.get("id")?.takeIf { !it.isJsonNull }?.asString?.ifBlank { null } ?: "gb"
        val name = j.get("name")?.takeIf { !it.isJsonNull }?.asString?.ifBlank { null } ?: "Great Britain"
        val builtAt = j.get("builtAt")?.takeIf { !it.isJsonNull }?.asString?.ifBlank { null }
        return ReleaseCatalog(
            id = id,
            name = name,
            builtAt = builtAt,
            totalBytes = total,
            files = files,
        )
    }

    data class PartStep(val part: ReleasePart, val targetOffset: Long, val partResumeOffset: Long)

    /**
     * Given how many bytes of `target.part` are already on disk, returns the remaining parts to fetch
     * and the exact byte offset into each part for an HTTP Range resume.
     */
    fun remainingParts(existingPartBytes: Long, parts: List<ReleasePart>): List<PartStep> {
        val safeHave = existingPartBytes.coerceAtLeast(0L)
        val steps = ArrayList<PartStep>()
        var offset = 0L
        for (p in parts) {
            val partEnd = offset + p.size
            if (safeHave < partEnd) {
                val resumeInPart = (safeHave - offset).coerceAtLeast(0L)
                steps += PartStep(p, offset, resumeInPart)
            }
            offset = partEnd
        }
        return steps
    }

    /** Bytes already present on disk (completed files + partial files) for accurate initial progress & free-space check. */
    fun existingBytes(catalog: ReleaseCatalog, dir: File): Long =
        catalog.files.sumOf { f ->
            val dest = File(dir, f.target)
            if (dest.isFile && dest.length() == f.size) {
                f.size
            } else {
                val part = File(dir, "${f.target}.part")
                if (part.isFile) part.length().coerceAtMost(f.size) else 0L
            }
        }
}

class CancelledException : IOException("Cancelled")

/**
 * Downloads a Murin offline map pack from GitHub Releases directly into [packRoot]/[catalog.id],
 * streaming split release assets straight into each target file with HTTP Range resume and retry.
 */
class PackDownloader(
    private val packRoot: File,
    private val baseUrl: String = PackDownloadPlan.RELEASE_BASE_URL,
) {
    fun download(
        cancelled: AtomicBoolean,
        onState: (DownloadState) -> Unit,
    ): ReleaseCatalog {
        onState(DownloadState(status = DownloadState.Status.CHECKING, currentLabel = "Checking map details…"))
        val catalogJson = fetchText(baseUrl + PackDownloadPlan.CATALOG_ASSET, cancelled)
        val catalog = PackDownloadPlan.parseCatalog(catalogJson)
        val dir = File(packRoot, catalog.id).also { it.mkdirs() }

        val alreadyHave = PackDownloadPlan.existingBytes(catalog, dir)
        val remainingNeeded = (catalog.totalBytes - alreadyHave).coerceAtLeast(0L)
        val freeBytes = packRoot.usableSpace
        if (remainingNeeded > 0L && freeBytes < remainingNeeded + PackDownloadPlan.FREE_SPACE_HEADROOM_BYTES) {
            val needGb = (remainingNeeded + PackDownloadPlan.FREE_SPACE_HEADROOM_BYTES) / 1_000_000_000.0
            val freeGb = freeBytes / 1_000_000_000.0
            throw IOException("Needs %.1f GB free space (this phone has %.1f GB free).".format(needGb, freeGb))
        }

        var completedBeforeCurrent = 0L
        // Count already-finished files first so progress never jumps backwards
        val finishedTargets = catalog.files.filter { f ->
            val dest = File(dir, f.target)
            dest.isFile && dest.length() == f.size
        }.map { it.target }.toSet()
        completedBeforeCurrent = catalog.files.filter { it.target in finishedTargets }.sumOf { it.size }

        onState(
            DownloadState(
                status = DownloadState.Status.DOWNLOADING,
                downloadedBytes = alreadyHave,
                totalBytes = catalog.totalBytes,
                currentLabel = "Starting download…",
            ),
        )

        for (fileSpec in catalog.files) {
            if (cancelled.get()) throw CancelledException()
            if (fileSpec.target in finishedTargets) continue

            val dest = File(dir, fileSpec.target)
            val tmp = File(dir, "${fileSpec.target}.part")
            // If an oversized/stale partial file exists from a different build, start this file fresh
            if (tmp.isFile && tmp.length() > fileSpec.size) tmp.delete()

            downloadFileWithRetries(fileSpec, tmp, cancelled) { fileBytesNow ->
                onState(
                    DownloadState(
                        status = DownloadState.Status.DOWNLOADING,
                        downloadedBytes = (completedBeforeCurrent + fileBytesNow).coerceAtMost(catalog.totalBytes),
                        totalBytes = catalog.totalBytes,
                        currentLabel = fileSpec.friendlyLabel,
                    ),
                )
            }

            if (tmp.length() != fileSpec.size) {
                throw IOException("${fileSpec.friendlyLabel} finished with unexpected size (${tmp.length()} vs ${fileSpec.size}).")
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                throw IOException("Could not save ${fileSpec.friendlyLabel} on this phone.")
            }
            completedBeforeCurrent += fileSpec.size
        }

        onState(
            DownloadState(
                status = DownloadState.Status.DONE,
                downloadedBytes = catalog.totalBytes,
                totalBytes = catalog.totalBytes,
                currentLabel = "${catalog.name} ready offline",
            ),
        )
        return catalog
    }

    private fun downloadFileWithRetries(
        spec: ReleaseFile,
        tmp: File,
        cancelled: AtomicBoolean,
        onFileProgress: (Long) -> Unit,
    ) {
        val backoffsMs = longArrayOf(1500L, 3500L, 6000L)
        var attempt = 0
        while (true) {
            try {
                downloadFileOnce(spec, tmp, cancelled, onFileProgress)
                return
            } catch (e: CancelledException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= backoffsMs.size || cancelled.get()) throw e
                Thread.sleep(backoffsMs[attempt++])
            }
        }
    }

    private fun downloadFileOnce(
        spec: ReleaseFile,
        tmp: File,
        cancelled: AtomicBoolean,
        onFileProgress: (Long) -> Unit,
    ) {
        val currentLen = if (tmp.isFile) tmp.length() else 0L
        val steps = PackDownloadPlan.remainingParts(currentLen, spec.parts)
        if (steps.isEmpty()) {
            onFileProgress(spec.size)
            return
        }

        val buf = ByteArray(1 shl 18) // 256 KB streaming buffer
        RandomAccessFile(tmp, "rw").use { raf ->
            for (step in steps) {
                if (cancelled.get()) throw CancelledException()
                val url = baseUrl + step.part.asset
                val rangeStart = step.partResumeOffset
                val conn = openFollowingRedirects(url, rangeStart)
                try {
                    val code = conn.responseCode
                    val writeOffset = when {
                        rangeStart > 0L && code == HttpURLConnection.HTTP_PARTIAL -> step.targetOffset + rangeStart
                        code == HttpURLConnection.HTTP_OK -> {
                            // Server ignored Range or we started at 0: write from start of this part cleanly
                            raf.setLength(step.targetOffset)
                            step.targetOffset
                        }
                        else -> throw IOException("Server returned HTTP $code for ${spec.friendlyLabel}")
                    }
                    raf.seek(writeOffset)
                    var filePos = writeOffset
                    var lastReport = System.currentTimeMillis()
                    onFileProgress(filePos)

                    conn.inputStream.use { ins ->
                        while (true) {
                            if (cancelled.get()) throw CancelledException()
                            val n = ins.read(buf)
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            filePos += n
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 250L) {
                                lastReport = now
                                onFileProgress(filePos)
                            }
                        }
                    }
                    val expectedEnd = step.targetOffset + step.part.size
                    if (filePos != expectedEnd) {
                        throw IOException("Connection dropped early while downloading ${spec.friendlyLabel}")
                    }
                    onFileProgress(filePos)
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    private fun fetchText(url: String, cancelled: AtomicBoolean): String {
        if (cancelled.get()) throw CancelledException()
        val conn = openFollowingRedirects(url, 0L)
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IOException("Could not reach map server (HTTP $code). Check your internet connection.")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Manually follows HTTP redirects so the Range header survives GitHub -> CDN host redirects. */
    private fun openFollowingRedirects(startUrl: String, rangeStart: Long): HttpURLConnection {
        var current = startUrl
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Murin-Android")
                if (rangeStart > 0L) setRequestProperty("Range", "bytes=$rangeStart-")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IOException("Redirect missing Location header")
                current = URL(URL(current), loc).toString()
            } else {
                return conn
            }
        }
        throw IOException("Too many redirects while fetching map data")
    }
}
