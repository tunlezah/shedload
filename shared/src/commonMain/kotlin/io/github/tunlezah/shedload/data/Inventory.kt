package io.github.tunlezah.shedload.data

import androidx.room3.useWriterConnection
import androidx.room3.withReadTransaction
import androidx.room3.withWriteTransaction
import io.github.tunlezah.shedload.photos.PhotoStore
import io.github.tunlezah.shedload.photos.StoredPhoto
import io.github.tunlezah.shedload.sticker.ScannedCode
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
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

/** The box or place that a box is kept in. */
@Serializable
sealed interface KeptIn {
    @Serializable
    data object Nothing : KeptIn

    @Serializable
    data class Box(val id: Long) : KeptIn

    /** Saved together with the box that goes in it, so that a form left early makes nothing. */
    @Serializable
    data class NewPlace(val name: String) : KeptIn
}

sealed interface MoveResult {
    /** Enough to put a move back exactly as it was. */
    class Moved internal constructor(
        internal val items: Map<String, Long>,
        internal val boxes: Map<Long, Long?>,
        internal val historyIds: List<Long>,
    ) : MoveResult {
        val itemCount get() = items.size
        val boxCount get() = boxes.size
    }

    data object AlreadyThere : MoveResult

    /** A box can't go into itself, or into a box that is somewhere inside it. */
    data object IntoItself : MoveResult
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

private fun ItemRow.with(details: ItemDetails, confidence: String?) = copy(
    name = details.name.trim().take(LONGEST_NAME).ifEmpty { name },
    quantity = details.quantity.coerceAtLeast(1),
    unit = details.unit,
    category = details.category,
    brandModel = details.brandModel.trim(),
    sizeSpec = details.sizeSpec.trim(),
    searchWords = details.searchWords.trim(),
    notes = details.notes.trim(),
    confidence = confidence,
)

val timeInBin = 30.days

/** Everything the app knows. Each change happens completely or not at all. */
class Inventory(
    private val database: ShedloadDatabase,
    private val photos: PhotoStore,
    private val clock: Clock = Clock.System,
) {
    private val dao = database.dao()

    /** Last opened first. */
    val boxes: Flow<List<BoxSummary>> = dao.boxes().map(::arrange)
    val stickers: Flow<List<StickerLink>> = dao.stickers()
    val bin: Flow<List<BinnedItem>> = dao.bin()

    /** Everything that search looks through. */
    val items: Flow<List<FoundItem>> = combine(dao.itemWords(), boxes) { items, boxes ->
        val byId = boxes.associateBy { it.id }
        // The two are read one after the other, so a box made in between can be missing for a moment.
        items.mapNotNull { item ->
            byId[item.boxId]?.let { FoundItem(item.id, item.name, item.searchWords, item.photoFile, it) }
        }
    }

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
            val code = checkNotNull(box.code)
            if (dao.stickersOnBox(box.id) > 0) return@write BoxLookup.CodeTaken(box.id, code)
            link(sticker, box.id, code)
            BoxLookup.Found(box.id)
        }

    suspend fun find(printedCode: String): BoxLookup =
        dao.boxWithCode(printedCode)?.let { BoxLookup.Found(it.id) } ?: BoxLookup.New

    /**
     * Returns the new box's ID, or null if its code was taken in the meantime.
     *
     * @param code null for a place, which then needs a name
     */
    suspend fun createBox(
        code: String?,
        name: String = "",
        keptIn: KeptIn = KeptIn.Nothing,
        notes: String = "",
        sticker: ScannedCode? = null,
        photos: List<StoredPhoto> = emptyList(),
    ): Long? = write {
        require(code != null || sticker == null && name.isNotBlank()) { "a place has a name and no sticker" }
        if (code != null && dao.boxWithCode(code) != null || sticker != null && dao.boxOfSticker(sticker.id.hex) != null) {
            return@write null
        }
        val id = insertBox(code, name, parentId(keptIn), notes)
        if (sticker != null && code != null) link(sticker, id, code)
        insertPhotos(PhotoOwner.Box(id), photos)
        id
    }

    private suspend fun insertBox(code: String?, name: String, parentId: Long?, notes: String = "") = dao.insertBox(
        BoxRow(
            code = code,
            name = name.trim(),
            parentId = parentId,
            notes = notes.trim(),
            coverPhotoId = null,
            openedAt = now(),
        ),
    )

