package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * A camera picture up to the edges of the screen, with a panel of text and buttons below it, or
 * beside it when the phone is on its side.
 *
 * @param picture gets whether the phone is on its side
 */
@Composable
fun CameraLayout(
    onBack: () -> Unit,
    torch: @Composable () -> Unit,
    picture: @Composable BoxScope.(sideways: Boolean) -> Unit,
    overPicture: @Composable BoxScope.() -> Unit = {},
    panel: @Composable ColumnScope.() -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
    val sideways = maxWidth > maxHeight
    val pictureArea: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier) {
            picture(sideways)
            TopRow(
                onBack,
                Modifier
                    .windowInsetsPadding(barsAndCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(16.dp),
            ) { torch() }
            overPicture()
        }
    }
    val panelArea: @Composable (Modifier, Shape) -> Unit = { modifier, shape ->
        Surface(modifier, shape) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(barsAndCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(20.dp),
                Arrangement.spacedBy(16.dp),
                content = panel,
            )
        }
    }
    if (sideways) {
        Row {
            pictureArea(Modifier.weight(1f).fillMaxHeight())
            panelArea(Modifier.width(320.dp).fillMaxHeight(), RoundedCornerShape(topStart = 36.dp, bottomStart = 36.dp))
        }
    } else {
        Column {
            pictureArea(Modifier.weight(1f).fillMaxWidth())
            panelArea(Modifier.fillMaxWidth(), RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
        }
    }
}

// Not safeDrawing, which includes the keyboard and would resize the picture while typing a code.
private val barsAndCutout: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

@Composable
fun TorchButton(on: Boolean, onChange: (Boolean) -> Unit) {
    FilledTonalIconToggleButton(
        checked = on,
        onCheckedChange = onChange,
        modifier = Modifier.size(SmallestTarget),
        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            checkedContainerColor = Color.White,
            checkedContentColor = Color.Black,
        ),
    ) {
        Icon(Icons.Torch, contentDescription = "Torch")
    }
}
