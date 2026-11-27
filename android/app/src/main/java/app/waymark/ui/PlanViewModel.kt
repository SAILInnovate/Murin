package app.waymark.ui

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.waymark.WaymarkApp
import app.waymark.data.RouteVertex
import app.waymark.data.StatsCalc
import app.waymark.geo.LatLon
import app.waymark.geo.LocationHub
import app.waymark.routes.FollowEngine
import app.waymark.routes.Profile
import app.waymark.routes.RouteDraft
import app.waymark.routes.Router
import app.waymark.routes.Routers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class FollowUi(
    val name: String,
    val line: List<LatLon>,
    val totalM: Double,
    val fix: FollowEngine.Fix?,
    val etaMin: Double?,
    val arrived: Boolean,
    val gpsOn: Boolean,
)

/** Route planning (tap points, snap to paths, elevation profile, save) and following a route. */
class PlanViewModel(app: Application) : AndroidViewModel(app) {
    private val a = app as WaymarkApp
    private val ostn get() = a.ostn

    val active = MutableStateFlow(false)
    val draft = MutableStateFlow(RouteDraft())
    val busy = MutableStateFlow(false)
    val notice = MutableStateFlow<String?>(null)
    val profile = MutableStateFlow<Profile?>(null)
    val snap = MutableStateFlow(a.prefs.snapToPaths)
    val editingId = MutableStateFlow<Long?>(null)
    val editingName = MutableStateFlow("")
    val saved = MutableStateFlow(false)

    private val editLock = Mutex()

    /** A follow request made from another screen (the library), picked up by the map once location permission is sorted. */
    val pendingFollow = MutableStateFlow<Triple<String, List<LatLon>, Double>?>(null)

    init {
        viewModelScope.launch {
            draft.collectLatest { d ->
                profile.value = if (d.anchors.size < 2) null else withContext(Dispatchers.Default) {
                    val el = a.elevation()
                    Profile.build(d.line, 25.0) { el?.at(it, ostn) }
                }
            }
        }
    }

    private fun router(): Router = Routers.forPack(a.packs.active(), snap.value)

    fun start() { active.value = true; saved.value = false }

    fun close() {
        active.value = false; draft.value = RouteDraft(); editingId.value = null; editingName.value = ""; notice.value = null; saved.value = false
    }

    fun tap(p: LatLon) = viewModelScope.launch { addAnchor(p) }

    private suspend fun addAnchor(p: LatLon) = editLock.withLock {
        saved.value = false
        val d = draft.value
        if (d.isEmpty) { draft.value = d.withFirst(p).copy(snapped = snap.value); return@withLock }
        busy.value = true
        try {
            val r = router()
            val from = d.anchors.last()
            val leg = withContext(Dispatchers.Default) { r.route(from, p) }
            if (leg == null) {
                notice.value = "No path found there, so that part is a straight line."
                draft.value = d.withLeg(p, listOf(from, p))
            } else {
                notice.value = if (snap.value && !r.followsPaths) "This map pack has no path data for snapping, so lines are straight." else null
                draft.value = d.withLeg(p, leg)
            }
        } finally { busy.value = false }
    }

    fun undo() { saved.value = false; draft.value = draft.value.undo() }
    fun clear() { saved.value = false; draft.value = RouteDraft(snapped = snap.value); notice.value = null }
    fun reverse() { saved.value = false; draft.value = draft.value.reversed() }
    fun returnToStart() {
        val first = draft.value.anchors.firstOrNull() ?: return
        if (draft.value.anchors.size >= 2) tap(first)
    }

    fun setSnap(on: Boolean) {
        a.prefs.snapToPaths = on; snap.value = on
        val d = draft.value
        if (d.anchors.size < 2) { draft.value = d.copy(snapped = on); return }
        // re-route every leg with the new setting
        viewModelScope.launch {
            editLock.withLock {
                busy.value = true
                try {
                    val r = router()
                    val legs = withContext(Dispatchers.Default) {
                        d.anchors.zipWithNext().map { (x, y) -> r.route(x, y) ?: listOf(x, y) }
                    }
                    draft.value = RouteDraft(d.anchors, legs, on)
                    notice.value = if (on && !r.followsPaths) "This map pack has no path data for snapping, so lines are straight." else null
                } finally { busy.value = false }
            }
        }
    }

