package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import io.github.tunlezah.shedload.platform.CameraAccess
import io.github.tunlezah.shedload.platform.CameraStatus
import io.github.tunlezah.shedload.platform.ScanCamera
import io.github.tunlezah.shedload.scan.FrameCode
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.scan.ScanFrame

/** A camera whose frames come from the test. Frames are 1000 pixels square. */
class FakeCamera(status: CameraStatus = CameraStatus.Allowed) : ScanCamera {
    var status by mutableStateOf(status)
    var torchOn = false
        private set
    var timesAsked = 0
        private set

    /** Every size the picture has had. A real camera restarts each time this changes. */
    val sizes = mutableListOf<IntSize>()
    private var onFrame: ((ScanFrame) -> Unit)? = null

    fun show(vararg codes: Pair<ByteArray, FramePoint>) =
        checkNotNull(onFrame) { "the camera isn't open" }(frame(*codes))

    fun frame(vararg codes: Pair<ByteArray, FramePoint>) =
        ScanFrame(1000, 1000, codes.map { (bytes, centre) -> FrameCode(bytes, squareAround(centre)) })

    val isOpen get() = onFrame != null

    private fun squareAround(centre: FramePoint, half: Float = 60f) = listOf(
        FramePoint(centre.x - half, centre.y - half),
        FramePoint(centre.x + half, centre.y - half),
        FramePoint(centre.x + half, centre.y + half),
        FramePoint(centre.x - half, centre.y + half),
    )

    @Composable
    override fun rememberAccess() = object : CameraAccess {
        override val status = this@FakeCamera.status
        override fun ask() {
            timesAsked++
        }
        override fun askOrOpenSettings() {
            this@FakeCamera.status = CameraStatus.Allowed
        }
    }

    @Composable
    override fun Viewfinder(
        torchOn: Boolean,
        onTorchAvailable: (Boolean) -> Unit,
        onFrame: (ScanFrame) -> Unit,
        onFailure: () -> Unit,
        modifier: Modifier,
    ) {
        this.torchOn = torchOn
        this.onFrame = onFrame
        onTorchAvailable(true)
        Box(modifier.onSizeChanged { sizes += it }.background(Color(0xFF8A7F73)))
    }
}
