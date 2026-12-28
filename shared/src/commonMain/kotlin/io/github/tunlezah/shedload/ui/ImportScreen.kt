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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.ImportState
import io.github.tunlezah.shedload.data.ImportPlan
import io.github.tunlezah.shedload.platform.FileInput
import io.github.tunlezah.shedload.platform.IncomingFile

/** Picks an inventory file, and says what is in it before anything is saved. */
@Composable
fun ImportScreen(
    input: FileInput,
    state: ImportState,
    messages: SnackbarHostState,
    onPicked: (IncomingFile) -> Unit,
    onImport: (ImportState.Ready, useFile: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val pick = input.rememberPicker(onPicked)
    val ready = state as? ImportState.Ready
    // A new file is a new question.
    var useFile by remember(ready) { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { TopRow(onBack) }
                item { PageTitle("Import a file") }
                when (state) {
                    ImportState.NoFile -> line(
                        if (pick == null) {
                            "This phone can’t import files yet."
                        } else {
                            "Choose an inventory file, saved as CSV. You’ll see what is in it before anything changes, and an import never deletes anything."
                        },
                    )
                    ImportState.Reading -> line("Reading the file…")
                    is ImportState.Unusable -> line(state.why)
                    is ImportState.Ready -> plan(state.plan, useFile) { useFile = it }
                }
            }
            Messages(messages)
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
                if (ready != null) {
                    if (pick != null) QuietButton("Choose another file", pick, Modifier.fillMaxWidth())
                    MainButton(
                        "Import",
                        { onImport(ready, useFile) },
                        Modifier.fillMaxWidth(),
                        enabled = ready.plan.changes(useFile).isNotEmpty(),
                    )
                } else if (pick != null) {
                    MainButton("Choose a file", pick, Modifier.fillMaxWidth(), Icons.Import, enabled = state != ImportState.Reading)
                }
            }
        }
    }
}

private fun LazyListScope.plan(plan: ImportPlan, useFile: Boolean, onUseFile: (Boolean) -> Unit) {
    if (plan.newBoxes.isNotEmpty()) {
        title(count(plan.newBoxes.size, "new box"))
        items(plan.newBoxes) { Line(it) }
    }
    if (plan.newItems > 0) title(count(plan.newItems, "new item"))
    if (plan.updatedBoxes + plan.updatedItems > 0) {
        title("${contents(plan.updatedBoxes, plan.updatedItems)} to update")
        line("These haven’t been changed on this phone, so they will follow the file.")
    }
    if (plan.changes(useFile = true).isEmpty()) line("Everything that can be used from this file is already in the app.")
    if (plan.inBin > 0) line("${count(plan.inBin, "item")} from the file ${if (plan.inBin == 1) "is" else "are"} in the bin, and will stay there.")

    if (plan.disagreements.isNotEmpty()) {
        title("Different on this phone")
        items(plan.disagreements) { Line(it) }
        item { UseFile(useFile, onUseFile) }
    }
    if (plan.problems.isNotEmpty()) {
        title("To fix in the file")
        items(plan.problems) { Line(it) }
        line("Everything else can still be imported. Fix these and import the file again to add the rest.")
    }
}

/** Off at first, so that an old file can't quietly undo work done in the shed. */
@Composable
private fun UseFile(on: Boolean, onChange: (Boolean) -> Unit) = Surface(
    Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainer,
) {
    Row(
        Modifier.toggleable(on, role = Role.Checkbox, onValueChange = onChange).heightIn(min = SmallestTarget).padding(12.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        Checkbox(on, onCheckedChange = null, Modifier.size(32.dp))
        Column(Modifier.weight(1f)) {
            Text("Use the file for these", style = MaterialTheme.typography.titleMedium)
            Text(
                "Otherwise they stay as they are on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun LazyListScope.title(text: String) = item {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

private fun LazyListScope.line(text: String) = item { Line(text) }

@Composable
private fun Line(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Such as "4 boxes and 112 items added, 1 change made". */
fun ImportPlan.summary(useFile: Boolean): String {
    val added = newBoxes.size + newItems
    val changed = changes(useFile).size - changes(useFile = false).size + updatedBoxes + updatedItems
    return listOfNotNull(
        "${contents(newBoxes.size, newItems)} added".takeIf { added > 0 },
        "${count(changed, "change")} made".takeIf { changed > 0 },
    ).joinToString(", ").ifEmpty { "Nothing needed changing" }
}
