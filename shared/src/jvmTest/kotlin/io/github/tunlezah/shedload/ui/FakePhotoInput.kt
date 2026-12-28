package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.tunlezah.shedload.data.fakePhoto
import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.platform.PhotoInput
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow

/** Takes a photo holding its own number each time. */
class FakePhotoInput : PhotoInput {
    var broken = false
    var ready by mutableStateOf(true)

    /** Photos wait for this before they are written. */
    var slowStorage: CompletableDeferred<Unit>? = null
    private var taken = 0

    private fun next(): IncomingPhoto {
        val photo = fakePhoto("${++taken}")
        return IncomingPhoto { full, thumbnail ->
            slowStorage?.await()
            photo.writeTo(full, thumbnail)
        }
    }

    @Composable
    override fun Viewfinder(
        shutter: Flow<Unit>,
        torchOn: Boolean,
        onReady: (hasTorch: Boolean) -> Unit,
        onPhoto: (IncomingPhoto?) -> Unit,
        onFailure: () -> Unit,
        modifier: Modifier,
    ) {
        LaunchedEffect(shutter) { shutter.collect { onPhoto(if (broken) null else next()) } }
        if (ready) onReady(true)
        Box(modifier.background(Color(0xFF8A7F73)))
    }

    /** The person always picks three. */
    @Composable
    override fun rememberPicker(onPicked: (List<IncomingPhoto>) -> Unit) = { onPicked(List(3) { next() }) }
}
