package io.github.tunlezah.shedload.data

import androidx.room3.withWriteTransaction
import io.github.tunlezah.shedload.photos.PhotoStore
import io.github.tunlezah.shedload.photos.StoredPhoto
import io.github.tunlezah.shedload.sticker.ScannedCode
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/** What a photo is of. */
@Serializable
sealed interface PhotoOwner {
    @Serializable
    data class Box(val id: Long) : PhotoOwner

    @Serializable
    data class Item(val id: String) : PhotoOwner
}

sealed interface BoxLookup {
    data class Found(val boxId: Long) : BoxLookup

    /** Nothing uses this sticker or its code yet. */
    data object New : BoxLookup

    /** Another sticker already has this printed code: a second pack, or a mistyped code. */
    data class CodeTaken(val boxId: Long, val code: String) : BoxLookup
}

/** Enough to put a move back exactly as it was. */
class Move internal constructor(internal val from: Map<String, Long>, internal val historyIds: List<Long>) {
    val count get() = from.size
}

data class ItemDetails(
    val name: String,
    val quantity: Int,
    val unit: String,
    val category: String,
    val brandModel: String,
    val sizeSpec: String,
    val searchWords: String,
    val notes: String,
)

fun ItemRow.details() =
    ItemDetails(name, quantity, unit, category, brandModel, sizeSpec, searchWords, notes)

val timeInBin = 30.days

