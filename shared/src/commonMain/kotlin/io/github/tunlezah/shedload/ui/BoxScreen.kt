package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import io.github.tunlezah.shedload.data.BoxSummary
import io.github.tunlezah.shedload.data.ItemSummary
import io.github.tunlezah.shedload.data.LONGEST_NAME
import io.github.tunlezah.shedload.data.PhotoRow
import io.github.tunlezah.shedload.data.amount
import kotlinx.coroutines.flow.collectLatest

/** The row that says how much is in the box, after the buttons, photos and title. */
private const val COUNT_ROW = 3

@Composable
fun BoxScreen(
    box: BoxSummary,
    boxes: List<BoxSummary>,
    items: List<ItemSummary>,
    photos: List<PhotoRow>,
    messages: SnackbarHostState,
    onAddItem: (String) -> Unit,
    onOpenItem: (String) -> Unit,
    onOpenBox: (Long) -> Unit,
    onPutBoxIn: () -> Unit,
    onMove: (items: List<String>, boxes: List<Long>) -> Unit,
    onRemove: (List<String>) -> Unit,
    onOpenPhoto: (PhotoRow) -> Unit,
    onAddPhotos: () -> Unit,
    onEdit: () -> Unit,
    onScan: () -> Unit,
    onBack: () -> Unit,
) {
    var selecting by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var pickedBoxes by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val selected = items.map { it.id }.filter { it in picked }
    val selectedBoxes = boxes.map { it.id }.filter { it in pickedBoxes }
    val selectedText = contents(selectedBoxes.size, selected.size)
    var adding by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val isEmpty = boxes.isEmpty() && items.isEmpty()

    // Shows each new item, which the photos and the keyboard would otherwise hide. The item appears
    // only once it is saved, and the keyboard takes a moment to open, so this follows both.
    val newestItem = if (boxes.isEmpty()) COUNT_ROW else COUNT_ROW + 1 + boxes.size
    LaunchedEffect(adding, newestItem) {
        if (adding) {
            snapshotFlow { list.layoutInfo.run { totalItemsCount to viewportSize.height } }
                .collectLatest { list.animateScrollToItem(newestItem) }
        }
    }

    fun startSelecting() {
        adding = false
        selecting = true
    }

    fun stopSelecting() {
        selecting = false
        picked = emptyList()
        pickedBoxes = emptyList()
    }

    fun toggle(id: String) = if (id in picked) picked -= id else picked += id
    fun toggle(id: Long) = if (id in pickedBoxes) pickedBoxes -= id else pickedBoxes += id
    OnPhoneBack(enabled = selecting, ::stopSelecting)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = list,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            ) {
                item { TopRow(onBack) { RoundButton(Icons.Edit, "Edit ${box.label.title}", onEdit) } }
                item { PhotoPager(photos, onOpenPhoto, onAddPhotos, Modifier.padding(top = 12.dp)) }
                item { BoxTitle(box, onOpenBox, onPutBoxIn, Modifier.padding(top = 20.dp)) }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = SmallestTarget),
                        Arrangement.SpaceBetween,
                        Alignment.CenterVertically,
                    ) {
                        Text(
                            if (isEmpty) "Nothing listed yet" else contents(boxes.size, items.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                        if (!isEmpty) {
                            TextButton(
                                { if (selecting) stopSelecting() else startSelecting() },
                                Modifier.heightIn(min = SmallestTarget),
                            ) { Text(if (selecting) "Cancel" else "Select") }
                        }
                    }
                }
                items(boxes, key = { "box ${it.id}" }) { inner ->
                    BoxCard(
                        inner,
                        onClick = { if (selecting) toggle(inner.id) else onOpenBox(inner.id) },
                        Modifier.animateItem().padding(vertical = 4.dp),
                        showWhere = false,
                        selected = if (selecting) inner.id in pickedBoxes else null,
                        onLongClick = {
                            startSelecting()
                            if (inner.id !in pickedBoxes) pickedBoxes += inner.id
                        },
                    )
                }
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    Column(Modifier.animateItem()) {
                        if (index > 0) HorizontalDivider()
                        ItemLine(
                            item = item,
                            selected = if (selecting) item.id in picked else null,
                            onClick = { if (selecting) toggle(item.id) else onOpenItem(item.id) },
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
                    // Only items go to the bin. A box is deleted from its own page, once it is empty.
                    if (selectedBoxes.isEmpty()) {
                        QuietButton(
                            "Remove",
                            {
                                onRemove(selected)
                                stopSelecting()
                            },
                            Modifier.fillMaxWidth(),
                            enabled = selected.isNotEmpty(),
                        )
                    }
                    val any = selected.isNotEmpty() || selectedBoxes.isNotEmpty()
                    MainButton(
                        if (any) "Move $selectedText" else "Move",
                        {
                            onMove(selected, selectedBoxes)
                            stopSelecting()
                        },
                        Modifier.fillMaxWidth(),
                        Icons.Scan,
                        enabled = any,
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
private fun BoxTitle(box: BoxSummary, onOpenBox: (Long) -> Unit, onPutBoxIn: () -> Unit, modifier: Modifier) {
    Column(modifier, Arrangement.spacedBy(12.dp)) {
        CodeAnd(box.code, side = 64.dp, style = MaterialTheme.typography.headlineSmall) {
            Text(
                box.label.title,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            box.where?.let { where ->
                Text(
                    where,
                    Modifier
                        .clickable(onClickLabel = "Open ${box.inside.first().title}") { onOpenBox(box.inside.first().id) }
                        .heightIn(min = 48.dp)
                        .wrapContentHeight(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (box.notes.isNotEmpty()) Text(box.notes, style = MaterialTheme.typography.bodyLarge)
        QuietButton("Put a box in here", onPutBoxIn)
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
