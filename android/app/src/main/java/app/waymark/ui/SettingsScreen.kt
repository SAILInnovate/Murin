package app.waymark.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.waymark.BuildConfig
import app.waymark.map.StyleVariant
import app.waymark.pack.DownloadState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val packs by vm.allPacks.collectAsStateWithLifecycle()
    val active by vm.pack.collectAsStateWithLifecycle()
    val progress by vm.importProgress.collectAsStateWithLifecycle()
    val download by vm.download.collectAsStateWithLifecycle()
    val variant by vm.variant.collectAsStateWithLifecycle()
    val showPaths by vm.showPaths.collectAsStateWithLifecycle()
    var imperial by remember { mutableStateOf(vm.prefs.imperial) }
    var digits by remember { mutableIntStateOf(vm.prefs.gridDigits) }
    var keepOn by remember { mutableStateOf(vm.prefs.keepScreenOn) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var newPackId by remember { mutableStateOf("gb") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importFiles(uris, newPackId)
    }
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
    val gbComplete = packs.any { it.id == "gb" && it.usable && it.problems.isEmpty() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Map packs & settings", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionTitle("Offline map packs") }
            item {
                Text(
                    "A pack holds the maps for a region: basemap with contours, footpaths, place search and elevation. " +
                        "Free space on this phone: ${Formatter.formatFileSize(ctx, vm.packs.freeSpaceBytes())}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (packs.isEmpty()) {
                item {
                    Surface(Modifier.fillMaxWidth(), shape = MurinTheme.CardShape, color = MaterialTheme.colorScheme.surface, border = MurinTheme.hairlineBorder) {
                        Text(
                            "No packs installed yet.",
                            Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            packs.forEach { p ->
                item(key = p.id) {
                    Surface(Modifier.fillMaxWidth(), shape = MurinTheme.CardShape, color = MaterialTheme.colorScheme.surface, border = MurinTheme.hairlineBorder) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = active?.id == p.id, onClick = { vm.selectPack(p.id) }, enabled = p.usable)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(p.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    Formatter.formatFileSize(ctx, p.sizeBytes) + " · " +
                                        listOf("Basemap" to (p.basemap != null), "Footpaths" to (p.paths != null), "Search" to (p.places != null), "Elevation" to (p.dem != null), "Routing" to (p.graph != null))
                                            .joinToString(" ") { (n, ok) -> (if (ok) "✓" else "✗") + n },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (p.basemap == null) Text("Missing basemap.pmtiles", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                p.problems.forEach { Text("⚠ $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                            }
                            IconButton({ confirmDelete = p.id }) { Icon(Icons.Filled.Delete, "Delete pack") }
                        }
                    }
                }
            }
            progress?.let { pr ->
                item {
                    Surface(Modifier.fillMaxWidth(), shape = MurinTheme.CardShape, color = MaterialTheme.colorScheme.surface, border = MurinTheme.hairlineBorder) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            when {
                                pr.error != null -> { Text("Import failed: ${pr.error}", color = MaterialTheme.colorScheme.error); TextButton(vm::dismissImport) { Text("OK") } }
                                pr.done -> { Text("Imported ${pr.file}"); TextButton(vm::dismissImport) { Text("OK") } }
                                else -> {
                                    Text("Copying ${pr.file}…", style = MaterialTheme.typography.bodyMedium)
                                    if (pr.total > 0) LinearProgressIndicator(progress = { pr.copied.toFloat() / pr.total }, Modifier.fillMaxWidth())
                                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                                    Text(
                                        Formatter.formatFileSize(ctx, pr.copied) + if (pr.total > 0) " of " + Formatter.formatFileSize(ctx, pr.total) else "",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (!gbComplete || download.active) {
                item {
                    Surface(Modifier.fillMaxWidth(), shape = MurinTheme.CardShape, color = MaterialTheme.colorScheme.surface, border = MurinTheme.hairlineBorder) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Great Britain offline pack", style = MaterialTheme.typography.titleMedium)
                            when {
                                download.active -> {
                                    val pct = (download.fraction * 100).toInt()
                                    Text(download.currentLabel.ifBlank { "Preparing download…" }, style = MaterialTheme.typography.bodyMedium)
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
                                    OutlinedButton(onClick = vm::cancelGbDownload, shape = RoundedCornerShape(14.dp)) { Text("Pause download") }
                                }
                                download.status == DownloadState.Status.ERROR -> {
                                    Text(download.error ?: "Download interrupted.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                    Button(onClick = ::launchDownload, shape = RoundedCornerShape(14.dp)) {
                                        Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Resume Great Britain download")
                                    }
                                }
                                else -> {
                                    Text(
                                        "Whole country with contours, footpaths, place search, elevation and route snapping (4.2 GB, best on Wi-Fi).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Button(onClick = ::launchDownload, shape = RoundedCornerShape(14.dp)) {
                                        Icon(Icons.Filled.CloudDownload, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(if (download.status == DownloadState.Status.CANCELLED) "Resume Great Britain (4.2 GB)" else "Download Great Britain (4.2 GB)")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, shape = RoundedCornerShape(14.dp)) { Text("Add pack files manually…") }
                    Text(
                        "Pick basemap.pmtiles, paths.pmtiles, places.db, dem.bin and manifest.json (any that you have). They are copied into " +
                            "the pack \"$newPackId\". Packs can also be copied straight into: ${vm.packs.root.absolutePath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { SectionTitle("Display") }
            item {
                Surface(Modifier.fillMaxWidth(), shape = MurinTheme.CardShape, color = MaterialTheme.colorScheme.surface, border = MurinTheme.hairlineBorder) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Map style", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StyleVariant.entries.forEach { v -> FilterChip(selected = v == variant, onClick = { vm.setVariant(v) }, label = { Text(v.label) }) }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        SwitchRow("Show footpaths and bridleways", showPaths) { vm.setShowPaths(it) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        SwitchRow("Imperial units (miles, feet)", imperial) { imperial = it; vm.prefs.imperial = it }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        SwitchRow("Keep screen on while using the map", keepOn) { keepOn = it; vm.prefs.keepScreenOn = it }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Grid reference detail", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(3 to "6 fig (100 m)", 4 to "8 fig (10 m)", 5 to "10 fig (1 m)").forEach { (d, label) ->
                                    FilterChip(selected = digits == d, onClick = { digits = d; vm.prefs.gridDigits = d }, label = { Text(label) })
                                }
                            }
                        }
                    }
                }
            }

            item { SectionTitle("About Murin") }
            item {
                Surface(Modifier.fillMaxWidth(), shape = MurinTheme.CardShape, color = MaterialTheme.colorScheme.surface, border = MurinTheme.hairlineBorder) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MurinBadge(size = 52.dp)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(
                                    "MURIN",
                                    style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 2.5.sp),
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "Version ${BuildConfig.VERSION_NAME} · Offline maps for Great Britain",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Text(
                            "Contains OS data © Crown copyright and database right 2026. Map style: OS Open Zoomstack stylesheets, " +
                                "contains public sector information licensed under the Open Government Licence v3.0.\n\n" +
                                "Footpaths and bridleways © OpenStreetMap contributors (Open Database Licence). OpenStreetMap shows where " +
                                "paths are mapped; the council's Definitive Map is the legal record of public rights of way.\n\n" +
                                "Postcodes: Contains Royal Mail data © Royal Mail copyright and database right 2026. " +
                                "Contains National Statistics data © Crown copyright and database right 2026.\n\n" +
                                "Grid references use Ordnance Survey's OSTN15 transformation (via the PROJ project's grid file). " +
                                "Map rendering: MapLibre Native. Fonts: Source Sans Pro (SIL Open Font Licence).\n\n" +
                                "Murin is not made by, or endorsed by, Ordnance Survey.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    confirmDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            shape = MurinTheme.PanelShape,
            title = { Text("Delete pack \"$id\"?") },
            text = { Text("This removes its map files from the phone. You can copy them back later.") },
            confirmButton = { TextButton({ vm.deletePack(id); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SectionTitle(t: String) {
    Text(
        t.uppercase(Locale.UK),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 10.dp, start = 4.dp),
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onChange)
    }
}
