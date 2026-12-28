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
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.Reading

/** Stands in for Find until stage 3. */
@Composable
fun HomeScreen(readings: List<Reading>, onScan: () -> Unit, onTyped: (String) -> Unit, onOpen: (Reading) -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        "Shedload",
                        style = MaterialTheme.typography.displaySmall,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(maxFontSize = MaterialTheme.typography.displaySmall.fontSize),
                        modifier = Modifier.semantics { heading() },
                    )
                }
                item {
                    Text(
                        if (readings.isEmpty()) {
                            "Scan an Inabox sticker to check that the camera reads it. Boxes and items come in the next stage."
                        } else {
                            "Read since the app opened: ${readings.size}"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(readings, key = { it.sticker?.id?.hex ?: it.printedCode }) { ReadingRow(it) { onOpen(it) } }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                QuietButton("Type a code", { typing = true }, Modifier.fillMaxWidth())
                MainButton("Scan", onScan, Modifier.fillMaxWidth(), Icons.Scan)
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
private fun ReadingRow(reading: Reading, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().heightIn(min = SmallestTarget),
    ) {
        Row(Modifier.padding(12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            CodeTile(reading.printedCode)
            Text(
                reading.sticker?.let { "Sticker ID ${it.id.hex.take(8)}…" } ?: "Typed, not scanned",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
