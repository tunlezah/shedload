package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tunlezah.shedload.platform.CameraStatus
import io.github.tunlezah.shedload.platform.ScanCamera
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.scan.FrameToView
import io.github.tunlezah.shedload.scan.ScanDecision
import io.github.tunlezah.shedload.scan.ScanFrame
import io.github.tunlezah.shedload.scan.centre
import io.github.tunlezah.shedload.scan.stickerAt
import io.github.tunlezah.shedload.sticker.ScannedCode

/** @param nameOf the printed code to show for a sticker, or null if nobody has typed one yet */
@Composable
fun ScanScreen(
    camera: ScanCamera,
    decision: ScanDecision,
    unknownCode: ScannedCode.Other?,
    nameOf: (ScannedCode) -> String?,
    onFrame: (ScanFrame) -> Unit,
    onChoose: (ScannedCode) -> Unit,
    onTyped: (String) -> Unit,
    onUseUnknown: (String) -> Unit,
    onKeepScanning: () -> Unit,
    onBack: () -> Unit,
) {
    val access = camera.rememberAccess()
    var typing by rememberSaveable { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val live = access.status == CameraStatus.Allowed && !failed

    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (access.status == CameraStatus.NotAllowed && !asked) {
            asked = true
            access.ask()
        }
    }

    val picture: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier) {
            if (live) {
                LiveView(camera, torchOn, { hasTorch = it }, decision, nameOf, onFrame, { failed = true }, onChoose)
            }
            Row(
                Modifier
                    .windowInsetsPadding(barsAndCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .fillMaxWidth()
                    .padding(16.dp),
                Arrangement.SpaceBetween,
            ) {
                FilledTonalIconButton(onBack, Modifier.size(SmallestTarget)) {
                    Icon(Icons.Back, contentDescription = "Back")
                }
                if (live && hasTorch) TorchButton(torchOn) { torchOn = it }
            }
            // Over the picture, not in the panel: see SteadyText.
            if (live && decision.choices.isNotEmpty()) {
                Choices(decision.choices, nameOf, onChoose, Modifier.align(Alignment.BottomStart).padding(vertical = 16.dp))
            }
        }
    }
    val panel: @Composable (Modifier, Shape) -> Unit = { modifier, shape ->
        Surface(modifier, shape) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(barsAndCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(20.dp),
                Arrangement.spacedBy(16.dp),
            ) {
                if (live) {
                    SteadyText(scanMessage(decision.choices.size), scanMessages)
                } else {
                    Text(problemMessage(access.status), style = MaterialTheme.typography.titleLarge)
                }
                if (access.status == CameraStatus.NotAllowed) {
                    MainButton("Allow the camera", access::askOrOpenSettings, Modifier.fillMaxWidth())
                }
                QuietButton("Type the code instead", { typing = true }, Modifier.fillMaxWidth())
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        if (maxWidth > maxHeight) {
            Row {
                picture(Modifier.weight(1f).fillMaxHeight())
                panel(Modifier.width(320.dp).fillMaxHeight(), RoundedCornerShape(topStart = 36.dp, bottomStart = 36.dp))
            }
        } else {
            Column {
                picture(Modifier.weight(1f).fillMaxWidth())
                panel(Modifier.fillMaxWidth(), RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
            }
        }
    }

    if (unknownCode != null) {
        UnknownCodeDialog(unknownCode, onUseUnknown, onKeepScanning)
    } else if (typing) {
        TypeCodeDialog(
            onCode = {
                typing = false
                onTyped(it)
            },
            onDismiss = { typing = false },
        )
    }
}

// Not safeDrawing, which includes the keyboard and would resize the picture while typing a code.
private val barsAndCutout: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

private fun problemMessage(status: CameraStatus) = when (status) {
    CameraStatus.Missing -> "This phone’s camera can’t be used for scanning"
    CameraStatus.NotAllowed -> "Shedload needs the camera to read stickers. Pictures stay on this phone."
    CameraStatus.Allowed -> "The camera didn’t start. Close other camera apps and try again."
}

private const val LOOKING = "Point the camera at a sticker"
private const val SEVERAL = "More than one sticker. Tap the one you want."
private const val STILL_THERE = "Still in view. Tap to open it again."
private val scanMessages = listOf(LOOKING, SEVERAL, STILL_THERE)

private fun scanMessage(choices: Int) = when (choices) {
    0 -> LOOKING
    1 -> STILL_THERE
    else -> SEVERAL
}

/**
 * Shows [text] in a space big enough for any of [all]. If the panel changed height with its text,
 * the picture above it would change too, and every change of size restarts the camera.
 */
@Composable
private fun SteadyText(text: String, all: List<String>) {
    Box {
        for (option in all) {
            Text(
                option,
                style = MaterialTheme.typography.titleLarge,
                modifier = if (option == text) {
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                } else {
                    Modifier.alpha(0f).clearAndSetSemantics {}
                },
            )
        }
    }
}

@Composable
private fun TorchButton(on: Boolean, onChange: (Boolean) -> Unit) {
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

/** The same choices as the outlines, for screen readers and for stickers too small to tap. */
@Composable
private fun Choices(
    choices: List<ScannedCode>,
    nameOf: (ScannedCode) -> String?,
    onChoose: (ScannedCode) -> Unit,
    modifier: Modifier,
) {
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(choices, key = { it.id.hex }) { code ->
            val name = nameOf(code)
            Surface(
                onClick = { onChoose(code) },
                shape = RoundedCornerShape(SmallestTarget / 5),
                color = Color.Transparent,
                modifier = Modifier
                    .heightIn(min = SmallestTarget)
                    .semantics { contentDescription = if (name != null) "Open $name" else "Open the unknown code" },
            ) {
                CodeTile(name, Modifier.clearAndSetSemantics {})
            }
        }
    }
}

@Composable
private fun LiveView(
    camera: ScanCamera,
    torchOn: Boolean,
    onTorchAvailable: (Boolean) -> Unit,
    decision: ScanDecision,
    nameOf: (ScannedCode) -> String?,
    onFrame: (ScanFrame) -> Unit,
    onFailure: () -> Unit,
    onChoose: (ScannedCode) -> Unit,
) {
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var frameSize by remember { mutableStateOf(IntSize.Zero) }
    val text = rememberTextMeasurer()
    val latest by rememberUpdatedState(decision)
    val choose by rememberUpdatedState(onChoose)

    camera.Viewfinder(
        torchOn = torchOn,
        onTorchAvailable = onTorchAvailable,
        onFrame = {
            frameSize = IntSize(it.width, it.height)
            onFrame(it)
        },
        onFailure = onFailure,
        modifier = Modifier.fillMaxSize(),
    )
    Canvas(
        Modifier
            .fillMaxSize()
            .onSizeChanged { viewSize = it }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    if (frameSize == IntSize.Zero) return@detectTapGestures
                    val outlines = latest.outlines
                    val onScreen = outlines.map { it.corners.onScreen(frameSize, viewSize) }
                    stickerAt(FramePoint(tap.x, tap.y), onScreen, reach = 24.dp.toPx())
                        ?.let { choose(outlines[it].code) }
                }
            },
    ) {
        if (frameSize == IntSize.Zero) return@Canvas
        for (outline in decision.outlines) {
            drawOutline(outline.corners.onScreen(frameSize, viewSize), nameOf(outline.code) ?: "?", OutlineColor, text)
        }
    }
}

