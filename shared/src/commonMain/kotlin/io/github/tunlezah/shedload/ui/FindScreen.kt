package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.data.FoundItem
import io.github.tunlezah.shedload.data.LONGEST_NAME
import io.github.tunlezah.shedload.data.matching

/**
 * Says which box an item is in, and what that box is in.
 *
 * @param items every item that isn't in the bin, or null while they load
 */
@Composable
fun FindScreen(
    items: List<FoundItem>?,
    typed: String,
    onType: (String) -> Unit,
    messages: SnackbarHostState,
    onOpen: (FoundItem) -> Unit,
    onBack: () -> Unit,
) {
    val matches = remember(items, typed) { items.orEmpty().matching(typed) }
    val list = rememberLazyListState()
    val field = remember { FocusRequester() }
    // Not after coming back from an item, where the keyboard would hide the other matches.
    LaunchedEffect(Unit) { if (typed.isEmpty()) field.requestFocus() }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = list,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { TopRow(onBack) }
                item { PageTitle("Find an item") }
                items(matches, key = { it.id }) { FoundCard(it, { onOpen(it) }) }
                if (items != null && matches.isEmpty()) {
                    item {
                        Text(
                            when {
                                items.isEmpty() -> "No box has any items in it yet."
                                typed.isBlank() -> "Type part of its name, or one of its search words."
                                else -> "No item has that in its name or search words."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Messages(messages)
            OutlinedTextField(
                value = typed,
                onValueChange = {
                    onType(it.take(LONGEST_NAME))
                    // The best match is at the top, which may have been scrolled away.
                    list.requestScrollToItem(0)
                },
                label = { Text("What are you looking for?") },
                leadingIcon = { Icon(Icons.Search, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).focusRequester(field),
            )
        }
    }
}

/** The box's code is what to look for on the shelf, so it gets the same place as on a [BoxCard]. */
@Composable
private fun FoundCard(item: FoundItem, onClick: () -> Unit) = Surface(
    Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainer,
) {
    Row(
        Modifier
            .clickable(onClickLabel = "Open", onClick = onClick)
            .heightIn(min = SmallestTarget)
            .padding(12.dp),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically,
    ) {
        CodeAnd(item.box.code, Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleLarge)
            Text(
                "In ${item.box.path}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item.photoFile?.let { Thumbnail(it, side = 72.dp) }
    }
}
