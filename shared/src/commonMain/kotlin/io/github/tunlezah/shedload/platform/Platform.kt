package io.github.tunlezah.shedload.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.tunlezah.shedload.backup.ChosenFile
import io.github.tunlezah.shedload.backup.OutgoingFile
import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.scan.ScanFrame
import kotlinx.coroutines.flow.Flow

/** Camera and QR scanner together, because frames shouldn't leave phone-specific code. */
interface ScanCamera {
    @Composable
    fun rememberAccess(): CameraAccess

    /**
     * Shows the live picture, filling [modifier]'s bounds, and reports every frame it reads on the
     * main thread. Calls [onReady] once the camera has started. Only used while access is
     * [CameraStatus.Allowed].
     */
    @Composable
    fun Viewfinder(
        torchOn: Boolean,
        onReady: (hasTorch: Boolean) -> Unit,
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

/** The phone's own pages for choosing where a backup goes and which one to restore. */
interface BackupPicker {
    /** Returns what asks where to put a new file, given a name for it, or null if this phone can't. */
    @Composable
    fun rememberSaver(onChosen: (OutgoingFile) -> Unit): ((name: String) -> Unit)?

    @Composable
    fun rememberOpener(onChosen: (ChosenFile) -> Unit): (() -> Unit)?
}

/** Where new photos come from. */
interface PhotoInput {
    /**
     * Shows the live picture and takes a photo each time [shutter] emits. Reports it on the main
     * thread, or null if it couldn't be taken. Nothing can be taken before [onReady]. Uses the
     * access from [ScanCamera.rememberAccess].
     */
    @Composable
    fun Viewfinder(
        shutter: Flow<Unit>,
        torchOn: Boolean,
        onReady: (hasTorch: Boolean) -> Unit,
        onPhoto: (IncomingPhoto?) -> Unit,
        onFailure: () -> Unit,
        modifier: Modifier,
    )

    /** Returns what opens the phone's own photo picker, or null if there isn't one. */
    @Composable
    fun rememberPicker(onPicked: (List<IncomingPhoto>) -> Unit): (() -> Unit)?
}

/** A document the person picked, before the app has read it. */
fun interface IncomingFile {
    /** Throws an [okio.IOException] if it can't be read or is longer than [mostBytes]. */
    suspend fun read(mostBytes: Int): ByteArray
}

/** Returns what opens the phone's own document picker, or null if there isn't one. */
fun interface FileInput {
    @Composable
    fun rememberPicker(onPicked: (IncomingFile) -> Unit): (() -> Unit)?
}

fun interface Buzzer {
    fun buzz()
}