/** The dark theme's accent in both themes, because it has to stand out from a photo, not a page. */
private val OutlineColor = Color(0xFFFF8A4C)

private fun List<FramePoint>.onScreen(frame: IntSize, view: IntSize): List<FramePoint> {
    val map = FrameToView(frame.width, frame.height, view.width.toFloat(), view.height.toFloat())
    return map { map(it) }
}

private fun DrawScope.drawOutline(corners: List<FramePoint>, code: String, accent: Color, text: TextMeasurer) {
    val path = Path().apply {
        moveTo(corners[0].x, corners[0].y)
        corners.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }
    // Black under the accent keeps the line visible on any background.
    drawPath(path, Color.Black, style = Stroke(8.dp.toPx(), join = StrokeJoin.Round))
    drawPath(path, accent, style = Stroke(5.dp.toPx(), join = StrokeJoin.Round))

    val label = text.measure(code, TextStyle(Color.White, 18.sp, FontWeight.ExtraBold))
    val pad = 6.dp.toPx()
    val size = Size(label.size.width + pad * 2, label.size.height + pad)
    val centre = corners.centre()
    val topLeft = Offset(centre.x - size.width / 2, centre.y - size.height / 2)
    drawRoundRect(Color.Black, topLeft, size, CornerRadius(pad))
    drawText(label, topLeft = topLeft + Offset(pad, pad / 2))
}
