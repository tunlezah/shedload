package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.data.BoxSummary
import io.github.tunlezah.shedload.data.LONGEST_NAME

/**
 * Picks a box or place by name, for when there is no sticker to scan.
 *
 * @param boxes null while they load
 * @param onNewPlace gets the name that was typed
 * @param onNothing offers to choose no box at all, unless it is null
 */
@Composable
fun ChooseBoxScreen(
    title: String,
    boxes: List<BoxSummary>?,
    onChoose: (BoxSummary) -> Unit,
    onNewPlace: (String) -> Unit,
    onBack: () -> Unit,
    onNothing: (() -> Unit)? = null,
) {
    var typed by rememberSaveable { mutableStateOf("") }
    val matches = boxes.orEmpty().filter { it.matches(typed) }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { TopRow(onBack) }
                item { PageTitle(title) }
                if (typed.isBlank() && onNothing != null) {
                    item { QuietButton("Not in another box", onNothing, Modifier.fillMaxWidth()) }
                }
                items(matches, key = { it.id }) { BoxCard(it, { onChoose(it) }) }
                if (boxes != null && matches.isEmpty()) {
                    item {
                        Text(
                            if (typed.isBlank()) "Nothing to choose from yet. Type a name to make a place." else "Nothing has that name yet.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
                if (typed.isNotBlank()) {
                    QuietButton("Make a new place, “${typed.trim()}”", { onNewPlace(typed.trim()) }, Modifier.fillMaxWidth())
                }
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.take(LONGEST_NAME) },
                    label = { Text("Find or name a place") },
                    leadingIcon = { Icon(Icons.Search, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Every word has to be somewhere in the box's code or name, or in the names of what it is in. */
private fun BoxSummary.matches(typed: String): Boolean {
    val names = (listOf(label) + inside).flatMap { listOf(it.code.orEmpty(), it.name) }
    return typed.split(' ').all { word -> names.any { it.contains(word, ignoreCase = true) } }
}
