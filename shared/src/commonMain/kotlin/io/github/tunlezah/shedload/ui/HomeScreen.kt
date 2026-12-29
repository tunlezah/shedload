package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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

/** Lists the boxes, last opened first. Finding an item has its own page. */
@Composable
fun HomeScreen(
    boxes: List<BoxSummary>?,
    binCount: Int,
    messages: SnackbarHostState,
    onScan: () -> Unit,
    onTyped: (String) -> Unit,
    onOpen: (BoxSummary) -> Unit,
    onAddPlace: () -> Unit,
    onFind: () -> Unit,
    onImport: () -> Unit,
    onBin: () -> Unit,
    onBackup: () -> Unit,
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
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        PageTitle("Shedload", Modifier.weight(1f))
                        RoundButton(Icons.Import, "Import a file", onImport)
                        RoundButton(Icons.Backup, "Back up or restore", onBackup)
                        if (binCount > 0) RoundButton(Icons.Bin, "Bin, ${count(binCount, "item")}", onBin)
                    }
                }
                if (boxes?.isEmpty() == true) {
                    item {
                        Text(
                            "Scan the sticker on a box to start filling it. A shed or shelf doesn’t need one: add it as a place.",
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
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                    QuietButton("Type a code", { typing = true }, Modifier.weight(1f).fillMaxHeight())
                    QuietButton("Add a place", onAddPlace, Modifier.weight(1f).fillMaxHeight())
                }
                QuietButton("Find an item", onFind, Modifier.fillMaxWidth(), icon = Icons.Search)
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
