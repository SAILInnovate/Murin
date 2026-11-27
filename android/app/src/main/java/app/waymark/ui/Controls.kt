package app.waymark.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.Water
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.waymark.search.ResultKind
import app.waymark.search.SearchResult
import kotlin.math.max

/** Round map instrument button with a crisp hairline border, matching the rest of Murin's chrome. */
@Composable
fun MapButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    rotation: Float = 0f,
) {
    Surface(
        modifier = modifier.size(48.dp).semantics { contentDescription = description },
        shape = CircleShape,
        shadowElevation = 4.dp,
        border = if (active) null else MurinTheme.hairlineBorder,
        color = if (active) MaterialTheme.colorScheme.primary else MurinTheme.colors.floatingSurface,
        contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        onClick = onClick,
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(21.dp).rotate(rotation)) }
    }
}

/** Custom drawn cartographic compass needle: north tip in signal crimson, south in slate, brass pivot. */
@Composable
fun CompassButton(bearing: Double, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val northColor = MurinTheme.colors.record
    val southColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val pivotColor = MurinPalette.OchreGold
    val ringColor = MaterialTheme.colorScheme.outlineVariant
    Surface(
        modifier = modifier.size(48.dp).semantics { contentDescription = "Compass, reset to north" },
        shape = CircleShape,
        shadowElevation = 4.dp,
        border = MurinTheme.hairlineBorder,
        color = MurinTheme.colors.floatingSurface,
        onClick = onClick,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(26.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val r = size.minDimension * 0.44f
                val hw = size.minDimension * 0.14f
                // subtle cardinal ring
                drawCircle(ringColor, radius = size.minDimension * 0.46f, center = Offset(cx, cy), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                rotate((-bearing).toFloat(), pivot = Offset(cx, cy)) {
                    val north = Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + hw, cy)
                        lineTo(cx - hw, cy)
                        close()
                    }
                    val south = Path().apply {
                        moveTo(cx, cy + r)
                        lineTo(cx + hw, cy)
                        lineTo(cx - hw, cy)
                        close()
                    }
                    drawPath(north, northColor)
                    drawPath(south, southColor)
                    drawCircle(pivotColor, radius = 2.2.dp.toPx(), center = Offset(cx, cy))
                }
            }
        }
    }
}

@Composable
fun SearchBox(
    query: String, onQuery: (String) -> Unit, results: List<SearchResult>,
    onSelect: (SearchResult) -> Unit, onMenu: () -> Unit, modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Surface(
            shape = MurinTheme.PillShape,
            shadowElevation = 6.dp,
            border = MurinTheme.hairlineBorder,
            color = MurinTheme.colors.floatingSurface,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Search,
                    null,
                    Modifier.padding(start = 16.dp).size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                TextField(
                    value = query, onValueChange = onQuery, singleLine = true,
                    placeholder = {
                        Text(
                            "Search place, postcode or grid ref",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                if (query.isNotEmpty()) {
                    IconButton({ onQuery("") }) { Icon(Icons.Filled.Close, "Clear search", Modifier.size(20.dp)) }
                } else {
                    IconButton(onMenu) { Icon(Icons.Filled.Menu, "Menu", Modifier.size(22.dp)) }
                }
            }
        }
        if (results.isNotEmpty()) {
            Surface(
                Modifier.padding(top = 8.dp),
                shape = MurinTheme.CardShape,
                shadowElevation = 6.dp,
                border = MurinTheme.hairlineBorder,
                color = MaterialTheme.colorScheme.surface,
            ) {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(results) { r ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onSelect(r) }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(iconFor(r.kind), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(r.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (r.subtitle.isNotBlank()) {
                                    Text(r.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

private fun iconFor(k: ResultKind): ImageVector = when (k) {
    ResultKind.PIN -> Icons.Filled.Bookmark
    ResultKind.GRID -> Icons.Filled.Tag
    ResultKind.COORD -> Icons.Filled.LocationOn
    ResultKind.POSTCODE -> Icons.Filled.Home
    ResultKind.SETTLEMENT -> Icons.Filled.Place
    ResultKind.HILL -> Icons.Filled.Landscape
    ResultKind.WATER, ResultKind.COAST -> Icons.Filled.Water
    ResultKind.WOOD -> Icons.Filled.Park
    ResultKind.TRANSPORT -> Icons.Filled.Train
    ResultKind.OTHER -> Icons.Filled.Flag
}

/** Picks a round bar length for the current scale. Returns (bar width in dp, label). */
fun scaleBarFor(metersPerDp: Double, imperial: Boolean, maxWidthDp: Double = 110.0): Pair<Double, String>? {
    if (metersPerDp <= 0.0 || metersPerDp.isNaN()) return null
    val maxMetres = metersPerDp * maxWidthDp
    if (!imperial) {
        val steps = doubleArrayOf(1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 20000.0, 50000.0, 100000.0, 200000.0)
        val m = steps.lastOrNull { it <= maxMetres } ?: return null
        return m / metersPerDp to (if (m >= 1000) "${(m / 1000).toInt()} km" else "${m.toInt()} m")
    }
    val maxFeet = maxMetres * 3.28084
    return if (maxFeet < 2000) {
        val steps = doubleArrayOf(10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0)
        val f = steps.lastOrNull { it <= maxFeet } ?: return null
        f / 3.28084 / metersPerDp to "${f.toInt()} ft"
    } else {
        val steps = doubleArrayOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 50.0, 100.0)
        val mi = steps.lastOrNull { it * 1609.344 <= maxMetres } ?: return null
        mi * 1609.344 / metersPerDp to (if (mi < 1) "½ mi" else "${mi.toInt()} mi")
    }
}

@Composable
fun ScaleBar(metersPerDp: Double, imperial: Boolean, modifier: Modifier = Modifier) {
    val bar = scaleBarFor(metersPerDp, imperial) ?: return
    val ink = MaterialTheme.colorScheme.onSurface
    Surface(
        modifier,
        shape = RoundedCornerShape(10.dp),
        border = MurinTheme.hairlineBorder,
        color = MurinTheme.colors.floatingSurface,
    ) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) {
            Text(
                bar.second,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = ink,
            )
            Spacer(Modifier.height(2.dp))
            Canvas(Modifier.width(max(bar.first, 8.0).dp).height(6.dp)) {
                val w = size.width; val h = size.height; val s = 1.8.dp.toPx()
                drawLine(ink, Offset(0f, h - s / 2), Offset(w, h - s / 2), s, StrokeCap.Butt)
                drawLine(ink, Offset(s / 2, 0f), Offset(s / 2, h), s, StrokeCap.Butt)
                drawLine(ink, Offset(w - s / 2, 0f), Offset(w - s / 2, h), s, StrokeCap.Butt)
            }
        }
    }
}
