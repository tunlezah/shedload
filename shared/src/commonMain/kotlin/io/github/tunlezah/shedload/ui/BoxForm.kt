package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.Errand
import io.github.tunlezah.shedload.Screen
import io.github.tunlezah.shedload.data.BoxSummary
import io.github.tunlezah.shedload.data.KeptIn
import io.github.tunlezah.shedload.data.LONGEST_NAME
import kotlinx.serialization.json.Json

/** The short form a new sticker opens. For a box, everything in it can wait. A place needs its name. */
@Composable
fun NewBoxScreen(
    form: Screen.NewBox,
    canSave: Boolean,
    boxes: List<BoxSummary>,
    messages: SnackbarHostState,
    onTakePhotos: () -> Unit,
    onSave: (name: String, keptIn: KeptIn) -> Unit,
    onBack: () -> Unit,
) {
    val suggested = (form.errand as? Errand.PutInto)?.let { KeptIn.Box(it.box.id) } ?: KeptIn.Nothing
    var name by rememberSaveable { mutableStateOf(form.name) }
    var keptIn by rememberSaveable(stateSaver = keptInSaver) { mutableStateOf(suggested) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing) {
        ChooseKeptIn(boxes, { keptIn = it }, { choosing = false })
        return
    }
    val photos = form.photos
    val move = form.errand as? Errand.Move
    FormPage(
        saveLabel = when {
            move != null -> "Make it and move ${contents(move.boxes.size, move.items.size)}"
            form.code == null -> "Make this place"
            else -> "Make this box"
        },
        changed = name != form.name || keptIn != suggested || photos.isNotEmpty(),
        messages = messages,
        canSave = canSave && (form.code != null || name.isNotBlank()),
        onSave = { onSave(name, keptIn) },
        onBack = onBack,
    ) {
        PageTitle(if (form.code == null) "New place" else "New box")
        if (form.code != null) CodeTile(form.code, side = 96.dp, style = MaterialTheme.typography.displayMedium)
        FormField(
            "Name",
            name,
            { name = it.take(LONGEST_NAME) },
            hint = if (form.code == null) "Such as Right side shed" else "Such as Grey tool box",
        )
        PickField("Kept in", keptIn.describe(boxes)) { choosing = true }
        if (photos.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(photos, key = { it.fileName }) { Thumbnail(it.fileName, side = 96.dp) }
            }
        }
        QuietButton(if (photos.isEmpty()) "Add a photo" else "Add more photos", onTakePhotos)
    }
}

/** @param boxes the ones that this box can go in */
@Composable
fun EditBoxScreen(
    box: BoxSummary,
    boxes: List<BoxSummary>,
    messages: SnackbarHostState,
    onSave: (name: String, keptIn: KeptIn, notes: String) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    val old = box.inside.firstOrNull()?.let { KeptIn.Box(it.id) } ?: KeptIn.Nothing
    var name by rememberSaveable { mutableStateOf(box.label.name) }
    var keptIn by rememberSaveable(stateSaver = keptInSaver) { mutableStateOf(old) }
    var notes by rememberSaveable { mutableStateOf(box.notes) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (choosing) {
        ChooseKeptIn(boxes, { keptIn = it }, { choosing = false })
        return
    }
    FormPage(
        saveLabel = "Save",
        changed = name != box.label.name || keptIn != old || notes != box.notes,
        messages = messages,
        canSave = box.code != null || name.isNotBlank(),
        onSave = { onSave(name, keptIn, notes) },
        onBack = onBack,
    ) {
        box.code?.let { CodeTile(it, side = 96.dp, style = MaterialTheme.typography.displayMedium) }
        FormField("Name", name, { name = it.take(LONGEST_NAME) })
        PickField("Kept in", keptIn.describe(boxes)) { choosing = true }
        FormField("Notes", notes, { notes = it }, lines = 3)
        if (box.canDelete) {
            TextButton({ deleting = true }, Modifier.heightIn(min = SmallestTarget)) {
                Text(if (box.code == null) "Delete this place" else "Delete this box")
            }
        }
    }
    if (deleting) {
        ConfirmDialog(
            title = "Delete ${box.label.title}?",
            text = "Its photos go too." + if (box.code == null) "" else " You can use the sticker again for a new box.",
            confirm = "Delete",
            dismiss = "Keep it",
            onConfirm = onDelete,
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun ChooseKeptIn(boxes: List<BoxSummary>, onChoose: (KeptIn) -> Unit, onDone: () -> Unit) {
    fun choose(keptIn: KeptIn) {
        onChoose(keptIn)
        onDone()
    }
    OnPhoneBack(enabled = true, onDone)
    ChooseBoxScreen(
        title = "Kept in",
        boxes = boxes,
        onChoose = { choose(KeptIn.Box(it.id)) },
        onNewPlace = { choose(KeptIn.NewPlace(it)) },
        onBack = onDone,
        onNothing = { choose(KeptIn.Nothing) },
    )
}

private fun KeptIn.describe(boxes: List<BoxSummary>) = when (this) {
    KeptIn.Nothing -> "Not in another box"
    is KeptIn.Box -> boxes.find { it.id == id }?.path.orEmpty()
    is KeptIn.NewPlace -> "$name, a new place"
}

private val keptInSaver = Saver<KeptIn, String>(
    save = { Json.encodeToString(KeptIn.serializer(), it) },
    restore = { Json.decodeFromString(KeptIn.serializer(), it) },
)
