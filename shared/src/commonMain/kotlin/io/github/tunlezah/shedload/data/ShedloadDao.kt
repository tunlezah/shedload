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

@Dao
interface ShedloadDao {
    // Boxes

    @Query(
        """
        SELECT box.id, box.code, box.name, location.name AS location,
            (SELECT COUNT(*) FROM item WHERE item.boxId = box.id AND removedAt IS NULL) AS itemCount,
            $COVER AS coverFile
        FROM box LEFT JOIN location ON location.id = box.locationId
        ORDER BY box.openedAt DESC, box.id DESC
        """,
    )
    fun boxes(): Flow<List<BoxSummary>>

    @Query(
        """
        SELECT box.id, box.code, box.name, location.name AS location, box.notes,
            NOT EXISTS (SELECT 1 FROM item WHERE item.boxId = box.id) AS canDelete
        FROM box LEFT JOIN location ON location.id = box.locationId
        WHERE box.id = :id
        """,
    )
    fun box(id: Long): Flow<BoxDetail?>

    @Query("SELECT * FROM box WHERE id = :id")
    suspend fun boxRow(id: Long): BoxRow?

    @Query("SELECT * FROM box WHERE code = :code")
    suspend fun boxWithCode(code: String): BoxRow?

    @Insert
    suspend fun insertBox(box: BoxRow): Long

    @Update
    suspend fun updateBox(box: BoxRow)

    @Query("UPDATE box SET openedAt = :now WHERE id = :id")
    suspend fun touchBox(id: Long, now: Long)

    @Query("DELETE FROM box WHERE id = :id AND NOT EXISTS (SELECT 1 FROM item WHERE boxId = :id)")
    suspend fun deleteUnusedBox(id: Long): Int

    // Stickers

    @Query("SELECT stickerId, boxId, box.code AS boxCode FROM sticker JOIN box ON box.id = sticker.boxId")
    fun stickers(): Flow<List<StickerLink>>

    @Query("SELECT boxId FROM sticker WHERE stickerId = :stickerId")
    suspend fun boxOfSticker(stickerId: String): Long?

    @Query("SELECT COUNT(*) FROM sticker WHERE boxId = :boxId")
    suspend fun stickersOnBox(boxId: Long): Int

    @Insert
    suspend fun insertSticker(sticker: StickerRow)

    // Locations

    @Query("SELECT name FROM location ORDER BY name")
    fun locations(): Flow<List<String>>

    @Query("SELECT id FROM location WHERE name = :name")
    suspend fun locationId(name: String): Long?

    @Insert
    suspend fun insertLocation(location: LocationRow): Long

    // Items

    @Query(
        """
        SELECT id, name, quantity, unit, brandModel, sizeSpec,
            (SELECT fileName FROM photo WHERE photo.itemId = item.id ORDER BY position, photo.id LIMIT 1) AS photoFile
        FROM item WHERE boxId = :boxId AND removedAt IS NULL
        ORDER BY addedAt DESC, rowid DESC
        """,
    )
    fun itemsIn(boxId: Long): Flow<List<ItemSummary>>

    @Query("SELECT * FROM item WHERE id = :id")
    fun item(id: String): Flow<ItemRow?>

    @Query("SELECT * FROM item WHERE id IN (:ids)")
    suspend fun itemRows(ids: List<String>): List<ItemRow>

    @Insert
    suspend fun insertItem(item: ItemRow)

    @Update
    suspend fun updateItems(items: List<ItemRow>)

    @Query(
        """
        SELECT item.id, item.name, box.code AS boxCode, item.removedAt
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
        SELECT history.id, history.`action`, source.code AS fromCode, target.code AS toCode, history.at
        FROM history
        LEFT JOIN box AS source ON source.id = history.fromBoxId
        LEFT JOIN box AS target ON target.id = history.toBoxId
        WHERE history.itemId = :itemId ORDER BY history.at DESC, history.id DESC
        """,
    )
    fun history(itemId: String): Flow<List<HistoryEntry>>

    @Insert
    suspend fun insertHistory(entries: List<HistoryRow>): List<Long>

    @Query("DELETE FROM history WHERE id IN (:ids)")
    suspend fun deleteHistory(ids: List<Long>)
}
