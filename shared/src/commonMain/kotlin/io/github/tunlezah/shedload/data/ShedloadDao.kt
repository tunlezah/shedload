package io.github.tunlezah.shedload.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

private const val COVER = """
    COALESCE(
        (SELECT fileName FROM photo WHERE photo.id = box.coverPhotoId),
        (SELECT fileName FROM photo WHERE photo.boxId = box.id ORDER BY position, photo.id LIMIT 1)
    )"""

private const val ITEM_PHOTO =
    "(SELECT fileName FROM photo WHERE photo.itemId = item.id ORDER BY position, photo.id LIMIT 1)"

@Dao
interface ShedloadDao {
    // Boxes

    /** Last opened first. */
    @Query(
        """
        SELECT id, code, name, notes, parentId,
            (SELECT COUNT(*) FROM item WHERE item.boxId = box.id AND removedAt IS NULL) AS itemCount,
            EXISTS (SELECT 1 FROM item WHERE item.boxId = box.id) AS hasItems,
            $COVER AS coverFile
        FROM box ORDER BY openedAt DESC, id DESC
        """,
    )
    fun boxes(): Flow<List<BoxFacts>>

    @Query("SELECT * FROM box WHERE id = :id")
    suspend fun boxRow(id: Long): BoxRow?

    @Query("SELECT * FROM box")
    suspend fun allBoxes(): List<BoxRow>

    @Query("SELECT * FROM box WHERE code = :code")
    suspend fun boxWithCode(code: String): BoxRow?

    /** Finds a place that isn't in anything, whatever its case. */
    @Query(
        """
        SELECT id FROM box WHERE code IS NULL AND parentId IS NULL AND name = :name COLLATE NOCASE
            AND id IS NOT :except LIMIT 1
        """,
    )
    suspend fun outermostPlace(name: String, except: Long?): Long?

    @Insert
    suspend fun insertBox(box: BoxRow): Long

    @Update
    suspend fun updateBox(box: BoxRow)

    @Query("UPDATE box SET openedAt = :now WHERE id = :id")
    suspend fun touchBox(id: Long, now: Long)

    @Query(
        """
        DELETE FROM box WHERE id = :id
            AND NOT EXISTS (SELECT 1 FROM item WHERE boxId = :id)
            AND NOT EXISTS (SELECT 1 FROM box AS held WHERE held.parentId = :id)
        """,
    )
    suspend fun deleteUnusedBox(id: Long): Int

    // Stickers

    @Query("SELECT stickerId, boxId, printedCode AS boxCode FROM sticker")
    fun stickers(): Flow<List<StickerLink>>

    @Query("SELECT boxId FROM sticker WHERE stickerId = :stickerId")
    suspend fun boxOfSticker(stickerId: String): Long?

    @Query("SELECT COUNT(*) FROM sticker WHERE boxId = :boxId")
    suspend fun stickersOnBox(boxId: Long): Int

    @Insert
    suspend fun insertSticker(sticker: StickerRow)

    // Items

    @Query(
        """
        SELECT id, name, quantity, unit, brandModel, sizeSpec,
            $ITEM_PHOTO AS photoFile
        FROM item WHERE boxId = :boxId AND removedAt IS NULL
        ORDER BY addedAt DESC, rowid DESC
        """,
    )
    fun itemsIn(boxId: Long): Flow<List<ItemSummary>>

    /** Every item that isn't in the bin. */
    @Query("SELECT id, boxId, name, searchWords, $ITEM_PHOTO AS photoFile FROM item WHERE removedAt IS NULL")
    fun itemWords(): Flow<List<ItemWords>>

    @Query("SELECT * FROM item WHERE id = :id")
    fun item(id: String): Flow<ItemRow?>

    @Query("SELECT * FROM item WHERE id IN (:ids)")
    suspend fun itemRows(ids: List<String>): List<ItemRow>

    /** The ones in the bin too. */
    @Query("SELECT * FROM item")
    suspend fun allItems(): List<ItemRow>

    @Insert
    suspend fun insertItem(item: ItemRow)

    @Update
    suspend fun updateItems(items: List<ItemRow>)

    @Query(
        """
        SELECT item.id, item.name, box.code AS boxCode, box.name AS boxName, item.removedAt
        FROM item JOIN box ON box.id = item.boxId
        WHERE item.removedAt IS NOT NULL ORDER BY item.removedAt DESC, item.name
        """,
    )
    fun bin(): Flow<List<BinnedItem>>

    @Query("SELECT id FROM item WHERE removedAt < :before")
    suspend fun removedBefore(before: Long): List<String>

    @Query("DELETE FROM item WHERE id IN (:ids) AND removedAt IS NOT NULL")
    suspend fun deleteRemovedItems(ids: List<String>)

    // Photos

    @Query("SELECT * FROM photo WHERE boxId = :boxId ORDER BY position, id")
    fun photosOfBox(boxId: Long): Flow<List<PhotoRow>>

    @Query("SELECT * FROM photo WHERE itemId = :itemId ORDER BY position, id")
    fun photosOfItem(itemId: String): Flow<List<PhotoRow>>

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM photo WHERE boxId IS :boxId AND itemId IS :itemId")
    suspend fun nextPhotoPosition(boxId: Long?, itemId: String?): Int

    @Query("SELECT * FROM photo WHERE id = :id")
    suspend fun photo(id: Long): PhotoRow?

    @Insert
    suspend fun insertPhoto(photo: PhotoRow): Long

    @Query("DELETE FROM photo WHERE id = :id")
    suspend fun deletePhoto(id: Long)

    @Query("UPDATE box SET coverPhotoId = NULL WHERE coverPhotoId = :photoId")
    suspend fun clearCover(photoId: Long)

    @Query("UPDATE box SET coverPhotoId = :photoId WHERE id = :boxId")
    suspend fun setCover(boxId: Long, photoId: Long)

    @Query("SELECT fileName FROM photo")
    suspend fun photoFiles(): List<String>

    // History

    @Query(
        """
        SELECT history.id, history.`action`, history.at,
            COALESCE(source.code, source.name) AS fromBox, COALESCE(target.code, target.name) AS toBox
        FROM history
        LEFT JOIN box AS source ON source.id = history.fromBoxId
        LEFT JOIN box AS target ON target.id = history.toBoxId
        WHERE history.itemId = :itemId ORDER BY history.at DESC, history.id DESC
        """,
    )
    fun history(itemId: String): Flow<List<HistoryEntry>>

    /** Items that [byPerson] happened to more recently than [byFile]. */
    @Query(
        """
        SELECT itemId FROM history WHERE `action` IN (:byPerson, :byFile)
        GROUP BY itemId HAVING MAX(CASE WHEN `action` = :byPerson THEN id ELSE 0 END)
            > MAX(CASE WHEN `action` = :byFile THEN id ELSE 0 END)
        """,
    )
    suspend fun changedByPerson(byPerson: ItemAction, byFile: ItemAction): List<String>

    @Insert
    suspend fun insertHistory(entries: List<HistoryRow>): List<Long>

    @Query("DELETE FROM history WHERE id IN (:ids)")
    suspend fun deleteHistory(ids: List<Long>)
}
