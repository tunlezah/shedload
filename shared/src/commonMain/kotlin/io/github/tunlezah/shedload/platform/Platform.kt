package io.github.tunlezah.shedload.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.tunlezah.shedload.scan.ScanFrame

/** Everything shared code needs from the phone. Each phone supplies its own. */
class Platform(val camera: ScanCamera, val buzzer: Buzzer)

/** Camera and QR scanner together, because frames shouldn't leave phone-specific code. */
interface ScanCamera {
    @Composable
    fun rememberAccess(): CameraAccess

    /**
     * Shows the live picture, filling [modifier]'s bounds, and reports every frame it reads on the
     * main thread. Only used while access is [CameraStatus.Allowed].
     */
    @Composable
    fun Viewfinder(
        torchOn: Boolean,
        onTorchAvailable: (Boolean) -> Unit,
        onFrame: (ScanFrame) -> Unit,
        onFailure: () -> Unit,
        modifier: Modifier,
    )
}

interface CameraAccess {
    val status: CameraStatus

    fun ask()

    /** For a button: opens the phone's settings if the phone will no longer ask. */
    fun askOrOpenSettings()
}

enum class CameraStatus { Allowed, NotAllowed, Missing }

fun interface Buzzer {
    fun stickerFound()
}
