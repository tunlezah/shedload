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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.data.BoxSummary

/** Lists the boxes, last opened first. Search joins it in stage 3. */
@Composable
fun HomeScreen(
    boxes: List<BoxSummary>?,
    binCount: Int,
    messages: SnackbarHostState,
    onScan: () -> Unit,
    onTyped: (String) -> Unit,
    onOpen: (BoxSummary) -> Unit,
    onBin: () -> Unit,
) {
    var typing by rememberSaveable { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        PageTitle("Shedload", Modifier.weight(1f))
                        if (binCount > 0) RoundButton(Icons.Bin, "Bin, ${count(binCount, "item")}", onBin)
                    }
                }
                if (boxes?.isEmpty() == true) {
                    item {
                        Text(
                            "Scan the sticker on a box to start filling it.",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(boxes.orEmpty(), key = { it.id }) { BoxCard(it, { onOpen(it) }, Modifier.animateItem()) }
            }
            Messages(messages)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                QuietButton("Type a code", { typing = true }, Modifier.fillMaxWidth())
                MainButton("Scan a box", onScan, Modifier.fillMaxWidth(), Icons.Scan)
            }
        }
    }

    if (typing) {
        TypeCodeDialog(
            onCode = {
                typing = false
                onTyped(it)
            },
            onDismiss = { typing = false },
        )
    }
}

@Composable
private fun BoxCard(box: BoxSummary, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().heightIn(min = SmallestTarget),
    ) {
        Row(Modifier.padding(12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            CodeAnd(box.code, Modifier.weight(1f)) {
                if (box.name.isNotEmpty()) Text(box.name, style = MaterialTheme.typography.titleLarge)
                box.location?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    count(box.itemCount, "item"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            box.coverFile?.let { Thumbnail(it, side = 72.dp) }
        }
    }
}

fun count(number: Int, thing: String) = if (number == 1) "1 $thing" else "$number ${thing}s"