/** Everything the app knows. Each change happens completely or not at all. */
class Inventory(
    private val database: ShedloadDatabase,
    private val photos: PhotoStore,
    private val clock: Clock = Clock.System,
) {
    private val dao = database.dao()

    val boxes: Flow<List<BoxSummary>> = dao.boxes()
    val locations: Flow<List<String>> = dao.locations()
    val stickers: Flow<List<StickerLink>> = dao.stickers()
    val bin: Flow<List<BinnedItem>> = dao.bin()

    fun box(id: Long): Flow<BoxDetail?> = dao.box(id)
    fun itemsIn(boxId: Long): Flow<List<ItemSummary>> = dao.itemsIn(boxId)
    fun item(id: String): Flow<ItemRow?> = dao.item(id)
    fun history(itemId: String): Flow<List<HistoryEntry>> = dao.history(itemId)

    fun photosOf(owner: PhotoOwner): Flow<List<PhotoRow>> = when (owner) {
        is PhotoOwner.Box -> dao.photosOfBox(owner.id)
        is PhotoOwner.Item -> dao.photosOfItem(owner.id)
    }

    // Boxes

    /**
     * Finds the box a scanned code belongs to. [printedCode] is what the person typed for a sticker
     * the app can't read a code from. A box that was made by typing its code has no sticker yet,
     * so the first one that carries the same code is linked to it.
     */
    suspend fun find(sticker: ScannedCode, printedCode: String? = (sticker as? ScannedCode.Inabox)?.printedCode): BoxLookup =
        write {
            dao.boxOfSticker(sticker.id.hex)?.let { return@write BoxLookup.Found(it) }
            val box = printedCode?.let { dao.boxWithCode(it) } ?: return@write BoxLookup.New
            if (dao.stickersOnBox(box.id) > 0) return@write BoxLookup.CodeTaken(box.id, box.code)
            link(sticker, box.id, box.code)
            BoxLookup.Found(box.id)
        }

    suspend fun find(printedCode: String): BoxLookup =
        dao.boxWithCode(printedCode)?.let { BoxLookup.Found(it.id) } ?: BoxLookup.New

    /** Returns the new box's ID, or null if its code was taken in the meantime. */
    suspend fun createBox(
        code: String,
        name: String = "",
        location: String = "",
        notes: String = "",
        sticker: ScannedCode? = null,
        photos: List<StoredPhoto> = emptyList(),
    ): Long? = write {
        if (dao.boxWithCode(code) != null || sticker != null && dao.boxOfSticker(sticker.id.hex) != null) {
            return@write null
        }
        val id = dao.insertBox(
            BoxRow(
                code = code,
                name = name.trim(),
                locationId = locationId(location),
                notes = notes.trim(),
                coverPhotoId = null,
                openedAt = now(),
            ),
        )
        sticker?.let { link(it, id, code) }
        insertPhotos(PhotoOwner.Box(id), photos)
        id
    }

    suspend fun updateBox(id: Long, name: String, location: String, notes: String) = write {
        val box = dao.boxRow(id) ?: return@write
        dao.updateBox(box.copy(name = name.trim(), locationId = locationId(location), notes = notes.trim()))
    }

    /** Puts the box at the top of the recent list. */
    suspend fun opened(boxId: Long) = dao.touchBox(boxId, now())

    /** Deletes a box that has no items, not even in the bin. Returns false if it does. */
    suspend fun deleteBox(id: Long): Boolean {
        val files = mutableListOf<String>()
        val deleted = write {
            val before = dao.photoFiles().toSet()
            val deleted = dao.deleteUnusedBox(id) > 0
            files += before - dao.photoFiles().toSet()
            deleted
        }
        photos.delete(files)
        return deleted
    }

    private suspend fun link(sticker: ScannedCode, boxId: Long, code: String) =
        dao.insertSticker(StickerRow(sticker.id.hex, boxId, code, sticker.payload.toByteArray()))

    private suspend fun locationId(name: String): Long? {
        val tidy = name.trim().ifEmpty { return null }
        return dao.locationId(tidy) ?: dao.insertLocation(LocationRow(name = tidy))
    }

    // Items

    /** Adds an item with only a name. Returns its ID, or null if the name is blank. */
    suspend fun addItem(boxId: Long, name: String): String? {
        val tidy = name.trim().take(LONGEST_NAME).ifEmpty { return null }
        return write {
            var id = newItemId()
            while (dao.itemRows(listOf(id)).isNotEmpty()) id = newItemId()
            dao.insertItem(
                ItemRow(
                    id = id,
                    boxId = boxId,
                    name = tidy,
                    quantity = 1,
                    unit = "each",
                    category = "Other",
                    brandModel = "",
                    sizeSpec = "",
                    searchWords = "",
                    notes = "",
                    confidence = null,
                    addedAt = now(),
                    removedAt = null,
                ),
            )
            log(ItemAction.Added, id, to = boxId)
            id
        }
    }

    /** Saves a person's edit. That also counts as checking whatever the AI wrote. */
    suspend fun editItem(id: String, details: ItemDetails) = write {
        val old = dao.itemRows(listOf(id)).singleOrNull() ?: return@write
        val new = old.copy(
            name = details.name.trim().take(LONGEST_NAME).ifEmpty { old.name },
            quantity = details.quantity.coerceAtLeast(1),
            unit = details.unit,
            category = details.category,
            brandModel = details.brandModel.trim(),
            sizeSpec = details.sizeSpec.trim(),
            searchWords = details.searchWords.trim(),
            notes = details.notes.trim(),
            confidence = null,
        )
        if (new == old) return@write
        dao.updateItems(listOf(new))
        log(ItemAction.Edited, id)
    }

    /** Moves items that aren't in [toBox] already. Returns null if there was nothing to move. */
    suspend fun moveItems(ids: List<String>, toBox: Long): Move? = write {
        val moving = dao.itemRows(ids).filter { it.boxId != toBox && it.removedAt == null }
        if (moving.isEmpty()) return@write null
        dao.updateItems(moving.map { it.copy(boxId = toBox) })
        val at = now()
        val historyIds = dao.insertHistory(
            moving.map { HistoryRow(itemId = it.id, action = ItemAction.Moved, fromBoxId = it.boxId, toBoxId = toBox, at = at) },
        )
        Move(moving.associate { it.id to it.boxId }, historyIds)
    }

    /** Puts the items back and forgets that they ever moved. */
    suspend fun undo(move: Move) = write {
        dao.updateItems(dao.itemRows(move.from.keys.toList()).map { it.copy(boxId = move.from.getValue(it.id)) })
        dao.deleteHistory(move.historyIds)
    }

    /** Puts items in the bin. */
    suspend fun removeItems(ids: List<String>) = write {
        val removing = dao.itemRows(ids).filter { it.removedAt == null }
        val at = now()
        dao.updateItems(removing.map { it.copy(removedAt = at) })
        removing.forEach { log(ItemAction.Removed, it.id, from = it.boxId) }
    }

    /** Takes items out of the bin and back into the box they were in. */
    suspend fun restoreItems(ids: List<String>) = write {
        val restoring = dao.itemRows(ids).filter { it.removedAt != null }
        dao.updateItems(restoring.map { it.copy(removedAt = null) })
        restoring.forEach { log(ItemAction.Restored, it.id, to = it.boxId) }
    }

    private suspend fun log(action: ItemAction, itemId: String, from: Long? = null, to: Long? = null) {
        dao.insertHistory(listOf(HistoryRow(itemId = itemId, action = action, fromBoxId = from, toBoxId = to, at = now())))
    }

    // Photos

    suspend fun addPhotos(owner: PhotoOwner, stored: List<StoredPhoto>) = write { insertPhotos(owner, stored) }

    private suspend fun insertPhotos(owner: PhotoOwner, stored: List<StoredPhoto>) {
        val boxId = (owner as? PhotoOwner.Box)?.id
        val itemId = (owner as? PhotoOwner.Item)?.id
        val first = dao.nextPhotoPosition(boxId, itemId)
        stored.forEachIndexed { i, photo ->
            dao.insertPhoto(
                PhotoRow(
                    boxId = boxId,
                    itemId = itemId,
                    fileName = photo.fileName,
                    position = first + i,
                    takenAt = photo.takenAt,
                ),
            )
        }
    }

    suspend fun deletePhoto(id: Long) {
        val photo = write {
            dao.photo(id)?.also {
                dao.clearCover(id)
                dao.deletePhoto(id)
            }
        }
        if (photo != null) photos.delete(listOf(photo.fileName))
    }

    suspend fun setCover(boxId: Long, photoId: Long) = dao.setCover(boxId, photoId)

    // Housekeeping

    /** Deletes what has been in the bin for 30 days, and picture files nothing refers to. */
    suspend fun tidy() {
        val gone = mutableListOf<String>()
        write {
            val expired = dao.removedBefore(now() - timeInBin.inWholeMilliseconds)
            if (expired.isEmpty()) return@write
            val before = dao.photoFiles().toSet()
            dao.deleteRemovedItems(expired)
            gone += before - dao.photoFiles().toSet()
        }
        photos.delete(gone)
        photos.sweep(dao.photoFiles().toSet(), now())
    }

    private fun now() = clock.now().toEpochMilliseconds()

    private suspend fun <T> write(block: suspend () -> T): T = database.withWriteTransaction { block() }
}