    /** Writes [d] to the database with heights from the terrain grid; returns the route id. */
    private suspend fun persist(name: String, d: RouteDraft, pr: Profile?, existing: Long?): Long {
        val el = a.elevation()
        val idx = d.anchorIndices().toSet()
        val verts = withContext(Dispatchers.Default) { d.line.mapIndexed { i, p -> RouteVertex(p, el?.at(p, ostn), i in idx) } }
        val dist = pr?.totalM ?: d.line.zipWithNext { x, y -> x.distanceTo(y) }.sum()
        return a.repo.saveRoute(existing, name, verts, d.snapped, dist, pr?.ascentM ?: 0.0, pr?.descentM ?: 0.0)
    }

    fun save(name: String) {
        // take what we need now: the draft and profile change as soon as the planner is closed or edited
        val d = draft.value; val pr = profile.value; val existing = editingId.value
        if (d.anchors.size < 2) return
        viewModelScope.launch {
            val id = persist(name, d, pr, existing)
            editingId.value = id; editingName.value = name; saved.value = true
        }
    }

    /** Saves the route being planned, closes the planner and starts following it. */
    fun saveAndFollow(name: String) {
        val d = draft.value; val pr = profile.value; val existing = editingId.value
        if (d.anchors.size < 2) return
        viewModelScope.launch {
            persist(name, d, pr, existing)
            close()
            pendingFollow.value = Triple(name, d.line, pr?.ascentM ?: 0.0)
        }
    }

    fun load(routeId: Long, name: String) {
        viewModelScope.launch {
            val pts = a.repo.routeLine(routeId)
            if (pts.size < 2) return@launch
            val line = pts.map { LatLon(it.lat, it.lon) }
            val anchors = pts.mapIndexedNotNull { i, p -> if (p.anchor) i else null }
            draft.value = RouteDraft.fromLine(line, anchors, snap.value)
            editingId.value = routeId; editingName.value = name; active.value = true; saved.value = true
        }
    }

    // ---------------- following ----------------
    val follow = MutableStateFlow<FollowUi?>(null)
    private var followJob: Job? = null
    private var engine: FollowEngine? = null
    private var wasOff = false

    /** Start following [line]. Needs location permission already granted. */
    fun startFollow(name: String, line: List<LatLon>, ascentM: Double) {
        stopFollow()
        if (line.size < 2) return
        val e = FollowEngine(line); engine = e; wasOff = false
        val gps = LocationHub.acquire(a)
        follow.value = FollowUi(name, line, e.totalM, null, null, false, gps)
        followJob = viewModelScope.launch {
            LocationHub.last.collect { loc ->
                if (loc == null) return@collect
                val fix = e.update(LatLon(loc.latitude, loc.longitude)) ?: return@collect
                val remainingAscent = if (e.totalM > 0) ascentM * fix.remainingM / e.totalM else 0.0
                val arrived = fix.remainingM < FollowEngine.ARRIVED_M && fix.alongM > e.totalM * 0.9
                if (fix.offRoute && !wasOff) buzz()
                wasOff = fix.offRoute
                follow.value = FollowUi(name, line, e.totalM, fix, StatsCalc.naismithMinutes(fix.remainingM, remainingAscent), arrived, true)
            }
        }
    }

    fun stopFollow() {
        if (follow.value != null) LocationHub.release()
        followJob?.cancel(); followJob = null; engine = null; follow.value = null
    }

    @Suppress("DEPRECATION")
    private fun buzz() {
        runCatching {
            val v = a.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE)) else v.vibrate(400)
        }
    }

    override fun onCleared() { stopFollow(); super.onCleared() }
}
