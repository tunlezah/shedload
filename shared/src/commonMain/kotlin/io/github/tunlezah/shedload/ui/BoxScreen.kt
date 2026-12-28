package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.data.BoxDetail
import io.github.tunlezah.shedload.data.ItemSummary
import io.github.tunlezah.shedload.data.LONGEST_NAME
import io.github.tunlezah.shedload.data.PhotoRow
import io.github.tunlezah.shedload.data.amount
import kotlinx.coroutines.flow.collectLatest

/** The row with the number of items, after the buttons, photos and title. Items start below it. */
private const val COUNT_ROW = 3

@Composable
fun BoxScreen(
    box: BoxDetail,
    items: List<ItemSummary>,
    photos: List<PhotoRow>,
    messages: SnackbarHostState,
    onAddItem: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onMove: (List<String>) -> Unit,
    onRemove: (List<String>) -> Unit,
    onOpenPhoto: (PhotoRow) -> Unit,
    onAddPhotos: () -> Unit,
    onEdit: () -> Unit,
    onScan: () -> Unit,
    onBack: () -> Unit,
) {
    var selecting by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val selected = items.map { it.id }.filter { it in picked }
    var adding by remember { mutableStateOf(false) }
    val list = rememberLazyListState()

    // Shows each new item, which the photos and the keyboard would otherwise hide. The item appears
    // only once it is saved, and the keyboard takes a moment to open, so this follows both.
    LaunchedEffect(adding) {
        if (adding) {
            snapshotFlow { list.layoutInfo.run { totalItemsCount to viewportSize.height } }
                .collectLatest { list.animateScrollToItem(COUNT_ROW) }
        }
    }

    fun startSelecting() {
        adding = false
        selecting = true
    }

    fun stopSelecting() {
        selecting = false
        picked = emptyList()
    }
    OnPhoneBack(enabled = selecting, ::stopSelecting)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = list,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            ) {
                item { TopRow(onBack) { RoundButton(Icons.Edit, "Edit box ${box.code}", onEdit) } }
                item { PhotoPager(photos, onOpenPhoto, onAddPhotos, Modifier.padding(top = 12.dp)) }
                item { BoxTitle(box, Modifier.padding(top = 20.dp)) }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = SmallestTarget),
                        Arrangement.SpaceBetween,
                        Alignment.CenterVertically,
                    ) {
                        Text(
                            if (items.isEmpty()) "Nothing listed yet" else count(items.size, "item"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (items.isNotEmpty()) {
                            TextButton(
                                { if (selecting) stopSelecting() else startSelecting() },
                                Modifier.heightIn(min = SmallestTarget),
                            ) { Text(if (selecting) "Cancel" else "Select") }
                        }
                    }
                }
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    Column(Modifier.animateItem()) {
                        if (index > 0) HorizontalDivider()
                        ItemLine(
                            item = item,
                            selected = if (selecting) item.id in picked else null,
                            onClick = {
                                when {
                                    !selecting -> onOpenItem(item.id)
                                    item.id in picked -> picked -= item.id
                                    else -> picked += item.id
                                }
                            },
                            onLongClick = {
                                startSelecting()
                                if (item.id !in picked) picked += item.id
                            },
                        )
                    }
                }
            }
            Messages(messages)
            if (selecting) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
                    QuietButton(
                        "Remove",
                        {
                            onRemove(selected)
                            stopSelecting()
                        },
                        Modifier.fillMaxWidth(),
                        enabled = selected.isNotEmpty(),
                    )
                    MainButton(
                        if (selected.isEmpty()) "Move" else "Move ${count(selected.size, "item")}",
                        {
                            onMove(selected)
                            stopSelecting()
                        },
                        Modifier.fillMaxWidth(),
                        Icons.Scan,
                        enabled = selected.isNotEmpty(),
                    )
                }
            } else {
                QuickAdd(
                    onAdd = {
                        adding = true
                        onAddItem(it)
                    },
                    onScan = onScan,
                )
            }
        }
    }
}

@Composable
private fun BoxTitle(box: BoxDetail, modifier: Modifier) {
    Column(modifier, Arrangement.spacedBy(12.dp)) {
        CodeAnd(box.code, side = 64.dp, style = MaterialTheme.typography.headlineSmall) {
            Text(
                box.name.ifEmpty { "Box ${box.code}" },
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            box.location?.let {
                Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (box.notes.isNotEmpty()) Text(box.notes, style = MaterialTheme.typography.bodyLarge)
    }
}

/** @param selected null while items aren't being selected */
@Composable
private fun ItemLine(item: ItemSummary, selected: Boolean?, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClickLabel = if (selected == null) "Open" else "Select",
                onLongClickLabel = "Select",
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics { if (selected != null) this.selected = selected }
            .heightIn(min = 64.dp)
            .padding(vertical = 8.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        if (selected != null) Checkbox(selected, onCheckedChange = null, Modifier.size(32.dp))
        item.photoFile?.let { Thumbnail(it, side = 48.dp) }
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium)
            val details = listOf(item.brandModel, item.sizeSpec).filter { it.isNotEmpty() }
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(amount(item.quantity, item.unit), style = MaterialTheme.typography.titleMedium)
    }
}

/** Type a name, press enter, type the next one. The keyboard stays open. */
@Composable
private fun QuickAdd(onAdd: (String) -> Unit, onScan: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    fun add() {
        if (name.isBlank()) return
        onAdd(name)
        name = ""
    }
    Row(
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(LONGEST_NAME) },
            label = { Text("Add an item") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            modifier = Modifier.weight(1f),
        )
        if (name.isBlank()) {
            RoundButton(Icons.Scan, "Scan another box", onScan)
        } else {
            FilledIconButton(::add, Modifier.size(SmallestTarget)) { Icon(Icons.Add, contentDescription = "Add the item") }
        }
    }
}
