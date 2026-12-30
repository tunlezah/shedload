package io.github.tunlezah.shedload

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import io.github.tunlezah.shedload.data.BoxName
import io.github.tunlezah.shedload.data.PhotoOwner
import io.github.tunlezah.shedload.photos.StoredPhoto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
sealed interface Screen {
    @Serializable
    data object Home : Screen

    /** @property errand what to do with the box that is scanned. Null when just opening one. */
    @Serializable
    data class Scan(val errand: Errand? = null) : Screen

    /** The same choice as [Scan], from a list. Places have no sticker to scan. */
    @Serializable
    data class Choose(val errand: Errand) : Screen

    /**
     * @property code null for a place, which has no sticker
     * @property sticker the scanned payload in hex, or null if the code was typed
     * @property photos taken for the box before it exists
     * @property name already typed on the way here
     */
    @Serializable
    data class NewBox(
        val code: String?,
        val sticker: String? = null,
        val errand: Errand? = null,
        val photos: List<StoredPhoto> = emptyList(),
        val name: String = "",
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
    data object Find : Screen

    @Serializable
    data object Import : Screen

    @Serializable
    data object Bin : Screen

    @Serializable
    data object Backup : Screen
}

/** What the next box is wanted for. */
@Serializable
sealed interface Errand {
    /** The items and boxes picked in [from] go into it. */
    @Serializable
    data class Move(val items: List<String>, val boxes: List<Long>, val from: BoxName) : Errand

    /** It goes into [box]. */
    @Serializable
    data class PutInto(val box: BoxName) : Errand
}

/** Boxes that can't be the answer. Their stickers are often in view, and are ignored. */
val Errand.notThese: Set<Long>
    get() = when (this) {
        is Errand.Move -> boxes.toSet() + from.id
        is Errand.PutInto -> setOf(box.id)
    }

val Screen.errand: Errand?
    get() = (this as? Screen.Scan)?.errand ?: (this as? Screen.Choose)?.errand

class Navigator {
    val backStack = mutableStateListOf<Screen>(Screen.Home)
    val current get() = backStack.last()

    /** Goes back to [screen] if it is already open, so boxes and items don't pile up. */
    fun open(screen: Screen) {
        val existing = backStack.indexOf(screen)
        if (existing >= 0) backStack.removeRange(existing + 1, backStack.size) else backStack.add(screen)
    }

    /** Opens [screen] once a box has been picked, so Back never lands on a camera that picks it again. */
    fun arrive(screen: Screen) {
        close { it is Screen.Scan || it is Screen.Choose }
        open(screen)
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
            // Pages saved before an update may not make sense to the new version. Home always does.
            val pages = runCatching { Json.decodeFromString<List<Screen>>(saved) }.getOrDefault(emptyList())
            if (pages.isNotEmpty() && backStack.singleOrNull() == Screen.Home) {
                backStack.clear()
                backStack.addAll(pages)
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

