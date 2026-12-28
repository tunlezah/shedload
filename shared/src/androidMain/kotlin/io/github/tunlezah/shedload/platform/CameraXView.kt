package io.github.tunlezah.shedload.platform

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.Log
import android.util.Rational
import android.view.Surface
import android.view.View
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCase
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation

/** What a camera page does with the picture besides showing it. */
internal class CameraUse(val useCase: UseCase, val stop: () -> Unit = {})

/**
 * Shows the back camera's picture.
 *
 * @param use gets the screen's rotation. The picture it receives is cropped to what is on screen.
 */
@Composable
internal fun CameraXView(
    torchOn: Boolean,
    onTorchAvailable: (Boolean) -> Unit,
    onFailure: () -> Unit,
    modifier: Modifier,
    resolution: ResolutionSelector,
    use: (rotation: Int) -> CameraUse,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val rotation = rememberDisplayRotation()
    val currentOnFailure by rememberUpdatedState(onFailure)
    val currentOnTorchAvailable by rememberUpdatedState(onTorchAvailable)
    var size by remember { mutableStateOf(IntSize.Zero) }
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }

    LaunchedEffect(lifecycleOwner, size, rotation) {
        if (size.width == 0 || size.height == 0) return@LaunchedEffect
        val preview = Preview.Builder().setResolutionSelector(resolution).setTargetRotation(rotation).build()
        val other = use(rotation)
        var provider: ProcessCameraProvider? = null
        try {
            preview.setSurfaceProvider { surfaceRequest = it }
            val useCases = UseCaseGroup.Builder()
                .addUseCase(preview)
                .addUseCase(other.useCase)
                .setViewPort(ViewPort.Builder(Rational(size.width, size.height), rotation).build())
                .build()

            provider = ProcessCameraProvider.awaitInstance(context)
            provider.unbindAll()
            camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, useCases)
                .also { currentOnTorchAvailable(it.cameraInfo.hasFlashUnit()) }
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Shedload", "The camera didn't start", e)
            currentOnFailure()
        } finally {
            camera = null
            other.stop()
            // Only its own: the next camera page may have started already.
            provider?.unbind(preview, other.useCase)
        }
    }

    LaunchedEffect(camera, torchOn) { camera?.cameraControl?.enableTorch(torchOn) }

    Box(modifier.onSizeChanged { size = it }) {
        surfaceRequest?.let { CameraXViewfinder(it, Modifier.fillMaxSize()) }
    }
}

/**
 * The screen's rotation, including a half turn between the two landscape positions. Android doesn't
 * restart the activity or change its size for that one, and outlines would end up upside down.
 */
@Composable
private fun rememberDisplayRotation(): Int {
    val view = LocalView.current
    var rotation by remember(view) { mutableIntStateOf(view.rotationNow()) }
    DisposableEffect(view) {
        val displays = view.context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                rotation = view.rotationNow()
            }
        }
        rotation = view.rotationNow()
        displays.registerDisplayListener(listener, null)
        onDispose { displays.unregisterDisplayListener(listener) }
    }
    return rotation
}

private fun View.rotationNow() = display?.rotation ?: Surface.ROTATION_0
