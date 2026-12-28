package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.data.BoxDetail
import io.github.tunlezah.shedload.photos.StoredPhoto

/** The short form a new sticker opens. Everything in it can wait, so an empty form can be saved. */
@Composable
fun NewBoxScreen(
    code: String,
    moving: Int,
    photos: List<StoredPhoto>,
    canSave: Boolean,
    locations: List<String>,
    onTakePhotos: () -> Unit,
    onSave: (name: String, location: String) -> Unit,
    onBack: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    FormPage(
        saveLabel = if (moving == 0) "Make this box" else "Make it and move ${count(moving, "item")}",
        changed = name.isNotBlank() || location.isNotBlank() || photos.isNotEmpty(),
        canSave = canSave,
        onSave = { onSave(name, location) },
        onBack = onBack,
    ) {
        PageTitle("New box")
        CodeTile(code, side = 96.dp, style = MaterialTheme.typography.displayMedium)
        FormField("Name", name, { name = it }, hint = "Such as Drill gear")
        LocationField(location, locations) { location = it }
        if (photos.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(photos, key = { it.fileName }) { Thumbnail(it.fileName, side = 96.dp) }
            }
        }
        QuietButton(if (photos.isEmpty()) "Add a photo" else "Add more photos", onTakePhotos)
    }
}

@Composable
fun EditBoxScreen(
    box: BoxDetail,
    locations: List<String>,
    onSave: (name: String, location: String, notes: String) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(box.name) }
    var location by rememberSaveable { mutableStateOf(box.location.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(box.notes) }
    var deleting by remember { mutableStateOf(false) }
    FormPage(
        saveLabel = "Save",
        changed = name != box.name || location != box.location.orEmpty() || notes != box.notes,
        onSave = { onSave(name, location, notes) },
        onBack = onBack,
    ) {
        CodeTile(box.code, side = 96.dp, style = MaterialTheme.typography.displayMedium)
        FormField("Name", name, { name = it })
        LocationField(location, locations) { location = it }
        FormField("Notes", notes, { notes = it }, lines = 3)
        if (box.canDelete) {
            TextButton({ deleting = true }, Modifier.heightIn(min = SmallestTarget)) { Text("Delete this box") }
        }
    }
    if (deleting) {
        ConfirmDialog(
            title = "Delete box ${box.code}?",
            text = "Its photos go too. You can use the sticker again for a new box.",
            confirm = "Delete",
            dismiss = "Keep it",
            onConfirm = onDelete,
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun LocationField(value: String, known: List<String>, onChange: (String) -> Unit) {
    FormField("Location", value, onChange, hint = "Such as Left wall, shelf 2")
    val suggestions = known.filter { it.contains(value.trim(), ignoreCase = true) && !it.equals(value.trim(), ignoreCase = true) }
    if (suggestions.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(suggestions, key = { it }) { place ->
                SuggestionChip({ onChange(place) }, { Text(place, style = MaterialTheme.typography.bodyLarge) }, Modifier.heightIn(min = 48.dp))
            }
        }
    }
}
