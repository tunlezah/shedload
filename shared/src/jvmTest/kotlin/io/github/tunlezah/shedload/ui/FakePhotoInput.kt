package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.tunlezah.shedload.data.fakePhoto
import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.platform.PhotoInput
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import okio.IOException

/** Takes a photo holding its own number each time. */
class FakePhotoInput : PhotoInput {
    var broken = false
    var ready by mutableStateOf(true)

    /** Photos wait for this before they are written. */
    var slowStorage: CompletableDeferred<Unit>? = null

    /** While this is true, a photo that has been taken isn't handed over. */
    var slowShutter by mutableStateOf(false)

    /** The numbers of photos that can't be read, and of ones that fail in a way nobody expected. */
    var damaged = emptySet<Int>()
    var crashing = emptySet<Int>()
    private var taken = 0

    private fun next(): IncomingPhoto {
        val number = ++taken
        val photo = fakePhoto("$number")
        return IncomingPhoto { full, thumbnail ->
            if (number in damaged) throw IOException("damaged")
            if (number in crashing) error("crashed")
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
        LaunchedEffect(shutter) { 
            shutter.collect {
                snapshotFlow { slowShutter }.first { !it }
                onPhoto(if (broken) null else next())
            }
        }
        if (ready) onReady(true)
        Box(modifier.background(Color(0xFF8A7F73)))
    }

    /** The person always picks three. */
    @Composable
    override fun rememberPicker(onPicked: (List<IncomingPhoto>) -> Unit) = { onPicked(List(3) { next() }) }
}
