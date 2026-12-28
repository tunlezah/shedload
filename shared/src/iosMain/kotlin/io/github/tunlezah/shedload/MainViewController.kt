package io.github.tunlezah.shedload

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import io.github.tunlezah.shedload.platform.CameraAccess
import io.github.tunlezah.shedload.platform.CameraStatus
import io.github.tunlezah.shedload.platform.Platform
import io.github.tunlezah.shedload.platform.ScanCamera
import io.github.tunlezah.shedload.scan.ScanFrame

/** Called from Swift. */
@Suppress("unused", "FunctionName")
fun MainViewController() = ComposeUIViewController {
    ShedloadApp(Platform(camera = NoCamera, buzzer = {}))
}

/** The iPhone target only has to build for now. Typing a code works; scanning isn't written yet. */
private object NoCamera : ScanCamera {
    @Composable
    override fun rememberAccess() = object : CameraAccess {
        override val status = CameraStatus.Missing
        override fun ask() = Unit
        override fun askOrOpenSettings() = Unit
    }

    @Composable
    override fun Viewfinder(
        torchOn: Boolean,
        onTorchAvailable: (Boolean) -> Unit,
        onFrame: (ScanFrame) -> Unit,
        onFailure: () -> Unit,
        modifier: Modifier,
    ) = Unit
}
