package app.waymark.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.waymark.data.PinCategory
import app.waymark.data.PinEntity
import app.waymark.data.RouteEntity
import app.waymark.data.TrackEntity
import app.waymark.geo.LatLon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface Item {
    data class T(val t: TrackEntity) : Item
    data class R(val r: RouteEntity) : Item
    data class P(val p: PinEntity) : Item
    data object AllPins : Item
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    lib: LibraryViewModel, imperial: Boolean, onBack: () -> Unit,
    onShowOnMap: () -> Unit, onEditRoute: (RouteEntity) -> Unit, onFollowRoute: (RouteEntity) -> Unit,
    gridRef: (LatLon) -> String, onShowPin: (PinEntity) -> Unit,
) {
    val tracks by lib.tracks.collectAsStateWithLifecycle()
    val routes by lib.routes.collectAsStateWithLifecycle()
    val pins by lib.pins.collectAsStateWithLifecycle()
    var editingPin by remember { mutableStateOf<PinEntity?>(null) }
    val message by lib.message.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var renaming by remember { mutableStateOf<Item?>(null) }
    var deleting by remember { mutableStateOf<Item?>(null) }
    var exporting by remember { mutableStateOf<Item?>(null) }
    val snack = remember { SnackbarHostState() }

    LaunchedEffect(message) { message?.let { snack.showSnackbar(it); lib.dismissMessage() } }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) lib.importGpx(uri) { tab = 1 } }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri ->
        val it = exporting; exporting = null
        if (uri != null && it != null) when (it) { is Item.T -> lib.exportTrack(it.t, uri); is Item.R -> lib.exportRoute(it.r, uri); is Item.P -> lib.exportPin(it.p, uri); Item.AllPins -> lib.exportAllPins(uri) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Saved", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (tab == 2 && pins.isNotEmpty()) IconButton({ exporting = Item.AllPins; exporter.launch("murin-pins.gpx") }) { Icon(Icons.Filled.IosShare, "Export all pins as GPX") }
                    IconButton({ importer.launch(arrayOf("*/*")) }) { Icon(Icons.Filled.FileOpen, "Import GPX file") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snack) },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            // Segmented pill switcher matching Murin's tactile instrument aesthetic
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = MurinTheme.hairlineBorder,
            ) {
                Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        "Activities" to tracks.size,
                        "Routes" to routes.size,
                        "Pins" to pins.size,
                    ).forEachIndexed { idx, (label, count) ->
                        val selected = tab == idx
                        Surface(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { tab = idx },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        ) {
                            Text(
                                "$label ($count)",
                                modifier = Modifier.padding(vertical = 9.dp),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            val empty = when (tab) { 0 -> tracks.isEmpty(); 1 -> routes.isEmpty(); else -> pins.isEmpty() }
            if (empty) {
                val (emptyIcon, emptyTitle, emptyBody) = when (tab) {
                    0 -> Triple(Icons.Filled.DirectionsWalk, "No recorded activities yet", "Tap Record on the map to log a walk with elevation and stats.")
                    1 -> Triple(Icons.Filled.Route, "No saved routes yet", "Plan a route on the map, or import a GPX file with the button above.")
                    else -> Triple(Icons.Filled.Bookmark, "No saved pins yet", "Press and hold on the map to drop a pin, then bookmark it. While recording, tap Mark.")
                }
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier.size(56.dp).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(emptyIcon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Text(emptyTitle, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        Text(emptyBody, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            } else LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tab == 2) items(pins, key = { it.id }) { p ->
                    val c = PinCategory.byId(p.category)
                    LibraryCard(
                        title = p.name,
                        meta = c.label + " · " + gridRef(LatLon(p.lat, p.lon)),
                        detail = p.note.ifBlank { "%.5f, %.5f".format(p.lat, p.lon) },
                        onOpen = { onShowPin(p) },
                        dotColor = categoryColor(c),
                        menu = listOf(
                            "Show on map" to { onShowPin(p) },
                            "Edit" to { editingPin = p },
                            "Export GPX" to { exporting = Item.P(p); exporter.launch(safeName(p.name) + ".gpx") },
                            "Delete" to { deleting = Item.P(p) },
                        ),
                    )
                } else if (tab == 0) items(tracks, key = { it.id }) { t ->
                    LibraryCard(
                        title = t.name,
                        meta = SimpleDateFormat("EEE d MMM yyyy, HH:mm", Locale.UK).format(Date(t.startedAt)),
                        detail = "${Fmt.distance(t.distanceM, imperial)} · ${Fmt.duration(t.elapsedMs)} · ↑ ${Fmt.height(t.ascentM, imperial)}" + if (t.endedAt == null) " · unfinished" else "",
                        onOpen = { lib.viewTrack(t); onShowOnMap() },
                        leadingIcon = Icons.Filled.DirectionsWalk,
                        menu = listOf(
                            "View on map" to { lib.viewTrack(t); onShowOnMap() },
                            "Rename" to { renaming = Item.T(t) },
                            "Export GPX" to { exporting = Item.T(t); exporter.launch(safeName(t.name) + ".gpx") },
                            "Delete" to { deleting = Item.T(t) },
                        ),
                    )
                } else items(routes, key = { it.id }) { r ->
                    LibraryCard(
                        title = r.name,
                        meta = SimpleDateFormat("d MMM yyyy", Locale.UK).format(Date(r.updatedAt)) + if (r.snapped) " · follows paths" else "",
                        detail = "${Fmt.distance(r.distanceM, imperial)} · ↑ ${Fmt.height(r.ascentM, imperial)} · ${Fmt.minutes(app.waymark.data.StatsCalc.naismithMinutes(r.distanceM, r.ascentM))}",
                        onOpen = { lib.viewRoute(r); onShowOnMap() },
                        leadingIcon = Icons.Filled.Route,
                        menu = listOf(
                            "View on map" to { lib.viewRoute(r); onShowOnMap() },
                            "Follow" to { onFollowRoute(r) },
                            "Edit" to { onEditRoute(r) },
                            "Rename" to { renaming = Item.R(r) },
                            "Export GPX" to { exporting = Item.R(r); exporter.launch(safeName(r.name) + ".gpx") },
                            "Delete" to { deleting = Item.R(r) },
                        ),
                    )
                }
            }
        }
    }

    renaming?.let { it ->
        var text by remember(it) { mutableStateOf(when (it) { is Item.T -> it.t.name; is Item.R -> it.r.name; else -> "" }) }
        AlertDialog(
            onDismissRequest = { renaming = null }, shape = MurinTheme.PanelShape, title = { Text("Rename") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = { TextButton({ when (it) { is Item.T -> lib.rename(it.t, text); is Item.R -> lib.rename(it.r, text); else -> {} }; renaming = null }) { Text("Save") } },
            dismissButton = { TextButton({ renaming = null }) { Text("Cancel") } },
        )
    }
    PinEditHost(editingPin, lib) { editingPin = null }
    deleting?.let { it ->
        AlertDialog(
            onDismissRequest = { deleting = null }, shape = MurinTheme.PanelShape, title = { Text("Delete?") },
            text = { Text("\"${when (it) { is Item.T -> it.t.name; is Item.R -> it.r.name; is Item.P -> it.p.name; Item.AllPins -> "All pins" }}\" will be removed from this phone. This can't be undone.") },
            confirmButton = { TextButton({ when (it) { is Item.T -> lib.delete(it.t); is Item.R -> lib.delete(it.r); is Item.P -> lib.deletePin(it.p); Item.AllPins -> {} }; deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PinEditHost(pin: PinEntity?, lib: LibraryViewModel, onDone: () -> Unit) {
    if (pin == null) return
    PinEditDialog(
        title = "Edit pin", initialName = pin.name, initialNote = pin.note, initialCategory = PinCategory.byId(pin.category), confirmLabel = "Save",
        onSave = { n, note, c -> lib.editPin(pin, n, note, c); onDone() }, onDismiss = onDone,
    )
}

private fun safeName(n: String) = n.replace(Regex("[^A-Za-z0-9 _.-]"), "").trim().ifBlank { "murin" }

@Composable
private fun LibraryCard(
    title: String,
    meta: String,
    detail: String,
    onOpen: () -> Unit,
    menu: List<Pair<String, () -> Unit>>,
    dotColor: Color? = null,
    leadingIcon: ImageVector? = null,
) {
    var open by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().clip(MurinTheme.CardShape).clickable(onClick = onOpen),
        shape = MurinTheme.CardShape,
        color = MaterialTheme.colorScheme.surface,
        border = MurinTheme.hairlineBorder,
    ) {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dotColor != null) {
                Box(
                    Modifier.size(36.dp).background(dotColor.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(12.dp).background(dotColor, CircleShape))
                }
                Spacer(Modifier.width(12.dp))
            } else if (leadingIcon != null) {
                Box(
                    Modifier.size(36.dp).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(leadingIcon, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(1.dp))
                Text(detail, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton({ open = true }) { Icon(Icons.Filled.MoreVert, "More", Modifier.size(20.dp)) }
                DropdownMenu(open, { open = false }) {
                    menu.forEach { (label, act) -> DropdownMenuItem(text = { Text(label) }, onClick = { open = false; act() }) }
                }
            }
        }
    }
}
