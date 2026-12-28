package io.github.tunlezah.shedload.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

// Times are milliseconds since 1970, UTC.

@Entity(tableName = "location", indices = [Index("name", unique = true)])
data class LocationRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

@Entity(
    tableName = "box",
    indices = [Index("code", unique = true), Index("locationId")],
    foreignKeys = [
        ForeignKey(LocationRow::class, ["id"], ["locationId"], onDelete = ForeignKey.SET_NULL),
    ],
)
data class BoxRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val code: String,
    val name: String,
    val locationId: Long?,
    val notes: String,
    /** Null means the first photo. */
    val coverPhotoId: Long?,
    val openedAt: Long,
)

@Entity(
    tableName = "sticker",
    indices = [Index("boxId")],
    foreignKeys = [ForeignKey(BoxRow::class, ["id"], ["boxId"], onDelete = ForeignKey.CASCADE)],
)
class StickerRow(
    @PrimaryKey val stickerId: String,
    val boxId: Long,
    val printedCode: String,
    val payload: ByteArray,
)

@Entity(
    tableName = "item",
    indices = [Index("boxId"), Index("removedAt")],
    // Restrict, so that nothing can delete a box and quietly take its items with it.
    foreignKeys = [ForeignKey(BoxRow::class, ["id"], ["boxId"], onDelete = ForeignKey.RESTRICT)],
)
data class ItemRow(
    @PrimaryKey val id: String,
    val boxId: Long,
    val name: String,
    val quantity: Int,
    val unit: String,
    val category: String,
    val brandModel: String,
    val sizeSpec: String,
    val searchWords: String,
    val notes: String,
    /** high, medium or low while it is still the AI's word. Null once a person has checked it. */
    val confidence: String?,
    val addedAt: Long,
    /** Set while the item is in the bin. */
    val removedAt: Long?,
)

/** Belongs to a box or to an item, never both. */
@Entity(
    tableName = "photo",
    indices = [Index("boxId"), Index("itemId"), Index("fileName", unique = true)],
    foreignKeys = [
        ForeignKey(BoxRow::class, ["id"], ["boxId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ItemRow::class, ["id"], ["itemId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class PhotoRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val boxId: Long?,
    val itemId: String?,
    /** A bare name, never a path, so that a backup works on another phone. */
    val fileName: String,
    val position: Int,
    val takenAt: Long,
)

enum class ItemAction { Added, Moved, Edited, Removed, Restored }

@Entity(
    tableName = "history",
    indices = [Index("itemId"), Index("fromBoxId"), Index("toBoxId")],
    foreignKeys = [
        ForeignKey(ItemRow::class, ["id"], ["itemId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(BoxRow::class, ["id"], ["fromBoxId"], onDelete = ForeignKey.SET_NULL),
        ForeignKey(BoxRow::class, ["id"], ["toBoxId"], onDelete = ForeignKey.SET_NULL),
    ],
)
data class HistoryRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: String,
    val action: ItemAction,
    val fromBoxId: Long?,
    val toBoxId: Long?,
    val at: Long,
)
