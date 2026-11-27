package app.waymark.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.RectF
import android.text.format.Formatter
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import app.waymark.pack.DownloadState
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.waymark.data.PinCategory
import app.waymark.data.PinEntity
import app.waymark.geo.LatLon
import app.waymark.map.Overlays
import app.waymark.map.FollowMode
import app.waymark.map.MapHandle
import app.waymark.map.MapHost
import app.waymark.map.StyleVariant
import app.waymark.record.RecordingService
import app.waymark.record.TrackRecorder
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng

private val PATH_LAYERS = arrayOf("paths footpath", "paths path", "paths bridleway", "paths byway", "paths permissive", "paths track", "paths cycleway")

/** What a tapped footpath/track is, in words. */
private data class PathInfo(val title: String, val detail: String?)

private fun describePath(props: Map<String, com.google.gson.JsonElement>): PathInfo {
    fun s(k: String) = props[k]?.takeIf { it.isJsonPrimitive }?.asString
    val des = s("designation"); val hw = s("highway")
    val title = when {
        des == "public_footpath" || des == "footpath" -> "Public footpath"
        des == "public_bridleway" || des == "bridleway" -> "Public bridleway"
        des == "restricted_byway" -> "Restricted byway"
        des == "byway_open_to_all_traffic" || des == "public_byway" -> "Byway open to all traffic"
        des == "core_path" -> "Core path"
        des?.startsWith("permissive") == true -> "Permissive path"
        hw == "track" -> "Track"
        hw == "cycleway" -> "Cycle path"
        hw == "steps" -> "Steps"
        hw == "bridleway" -> "Bridleway"
        else -> "Path"
    }
    val detail = listOfNotNull(s("name"), s("ref"), s("surface")?.let { "surface: $it" }, s("access")?.takeIf { it != "yes" }?.let { "access: $it" }).joinToString(" · ").ifBlank { null }
    return PathInfo(title, detail)
}