    /** @param goingIn the box this is for. A new place with its name is another one, or it would be in itself. */
    private suspend fun parentId(keptIn: KeptIn, goingIn: Long? = null): Long? = when (keptIn) {
        KeptIn.Nothing -> null
        is KeptIn.Box -> keptIn.id
        is KeptIn.NewPlace -> {
            val name = keptIn.name.trim()
            require(name.isNotEmpty()) { "a place has a name" }
            dao.outermostPlace(name, except = goingIn) ?: insertBox(code = null, name, parentId = null)
        }
    }

    suspend fun updateBox(id: Long, name: String, keptIn: KeptIn, notes: String) = write {
        val box = dao.boxRow(id) ?: return@write
        val newName = name.trim()
        require(box.code != null || newName.isNotEmpty()) { "a place has a name" }
        val parentId = parentId(keptIn, goingIn = id)
        require(parentId == null || id !in withEverythingAround(parentId)) { "a box can't be inside itself" }
        dao.updateBox(box.copy(name = newName, parentId = parentId, notes = notes.trim()))
    }

    /** The box itself, the box it is in, the box that one is in, and so on. */
    private suspend fun withEverythingAround(boxId: Long): Set<Long> {
        val found = mutableSetOf<Long>()
        var next: Long? = boxId
        while (next != null && found.add(next)) next = dao.boxRow(next)?.parentId
        return found
    }

    /** Puts the box at the top of the recent list. */
    suspend fun opened(boxId: Long) = dao.touchBox(boxId, now())

    /** Deletes a box that holds nothing, not even in the bin. Returns false if it does. */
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

    // Items

    /** Adds an item with only a name. Returns its ID, or null if the name is blank. */
    suspend fun addItem(boxId: Long, name: String): String? {
        val tidy = name.trim().take(LONGEST_NAME).ifEmpty { return null }
        return write {
            var id = newItemId()
            while (dao.itemRows(listOf(id)).isNotEmpty()) id = newItemId()
            dao.insertItem(newItem(id, boxId, tidy))
            log(ItemAction.Added, id, to = boxId)
            id
        }
    }

    private fun newItem(id: String, boxId: Long, name: String) = ItemRow(
        id = id,
        boxId = boxId,
        name = name,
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
    )

    /** Saves a person's edit. That also counts as checking whatever the AI wrote. */
    suspend fun editItem(id: String, details: ItemDetails) = write {
        val old = dao.itemRows(listOf(id)).singleOrNull() ?: return@write
        val new = old.with(details, confidence = null)
        if (new == old) return@write
        dao.updateItems(listOf(new))
        log(ItemAction.Edited, id)
    }

    /** Moves items, and boxes with everything in them, unless they are in [toBox] already. */
    suspend fun move(items: List<String>, boxes: List<Long>, toBox: Long): MoveResult = write {
        val around = withEverythingAround(toBox)
        if (boxes.any { it in around }) return@write MoveResult.IntoItself
        val movingItems = dao.itemRows(items).filter { it.boxId != toBox && it.removedAt == null }
        val movingBoxes = boxes.mapNotNull { dao.boxRow(it) }.filter { it.parentId != toBox }
        if (movingItems.isEmpty() && movingBoxes.isEmpty()) return@write MoveResult.AlreadyThere

        dao.updateItems(movingItems.map { it.copy(boxId = toBox) })
        movingBoxes.forEach { dao.updateBox(it.copy(parentId = toBox)) }
        val at = now()
        val historyIds = dao.insertHistory(
            movingItems.map { HistoryRow(itemId = it.id, action = ItemAction.Moved, fromBoxId = it.boxId, toBoxId = toBox, at = at) },
        )
        MoveResult.Moved(movingItems.associate { it.id to it.boxId }, movingBoxes.associate { it.id to it.parentId }, historyIds)
    }

