package io.github.tunlezah.shedload.data

/** A box as lists show it. */
data class BoxSummary(
    val id: Long,
    val code: String,
    val name: String,
    val location: String?,
    val itemCount: Int,
    val coverFile: String?,
)

data class BoxDetail(
    val id: Long,
    val code: String,
    val name: String,
    val location: String?,
    val notes: String,
    /** Only a box that has never been used, and holds nothing in the bin either, can be deleted. */
    val canDelete: Boolean,
)

/** An item as lists show it. */
data class ItemSummary(
    val id: String,
    val name: String,
    val quantity: Int,
    val unit: String,
    val brandModel: String,
    val sizeSpec: String,
    val photoFile: String?,
)

data class BinnedItem(
    val id: String,
    val name: String,
    val boxCode: String,
    val removedAt: Long,
)

data class HistoryEntry(
    val id: Long,
    val action: ItemAction,
    val fromCode: String?,
    val toCode: String?,
    val at: Long,
)

data class StickerLink(val stickerId: String, val boxId: Long, val boxCode: String)
