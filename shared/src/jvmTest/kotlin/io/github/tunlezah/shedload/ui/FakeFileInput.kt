package io.github.tunlezah.shedload.ui

import androidx.compose.runtime.Composable
import io.github.tunlezah.shedload.platform.FileInput
import io.github.tunlezah.shedload.platform.IncomingFile
import okio.IOException

/** The person always picks [chosen], which can't be opened while it is null. */
class FakeFileInput : FileInput {
    var chosen: String? = null

    @Composable
    override fun rememberPicker(onPicked: (IncomingFile) -> Unit) = {
        onPicked(IncomingFile { chosen?.encodeToByteArray() ?: throw IOException("gone") })
    }
}
