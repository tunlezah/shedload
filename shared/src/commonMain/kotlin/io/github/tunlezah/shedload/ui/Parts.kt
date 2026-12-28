package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val stickerDark = Color(0xFF0B0B0C)
private val stickerLight = Color(0xFFF7F5F0)

/** A box code drawn like the printed sticker: light letters on a dark square, in either theme. */
@Composable
fun CodeTile(code: String?, modifier: Modifier = Modifier, side: Dp = 56.dp, style: TextStyle = MaterialTheme.typography.titleLarge) {
    val shape = RoundedCornerShape(side / 5)
    Surface(
        modifier = modifier
            .border(1.dp, stickerLight.copy(alpha = 0.35f), shape)
            .clearAndSetSemantics { contentDescription = code?.let { "Code $it" } ?: "Unknown code" },
        shape = shape,
        color = stickerDark,
        contentColor = stickerLight,
    ) {
        // Grows with large text and long codes instead of cutting them off.
        Box(Modifier.defaultMinSize(side, side).padding(horizontal = side / 7, vertical = 4.dp), Alignment.Center) {
            Text(code ?: "?", style = style, fontWeight = FontWeight.ExtraBold, softWrap = false)
        }
    }
}

/** The one accent-coloured action on a screen. */
@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = MainButtonHeight),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    ) {
        ButtonLabel(text, icon, MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = SmallestTarget),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    ) {
        ButtonLabel(text, icon = null, MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun RowScope.ButtonLabel(text: String, icon: ImageVector?, style: TextStyle) {
    if (icon != null) {
        Icon(icon, contentDescription = null, Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
    }
    Text(text, style = style, textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
}
