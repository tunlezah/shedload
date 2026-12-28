package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.data.BoxDetail
import io.github.tunlezah.shedload.data.HistoryEntry
import io.github.tunlezah.shedload.data.ItemAction
import io.github.tunlezah.shedload.data.ItemDetails
import io.github.tunlezah.shedload.data.ItemRow
import io.github.tunlezah.shedload.data.LONGEST_NAME
import io.github.tunlezah.shedload.data.PhotoRow
import io.github.tunlezah.shedload.data.amount
import io.github.tunlezah.shedload.data.categories
import io.github.tunlezah.shedload.data.details
import io.github.tunlezah.shedload.data.units

@Composable
fun ItemScreen(
    item: ItemRow,
    box: BoxDetail?,
    photos: List<PhotoRow>,
    history: List<HistoryEntry>,
    onOpenPhoto: (PhotoRow) -> Unit,
    onAddPhotos: () -> Unit,
    onOpenBox: () -> Unit,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                Arrangement.spacedBy(16.dp),
            ) {
                TopRow(onBack) { RoundButton(Icons.Edit, "Edit ${item.name}", onEdit) }
                PhotoPager(photos, onOpenPhoto, onAddPhotos)
                Text(item.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                if (box != null) BoxLink(box, onOpenBox)

                Detail("Quantity", amount(item.quantity, item.unit))
                Detail("Category", item.category)
                Detail("Brand and model", item.brandModel)
                Detail("Size", item.sizeSpec)
                Detail("Search words", item.searchWords)
                Detail("Notes", item.notes)

                Text("History", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                for (entry in history) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                        Text(entry.describe(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            day(entry.at),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(onRemove, Modifier.heightIn(min = SmallestTarget)) { Text("Remove this item") }
            }
            MainButton(
                "Move to another box",
                onMove,
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                Icons.Scan,
            )
        }
    }
}

@Composable
private fun BoxLink(box: BoxDetail, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        CodeAnd(box.code, Modifier.padding(12.dp)) {
            Text(box.name.ifEmpty { "Box ${box.code}" }, style = MaterialTheme.typography.titleMedium)
            box.location?.let {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    if (value.isEmpty()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun HistoryEntry.describe(): String {
    val from = fromCode ?: "a deleted box"
    val to = toCode ?: "a deleted box"
    return when (action) {
        ItemAction.Added -> "Added to $to"
        ItemAction.Moved -> "Moved from $from to $to"
        ItemAction.Edited -> "Edited"
        ItemAction.Removed -> "Removed from $from"
        ItemAction.Restored -> "Restored to $to"
    }
}

private const val MOST_DIGITS = 6

@Composable
fun EditItemScreen(item: ItemRow, onSave: (ItemDetails) -> Unit, onBack: () -> Unit) {
    val old = item.details()
    var name by rememberSaveable { mutableStateOf(old.name) }
    var quantity by rememberSaveable { mutableStateOf("${old.quantity}") }
    var unit by rememberSaveable { mutableStateOf(old.unit) }
    var category by rememberSaveable { mutableStateOf(old.category) }
    var brandModel by rememberSaveable { mutableStateOf(old.brandModel) }
    var sizeSpec by rememberSaveable { mutableStateOf(old.sizeSpec) }
    var searchWords by rememberSaveable { mutableStateOf(old.searchWords) }
    var notes by rememberSaveable { mutableStateOf(old.notes) }

    val number = quantity.toIntOrNull()?.takeIf { it >= 1 }
    val new = ItemDetails(name, number ?: old.quantity, unit, category, brandModel, sizeSpec, searchWords, notes)
    FormPage(
        saveLabel = "Save",
        changed = new != old || number == null,
        canSave = name.isNotBlank() && number != null,
        onSave = { onSave(new) },
        onBack = onBack,
    ) {
        FormField("Name", name, { name = it.take(LONGEST_NAME) })
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.Remove, "One fewer", { quantity = "${((number ?: 1) - 1).coerceAtLeast(1)}" })
            OutlinedTextField(
                value = quantity,
                onValueChange = { typed -> quantity = typed.filter { it in '0'..'9' }.take(MOST_DIGITS) },
                label = { Text("Quantity") },
                isError = number == null,
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                modifier = Modifier.weight(1f),
            )
            RoundButton(Icons.Add, "One more", { quantity = "${(number ?: 0) + 1}".take(MOST_DIGITS) })
        }
        ChoiceField("Unit", unit, units) { unit = it }
        ChoiceField("Category", category, categories) { category = it }
        FormField("Brand and model", brandModel, { brandModel = it })
        FormField("Size", sizeSpec, { sizeSpec = it }, hint = "Size, length, voltage or rating")
        FormField("Search words", searchWords, { searchWords = it }, hint = "Other names, separated by semicolons")
        FormField("Notes", notes, { notes = it }, lines = 3)
    }
}
