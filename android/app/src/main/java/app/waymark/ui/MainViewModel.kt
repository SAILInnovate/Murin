package app.waymark.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.waymark.WaymarkApp
import app.waymark.geo.LatLon
import app.waymark.geo.OsGrid
import app.waymark.map.MapStyle
import app.waymark.map.StyleVariant
import app.waymark.pack.DownloadState
import app.waymark.pack.PackDownloadBus
import app.waymark.pack.PackDownloadService
import app.waymark.pack.PackInfo
import app.waymark.data.PinCategory
import app.waymark.search.ResultKind
import app.waymark.search.SearchRepository
import app.waymark.search.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Pin(val position: LatLon, val title: String, val subtitle: String?)

data class ImportProgress(val file: String, val copied: Long, val total: Long, val error: String? = null, val done: Boolean = false)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val a = app as WaymarkApp
    val prefs get() = a.prefs
    val ostn get() = a.ostn
    val packs get() = a.packs

    val pack = MutableStateFlow(packs.active())
    val allPacks = MutableStateFlow(packs.list())
    val variant = MutableStateFlow(prefs.styleVariant)
    val showPaths = MutableStateFlow(prefs.showPaths)

    val styleJson: StateFlow<String> = combine(pack, variant, showPaths) { p, v, sp -> MapStyle.build(a, p, v, sp) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, MapStyle.build(a, pack.value, variant.value, showPaths.value))

    // ---- search ----
    private val search = SearchRepository(ostn)
    val query = MutableStateFlow("")
    private val _results = MutableStateFlow<List<SearchResult>>(emptyList())
    val results = _results.asStateFlow()

    // ---- map state ----
    val pin = MutableStateFlow<Pin?>(null)
    val centre = MutableStateFlow<LatLon?>(null)

    // ---- pack import & one-tap download ----
    val importProgress = MutableStateFlow<ImportProgress?>(null)
    val download = PackDownloadBus.state

    init {
        search.open(pack.value?.places)
        viewModelScope.launch {
            pack.collectLatest { search.open(it?.places) }
        }
        viewModelScope.launch {
            download.collect { st ->
                if (st.status == DownloadState.Status.DONE) refreshPacks()
            }
        }
        @OptIn(FlowPreview::class)
        viewModelScope.launch {
            query.debounce(120).collectLatest { q ->
                // the user's own saved pins come first, then places, postcodes and grid references
                val mine = a.repo.searchPins(q).map { SearchResult(it.name, "Saved pin · " + PinCategory.byId(it.category).label, LatLon(it.lat, it.lon), ResultKind.PIN, 15.0, it.id) }
                _results.value = mine + withContext(Dispatchers.IO) { search.search(q) }
            }
        }
    }

    fun setQuery(q: String) { query.value = q }

    fun selectResult(r: SearchResult) {
        pin.value = Pin(r.position, r.title, r.subtitle)
        query.value = ""
    }

    fun dropPin(p: LatLon) {
        pin.value = Pin(p, "Dropped pin", null)
    }

    fun clearPin() { pin.value = null }

    fun setVariant(v: StyleVariant) { prefs.styleVariant = v; variant.value = v }
    fun setShowPaths(on: Boolean) { prefs.showPaths = on; showPaths.value = on }

    fun gridRef(p: LatLon, digits: Int = prefs.gridDigits): String =
        ostn.toEastNorth(p)?.let { OsGrid.format(it, digits) } ?: "outside Great Britain"

    // ---- packs ----
    fun refreshPacks() {
        allPacks.value = packs.list()
        pack.value = packs.active()
    }

    fun selectPack(id: String) { packs.setActive(id); refreshPacks() }
    fun deletePack(id: String) { packs.delete(id); refreshPacks() }

    fun importFiles(uris: List<Uri>, packId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            for (u in uris) {
                try {
                    var last = 0L
                    val name = packs.importFile(u, packId) { copied, total ->
                        if (copied - last > 4_000_000 || copied == total) {
                            last = copied
                            importProgress.value = ImportProgress(u.lastPathSegment ?: "file", copied, total)
                        }
                    }
                    importProgress.value = ImportProgress(name, 1, 1, done = true)
                } catch (e: Exception) {
                    importProgress.value = ImportProgress(u.lastPathSegment ?: "file", 0, 0, error = e.message ?: e.toString())
                    break
                }
            }
            withContext(Dispatchers.Main) {
                if (packs.active() == null || prefs.activePack == null) prefs.activePack = packId
                refreshPacks()
            }
        }
    }

    fun dismissImport() { importProgress.value = null }

    fun startGbDownload() { PackDownloadService.start(a) }
    fun cancelGbDownload() { PackDownloadService.cancel(a) }
    fun dismissDownloadNotice() { PackDownloadBus.clearErrorOrDone() }
}
