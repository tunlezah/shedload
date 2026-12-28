package io.github.tunlezah.shedload.data

import kotlinx.serialization.Serializable

/** How a person knows a box. A place, such as a shed, has only a name. */
@Serializable
data class BoxName(val id: Long, val code: String?, val name: String) {
    val title get() = name.ifEmpty { "Box $code" }

    /** For sentences about two boxes, where the code on the sticker is quicker to spot. */
    val short get() = code ?: name
}

/** What the database says about a box by itself. */
data class BoxFacts(
    val id: Long,
    val code: String?,
    val name: String,
    val notes: String,
    val parentId: Long?,
    val itemCount: Int,
    /** Counts items in the bin too, because they still belong to the box. */
    val hasItems: Boolean,
    val coverFile: String?,
)

/** A box, where it is and what it holds. */
data class BoxSummary(
    val label: BoxName,
    val notes: String,
    /** The box it is in, then the box that one is in, and so on outwards. */
    val inside: List<BoxName>,
    /** These count everything, however deep. */
    val boxCount: Int,
    val itemCount: Int,
    val coverFile: String?,
    /** Only a box that holds nothing, and has nothing in the bin either, can be deleted. */
    val canDelete: Boolean,
) {
    val id get() = label.id
    val code get() = label.code

    /** Such as "In Grey tool box in Right side shed", or null if it isn't in anything. */
    val where get() = inside.takeIf { it.isNotEmpty() }?.joinToString(" in ", prefix = "In ") { it.title }

    /** Such as "Grey tool box in Right side shed", for what is in this box. */
    val path get() = (listOf(label) + inside).joinToString(" in ") { it.title }

    fun isIn(boxId: Long) = inside.any { it.id == boxId }
    fun isDirectlyIn(boxId: Long) = inside.firstOrNull()?.id == boxId
}

/** Works out where each box is, and adds up what is in the boxes inside it. */
fun arrange(boxes: List<BoxFacts>): List<BoxSummary> {
    val byId = boxes.associateBy { it.id }
    val outwards = boxes.associate { box ->
        // The limit only matters if a damaged database holds a loop.
        box.id to generateSequence(box.parentId?.let(byId::get)) { it.parentId?.let(byId::get) }.take(boxes.size).toList()
    }
    val boxCounts = mutableMapOf<Long, Int>()
    val itemCounts = mutableMapOf<Long, Int>()
    for (box in boxes) {
        for (outer in outwards.getValue(box.id)) {
            boxCounts[outer.id] = (boxCounts[outer.id] ?: 0) + 1
            itemCounts[outer.id] = (itemCounts[outer.id] ?: 0) + box.itemCount
        }
    }
    return boxes.map { box ->
        BoxSummary(
            label = box.label,
            notes = box.notes,
            inside = outwards.getValue(box.id).map { it.label },
            boxCount = boxCounts[box.id] ?: 0,
            itemCount = box.itemCount + (itemCounts[box.id] ?: 0),
            coverFile = box.coverFile,
            canDelete = !box.hasItems && box.id !in boxCounts,
        )
    }
}

private val BoxFacts.label get() = BoxName(id, code, name)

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

/** What search reads of an item. */
data class ItemWords(
    val id: String,
    val boxId: Long,
    val name: String,
    val searchWords: String,
    val photoFile: String?,
)

data class BinnedItem(
    val id: String,
    val name: String,
    /** Null if it was in a place. */
    val boxCode: String?,
    val boxName: String,
    val removedAt: Long,
)

data class HistoryEntry(
    val id: Long,
    val action: ItemAction,
    /** A code, or the name of a place. Null if the box has been deleted. */
    val fromBox: String?,
    val toBox: String?,
    val at: Long,
)

data class StickerLink(val stickerId: String, val boxId: Long, val boxCode: String)
