package app.waymark.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.waymark.data.StatsCalc
import app.waymark.record.TrackRecorder
import app.waymark.routes.Profile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private val ActionButtonShape = RoundedCornerShape(14.dp)

@Composable
fun Dock(onRecord: () -> Unit, onPlan: () -> Unit, onLibrary: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MurinTheme.PanelShape,
        shadowElevation = 6.dp,
        border = MurinTheme.hairlineBorder,
        color = MurinTheme.colors.floatingSurface,
    ) {
        Row(
            Modifier.padding(9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onRecord,
                modifier = Modifier.weight(1.18f).height(44.dp),
                shape = ActionButtonShape,
                contentPadding = PaddingValues(horizontal = 10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MurinTheme.colors.record,
                    contentColor = MurinTheme.colors.onRecord,
                ),
            ) {
                Icon(Icons.Filled.FiberManualRecord, null, Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Record", maxLines = 1, style = MaterialTheme.typography.labelLarge)
            }
            FilledTonalButton(
                onClick = onPlan,
                modifier = Modifier.weight(1f).height(44.dp),
                shape = ActionButtonShape,
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Icon(Icons.Filled.Route, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Plan", maxLines = 1, style = MaterialTheme.typography.labelLarge)
            }
            FilledTonalButton(
                onClick = onLibrary,
                modifier = Modifier.weight(1f).height(44.dp),
                shape = ActionButtonShape,
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Icon(Icons.Filled.Folder, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Saved", maxLines = 1, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MurinTheme.metricValue)
        Spacer(Modifier.height(1.dp))
        Text(label.uppercase(Locale.UK), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun RecordPanel(state: TrackRecorder.State, imperial: Boolean, onPause: () -> Unit, onResume: () -> Unit, onStop: () -> Unit, onMark: () -> Unit) {
    val now by produceState(System.currentTimeMillis(), state.status) {
        while (true) { value = System.currentTimeMillis(); delay(500) }
    }
    var confirmStop by remember { mutableStateOf(false) }
    val pulse by rememberInfiniteTransition(label = "recPulse").animateFloat(
        initialValue = 1f, targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "recAlpha",
    )
    val isLive = state.status == TrackRecorder.Status.RECORDING

    Surface(
        Modifier.fillMaxWidth(),
        shape = MurinTheme.PanelShape,
        shadowElevation = 6.dp,
        border = MurinTheme.hairlineBorder,
        color = MurinTheme.colors.floatingSurface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(
                            if (isLive) MurinTheme.colors.record.copy(alpha = pulse)
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            CircleShape,
                        ),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.status == TrackRecorder.Status.PAUSED) "Paused" else "Recording walk",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                state.accuracyM?.let {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Text(
                            "GPS ±${it.toInt()} m",
                            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat("Time", Fmt.duration(state.elapsedMs(now)))
                Stat("Distance", Fmt.distance(state.distanceM, imperial))
                Stat("Ascent", Fmt.height(state.ascentM, imperial))
                Stat("Speed", Fmt.speed(state.speedMs, imperial))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.status == TrackRecorder.Status.PAUSED) {
                    Button(onResume, Modifier.weight(1f).height(44.dp), shape = ActionButtonShape, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Resume", maxLines = 1)
                    }
                } else {
                    FilledTonalButton(onPause, Modifier.weight(1f).height(44.dp), shape = ActionButtonShape, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Icon(Icons.Filled.Pause, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pause", maxLines = 1)
                    }
                }
                FilledTonalButton(onMark, Modifier.weight(1f).height(44.dp), shape = ActionButtonShape, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.Filled.Flag, null, Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Mark", maxLines = 1)
                }
                Button(
                    onClick = { confirmStop = true },
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = ActionButtonShape,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MurinTheme.colors.record, contentColor = MurinTheme.colors.onRecord),
                ) {
                    Icon(Icons.Filled.Stop, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Finish", maxLines = 1)
                }
            }
        }
    }
    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            shape = MurinTheme.PanelShape,
            title = { Text("Finish this activity?") },
            text = { Text("It will be saved in Saved → Activities, and you can export it as GPX.") },
            confirmButton = { TextButton({ confirmStop = false; onStop() }) { Text("Finish and save") } },
            dismissButton = { TextButton({ confirmStop = false }) { Text("Keep recording") } },
        )
    }
}

/** Filled elevation chart with highland pine contour line, ochre peak marker, and tabular labels. */
@Composable
fun ProfileChart(profile: Profile, imperial: Boolean, modifier: Modifier = Modifier) {
    val lo = profile.minM ?: return
    val hi = profile.maxM ?: return
    val ink = MaterialTheme.colorScheme.primary
    val gridLine = MaterialTheme.colorScheme.outlineVariant
    val peakColor = MurinPalette.OchreGold
    Box(modifier.fillMaxWidth().height(98.dp)) {
        Canvas(Modifier.fillMaxWidth().height(98.dp)) {
            val span = (hi - lo).coerceAtLeast(20.0)
            val n = profile.dist.size
            if (n < 2 || profile.totalM <= 0) return@Canvas
            val step = maxOf(1, n / 300)
            val line = Path(); val fill = Path()
            var first = true; var lastX = 0f
            var peakX = 0f; var peakY = size.height; var peakE = Double.NEGATIVE_INFINITY
            var i = 0
            while (i < n) {
                val e = profile.ele[i]
                if (!e.isNaN()) {
                    val x = (profile.dist[i] / profile.totalM * size.width).toFloat()
                    val y = (size.height - 16.dp.toPx() - ((e - lo) / span * (size.height - 32.dp.toPx())).toFloat())
                    if (first) { line.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y); first = false }
                    else { line.lineTo(x, y); fill.lineTo(x, y) }
                    if (e > peakE) { peakE = e; peakX = x; peakY = y }
                    lastX = x
                }
                i += step
            }
            fill.lineTo(lastX, size.height); fill.close()
            drawPath(fill, Brush.verticalGradient(listOf(ink.copy(alpha = 0.28f), ink.copy(alpha = 0.03f))))
            drawPath(line, ink, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (!first) {
                drawCircle(peakColor, radius = 3.5.dp.toPx(), center = Offset(peakX, peakY))
            }
            drawLine(gridLine, Offset(0f, size.height - 1), Offset(size.width, size.height - 1), 1.dp.toPx())
        }
        val labelStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontFeatureSettings = "tnum")
        Text("${Fmt.height(hi, imperial)} max", Modifier.align(Alignment.TopStart), style = labelStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${Fmt.height(lo, imperial)} min", Modifier.align(Alignment.BottomStart).padding(bottom = 2.dp), style = labelStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(Fmt.distance(profile.totalM, imperial), Modifier.align(Alignment.BottomEnd).padding(bottom = 2.dp), style = labelStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PlanPanel(plan: PlanViewModel, imperial: Boolean, onFollow: (name: String) -> Unit) {
    val draft by plan.draft.collectAsStateWithLifecycle()
    val profile by plan.profile.collectAsStateWithLifecycle()
    val busy by plan.busy.collectAsStateWithLifecycle()
    val notice by plan.notice.collectAsStateWithLifecycle()
    val snap by plan.snap.collectAsStateWithLifecycle()
    val saved by plan.saved.collectAsStateWithLifecycle()
    val name by plan.editingName.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }
    val ready = draft.anchors.size >= 2

    Surface(
        Modifier.fillMaxWidth(),
        shape = MurinTheme.PanelShape,
        shadowElevation = 6.dp,
        border = MurinTheme.hairlineBorder,
        color = MurinTheme.colors.floatingSurface,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (name.isNotBlank()) name else "Plan a route",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                IconButton(plan::close) { Icon(Icons.Filled.Close, "Close planner", Modifier.size(20.dp)) }
            }
            if (!ready) {
                Text(
                    if (draft.isEmpty) "Tap the map to place the start of your route." else "Tap again to add the next point.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            } else {
                val dist = profile?.totalM ?: draft.line.zipWithNext { a, b -> a.distanceTo(b) }.sum()
                val asc = profile?.ascentM ?: 0.0
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("Distance", Fmt.distance(dist, imperial))
                    Stat("Ascent", Fmt.height(asc, imperial))
                    Stat("Descent", Fmt.height(profile?.descentM ?: 0.0, imperial))
                    Stat("Est. time", Fmt.minutes(StatsCalc.naismithMinutes(dist, asc)))
                }
                profile?.takeIf { it.hasHeights }?.let { ProfileChart(it, imperial, Modifier.padding(end = 8.dp)) }
            }
            notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(end = 8.dp)) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = snap, onClick = { plan.setSnap(!snap) }, label = { Text("Snap to paths") })
                AssistChip(plan::undo, { Text("Undo") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(17.dp)) }, enabled = !draft.isEmpty)
                AssistChip(plan::reverse, { Text("Reverse") }, leadingIcon = { Icon(Icons.Filled.SwapHoriz, null, Modifier.size(17.dp)) }, enabled = ready)
                AssistChip(plan::returnToStart, { Text("Loop") }, leadingIcon = { Icon(Icons.Filled.Loop, null, Modifier.size(17.dp)) }, enabled = ready)
                AssistChip(plan::clear, { Text("Clear") }, leadingIcon = { Icon(Icons.Filled.DeleteSweep, null, Modifier.size(17.dp)) }, enabled = !draft.isEmpty)
            }
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button({ asking = true }, Modifier.weight(1f).height(44.dp), shape = ActionButtonShape, enabled = ready) {
                    Icon(Icons.Filled.Save, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (saved) "Saved" else "Save")
                }
                OutlinedButton({ onFollow(name.ifBlank { "Planned route" }) }, Modifier.weight(1f).height(44.dp), shape = ActionButtonShape, enabled = ready) {
                    Icon(Icons.Filled.Navigation, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Follow")
                }
            }
        }
    }
    if (asking) {
        var text by remember { mutableStateOf(name.ifBlank { "Route " + SimpleDateFormat("d MMM", Locale.UK).format(Date()) }) }
        AlertDialog(
            onDismissRequest = { asking = false },
            shape = MurinTheme.PanelShape,
            title = { Text("Save route") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton({ plan.save(text.trim().ifBlank { "Route" }); asking = false }) { Text("Save") } },
            dismissButton = { TextButton({ asking = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun FollowPanel(ui: FollowUi, imperial: Boolean, onStop: () -> Unit) {
    val fix = ui.fix
    val bgColor = when {
        ui.arrived -> MaterialTheme.colorScheme.primaryContainer
        fix?.offRoute == true -> MurinTheme.colors.warningContainer
        else -> MurinTheme.colors.floatingSurface
    }
    val fgColor = when {
        ui.arrived -> MaterialTheme.colorScheme.onPrimaryContainer
        fix?.offRoute == true -> MurinTheme.colors.onWarningContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        Modifier.fillMaxWidth(),
        shape = MurinTheme.PanelShape,
        shadowElevation = 6.dp,
        border = MurinTheme.hairlineBorder,
        color = bgColor,
        contentColor = fgColor,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ui.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onStop) { Icon(Icons.Filled.Close, "Stop following", Modifier.size(20.dp)) }
            }
            when {
                ui.arrived -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.CheckCircle, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("You have arrived at the end of the route.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
                !ui.gpsOn -> Text("Turn on location to follow this route.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                fix == null -> Text("Waiting for a GPS fix…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                fix.offRoute -> Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Warning, null, Modifier.size(20.dp), tint = MurinTheme.colors.onWarningContainer)
                    Text(
                        "Off route by ${Fmt.distance(fix.offRouteM, imperial)}. Head back towards the line.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                else -> Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("To go", Fmt.distance(fix.remainingM, imperial))
                    Stat("Done", "${(fix.alongM / ui.totalM * 100).toInt()}%")
                    ui.etaMin?.let { Stat("Time left", Fmt.minutes(it)) }
                }
            }
        }
    }
}
