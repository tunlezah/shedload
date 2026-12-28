package io.github.tunlezah.shedload

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import io.github.tunlezah.shedload.data.PhotoOwner
import io.github.tunlezah.shedload.photos.StoredPhoto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
sealed interface Screen {
    @Serializable
    data object Home : Screen

    /** @property moving goes into whichever box is scanned. Null when just opening one. */
    @Serializable
    data class Scan(val moving: Moving? = null) : Screen

    /**
     * @property sticker the scanned payload in hex, or null if the code was typed
     * @property photos taken for the box before it exists
     */
    @Serializable
    data class NewBox(
        val code: String,
        val sticker: String?,
        val moving: Moving? = null,
        val photos: List<StoredPhoto> = emptyList(),
    ) : Screen

    @Serializable
    data class Box(val id: Long) : Screen

    @Serializable
    data class EditBox(val id: Long) : Screen

    @Serializable
    data class Item(val id: String) : Screen

    @Serializable
    data class EditItem(val id: String) : Screen

    /** @property owner null while the box is still a [NewBox] form */
    @Serializable
    data class TakePhotos(val owner: PhotoOwner?) : Screen

    @Serializable
    data class Photos(val owner: PhotoOwner, val startId: Long) : Screen

    @Serializable
    data object Bin : Screen
}

/** Items on their way out of a box. */
@Serializable
data class Moving(val items: List<String>, val fromBox: Long, val fromCode: String)

class Navigator {
    val backStack = mutableStateListOf<Screen>(Screen.Home)
    val current get() = backStack.last()

    /** Goes back to [screen] if it is already open, so boxes and items don't pile up. */
    fun open(screen: Screen) {
        val existing = backStack.indexOf(screen)
        if (existing >= 0) backStack.removeRange(existing + 1, backStack.size) else backStack.add(screen)
    }

    /** Opens [screen] in place of the current one, so Back doesn't return to it. */
    fun replace(screen: Screen) {
        backStack.removeAt(backStack.lastIndex)
        open(screen)
    }

    /** Leaves [screen] unless that has already happened, as with a double tap on Save. */
    fun leave(screen: Screen) {
        if (current == screen) back()
    }

    fun back() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /** Closes every page about something that no longer exists. */
    fun close(isGone: (Screen) -> Boolean) {
        backStack.removeAll(isGone)
        if (backStack.isEmpty()) backStack.add(Screen.Home)
    }

    /**
     * Keeps the open screens when Android stops the app in the background to free memory. Turning
     * the phone restores too, but then this navigator is still here and already right.
     */
    val saver = Saver<Navigator, String>(
        save = { Json.encodeToString(it.backStack.toList()) },
        restore = { saved ->
            if (backStack.singleOrNull() == Screen.Home) {
                backStack.clear()
                backStack.addAll(Json.decodeFromString<List<Screen>>(saved))
            }
            this
        },
    )

    /** Adds a photo to the box form underneath the camera. Returns false if that has been closed. */
    fun addToNewBox(photo: StoredPhoto): Boolean {
        val index = backStack.indexOfLast { it is Screen.NewBox }
        val form = backStack.getOrNull(index) as? Screen.NewBox ?: return false
        backStack[index] = form.copy(photos = form.photos + photo)
        return true
    }
}