    /** Puts everything back and forgets that it ever moved. */
    suspend fun undo(move: MoveResult.Moved) = write {
        dao.updateItems(dao.itemRows(move.items.keys.toList()).map { it.copy(boxId = move.items.getValue(it.id)) })
        for ((id, parentId) in move.boxes) {
            check(parentId == null || id !in withEverythingAround(parentId)) { "a box can't be inside itself" }
            dao.boxRow(id)?.let { dao.updateBox(it.copy(parentId = parentId)) }
        }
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

    // Importing

    /** What [import] would do. Changes nothing. */
    suspend fun plan(file: InventoryFile): ImportPlan = write { planImport(file, onPhone()) }

    /**
     * Adds what the file has and the phone doesn't, and brings the rest up to date. Deletes nothing.
     *
     * @param useFile whether the file wins where it disagrees with what a person did on the phone
     */
    suspend fun import(file: InventoryFile, useFile: Boolean): ImportPlan = write {
        // Planned again, because the phone may have changed since the person looked.
        val phone = onPhone()
        val plan = planImport(file, phone)
        val ids = phone.boxes.associateTo(mutableMapOf()) { it.ref to it.id }
        val changes = plan.changes(useFile)
        for (change in changes) {
            when (change) {
                is Change.AddBox -> ids[change.ref] = insertBox(change.ref.code, change.name, parentId = null)
                is Change.NameBox -> changeBox(ids.getValue(change.box)) { it.copy(name = change.name) }
                is Change.PutBox -> changeBox(ids.getValue(change.box)) { it.copy(parentId = ids.getValue(change.into)) }
                is Change.EditItem -> changeItem(change.item.id) {
                    log(ItemAction.EditedByFile, it.id)
                    it.with(change.item.details, change.item.confidence)
                }
                is Change.MoveItem -> changeItem(change.id) {
                    val into = ids.getValue(change.into)
                    log(ItemAction.MovedByFile, it.id, from = it.boxId, to = into)
                    it.copy(boxId = into)
                }
                is Change.AddItem -> Unit
            }
        }
        // Backwards, because a box lists its newest item first. This way it reads like the file.
        for (item in changes.mapNotNull { (it as? Change.AddItem)?.item }.asReversed()) {
            val boxId = ids.getValue(item.box)
            dao.insertItem(newItem(item.id, boxId, item.details.name).with(item.details, item.confidence))
            log(ItemAction.Added, item.id, to = boxId)
        }
        plan
    }

    private suspend fun onPhone() = OnPhone(
        boxes = dao.allBoxes(),
        items = dao.allItems(),
        edited = dao.changedByPerson(ItemAction.Edited, ItemAction.EditedByFile).toSet(),
        moved = dao.changedByPerson(ItemAction.Moved, ItemAction.MovedByFile).toSet(),
    )

    private suspend fun changeBox(id: Long, change: (BoxRow) -> BoxRow) =
        dao.updateBox(change(checkNotNull(dao.boxRow(id))))

    private suspend fun changeItem(id: String, change: suspend (ItemRow) -> ItemRow) =
        dao.updateItems(dao.itemRows(listOf(id)).map { change(it) })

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

    // Backups

    /** All of it as it was at one moment, even if something is being saved. */
    suspend fun everything(): Everything = database.withReadTransaction { readEverything() }

    /**
     * Puts [new] in place of [old]. Does nothing at all if the inventory is no longer [old], because
     * whoever asked has kept a copy of only that.
     */
    suspend fun replaceEverything(old: Everything, new: Everything) = write {
        check(readEverything().isSameAs(old)) { "something changed in the meantime" }
        new.problem()?.let { error(it) }
        val rows = database.everythingDao()
        rows.clearHistory()
        rows.clearPhotos()
        rows.clearStickers()
        rows.clearItems()
        rows.takeBoxesApart()
        rows.clearBoxes()

        rows.addBoxes(new.boxesFromOutside())
        rows.addStickers(new.stickers)
        // What was in the bin when an old backup was made would be deleted for good at the next start.
        val expired = now() - timeInBin.inWholeMilliseconds
        rows.addItems(new.items.map { if ((it.removedAt ?: expired) < expired) it.copy(removedAt = now()) else it })
        rows.addPhotos(new.photos)
        rows.addHistory(new.history)
    }

    private suspend fun readEverything() = database.everythingDao().run {
        Everything(boxes(), stickers(), items(), photos(), history())
    }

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

    /** Once this returns, the change is on the disk and not only on its way there. */
    private suspend fun <T> write(block: suspend () -> T): T {
        // Room asks for less, which would let a flat battery undo changes the person saw being saved.
        // Its one writing connection keeps this setting, but it can't be changed in a transaction.
        database.useWriterConnection { connection -> connection.usePrepared("PRAGMA synchronous = FULL") { it.step() } }
        return database.withWriteTransaction { block() }
    }
}
