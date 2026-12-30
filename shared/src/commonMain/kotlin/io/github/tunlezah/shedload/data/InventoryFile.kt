package io.github.tunlezah.shedload.data

import io.github.tunlezah.shedload.sticker.printedCodeFromTyping

/** The columns of an inventory file. They can be in any order, with others in between. */
private val columns = listOf(
    "box_code", "box_name", "box_kept_in",
    "item_id", "name", "quantity", "unit", "category", "brand_model", "size_spec", "search_words", "notes", "confidence",
)
private val itemColumns = columns.drop(3)

private val confidences = listOf("high", "medium", "low")

private const val LARGEST_QUANTITY = 999_999

/** How a file names a box: by its code, or by its name if it is a place. */
data class BoxRef(val code: String?, val place: String) {
    companion object {
        fun code(code: String) = BoxRef(code, "")
        fun place(name: String) = BoxRef(null, name.lowercase())
    }
}

data class FileBox(
    val ref: BoxRef,
    val name: String,
    /** The code of the box it is in, or the name of the place, as written. Empty if the file doesn't say. */
    val keptIn: String,
) {
    val title get() = BoxName(0, ref.code, name).title
}

data class FileItem(val id: String, val box: BoxRef, val details: ItemDetails, val confidence: String?)

/** What a file says, whatever is on the phone already. */
data class InventoryFile(
    val boxes: List<FileBox>,
    val items: List<FileItem>,
    /** What was left out and why, for the person to fix in the file. */
    val problems: List<String>,
)

/** Nothing in the file can be used. The message says why. */
class UnusableFile(message: String) : Exception(message)

/**
 * Reads a CSV file with one row for each item, and the box it is in repeated on every row. A row
 * without an item only describes a box. Throws [UnusableFile].
 */
fun readInventoryFile(bytes: ByteArray): InventoryFile {
    val text = try {
        bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    } catch (_: CharacterCodingException) {
        throw UnusableFile("This isn’t a CSV file in UTF-8. In a spreadsheet, save it as “CSV UTF-8”.")
    }
    val rows = readCsv(text) ?: throw UnusableFile("A quotation mark in this file is never closed, so its rows can’t be told apart.")
    val header = rows.firstOrNull().orEmpty().map { it.trim().lowercase() }
    val missing = columns - header.toSet()
    if (missing.size == columns.size) throw UnusableFile("This isn’t an inventory file. Its first row has to name the columns.")
    if (missing.isNotEmpty()) throw UnusableFile("This file has no column called ${missing.joinToString()}.")

    val places = columns.associateWith(header::indexOf)
    return FileReader().apply {
        rows.forEachIndexed { index, row ->
            if (index > 0 && row.any { it.isNotBlank() }) read("Row ${index + 1}") { row.getOrElse(places.getValue(it)) { "" }.trim() }
        }
    }.result()
}

private class FileReader {
    private val boxes = linkedMapOf<BoxRef, FileBox>()
    private val items = linkedMapOf<String, FileItem>()
    private val problems = mutableListOf<String>()

    fun result() = InventoryFile(boxes.values.toList(), items.values.toList(), problems.distinct())

    fun read(row: String, cell: (String) -> String) {
        val box = readBox(row, cell) ?: return
        if (itemColumns.any { cell(it).isNotEmpty() }) readItem(row, box, cell)
    }

    private fun readBox(row: String, cell: (String) -> String): BoxRef? {
        val typed = cell("box_code")
        val name = cell("box_name")
        val keptIn = cell("box_kept_in")
        val code = printedCodeFromTyping(typed)
        val ref = when {
            code != null -> BoxRef.code(code)
            typed.isNotEmpty() -> return skip(row, "“$typed” can’t be a box code")
            name.isNotEmpty() -> BoxRef.place(name)
            else -> return skip(row, "it doesn’t say which box it is about")
        }
        val before = boxes[ref] ?: FileBox(ref, "", "")
        if (differ(before.name, name)) problems += "${before.title} has another name on some rows, “$name”. The first one was used."
        if (differ(before.keptIn, keptIn)) problems += "${before.title} is also in $keptIn on some rows. The first one, ${before.keptIn}, was used."
        boxes[ref] = before.copy(name = before.name.ifEmpty { name }, keptIn = before.keptIn.ifEmpty { keptIn })
        return ref
    }

    private fun differ(before: String, now: String) =
        before.isNotEmpty() && now.isNotEmpty() && !before.equals(now, ignoreCase = true)

    private fun readItem(row: String, box: BoxRef, cell: (String) -> String) {
        val id = cell("item_id").uppercase()
        val name = cell("name")
        val quantity = cell("quantity").toIntOrNull()?.takeIf { it in 1..LARGEST_QUANTITY }
        val unit = units.find { it.equals(cell("unit"), ignoreCase = true) }
        val category = categories.find { it.equals(cell("category"), ignoreCase = true) }
        val confidence = cell("confidence").lowercase()
        when {
            id.isEmpty() -> skip(row, "it has no item_id")
            !isItemId(id) -> skip(row, "“$id” isn’t a proper item_id")
            id in items -> skip(row, "its item_id, $id, was already used higher up")
            name.isEmpty() -> skip(row, "the item has no name")
            name.length > LONGEST_NAME -> skip(row, "the name is longer than $LONGEST_NAME characters")
            quantity == null -> skip(row, "“${cell("quantity")}” isn’t a whole number from 1 up")
            unit == null -> skip(row, "“${cell("unit")}” isn’t one of the app’s units")
            category == null -> skip(row, "“${cell("category")}” isn’t one of the app’s categories")
            confidence.isNotEmpty() && confidence !in confidences -> skip(row, "“$confidence” isn’t high, medium or low")
            else -> items[id] = FileItem(
                id,
                box,
                ItemDetails(
                    name, quantity, unit, category,
                    cell("brand_model"), cell("size_spec"), cell("search_words"), cell("notes"),
                ),
                confidence.ifEmpty { null },
            )
        }
    }

    private fun skip(row: String, why: String): Nothing? {
        problems += "$row was left out: $why."
        return null
    }
}

/** Splits CSV text into rows of cells, as RFC 4180 describes. Returns null if a quote is never closed. */
internal fun readCsv(text: String): List<List<String>>? {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var i = 0

    fun endCell() {
        row += cell.toString()
        cell.clear()
    }

    fun endRow() {
        endCell()
        rows += row
        row = mutableListOf()
    }

    while (i < text.length) {
        val c = text[i++]
        when {
            quoted && c == '"' && text.getOrNull(i) == '"' -> {
                cell.append('"')
                i++
            }
            quoted && c == '"' -> quoted = false
            quoted -> cell.append(c)
            // Only at the start of a cell, so that 6" pipe is safe.
            c == '"' && cell.isEmpty() -> quoted = true
            c == ',' -> endCell()
            c == '\n' || c == '\r' -> {
                if (c == '\r' && text.getOrNull(i) == '\n') i++
                endRow()
            }
            else -> cell.append(c)
        }
    }
    if (quoted) return null
    if (row.isNotEmpty() || cell.isNotEmpty()) endRow()
    return rows
}
