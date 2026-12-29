package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.BackupState
import io.github.tunlezah.shedload.backup.BackupFacts
import io.github.tunlezah.shedload.backup.BackupOverview
import io.github.tunlezah.shedload.backup.ChosenFile
import io.github.tunlezah.shedload.backup.OutgoingFile
import io.github.tunlezah.shedload.backup.facts
import io.github.tunlezah.shedload.platform.BackupPicker
import kotlin.time.Clock

/** Saves everything to one file, and brings it back. Shows what a file holds before it replaces anything. */
@Composable
fun BackupScreen(
    picker: BackupPicker,
    overview: BackupOverview?,
    state: BackupState,
    messages: SnackbarHostState,
    onSave: (OutgoingFile) -> Unit,
    onOpen: (ChosenFile) -> Unit,
    onOpenKept: (Long) -> Unit,
    onRestore: (BackupState.Ready) -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
) {
    val save = picker.rememberSaver(onSave)
    val open = picker.rememberOpener(onOpen)
    val isEmpty = overview?.now?.boxes == 0
    val back = when (state) {
        BackupState.Restoring -> ({})
        is BackupState.Ready -> onStart
        else -> onBack
    }
    OnPhoneBack(state is BackupState.Ready || state == BackupState.Restoring, back)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { TopRow(back) }
                item { PageTitle(if (state is BackupState.Ready) "Restore this?" else "Backup") }
                when (state) {
                    is BackupState.Start -> start(state, overview, canUse = save != null && open != null, onOpenKept)
                    BackupState.Saving -> line("Saving the backup, then reading it back to check it. Keep the app open.")
                    BackupState.Checking -> line("Checking every part of the backup…")
                    is BackupState.Ready -> compare(state.backup.contents.facts, overview?.now)
                    BackupState.Restoring -> line("Restoring. Keep the app open.")
                }
            }
            Messages(messages)
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
                if (state is BackupState.Ready) {
                    QuietButton("Cancel", onStart, Modifier.fillMaxWidth())
                    MainButton(
                        if (isEmpty) "Restore" else "Replace what is here",
                        { onRestore(state) },
                        Modifier.fillMaxWidth(),
                        enabled = overview != null,
                    )
                } else if (save != null && open != null) {
                    val idle = state is BackupState.Start && overview != null
                    QuietButton("Restore a backup", open, Modifier.fillMaxWidth(), enabled = idle)
                    // An empty backup is no use, and could be mistaken for a good one.
                    MainButton(
                        "Save a backup",
                        { save(backupName(Clock.System.now().toEpochMilliseconds())) },
                        Modifier.fillMaxWidth(),
                        Icons.Backup,
                        enabled = idle && !isEmpty,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.start(state: BackupState.Start, overview: BackupOverview?, canUse: Boolean, onOpenKept: (Long) -> Unit) {
    if (!canUse) return line("This phone can’t make backups yet.")
    if (state.result != null) {
        item {
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                Text(state.result, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    line(
        "A backup is one file with every box, item and photo. Keep it somewhere other than this phone, such as a computer " +
            "or cloud storage. Uninstalling the app or losing the phone loses everything that isn’t in a backup.",
    )
    if (overview == null) return
    line(overview.lastSaved?.let { "Last backup from this phone: ${dayAndTime(it)}" } ?: "No backup has been saved from this phone yet.")
    if (overview.kept.isNotEmpty()) {
        title("From before a restore")
        line("What a restore replaced stays in the app for 30 days.")
        items(overview.kept, key = { it }) { time ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Text(dayAndTime(time), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(
                    { onOpenKept(time) },
                    Modifier.heightIn(min = SmallestTarget).semantics { contentDescription = "Put back ${dayAndTime(time)}" },
                ) { Text("Put back") }
            }
        }
    }
}

private fun LazyListScope.compare(backup: BackupFacts, now: BackupFacts?) {
    title("In the backup")
    line("Made ${dayAndTime(backup.madeAt)}")
    line(backup.describe())
    if (backup.missing > 0) line("${count(backup.missing, "photo")} couldn’t be read when it was made.")
    if (now == null) return
    title("On this phone now")
    line(now.describe())
    if (now.boxes > 0) {
        line("The backup replaces all of this. The app keeps a copy of it for 30 days, so you can put it back from the backup page.")
    }
}

private fun BackupFacts.describe() = listOfNotNull(
    contents(boxes, items),
    count(photos, "photo").takeIf { photos > 0 },
    "${count(inBin, "item")} in the bin".takeIf { inBin > 0 },
).joinToString(", ")

private fun LazyListScope.title(text: String) = item {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

private fun LazyListScope.line(text: String) = item {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
