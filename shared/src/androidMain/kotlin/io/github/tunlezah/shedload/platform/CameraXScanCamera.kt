package io.github.tunlezah.shedload.platform

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.Log
import android.util.Rational
import android.util.Size
import android.view.Surface
import android.view.View
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.tunlezah.shedload.scan.ScanFrame
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation

private const val TAG = "Shedload"

class CameraXScanCamera : ScanCamera {
    @Composable
    override fun rememberAccess(): CameraAccess = rememberCameraAccess()

    @Composable
    override fun Viewfinder(
        torchOn: Boolean,
        onTorchAvailable: (Boolean) -> Unit,
        onFrame: (ScanFrame) -> Unit,
        onFailure: () -> Unit,
        modifier: Modifier,
    ) {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val rotation = rememberDisplayRotation()
        val currentOnFrame by rememberUpdatedState(onFrame)
        val currentOnFailure by rememberUpdatedState(onFailure)
        val currentOnTorchAvailable by rememberUpdatedState(onTorchAvailable)
        var size by remember { mutableStateOf(IntSize.Zero) }
        var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
        var camera by remember { mutableStateOf<Camera?>(null) }

        LaunchedEffect(lifecycleOwner, size, rotation) {
            if (size.width == 0 || size.height == 0) return@LaunchedEffect
            val analysisThread = Executors.newSingleThreadExecutor()
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(wideScreen)
                .setTargetRotation(rotation)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            var provider: ProcessCameraProvider? = null
            try {
                val mainThread = ContextCompat.getMainExecutor(context)
                val preview = Preview.Builder()
                    .setResolutionSelector(wideScreen)
                    .setTargetRotation(rotation)
                    .build()
                preview.setSurfaceProvider { surfaceRequest = it }

                val reader = ZxingCodeReader()
                analysis.setAnalyzer(analysisThread) { image ->
                    val frame = image.use(reader::read)
                    mainThread.execute { currentOnFrame(frame) }
                }

                // The shared view port crops both to what's on screen, so frame corners line up with
                // the picture and stickers outside the picture are never read.
                val useCases = UseCaseGroup.Builder()
                    .addUseCase(preview)
                    .addUseCase(analysis)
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
                Log.e(TAG, "The camera didn't start", e)
                currentOnFailure()
            } finally {
                camera = null
                analysis.clearAnalyzer()
                provider?.unbindAll()
                analysisThread.shutdown()
            }
        }

        LaunchedEffect(camera, torchOn) { camera?.cameraControl?.enableTorch(torchOn) }

        Box(modifier.onSizeChanged { size = it }) {
            surfaceRequest?.let { CameraXViewfinder(it, Modifier.fillMaxSize()) }
        }
    }

    private companion object {
        // Enough detail for a whole sheet of stickers in one frame.
        val wideScreen: ResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
            )
            .build()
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
