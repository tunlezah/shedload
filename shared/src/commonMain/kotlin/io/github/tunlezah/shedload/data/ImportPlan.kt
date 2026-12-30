package io.github.tunlezah.shedload.data

/** One thing an import would do. */
sealed interface Change {
    /** Null unless this would undo something the person did on the phone. Then it says what. */
    val disagreement: String?

    data class AddBox(val ref: BoxRef, val name: String) : Change {
        override val disagreement get() = null
    }

    data class AddItem(val item: FileItem) : Change {
        override val disagreement get() = null
    }

    data class NameBox(val box: BoxRef, val name: String, override val disagreement: String?) : Change
    data class PutBox(val box: BoxRef, val into: BoxRef, override val disagreement: String?) : Change
    data class EditItem(val item: FileItem, override val disagreement: String?) : Change
    data class MoveItem(val id: String, val into: BoxRef, override val disagreement: String?) : Change
}

/** What importing a file would do, for the person to look at first. */
class ImportPlan internal constructor(
    /** In the order they have to happen. The ones that disagree with the phone come last. */
    internal val changes: List<Change>,
    /** Such as "Grey toolbox, in Right side shed". */
    val newBoxes: List<String>,
    /** Items that are in the bin on the phone, and stay there. */
    val inBin: Int,
    val problems: List<String>,
) {
    val newItems = changes.count { it is Change.AddItem }
    val disagreements = changes.mapNotNull { it.disagreement }

    private val updates = changes.filter { it.disagreement == null }
    val updatedBoxes = updates.mapNotNull { (it as? Change.NameBox)?.box ?: (it as? Change.PutBox)?.box }
        .filter { box -> changes.none { it is Change.AddBox && it.ref == box } }.distinct().size
    val updatedItems = updates.mapNotNull { (it as? Change.EditItem)?.item?.id ?: (it as? Change.MoveItem)?.id }.distinct().size

    /** @param useFile whether the file wins where it disagrees with the phone */
    fun changes(useFile: Boolean) = if (useFile) changes else updates
}

/** What is on the phone now, for comparing a file with. */
class OnPhone(
    val boxes: List<BoxRow>,
    val items: List<ItemRow>,
    /** Items whose details a person changed since the last import. */
    val edited: Set<String>,
    /** Items that a person moved since the last import. */
    val moved: Set<String>,
) {
    internal val byId = boxes.associateBy { it.id }
    private val byCode = boxes.filter { it.code != null }.associateBy { it.code!!.uppercase() }
    private val byPlace = boxes.filter { it.code == null }.groupBy { it.name.lowercase() }

    /** Shelves in different sheds can share a name, so there can be more than one. */
    fun find(ref: BoxRef): List<BoxRow> =
        if (ref.code != null) listOfNotNull(byCode[ref.code]) else byPlace[ref.place].orEmpty()
}

internal val BoxRow.ref get() = code?.let { BoxRef.code(it.uppercase()) } ?: BoxRef.place(name)

/**
 * Compares a file with the phone. A box or item that the file doesn't mention stays as it is, and so
 * does anything about a box that the file leaves blank.
 */
fun planImport(file: InventoryFile, phone: OnPhone): ImportPlan {
    val problems = file.problems.toMutableList()
    val changes = mutableListOf<Change>()

    val unclear = file.boxes.filter { phone.find(it.ref).size > 1 }.map { it.ref }.toSet()
    file.boxes.filter { it.ref in unclear }.mapTo(problems) {
        "${it.title} was left out with everything in it, because the app has more than one place with that name."
    }
    val fileBoxes = file.boxes.filter { it.ref !in unclear }
    val inFile = fileBoxes.associateBy { it.ref }

    fun title(ref: BoxRef): String {
        val box = phone.find(ref).firstOrNull()
        val name = box?.name.orEmpty().ifEmpty { inFile[ref]?.name.orEmpty() }
        return BoxName(0, ref.code, name).title
    }

    /** The box or place a file means by [keptIn], if there is exactly one. */
    fun outer(keptIn: String): BoxRef? = listOf(BoxRef.code(keptIn.filterNot(Char::isWhitespace).uppercase()), BoxRef.place(keptIn))
        .firstOrNull { it in inFile || phone.find(it).size == 1 }

    // Boxes

    val putting = mutableListOf<Change.PutBox>()
    for (box in fileBoxes) {
        val before = phone.find(box.ref).firstOrNull()
        if (before == null) {
            changes += Change.AddBox(box.ref, box.name)
        } else if (box.name.isNotEmpty() && box.ref.code != null && box.name != before.name) {
            changes += Change.NameBox(
                box.ref,
                box.name,
                "Box ${before.code} is called “${before.name}” here, and “${box.name}” in the file.".takeIf { before.name.isNotEmpty() },
            )
        }

        if (box.keptIn.isEmpty()) continue
        val into = outer(box.keptIn)
        val now = before?.parentId?.let(phone.byId::get)
        if (into == null) {
            problems += "${title(box.ref)} is kept in ${box.keptIn}, which isn’t one box in the file or the app. That part was left out."
        } else if (now == null || phone.find(into).none { it.id == now.id }) {
            putting += Change.PutBox(
                box.ref,
                into,
                now?.let { "${title(box.ref)} is in ${BoxName(it.id, it.code, it.name).title} here, and in ${title(into)} in the file." },
            )
        }
    }

    // Tries every move, so that no choice the person makes can put a box inside itself. Several places
    // can share a name, so what is on the phone goes by row, and what is new goes by its name.
    fun key(ref: BoxRef): Any = phone.find(ref).firstOrNull()?.id ?: ref
    val parents = phone.boxes.associateTo(mutableMapOf<Any, Any?>()) { it.id to it.parentId }
    for (put in putting.sortedBy { it.disagreement != null }) {
        val box = key(put.box)
        if (generateSequence(key(put.into)) { parents[it] }.any { it == box }) {
            problems += "${title(put.box)} can’t go in ${title(put.into)}, because that would put it inside itself. That part was left out."
        } else {
            parents[box] = key(put.into)
            changes += put
        }
    }

    // Items

    val before = phone.items.associateBy { it.id }
    var inBin = 0
    for (item in file.items) {
        if (item.box in unclear) continue
        val row = before[item.id]
        if (row == null) {
            changes += Change.AddItem(item)
            continue
        }
        if (row.removedAt != null) {
            inBin++
            continue
        }
        // Editing on the phone clears the rating, so a rating by itself is nothing to disagree about.
        val edited = item.id in phone.edited
        if (item.details != row.details() || !edited && item.confidence != row.confidence) {
            changes += Change.EditItem(item, "“${row.name}” was edited on this phone, and the file still has something else.".takeIf { edited })
        }
        if (phone.find(item.box).none { it.id == row.boxId }) {
            val here = phone.byId.getValue(row.boxId)
            changes += Change.MoveItem(
                item.id,
                item.box,
                "“${row.name}” was moved to ${BoxName(here.id, here.code, here.name).title} on this phone. The file has it in ${title(item.box)}."
                    .takeIf { item.id in phone.moved },
            )
        }
    }

    val putInto = changes.filterIsInstance<Change.PutBox>().associate { it.box to it.into }
    return ImportPlan(
        changes = changes.sortedBy { it.disagreement != null },
        newBoxes = changes.filterIsInstance<Change.AddBox>().map { new ->
            listOfNotNull(title(new.ref), putInto[new.ref]?.let { "in ${title(it)}" }).joinToString(", ")
        },
        inBin = inBin,
        problems = problems,
    )
}
