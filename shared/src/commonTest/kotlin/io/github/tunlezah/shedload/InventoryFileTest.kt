package io.github.tunlezah.shedload

import io.github.tunlezah.shedload.data.BoxRef
import io.github.tunlezah.shedload.data.UnusableFile
import io.github.tunlezah.shedload.data.isItemId
import io.github.tunlezah.shedload.data.newItemId
import io.github.tunlezah.shedload.data.readCsv
import io.github.tunlezah.shedload.data.readInventoryFile
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

const val HEADER = "box_code,box_name,box_kept_in,item_id,name,quantity,unit,category,brand_model,size_spec,search_words,notes,confidence"

class InventoryFileTest {
    private fun read(vararg rows: String) = readInventoryFile((listOf(HEADER) + rows).joinToString("\n").encodeToByteArray())

    @Test
    fun quotesCommasAndLineBreaksStayInsideTheirCell() {
        assertEquals(
            listOf(listOf("a, b", "say \"hi\"", "two\nlines"), listOf("6\" pipe", "", "")),
            readCsv("\"a, b\",\"say \"\"hi\"\"\",\"two\nlines\"\r\n6\" pipe,,\r\n"),
        )
        assertNull(readCsv("a,\"never closed\nb,c"))
        assertEquals(listOf(listOf("a", "b")), readCsv("a,b"), "the last row needs no line break")
    }

    @Test
    fun aRowGivesAnItemAndItsBox() {
        val file = read("n1,Drill gear,S1,BCDF2345,\"Drill, cordless\",2,EACH,power tools,Makita,12 V,driver,Sticks,High")
        val box = file.boxes.single()
        assertEquals(Triple(BoxRef.code("N1"), "Drill gear", "S1"), Triple(box.ref, box.name, box.keptIn))
        val item = file.items.single()
        assertEquals("Drill, cordless", item.details.name)
        assertEquals("each" to "Power tools", item.details.unit to item.details.category)
        assertEquals("high", item.confidence)
        assertEquals(emptyList(), file.problems)
    }

    @Test
    fun aRowWithoutAnItemOnlyDescribesABox() {
        val file = read("N4,Clear box,S1,,,,,,,,,,", ",Garage,,,,,,,,,,,")
        assertEquals(listOf(BoxRef.code("N4"), BoxRef.place("garage")), file.boxes.map { it.ref })
        assertEquals(emptyList(), file.items)
        assertEquals(emptyList(), file.problems)
    }

    @Test
    fun whatASpreadsheetAddsDoesNotMatter() {
        val text = "\uFEFF" + HEADER.replace("box_code", " Box_Code ") + ",extra\r\n" +
            "N1,,,BCDF2345,Drill,1,each,Other,,,,,,x\r\n,,,,,,,,,,,,,\r\n"
        val file = readInventoryFile(text.encodeToByteArray())
        assertEquals("Drill", file.items.single().details.name)
        assertEquals(emptyList(), file.problems)
    }

    @Test
    fun aBadRowIsLeftOutAndNamed() {
        val file = read(
            "N1,,,BCDF2345,Good,1,each,Other,,,,,",
            "N1,,,BCDF2345,Same ID,1,each,Other,,,,,",
            "N1,,,1.23E+07,Changed ID,1,each,Other,,,,,",
            "N1,,,,No ID,1,each,Other,,,,,",
            "N1,,,BCDF2346,None of it,0,each,Other,,,,,",
            "N1,,,BCDF2347,Odd unit,1,dozen,Other,,,,,",
            "N1,,,BCDF2348,Odd category,1,each,Stuff,,,,,",
            "N1,,,BCDF2349,${"x".repeat(81)},1,each,Other,,,,,",
            "N1,,,BCDF234B,Odd rating,1,each,Other,,,,,sure",
            ",,,BCDF234C,No box,1,each,Other,,,,,",
        )
        assertEquals(listOf("Good"), file.items.map { it.details.name })
        assertEquals((3..11).map { "Row $it" }, file.problems.map { it.substringBefore(" was") })
    }

    @Test
    fun rowsThatDisagreeAboutTheirBoxAreReported() {
        val file = read("N1,Drill gear,S1,,,,,,,,,,", "N1,Drills,S2,,,,,,,,,,")
        assertEquals("Drill gear" to "S1", file.boxes.single().run { name to keptIn })
        assertEquals(2, file.problems.size)
    }

    @Test
    fun aFileThatIsSomethingElseSaysSo() {
        fun why(bytes: ByteArray) = assertFailsWith<UnusableFile> { readInventoryFile(bytes) }.message.orEmpty()
        assertContains(why(byteArrayOf(0x50, 0x4B, 3, 4, -1, -2)), "CSV UTF-8")
        assertContains(why("Shopping\nMilk".encodeToByteArray()), "isn’t an inventory file")
        assertContains(why(byteArrayOf()), "isn’t an inventory file")
        assertContains(why(HEADER.replace("item_id,", "").encodeToByteArray()), "no column called item_id")
    }

    @Test
    fun itemIdsAreRecognised() {
        repeat(200) { assertTrue(isItemId(newItemId())) }
        for (bad in listOf("", "BCDF234", "2BCDF345", "BCDF234O", "bcdf2345")) assertFalse(isItemId(bad), bad)
    }
}