@Composable
fun MapScreen(vm: MainViewModel, plan: PlanViewModel, lib: LibraryViewModel, onOpenSettings: () -> Unit, onOpenLibrary: () -> Unit) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val handle = remember { MapHandle() }

    val styleJson by vm.styleJson.collectAsStateWithLifecycle()
    val variant by vm.variant.collectAsStateWithLifecycle()
    val showPaths by vm.showPaths.collectAsStateWithLifecycle()
    val pack by vm.pack.collectAsStateWithLifecycle()
    val download by vm.download.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val pin by vm.pin.collectAsStateWithLifecycle()
    val centre by vm.centre.collectAsStateWithLifecycle()
    val pins by lib.pins.collectAsStateWithLifecycle()
    val selectedPin by lib.selectedPin.collectAsStateWithLifecycle()
    val flyReq by lib.flyTo.collectAsStateWithLifecycle()
    var savingPin by remember { mutableStateOf<Pin?>(null) }
    var editingPin by remember { mutableStateOf<PinEntity?>(null) }
    var deletingPin by remember { mutableStateOf<PinEntity?>(null) }

    val planning by plan.active.collectAsStateWithLifecycle()
    val draft by plan.draft.collectAsStateWithLifecycle()
    val follow by plan.follow.collectAsStateWithLifecycle()
    val pendingFollow by plan.pendingFollow.collectAsStateWithLifecycle()
    val profile by plan.profile.collectAsStateWithLifecycle()
    val viewing by lib.viewing.collectAsStateWithLifecycle()
    val rec by TrackRecorder.state.collectAsStateWithLifecycle()

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        granted = res[Manifest.permission.ACCESS_FINE_LOCATION] == true || res[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (granted) afterPermission?.invoke()
        afterPermission = null
    }
    fun withLocation(action: () -> Unit) {
        if (granted) action() else {
            afterPermission = action
            val wanted = buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permLauncher.launch(wanted.toTypedArray())
        }
    }

    var followMode by remember { mutableStateOf(FollowMode.OFF) }
    var bearing by remember { mutableDoubleStateOf(0.0) }
    var metersPerDp by remember { mutableDoubleStateOf(0.0) }
    var menuOpen by remember { mutableStateOf(false) }
    var stylePicker by remember { mutableStateOf(false) }
    var pathInfo by remember { mutableStateOf<PathInfo?>(null) }
    var overlayTick by remember { mutableIntStateOf(0) }

    val initialCamera = remember {
        val saved = vm.prefs.savedCamera()
        val bbox = pack?.manifest?.bbox
        when {
            saved != null -> CameraPosition.Builder().target(LatLng(saved[0], saved[1])).zoom(saved[2]).bearing(saved[3]).build()
            bbox != null && bbox.size == 4 -> CameraPosition.Builder().target(LatLng((bbox[1] + bbox[3]) / 2, (bbox[0] + bbox[2]) / 2)).zoom(9.0).build()
            else -> CameraPosition.Builder().target(LatLng(54.4, -3.1)).zoom(8.0).build() // Lake District, an easy place to start
        }
    }

    // ---- keep what's drawn on the map in step with the app state ----
    LaunchedEffect(pin, overlayTick) { handle.overlays?.setPin(pin?.position) }
    LaunchedEffect(pin) { pin?.let { handle.flyTo(it.position, maxOf(handle.map?.cameraPosition?.zoom ?: 0.0, 13.0)) } }
    LaunchedEffect(pins, overlayTick) { handle.overlays?.setSavedPins(pins) }
    LaunchedEffect(selectedPin, overlayTick) { handle.overlays?.setSelectedPin(selectedPin?.let { LatLon(it.lat, it.lon) }) }
    LaunchedEffect(flyReq) { flyReq?.let { (p, _) -> handle.flyTo(p, maxOf(handle.map?.cameraPosition?.zoom ?: 0.0, 14.0)) } }
    LaunchedEffect(draft, follow, planning, overlayTick) {
        val o = handle.overlays ?: return@LaunchedEffect
        if (planning) { o.setRoute(draft.line); o.setAnchors(draft.anchors) }
        else { o.setRoute(follow?.line ?: emptyList()); o.setAnchors(emptyList()) }
    }
    LaunchedEffect(rec.line.size, rec.status, overlayTick) { handle.overlays?.setTrack(if (rec.status == TrackRecorder.Status.IDLE) emptyList() else rec.line) }
    LaunchedEffect(viewing, overlayTick) { handle.overlays?.setViewing(viewing?.points ?: emptyList()) }
    LaunchedEffect(viewing?.serial) { viewing?.let { handle.fit(it.points) } }
    LaunchedEffect(follow?.name) { follow?.let { handle.fit(it.line) } }
    LaunchedEffect(pendingFollow, granted) {
        val pf = pendingFollow ?: return@LaunchedEffect
        withLocation { plan.startFollow(pf.first, pf.second, pf.third); plan.pendingFollow.value = null }
    }

    // keep the screen awake while navigating or recording (or if the user asked for it)
    val view = LocalView.current
    val keepOn = vm.prefs.keepScreenOn || follow != null || rec.status != TrackRecorder.Status.IDLE
    DisposableEffect(keepOn) { view.keepScreenOn = keepOn; onDispose { view.keepScreenOn = false } }

    Box(Modifier.fillMaxSize()) {
        MapHost(
            modifier = Modifier.fillMaxSize(), handle = handle, styleJson = styleJson, initialCamera = initialCamera,
            locationGranted = granted,
            onStyleReady = { o ->
                o.setPin(vm.pin.value?.position)
                handle.map?.cameraPosition?.let { c ->
                    bearing = c.bearing
                    metersPerDp = handle.metersPerDp(c.target?.latitude ?: 54.0)
                    c.target?.let { vm.centre.value = LatLon(it.latitude, it.longitude) }
                }
                overlayTick++
            },
            onCameraMove = { c ->
                bearing = c.bearing
                metersPerDp = handle.metersPerDp(c.target?.latitude ?: 54.0)
            },
            onCameraIdle = { c ->
                val t = c.target ?: return@MapHost
                bearing = c.bearing
                metersPerDp = handle.metersPerDp(t.latitude)
                vm.prefs.saveCamera(t.latitude, t.longitude, c.zoom, c.bearing)
                vm.centre.value = LatLon(t.latitude, t.longitude)
            },
            onTap = { p, pt ->
                focus.clearFocus()
                val r = 14f * ctx.resources.displayMetrics.density
                // a tap on a saved pin: select it, or while planning, use its exact position
                val pinHit = handle.map?.queryRenderedFeatures(RectF(pt.x - r, pt.y - r, pt.x + r, pt.y + r), Overlays.SAVED_PINS_LAYER).orEmpty().firstOrNull()
                val pinId = pinHit?.getNumberProperty("id")?.toLong()
                if (plan.active.value) {
                    val hitPin = pinId?.let { id -> lib.pins.value.firstOrNull { it.id == id } }
                    plan.tap(hitPin?.let { LatLon(it.lat, it.lon) } ?: p)
                    return@MapHost true
                }
                if (pinId != null) { lib.selectPin(pinId); vm.clearPin(); pathInfo = null; return@MapHost true }
                lib.selectPin(null)
                val hits = handle.map?.queryRenderedFeatures(RectF(pt.x - r, pt.y - r, pt.x + r, pt.y + r), *PATH_LAYERS).orEmpty()
                pathInfo = hits.firstOrNull()?.properties()?.entrySet()?.associate { it.key to it.value }?.let(::describePath)
                if (pathInfo == null) vm.clearPin()
                true
            },
            onLongPress = { p -> if (plan.active.value) false else { lib.selectPin(null); vm.dropPin(p); pathInfo = null; true } },
            onUserPannedAway = { if (followMode != FollowMode.OFF) { followMode = FollowMode.OFF; handle.setFollow(FollowMode.OFF) } },
        )

        // ---- top: search ----
        Column(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 12.dp, vertical = 8.dp)) {
            SearchBox(
                query = query, onQuery = vm::setQuery, results = results,
                onSelect = { r ->
                    focus.clearFocus()
                    if (r.pinId != null) { vm.setQuery(""); vm.clearPin(); lib.selectPin(r.pinId) } else { lib.selectPin(null); vm.selectResult(r) }
                    handle.flyTo(r.position, r.zoom)
                },
                onMenu = { menuOpen = true },
            )
            DropdownMenu(menuOpen, { menuOpen = false }) {
                DropdownMenuItem(text = { Text("Saved routes & activities") }, onClick = { menuOpen = false; onOpenLibrary() })
                DropdownMenuItem(text = { Text("Map packs & settings") }, onClick = { menuOpen = false; onOpenSettings() })
            }
        }

        // ---- right: map buttons ----
        Column(
            Modifier.align(Alignment.CenterEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.End,
        ) {
            CompassButton(bearing, { handle.resetNorth() })
            MapButton(Icons.Filled.Layers, "Map style", { stylePicker = true })
            MapButton(Icons.Filled.Route, "Show or hide footpaths", { vm.setShowPaths(!showPaths) }, active = showPaths)
            MapButton(
                when (followMode) { FollowMode.OFF -> Icons.Filled.MyLocation; FollowMode.FOLLOW -> Icons.Filled.GpsFixed; FollowMode.COMPASS -> Icons.Filled.NearMe },
                "My location",
                {
                    withLocation {
                        followMode = when (followMode) { FollowMode.OFF -> FollowMode.FOLLOW; FollowMode.FOLLOW -> FollowMode.COMPASS; FollowMode.COMPASS -> FollowMode.OFF }
                        handle.setFollow(followMode)
                    }
                },
                active = followMode != FollowMode.OFF,
            )
        }

        // ---- bottom ----
        Column(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) { ScaleBar(metersPerDp, vm.prefs.imperial) }
            val imperial = vm.prefs.imperial
            val p = pin
            val pi = pathInfo
            val busyPanel = planning || follow != null || rec.status != TrackRecorder.Status.IDLE
            if (!busyPanel) {
                when {
                    pi != null -> InfoCard(pi.title, pi.detail ?: "From OpenStreetMap. Check the council's definitive map for legal status.", null, { pathInfo = null }, null)
                    selectedPin != null -> {
                        val sp = selectedPin!!
                        val here = LatLon(sp.lat, sp.lon)
                        val grid = vm.gridRef(here)
                        SavedPinCard(
                            sp, imperial, grid,
                            onClose = { lib.selectPin(null) },
                            onEdit = { editingPin = sp },
                            onDelete = { deletingPin = sp },
                            onRoute = {
                                lib.selectPin(null); vm.clearPin(); plan.start()
                                handle.lastLocation()?.let { plan.tap(it) }
                                plan.tap(here)
                            },
                            onCopy = { clipboard.setText(AnnotatedString(grid)) },
                        )
                    }
                    p != null -> {
                        val grid = vm.gridRef(p.position)
                        InfoCard(p.title, p.subtitle, "$grid   ·   %.5f, %.5f".format(p.position.lat, p.position.lon), { vm.clearPin() }, { clipboard.setText(AnnotatedString(grid)) }, onSave = { savingPin = p })
                    }
                    else -> centre?.let { c ->
                        Surface(
                            shape = MurinTheme.BadgeShape,
                            color = MurinTheme.colors.floatingSurface,
                            border = MurinTheme.hairlineBorder,
                            shadowElevation = 2.dp,
                            onClick = { clipboard.setText(AnnotatedString(vm.gridRef(c))) },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("GRID", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(vm.gridRef(c), style = MurinTheme.gridMono, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
            viewing?.let { v ->
                Surface(
                    shape = MurinTheme.BadgeShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = MurinTheme.hairlineBorder,
                    shadowElevation = 4.dp,
                ) {
                    Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Showing: ${v.title}", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        IconButton({ lib.clearViewing() }) { Icon(Icons.Filled.Close, "Hide", tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                    }
                }
            }
            when {
                rec.status != TrackRecorder.Status.IDLE -> RecordPanel(
                    rec, imperial,
                    onPause = { RecordingService.command(ctx, RecordingService.ACTION_PAUSE) },
                    onResume = { RecordingService.command(ctx, RecordingService.ACTION_RESUME) },
                    onStop = { RecordingService.command(ctx, RecordingService.ACTION_STOP) },
                    onMark = {
                        val here = rec.last
                        if (here != null) lib.markHere(here)
                        else android.widget.Toast.makeText(ctx, "Waiting for a GPS fix", android.widget.Toast.LENGTH_SHORT).show()
                    },
                )
                planning -> PlanPanel(plan, imperial, onFollow = { name -> plan.saveAndFollow(name.ifBlank { "Planned route" }) })
                follow != null -> FollowPanel(follow!!, imperial, onStop = { plan.stopFollow() })
                else -> Dock(
                    onRecord = { withLocation { RecordingService.command(ctx, RecordingService.ACTION_START) } },
                    onPlan = { plan.start(); vm.clearPin(); pathInfo = null },
                    onLibrary = onOpenLibrary,
                )
            }
        }

        // ---- no data yet: one-tap Great Britain download ----
        if (pack == null) {
            val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                vm.startGbDownload()
            }
            fun launchDownload() {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    vm.startGbDownload()
                }
            }

            Surface(
                Modifier.align(Alignment.Center).padding(24.dp),
                shape = MurinTheme.PanelShape,
                shadowElevation = 8.dp,
                border = MurinTheme.hairlineBorder,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.Start) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MurinBadge(size = 46.dp)
                        Column {
                            Text("Welcome to Murin", style = MaterialTheme.typography.titleMedium)
                            Text("Offline maps for Great Britain", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    when {
                        download.active -> {
                            val pct = (download.fraction * 100).toInt()
                            Text(
                                download.currentLabel.ifBlank { "Preparing download…" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            if (download.status == DownloadState.Status.CHECKING || download.totalBytes <= 0L) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(progress = { download.fraction }, Modifier.fillMaxWidth())
                                Text(
                                    "${Formatter.formatShortFileSize(ctx, download.downloadedBytes)} of ${Formatter.formatShortFileSize(ctx, download.totalBytes)} · $pct%",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                "You can lock your phone — Murin will keep downloading in the background.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(onClick = vm::cancelGbDownload, shape = RoundedCornerShape(14.dp)) {
                                Text("Pause download")
                            }
                        }

                        download.status == DownloadState.Status.ERROR -> {
                            Text(
                                download.error ?: "Download paused — check your Wi-Fi and tap Resume.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Button(
                                onClick = ::launchDownload,
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Filled.CloudDownload, null, Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Resume download")
                            }
                            TextButton(onClick = onOpenSettings, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text("Or add pack files manually")
                            }
                        }

                        download.status == DownloadState.Status.CANCELLED -> {
                            Text(
                                "Download paused — your progress is saved, so resuming picks up right where you left off.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = ::launchDownload,
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Filled.CloudDownload, null, Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Resume Great Britain download")
                            }
                            TextButton(onClick = onOpenSettings, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text("Or add pack files manually")
                            }
                        }

                        else -> {
                            Text(
                                "Download the Great Britain map once over Wi-Fi. After that, everything works completely offline — no signal needed.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = ::launchDownload,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Filled.CloudDownload, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Download Great Britain (4.2 GB)")
                            }
                            Text(
                                "Free space on this phone: ${Formatter.formatShortFileSize(ctx, vm.packs.freeSpaceBytes())} · pauses & resumes safely",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onOpenSettings, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text("Or add pack files manually")
                            }
                        }
                    }
                }
            }
        }
    }

    savingPin?.let { p ->
        PinEditDialog(
            title = "Save pin", initialName = if (p.title == "Dropped pin") "" else p.title, initialNote = "", initialCategory = PinCategory.PLACE, confirmLabel = "Save",
            onSave = { n, note, c -> lib.savePin(n, note, c, p.position); vm.clearPin(); savingPin = null },
            onDismiss = { savingPin = null },
        )
    }
    editingPin?.let { e ->
        PinEditDialog(
            title = "Edit pin", initialName = e.name, initialNote = e.note, initialCategory = PinCategory.byId(e.category), confirmLabel = "Save",
            onSave = { n, note, c -> lib.editPin(e, n, note, c); editingPin = null },
            onDismiss = { editingPin = null },
        )
    }
    deletingPin?.let { d ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deletingPin = null }, shape = MurinTheme.PanelShape, title = { Text("Delete \"${d.name}\"?") },
            text = { Text("This pin will be removed from this phone. This can't be undone.") },
            confirmButton = { TextButton({ lib.deletePin(d); deletingPin = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deletingPin = null }) { Text("Cancel") } },
        )
    }

    if (stylePicker) StylePickerDialog(variant, onPick = { vm.setVariant(it); stylePicker = false }, onDismiss = { stylePicker = false })
}

@Composable
private fun InfoCard(title: String, subtitle: String?, line: String?, onClose: () -> Unit, onCopy: (() -> Unit)?, onSave: (() -> Unit)? = null) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MurinTheme.PanelShape,
        shadowElevation = 6.dp,
        border = MurinTheme.hairlineBorder,
        color = MurinTheme.colors.floatingSurface,
    ) {
        Row(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (line != null) Text(line, style = MurinTheme.gridMono, color = MaterialTheme.colorScheme.primary)
            }
            if (onSave != null) IconButton(onSave) { Icon(Icons.Filled.BookmarkAdd, "Save this pin", Modifier.size(20.dp)) }
            if (onCopy != null) IconButton(onCopy) { Icon(Icons.Filled.ContentCopy, "Copy grid reference", Modifier.size(20.dp)) }
            IconButton(onClose) { Icon(Icons.Filled.Close, "Close", Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun StylePickerDialog(current: StyleVariant, onPick: (StyleVariant) -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        shape = MurinTheme.PanelShape,
        title = { Text("Map style") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StyleVariant.entries.forEach { v -> FilterChip(selected = v == current, onClick = { onPick(v) }, label = { Text(v.label) }) }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
    )
}
