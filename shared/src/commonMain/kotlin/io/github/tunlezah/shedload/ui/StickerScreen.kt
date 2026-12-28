package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.Reading
import io.github.tunlezah.shedload.sticker.ScannedCode

/** Shows what was read, so it can be checked against the test data. Becomes the box page in stage 2. */
@Composable
fun StickerScreen(reading: Reading, onScanAnother: () -> Unit, onBack: () -> Unit) {
    val sticker = reading.sticker
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                Arrangement.spacedBy(20.dp),
            ) {
                FilledTonalIconButton(onBack, Modifier.size(SmallestTarget)) {
                    Icon(Icons.Back, contentDescription = "Back")
                }
                CodeTile(reading.printedCode, side = 144.dp, style = MaterialTheme.typography.displayLarge)
                when (sticker) {
                    is ScannedCode.Inabox -> Detail("Sticker", "Inabox")
                    is ScannedCode.Other ->
                        Detail("Sticker", if (sticker.isWebAddress) "A web address, not opened" else "Another brand")
                    null -> Detail("Sticker", "Typed, not scanned yet")
                }
                if (sticker != null) {
                    Detail("Sticker ID", sticker.id.hex.chunked(4).joinToString(" "), fixedWidth = true)
                    Detail("Payload", "${sticker.payload.size} bytes")
                }
            }
            MainButton(
                "Scan another",
                onScanAnother,
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                Icons.Scan,
            )
        }
    }
}

@Composable
private fun Detail(label: String, value: String, fixedWidth: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer {
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = if (fixedWidth) FontFamily.Monospace else null,
            )
        }
    }
}
