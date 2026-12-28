package io.github.tunlezah.shedload.platform

import android.util.Size
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import io.github.tunlezah.shedload.scan.ScanFrame
import java.util.concurrent.Executors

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
        val mainThread = ContextCompat.getMainExecutor(LocalContext.current)
        val currentOnFrame by rememberUpdatedState(onFrame)

        // Frames are cropped to what's on screen, so their corners line up with the picture and
        // stickers outside the picture are never read.
        CameraXView(torchOn, onTorchAvailable, onFailure, modifier, wideScreen) { rotation ->
            val thread = Executors.newSingleThreadExecutor()
            val reader = ZxingCodeReader()
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(wideScreen)
                .setTargetRotation(rotation)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(thread) { image ->
                val frame = image.use(reader::read)
                mainThread.execute { currentOnFrame(frame) }
            }
            CameraUse(analysis) {
                analysis.clearAnalyzer()
                thread.shutdown()
            }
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
