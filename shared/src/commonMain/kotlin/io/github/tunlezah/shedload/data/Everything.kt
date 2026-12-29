package io.github.tunlezah.shedload.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Every row of every table, for a backup. The tables themselves are what gets written, so a new
 * column can't be forgotten.
 */
@Serializable
data class Everything(
    val boxes: List<BoxRow>,
    val stickers: List<StickerRow>,
    /** Oldest row first. Lists use that order for items added at the same moment. */
    val items: List<ItemRow>,
    val photos: List<PhotoRow>,
    val history: List<HistoryRow>,
) {
    /** Sticker payloads are arrays, which only equal themselves. */
    fun isSameAs(other: Everything) = Json.encodeToString(this) == Json.encodeToString(other)

    /** Outer boxes before what is in them. Leaves out any box that is inside itself, or in one that is missing. */
    fun boxesFromOutside(): List<BoxRow> {
        val byParent = boxes.groupBy { it.parentId }
        val found = byParent[null].orEmpty().toMutableList()
        var next = 0
        while (next < found.size) found += byParent[found[next++].id].orEmpty()
        return found
    }

    /** What is wrong with it, or null if the database can hold it. Only a bug could get this far with something wrong. */
    fun problem(): String? {
        val boxIds = boxes.map { it.id }.toSet()
        val itemIds = items.map { it.id }.toSet()
        val codes = boxes.mapNotNull { it.code?.uppercase() }
        fun isBox(id: Long?) = id == null || id in boxIds
        return when {
            boxIds.size != boxes.size || boxIds.any { it <= 0 } -> "two boxes have the same number"
            boxesFromOutside().size != boxes.size -> "a box is inside itself, or in one that is missing"
            codes.toSet().size != codes.size -> "two boxes have the same code"
            boxes.any { it.code == null && it.name.isBlank() } -> "a place has no name"
            stickers.distinctBy { it.stickerId }.size != stickers.size -> "a sticker is there twice"
            !stickers.all { it.boxId in boxIds } -> "a sticker’s box is missing"
            itemIds.size != items.size -> "an item is there twice"
            !items.all { it.boxId in boxIds } -> "an item’s box is missing"
            photos.distinctBy { it.id }.size != photos.size || photos.any { it.id <= 0 } -> "two photos have the same number"
            photos.distinctBy { it.fileName }.size != photos.size -> "two photos share a file"
            photos.any { (it.boxId == null) == (it.itemId == null) } -> "a photo doesn’t belong to one thing"
            !photos.all { isBox(it.boxId) && (it.itemId == null || it.itemId in itemIds) } -> "what a photo is of is missing"
            history.distinctBy { it.id }.size != history.size || history.any { it.id <= 0 } -> "two history entries have the same number"
            !history.all { it.itemId in itemIds && isBox(it.fromBoxId) && isBox(it.toBoxId) } -> "history is about something missing"
            else -> null
        }
    }
}

@Dao
interface EverythingDao {
    @Query("SELECT * FROM box ORDER BY id")
    suspend fun boxes(): List<BoxRow>

    @Query("SELECT * FROM sticker ORDER BY rowid")
    suspend fun stickers(): List<StickerRow>

    @Query("SELECT * FROM item ORDER BY rowid")
    suspend fun items(): List<ItemRow>

    @Query("SELECT * FROM photo ORDER BY id")
    suspend fun photos(): List<PhotoRow>

    @Query("SELECT * FROM history ORDER BY id")
    suspend fun history(): List<HistoryRow>

    @Insert
    suspend fun addBoxes(rows: List<BoxRow>)

    @Insert
    suspend fun addStickers(rows: List<StickerRow>)

    @Insert
    suspend fun addItems(rows: List<ItemRow>)

    @Insert
    suspend fun addPhotos(rows: List<PhotoRow>)

    @Insert
    suspend fun addHistory(rows: List<HistoryRow>)

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("DELETE FROM photo")
    suspend fun clearPhotos()

    @Query("DELETE FROM sticker")
    suspend fun clearStickers()

    @Query("DELETE FROM item")
    suspend fun clearItems()

    /** A box that holds others can't be deleted, so take them all apart first. */
    @Query("UPDATE box SET parentId = NULL")
    suspend fun takeBoxesApart()

    @Query("DELETE FROM box")
    suspend fun clearBoxes()
}
