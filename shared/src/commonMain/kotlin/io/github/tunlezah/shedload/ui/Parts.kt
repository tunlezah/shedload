package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState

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
            Text(
                code ?: "?",
                style = style,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(maxFontSize = style.fontSize),
            )
        }
    }
}

/** What a place has instead of a [CodeTile]. */
@Composable
private fun PlaceTile(side: Dp) = Surface(
    Modifier.size(side),
    shape = RoundedCornerShape(side / 5),
    color = MaterialTheme.colorScheme.secondaryContainer,
) {
    Icon(Icons.Place, contentDescription = null, Modifier.padding(side / 5))
}

private const val LONGEST_SHORT_CODE = 4

/**
 * Puts a box's code beside [text], or above it if a long code would leave the text no room.
 *
 * @param code null for a place
 */
@Composable
fun CodeAnd(
    code: String?,
    modifier: Modifier = Modifier,
    side: Dp = 56.dp,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    text: @Composable ColumnScope.() -> Unit,
) {
    if (code == null || code.length <= LONGEST_SHORT_CODE) {
        Row(modifier, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            if (code == null) PlaceTile(side) else CodeTile(code, side = side, style = style)
            Column(Modifier.weight(1f), content = text)
        }
    } else {
        Column(modifier, Arrangement.spacedBy(8.dp)) {
            CodeTile(code, side = side, style = style)
            Column(content = text)
        }
    }
}

/** Says what just happened, above the buttons so that it never covers them. */
@Composable
fun Messages(state: SnackbarHostState) = SnackbarHost(state) { data ->
    Snackbar(data, shape = MaterialTheme.shapes.medium)
}

/** The one accent-coloured action on a screen. */
@Composable
fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = MainButtonHeight),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    ) {
        ButtonLabel(text, icon, MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = SmallestTarget),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    ) {
        ButtonLabel(text, icon, MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalIconButton(onClick, modifier.size(SmallestTarget)) { Icon(icon, contentDescription = label) }
}

/** Back on the left, and anything else a page needs on the right. */
@Composable
fun TopRow(onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        RoundButton(Icons.Back, "Back", onBack)
        Spacer(Modifier.weight(1f))
        actions()
    }
}

/** Does [onBack] instead of closing the page when the phone's own Back is used. */
@Composable
fun OnPhoneBack(enabled: Boolean, onBack: () -> Unit) = NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = enabled,
    onBackCompleted = onBack,
)

@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.displaySmall
    // A single word must shrink at large text sizes, because it can't wrap.
    if (' ' in text) {
        Text(text, modifier.semantics { heading() }, style = style)
    } else {
        Text(
            text,
            modifier.semantics { heading() },
            style = style,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(maxFontSize = style.fontSize),
        )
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
