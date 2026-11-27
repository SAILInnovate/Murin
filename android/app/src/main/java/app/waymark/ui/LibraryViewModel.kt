package app.waymark.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.waymark.WaymarkApp
import app.waymark.data.PinCategory
import app.waymark.data.PinEntity
import app.waymark.data.Pins
import app.waymark.data.RouteEntity
import app.waymark.data.TrackEntity
import app.waymark.geo.LatLon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A saved track or route being shown on the map. */
data class Viewing(val title: String, val points: List<LatLon>, val serial: Int)

class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val a = app as WaymarkApp
    private val repo get() = a.repo
    private val resolver get() = a.contentResolver

    val tracks: StateFlow<List<TrackEntity>> = repo.tracks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val routes: StateFlow<List<RouteEntity>> = repo.routes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pins: StateFlow<List<PinEntity>> = repo.pins.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val selectedPinId = MutableStateFlow<Long?>(null)
    /** The pin whose card is showing. Follows edits, and clears itself if the pin is deleted. */
    val selectedPin: StateFlow<PinEntity?> = combine(pins, selectedPinId) { all, id -> all.firstOrNull { it.id == id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    /** Ask the map to move to a position; the number lets the same place be requested twice. */
    val flyTo = MutableStateFlow<Pair<LatLon, Int>?>(null)
    private var flySerial = 0

    val viewing = MutableStateFlow<Viewing?>(null)
    val message = MutableStateFlow<String?>(null)
    private var serial = 0

    fun viewTrack(t: TrackEntity) = viewModelScope.launch {
        val pts = repo.trackPoints(t.id).map { it.pos }
        if (pts.size >= 2) viewing.value = Viewing(t.name, pts, ++serial)
    }

    fun viewRoute(r: RouteEntity) = viewModelScope.launch {
        val pts = repo.routeLine(r.id).map { LatLon(it.lat, it.lon) }
        if (pts.size >= 2) viewing.value = Viewing(r.name, pts, ++serial)
    }

    fun clearViewing() { viewing.value = null }

    // ---------------- saved pins ----------------
    fun selectPin(id: Long?) { selectedPinId.value = id }
    fun requestFly(p: LatLon) { flyTo.value = p to ++flySerial }

    private fun heightAt(p: LatLon): Double? = a.elevation()?.at(p, a.ostn)

    /** Saves a new pin and selects it, so its card appears straight away. */
    fun savePin(name: String, note: String, category: PinCategory, pos: LatLon) {
        viewModelScope.launch {
            val ele = withContext(Dispatchers.Default) { heightAt(pos) }
            selectedPinId.value = repo.savePin(null, name, note, category, pos, ele)
            message.value = "Saved \"${name.trim().ifBlank { "Pin" }}\""
        }
    }

    fun editPin(pin: PinEntity, name: String, note: String, category: PinCategory) {
        viewModelScope.launch { repo.savePin(pin.id, name, note, category, LatLon(pin.lat, pin.lon), pin.ele) }
    }

    fun deletePin(pin: PinEntity) {
        viewModelScope.launch {
            repo.deletePin(pin.id)
            if (selectedPinId.value == pin.id) selectedPinId.value = null
            message.value = "Deleted \"${pin.name}\""
        }
    }

    /** One-tap waypoint at the current position: what you want while walking, so it names itself. */
    fun markHere(pos: LatLon) {
        viewModelScope.launch {
            val ele = withContext(Dispatchers.Default) { heightAt(pos) }
            val name = Pins.autoName(System.currentTimeMillis())
            repo.savePin(null, name, "", PinCategory.PLACE, pos, ele)
            message.value = "$name saved"
        }
    }

    fun exportPin(pin: PinEntity, dest: Uri) = export(dest) { repo.pinsGpx(listOf(pin.id))?.second }
    fun exportAllPins(dest: Uri) = export(dest) { repo.pinsGpx(null)?.second }

    suspend fun routeLineFor(r: RouteEntity): List<LatLon> = repo.routeLine(r.id).map { LatLon(it.lat, it.lon) }

    fun rename(track: TrackEntity, name: String) = viewModelScope.launch { repo.renameTrack(track.id, name) }
    fun rename(route: RouteEntity, name: String) = viewModelScope.launch { repo.renameRoute(route.id, name) }
    fun delete(track: TrackEntity) = viewModelScope.launch { repo.deleteTrack(track.id); if (viewing.value?.title == track.name) viewing.value = null }
    fun delete(route: RouteEntity) = viewModelScope.launch { repo.deleteRoute(route.id); if (viewing.value?.title == route.name) viewing.value = null }

    /** Writes a track's GPX to a file the user chose (Storage Access Framework). */
    fun exportTrack(t: TrackEntity, dest: Uri) = export(dest) { repo.trackGpx(t.id)?.second }
    fun exportRoute(r: RouteEntity, dest: Uri) = export(dest) { repo.routeGpx(r.id)?.second }

    private fun export(dest: Uri, xml: suspend () -> String?) {
        viewModelScope.launch {
            val text = xml()
            if (text == null) { message.value = "Nothing to export"; return@launch }
            val ok = withContext(Dispatchers.IO) {
                runCatching { resolver.openOutputStream(dest, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
            }
            message.value = if (ok) "GPX saved" else "Could not save the file"
        }
    }

    fun importGpx(uri: Uri, onDone: (Long?) -> Unit = {}) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val name = uri.lastPathSegment?.substringAfterLast('/')?.removeSuffix(".gpx") ?: "Imported route"
                    resolver.openInputStream(uri)!!.use { repo.importGpx(it, name) }
                }
            }
            res.onSuccess {
                val routes = when (it.routeIds.size) { 0 -> null; 1 -> "route \"${it.names[0]}\""; else -> "${it.routeIds.size} routes" }
                val pinsText = if (it.pinsAdded > 0) "${it.pinsAdded} pin" + (if (it.pinsAdded == 1) "" else "s") else null
                message.value = when {
                    routes == null && pinsText == null -> if (it.pinsSkipped > 0) "Those pins are already saved" else "No routes, tracks or waypoints found in that file"
                    else -> "Imported " + listOfNotNull(routes, pinsText).joinToString(" and ")
                }
                onDone(it.routeIds.firstOrNull())
            }.onFailure { message.value = "That doesn't look like a GPX file"; onDone(null) }
        }
    }

    /** Close off tracks left unfinished by a crash, unless one is being recorded right now. */
    fun recoverAbandoned() {
        viewModelScope.launch {
            kotlinx.coroutines.delay(3000)
            if (app.waymark.record.TrackRecorder.state.value.status == app.waymark.record.TrackRecorder.Status.IDLE) repo.finishAbandoned()
        }
    }

    fun dismissMessage() { message.value = null }
}
