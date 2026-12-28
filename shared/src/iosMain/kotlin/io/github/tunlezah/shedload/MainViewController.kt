package io.github.tunlezah.shedload

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import androidx.room3.Room
import io.github.tunlezah.shedload.data.Inventory
import io.github.tunlezah.shedload.data.ShedloadDatabase
import io.github.tunlezah.shedload.data.open
import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.photos.PhotoStore
import io.github.tunlezah.shedload.platform.CameraAccess
import io.github.tunlezah.shedload.platform.CameraStatus
import io.github.tunlezah.shedload.platform.PhotoInput
import io.github.tunlezah.shedload.platform.ScanCamera
import io.github.tunlezah.shedload.scan.ScanFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/** Called from Swift. */
@Suppress("unused", "FunctionName")
fun MainViewController() = ComposeUIViewController { ShedloadApp(shedload) }

private val shedload by lazy {
    val documents = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).first() as String
    val database = Room.databaseBuilder<ShedloadDatabase>("$documents/shedload.db").open(Dispatchers.IO)
    val photos = PhotoStore(documents.toPath() / "photos", FileSystem.SYSTEM, Dispatchers.IO)
    Shedload(
        camera = NoCamera,
        photoInput = NoPhotoInput,
        fileInput = { null },
        buzzer = {},
        inventory = Inventory(database, photos),
        photos = photos,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )
}

/** The iPhone target only has to build for now. Typing a code works; the camera isn't written yet. */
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
        onReady: (hasTorch: Boolean) -> Unit,
        onFrame: (ScanFrame) -> Unit,
        onFailure: () -> Unit,
        modifier: Modifier,
    ) = Unit
}

private object NoPhotoInput : PhotoInput {
    @Composable
    override fun Viewfinder(
        shutter: Flow<Unit>,
        torchOn: Boolean,
        onReady: (hasTorch: Boolean) -> Unit,
        onPhoto: (IncomingPhoto?) -> Unit,
        onFailure: () -> Unit,
        modifier: Modifier,
    ) = Unit

    @Composable
    override fun rememberPicker(onPicked: (List<IncomingPhoto>) -> Unit) = null
}
