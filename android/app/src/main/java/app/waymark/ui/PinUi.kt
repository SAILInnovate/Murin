package app.waymark.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.waymark.data.PinCategory
import app.waymark.data.PinEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun categoryColor(c: PinCategory) = Color(android.graphics.Color.parseColor(c.colorHex))

/** The coloured dot that stands for a category, on the map and in lists. */
@Composable
fun CategoryDot(c: PinCategory, size: Int = 14, modifier: Modifier = Modifier) {
    Box(modifier.size(size.dp).background(categoryColor(c), CircleShape))
}

/** Name, note and kind of place: used both to save a new pin and to edit a saved one. */
@Composable
fun PinEditDialog(
    title: String, initialName: String, initialNote: String, initialCategory: PinCategory,
    confirmLabel: String, onSave: (name: String, note: String, category: PinCategory) -> Unit, onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var note by remember { mutableStateOf(initialNote) }
    var category by remember { mutableStateOf(initialCategory) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MurinTheme.PanelShape,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(80) }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it.take(500) }, label = { Text("Note (optional)") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                Text("KIND OF PLACE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PinCategory.entries.forEach { c ->
                        FilterChip(selected = c == category, onClick = { category = c }, label = { Text(c.label) }, leadingIcon = { CategoryDot(c, 11) })
                    }
                }
            }
        },
        confirmButton = { TextButton({ onSave(name, note, category) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** The card shown when a saved pin is selected. */
@Composable
fun SavedPinCard(
    pin: PinEntity, imperial: Boolean, grid: String,
    onClose: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onRoute: () -> Unit, onCopy: () -> Unit,
) {
    val c = PinCategory.byId(pin.category)
    Surface(
        Modifier.fillMaxWidth(),
        shape = MurinTheme.PanelShape,
        shadowElevation = 6.dp,
        border = MurinTheme.hairlineBorder,
        color = MurinTheme.colors.floatingSurface,
    ) {
        Column(Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp, end = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryDot(c, 14)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(pin.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        c.label + " · saved " + SimpleDateFormat("d MMM yyyy", Locale.UK).format(Date(pin.createdAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClose) { Icon(Icons.Filled.Close, "Close", Modifier.size(20.dp)) }
            }
            if (pin.note.isNotBlank()) Text(pin.note, Modifier.padding(top = 6.dp, end = 10.dp), style = MaterialTheme.typography.bodyMedium)
            Row(
                Modifier.padding(top = 6.dp, end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(grid, style = MurinTheme.gridMono, color = MaterialTheme.colorScheme.primary)
                Text(
                    "·  %.5f, %.5f".format(Locale.UK, pin.lat, pin.lon) + (pin.ele?.let { "  ·  " + Fmt.height(it, imperial) } ?: ""),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(Modifier.padding(top = 8.dp, end = 10.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                IconButton(onRoute) { Icon(Icons.Filled.Route, "Plan a route here", Modifier.size(20.dp)) }
                IconButton(onCopy) { Icon(Icons.Filled.ContentCopy, "Copy grid reference", Modifier.size(20.dp)) }
                IconButton(onEdit) { Icon(Icons.Filled.Edit, "Edit pin", Modifier.size(20.dp)) }
                IconButton(onDelete) { Icon(Icons.Filled.Delete, "Delete pin", Modifier.size(20.dp)) }
            }
        }
    }
}
