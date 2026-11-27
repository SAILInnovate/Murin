package app.waymark.data

import android.content.Context
import app.waymark.geo.LatLon
import app.waymark.gpx.GpxParser
import app.waymark.gpx.GpxPoint
import app.waymark.gpx.GpxWaypoint
import app.waymark.gpx.GpxWriter
import java.io.InputStream
import kotlinx.coroutines.flow.Flow

data class RouteVertex(val pos: LatLon, val ele: Double?, val anchor: Boolean)
data class ImportResult(val routeIds: List<Long>, val names: List<String>, val pinsAdded: Int = 0, val pinsSkipped: Int = 0)

/** Everything that reads/writes tracks and routes, so the UI layer doesn't touch the database directly. */
class Repo(context: Context) {
    private val db = AppDatabase.get(context)
    val tracks: Flow<List<TrackEntity>> = db.tracks().all()
    val routes: Flow<List<RouteEntity>> = db.routes().all()
    val pins: Flow<List<PinEntity>> = db.pins().all()

    suspend fun getPin(id: Long): PinEntity? = db.pins().get(id)
    suspend fun deletePin(id: Long) = db.pins().delete(id)
    suspend fun searchPins(q: String): List<PinEntity> = if (q.isBlank()) emptyList() else db.pins().search(q.trim())

    /** Creates a pin, or updates it when [existingId] is given. Returns its id. */
    suspend fun savePin(existingId: Long?, name: String, note: String, category: PinCategory, pos: LatLon, ele: Double?): Long {
        val dao = db.pins()
        val clean = name.trim().ifBlank { "Pin" }
        val old = existingId?.let { dao.get(it) }
        return if (old != null) {
            dao.update(old.copy(name = clean, note = note.trim(), category = category.id, lat = pos.lat, lon = pos.lon, ele = ele ?: old.ele))
            old.id
        } else {
            dao.insert(PinEntity(name = clean, note = note.trim(), category = category.id, lat = pos.lat, lon = pos.lon, ele = ele, createdAt = System.currentTimeMillis()))
        }
    }

    /** GPX of the chosen pins (or all of them), as (suggested file name, xml). */
    suspend fun pinsGpx(ids: List<Long>? = null): Pair<String, String>? {
        val list = if (ids == null) db.pins().everything() else db.pins().byIds(ids)
        if (list.isEmpty()) return null
        val label = if (list.size == 1) list[0].name else "Murin pins"
        val wpts = list.map { GpxWaypoint(it.name, GpxPoint(LatLon(it.lat, it.lon), it.ele, it.createdAt), it.note.ifBlank { null }, it.category) }
        return label to GpxWriter.writeWaypoints(label, wpts)
    }

    suspend fun trackPoints(id: Long): List<TrackPt> =
        db.tracks().points(id).map { TrackPt(LatLon(it.lat, it.lon), it.ele, it.timeMs) }

    suspend fun routeLine(id: Long): List<RoutePointEntity> = db.routes().points(id)

    suspend fun renameTrack(id: Long, name: String) = db.tracks().rename(id, name.trim().ifBlank { "Untitled" })
    suspend fun renameRoute(id: Long, name: String) = db.routes().rename(id, name.trim().ifBlank { "Untitled" })
    suspend fun deleteTrack(id: Long) = db.tracks().delete(id)
    suspend fun deleteRoute(id: Long) = db.routes().delete(id)

    suspend fun trackGpx(id: Long): Pair<String, String>? {
        val t = db.tracks().get(id) ?: return null
        val pts = db.tracks().points(id).map { GpxPoint(LatLon(it.lat, it.lon), it.ele, it.timeMs) }
        return t.name to GpxWriter.write(t.name, pts)
    }

    suspend fun routeGpx(id: Long): Pair<String, String>? {
        val r = db.routes().get(id) ?: return null
        val pts = db.routes().points(id).map { GpxPoint(LatLon(it.lat, it.lon), it.ele, null) }
        return r.name to GpxWriter.write(r.name, pts, "Planned in Murin")
    }

    /** Creates or replaces a route. Returns its id. */
    suspend fun saveRoute(existingId: Long?, name: String, line: List<RouteVertex>, snapped: Boolean, distanceM: Double, ascentM: Double, descentM: Double): Long {
        val now = System.currentTimeMillis()
        val dao = db.routes()
        val id: Long
        val old = existingId?.let { dao.get(it) }
        if (old != null) {
            dao.update(old.copy(name = name, updatedAt = now, distanceM = distanceM, ascentM = ascentM, descentM = descentM, snapped = snapped))
            id = old.id
        } else {
            id = dao.insert(RouteEntity(name = name, createdAt = now, updatedAt = now, distanceM = distanceM, ascentM = ascentM, descentM = descentM, snapped = snapped))
        }
        dao.replacePoints(id, line.mapIndexed { i, v -> RoutePointEntity(routeId = id, idx = i, lat = v.pos.lat, lon = v.pos.lon, ele = v.ele, anchor = v.anchor) })
        return id
    }

    /** Imports every route and track line in a GPX file as a saved route. */
    suspend fun importGpx(input: InputStream, fallbackName: String): ImportResult {
        val file = GpxParser.parse(input)
        val ids = ArrayList<Long>(); val names = ArrayList<String>()
        for ((i, line) in file.allLines().withIndex()) {
            val pts = line.second
            if (pts.size < 2) continue
            val name = (line.first ?: file.name ?: fallbackName).ifBlank { fallbackName }.let { if (i > 0) "$it (${i + 1})" else it }
            val stats = StatsCalc.of(pts.map { TrackPt(it.pos, it.ele, it.timeMs) })
            val last = pts.lastIndex
            val verts = pts.mapIndexed { k, p -> RouteVertex(p.pos, p.ele, k == 0 || k == last) }
            ids += saveRoute(null, name, verts, snapped = true, distanceM = stats.distanceM, ascentM = stats.ascentM, descentM = stats.descentM)
            names += name
        }
        // waypoints in the file become saved pins, except ones we already have
        var added = 0; var skipped = 0
        for (w in file.waypoints) {
            val name = (w.name ?: "").ifBlank { Pins.autoName(w.point.timeMs ?: System.currentTimeMillis()) }
            if (Pins.isDuplicate(db.pins().byName(name), name, w.point.pos)) { skipped++; continue }
            savePin(null, name, w.desc.orEmpty(), PinCategory.fromGpx(w.sym, name), w.point.pos, w.point.ele)
            added++
        }
        return ImportResult(ids, names, added, skipped)
    }

    /** A track left unfinished by a crash or a flat battery: close it off with its stats, or drop it if it has nothing. */
    suspend fun finishAbandoned() {
        val dao = db.tracks()
        for (t in dao.unfinished()) {
            val pts = dao.points(t.id)
            if (pts.size < 2) { dao.delete(t.id); continue }
            val tp = pts.map { TrackPt(LatLon(it.lat, it.lon), it.ele, it.timeMs) }
            val s = StatsCalc.of(tp)
            dao.update(t.copy(endedAt = pts.last().timeMs, distanceM = s.distanceM, movingMs = s.movingMs, elapsedMs = s.elapsedMs, ascentM = s.ascentM,
                descentM = s.descentM, maxEleM = s.maxEleM, pointCount = pts.size))
        }
    }
}
