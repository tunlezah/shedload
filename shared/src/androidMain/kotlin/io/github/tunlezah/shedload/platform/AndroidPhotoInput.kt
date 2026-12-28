package io.github.tunlezah.shedload.platform

import android.content.Context
import android.util.Log
import android.view.OrientationEventListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import io.github.tunlezah.shedload.photos.IncomingPhoto
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow

class AndroidPhotoInput : PhotoInput {
    @Composable
    override fun Viewfinder(
        shutter: Flow<Unit>,
        torchOn: Boolean,
        onTorchAvailable: (Boolean) -> Unit,
        onPhoto: (IncomingPhoto?) -> Unit,
        onFailure: () -> Unit,
        modifier: Modifier,
    ) {
        val context = LocalContext.current
        val currentOnPhoto by rememberUpdatedState(onPhoto)
        var capture by remember { mutableStateOf<ImageCapture?>(null) }

        LaunchedEffect(shutter) {
            shutter.collect {
                val ready = capture
                if (ready == null) currentOnPhoto(null) else ready.take(context) { currentOnPhoto(it) }
            }
        }

        // A phone with rotation locked still takes sideways photos the right way up.
        DisposableEffect(capture) {
            val listener = object : OrientationEventListener(context) {
                override fun onOrientationChanged(orientation: Int) {
                    if (orientation != ORIENTATION_UNKNOWN) {
                        capture?.targetRotation = UseCase.snapToSurfaceRotation(orientation)
                    }
                }
            }
            listener.enable()
            onDispose { listener.disable() }
        }

        CameraXView(torchOn, onTorchAvailable, onFailure, modifier, fourByThree) { rotation ->
            val new = ImageCapture.Builder()
                .setResolutionSelector(fourByThree)
                .setTargetRotation(rotation)
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            capture = new
            CameraUse(new) { if (capture === new) capture = null }
        }
    }

    /** The phone's own picker hands over only the chosen photos, so it needs no permission. */
    @Composable
    override fun rememberPicker(onPicked: (List<IncomingPhoto>) -> Unit): () -> Unit {
        val resolver = LocalContext.current.applicationContext.contentResolver
        val launcher = rememberLauncherForActivityResult(PickMultipleVisualMedia(MOST_AT_ONCE)) { chosen ->
            if (chosen.isNotEmpty()) onPicked(chosen.map { pickedPhoto(resolver, it) })
        }
        return { launcher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    }

    private companion object {
        const val MOST_AT_ONCE = 20

        /** The shape of the sensor, so a photo gets everything the camera sees. */
        val fourByThree: ResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()
    }
}

private fun ImageCapture.take(context: Context, onTaken: (IncomingPhoto?) -> Unit) {
    val file = try {
        File.createTempFile("photo", ".jpg", context.cacheDir)
    } catch (e: IOException) {
        Log.e("Shedload", "No room for a photo", e)
        return onTaken(null)
    }
    takePicture(
        ImageCapture.OutputFileOptions.Builder(file).build(),
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(results: ImageCapture.OutputFileResults) = onTaken(takenPhoto(file))

            override fun onError(e: ImageCaptureException) {
                Log.e("Shedload", "The photo wasn't taken", e)
                file.delete()
                onTaken(null)
            }
        },
    )
}
