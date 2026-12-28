package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.data.BoxSummary

/**
 * A box in a list.
 *
 * @param showWhere false on the page of the box it is in
 * @param selected null while boxes aren't being selected
 */
@Composable
fun BoxCard(
    box: BoxSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showWhere: Boolean = true,
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
) = Surface(
    modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainer,
) {
    Row(
        Modifier
            .combinedClickable(
                onClickLabel = if (selected == null) "Open" else "Select",
                onLongClickLabel = "Select",
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics { if (selected != null) this.selected = selected }
            .heightIn(min = SmallestTarget)
            .padding(12.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        if (selected != null) Checkbox(selected, onCheckedChange = null, Modifier.size(32.dp))
        CodeAnd(box.code, Modifier.weight(1f)) {
            if (box.label.name.isNotEmpty()) Text(box.label.name, style = MaterialTheme.typography.titleLarge)
            if (showWhere) box.where?.let { Where(it) }
            Where(contents(box.boxCount, box.itemCount))
        }
        box.coverFile?.let { Thumbnail(it, side = 72.dp) }
    }
}

@Composable
private fun Where(text: String) =
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

fun count(number: Int, thing: String): String {
    val plural = if (thing.endsWith("x")) "${thing}es" else "${thing}s"
    return if (number == 1) "1 $thing" else "$number $plural"
}

/** Such as "2 boxes and 14 items". */
fun contents(boxes: Int, items: Int) = listOf(boxes to "box", items to "item")
    .filter { (number, _) -> number > 0 }
    .joinToString(" and ") { (number, thing) -> count(number, thing) }
    .ifEmpty { "Empty" }
