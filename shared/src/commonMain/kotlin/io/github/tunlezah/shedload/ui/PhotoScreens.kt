package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.tunlezah.shedload.data.PhotoRow
import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.platform.CameraStatus
import io.github.tunlezah.shedload.platform.PhotoInput
import io.github.tunlezah.shedload.platform.ScanCamera
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Takes one photo after another until Done.
 *
 * @param added how many have been saved since the page opened
 * @param failed how many of the last ones couldn't be saved
 */
@Composable
fun TakePhotosScreen(
    camera: ScanCamera,
    input: PhotoInput,
    added: Int,
    failed: Int,
    onPhotos: (List<IncomingPhoto>) -> Unit,
    onFailed: () -> Unit,
    onDone: () -> Unit,
) {
    val access = camera.rememberAccess()
    val shutter = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_LATEST) }
    val pick = input.rememberPicker(onPhotos)
    var torchOn by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf(false) }
    // One at a time: a second press while the first photo is still being taken does nothing.
    var taking by remember { mutableStateOf(false) }
    // Closing the camera cancels a photo that is still being taken, so leaving waits for it. A second
    // Back leaves anyway, in case the camera never answers.
    var leaving by remember { mutableStateOf(false) }
    val leave = { if (taking && !leaving) leaving = true else onDone() }
    OnPhoneBack(enabled = taking && !leaving) { leaving = true }
    val live = access.status == CameraStatus.Allowed && !broken

    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (access.status == CameraStatus.NotAllowed && !asked) {
            asked = true
            access.ask()
        }
    }

    CameraLayout(
        onBack = leave,
        torch = { if (live && hasTorch) TorchButton(torchOn) { torchOn = it } },
        picture = { sideways ->
            if (live) {
                input.Viewfinder(
                    shutter = shutter,
                    torchOn = torchOn,
                    onReady = {
                        ready = true
                        hasTorch = it
                    },
                    onPhoto = { photo ->
                        taking = false
                        if (photo == null) onFailed() else onPhotos(listOf(photo))
                        if (leaving && photo != null) onDone()
                        leaving = false
                    },
                    onFailure = {
                        broken = true
                        taking = false
                    },
                    // The whole photo, as it will be saved, with nothing cropped off.
                    modifier = Modifier.align(Alignment.Center).aspectRatio(if (sideways) 4f / 3f else 3f / 4f),
                )
            }
        },
    ) {
        Text(
            when {
                failed > 0 && added > 0 -> "${count(added, "photo")} added, but $failed couldn’t be saved"
                failed == 1 -> "That photo couldn’t be saved. Try again."
                failed > 1 -> "Those photos couldn’t be saved. Try again."
                added > 0 -> "${count(added, "photo")} added"
                access.status == CameraStatus.NotAllowed -> "Shedload needs the camera to take photos. They stay on this phone."
                access.status == CameraStatus.Missing -> "This phone’s camera can’t be used here"
                broken -> "The camera didn’t start. Close other camera apps and try again."
                else -> "Photos are saved as you take them"
            },
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (live) {
            MainButton(
                "Take a photo",
                {
                    taking = true
                    shutter.tryEmit(Unit)
                },
                Modifier.fillMaxWidth(),
                Icons.Camera,
                enabled = ready && !taking,
            )
        } else if (access.status == CameraStatus.NotAllowed) {
            MainButton("Allow the camera", access::askOrOpenSettings, Modifier.fillMaxWidth())
        }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            if (pick != null) QuietButton("Choose photos", pick, Modifier.weight(1f).fillMaxHeight())
            QuietButton("Done", onDone, Modifier.weight(1f).fillMaxHeight(), enabled = !taking)
        }
    }
}

/** @param onCover null when a photo can't be a cover, because it belongs to an item */
@Composable
fun PhotoScreen(
    photos: List<PhotoRow>,
    startId: Long,
    onCover: ((PhotoRow) -> Unit)?,
    onDelete: (PhotoRow) -> Unit,
    onBack: () -> Unit,
) {
    val pager = rememberPagerState(photos.indexOfFirst { it.id == startId }.coerceAtLeast(0)) { photos.size }
    val current = photos.getOrNull(pager.currentPage) ?: return
    var deleting by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { photos[it].id }, userScrollEnabled = !zoomed) { page ->
            ZoomablePhoto(photos[page], "Photo ${page + 1} of ${photos.size}") { zoomed = it }
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), Arrangement.SpaceBetween) {
            TopRow(onBack) { RoundButton(Icons.Bin, "Delete this photo", { deleting = true }) }
            if (onCover != null && photos.size > 1) {
                QuietButton("Use as the box’s cover", { onCover(current) }, Modifier.fillMaxWidth())
            }
        }
    }
    if (deleting) {
        ConfirmDialog(
            title = "Delete this photo?",
            text = "It can’t be brought back.",
            confirm = "Delete",
            dismiss = "Keep it",
            onConfirm = {
                deleting = false
                onDelete(current)
            },
            onDismiss = { deleting = false },
        )
    }
}

private const val MOST_ZOOM = 6f
private const val TAP_ZOOM = 2.5f

/** Pinch, or tap twice, to read a small label. */
@Composable
private fun ZoomablePhoto(photo: PhotoRow, label: String, onZoomed: (Boolean) -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }

    fun change(newZoom: Float, newShift: Offset, width: Int, height: Int) {
        zoom = newZoom.coerceIn(1f, MOST_ZOOM)
        val x = width * (zoom - 1) / 2
        val y = height * (zoom - 1) / 2
        shift = Offset(newShift.x.coerceIn(-x, x), newShift.y.coerceIn(-y, y))
        onZoomed(zoom > 1f)
    }

    AsyncImage(
        model = LocalPhotoStore.current.full(photo.fileName),
        contentDescription = label,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(photo.id) {
                detectTapGestures(onDoubleTap = { change(if (zoom > 1f) 1f else TAP_ZOOM, Offset.Zero, size.width, size.height) })
            }
            .pointerInput(photo.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // One finger turns the page unless the photo is zoomed in.
                        if (event.changes.size > 1 || zoom > 1f) {
                            change(zoom * event.calculateZoom(), shift + event.calculatePan(), size.width, size.height)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = shift.x
                translationY = shift.y
            }
            .growsWith(photo.id),
    )
}
