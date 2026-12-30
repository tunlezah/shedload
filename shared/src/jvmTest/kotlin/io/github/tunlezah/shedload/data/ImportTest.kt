package io.github.tunlezah.shedload.data

import io.github.tunlezah.shedload.HEADER
import io.github.tunlezah.shedload.sticker.StickerReader
import io.github.tunlezah.shedload.sticker.TestStickers
import io.github.tunlezah.shedload.ui.MemoryFile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class ImportTest {
    private val test = TestInventory()
    private val inventory get() = test.inventory

    @AfterTest
    fun close() = test.close()

    private val shed = "S1,Right side shed,,BCDF2345,Rake,1,each,Garden,,,,,high"
    private val nails = "N1,Drill gear,S1,BCDF2346,Nails,2,box,Fasteners,,,,,low"
    private val drill = "N1,Drill gear,S1,BCDF2347,Drill,1,each,Power tools,,,driver,,medium"

    private fun file(vararg rows: String) = readInventoryFile((listOf(HEADER) + rows).joinToString("\n").encodeToByteArray())

    private suspend fun import(vararg rows: String, useFile: Boolean = false) =
        inventory.import(file(*rows), useFile).also { assertEquals(0, test.brokenLinks()) }

    private suspend fun box(code: String) = inventory.boxes.first().single { it.code == code }
    private suspend fun item(id: String) = assertNotNull(inventory.item(id).first())
    private suspend fun actions(id: String) = inventory.history(id).first().map { it.action }

    @Test
    fun boxesGoInsideBoxesWhicheverComesFirstInTheFile() = runBlocking {
        val plan = import(nails, drill, shed)
        assertEquals(listOf("Drill gear, in Right side shed", "Right side shed"), plan.newBoxes)
        assertEquals("In Right side shed", box("N1").where)
        assertNull(box("S1").where)
        assertEquals(1 to 3, box("S1").boxCount to box("S1").itemCount)
        assertEquals(listOf("Nails", "Drill"), inventory.itemsIn(box("N1").id).first().map { it.name }, "in the file's order")
        assertEquals("low" to 2, item("BCDF2346").run { confidence to quantity })
        assertEquals(listOf(ItemAction.Added), actions("BCDF2346"))
    }

    @Test
    fun lookingAtThePlanChangesNothing() = runBlocking {
        assertEquals(3, inventory.plan(file(shed, nails, drill)).newItems)
        assertEquals(emptyList(), inventory.boxes.first())
    }

    @Test
    fun importingTheSameFileAgainDoesNothing() = runBlocking {
        import(shed, nails, drill)
        val plan = import(shed, nails, drill, useFile = true)
        assertEquals(emptyList(), plan.changes(useFile = true))
        assertEquals(listOf(ItemAction.Added), actions("BCDF2346"))
    }

    @Test
    fun theStickerFindsAnImportedBox() = runBlocking {
        import(nails)
        assertEquals(BoxLookup.Found(box("N1").id), inventory.find(StickerReader.read(TestStickers.n1.bytes)))
    }

    @Test
    fun aCorrectedFileUpdatesWhatNobodyTouched() = runBlocking {
        import(shed, nails, drill)
        val plan = import(shed, nails.replace("Nails", "Clouts").replace("low", ""), drill.replace("N1,Drill gear,S1", "S1,,"))
        assertEquals(0 to 2, plan.newItems to plan.updatedItems)
        assertEquals("Clouts" to null, item("BCDF2346").run { name to confidence })
        assertEquals(box("S1").id, item("BCDF2347").boxId)
        assertEquals(listOf(ItemAction.MovedByFile, ItemAction.Added), actions("BCDF2347"))
    }

    @Test
    fun workDoneOnThePhoneWinsUnlessThePersonSaysOtherwise() = runBlocking {
        import(shed, nails, drill)
        inventory.editItem("BCDF2346", item("BCDF2346").details().copy(quantity = 9))
        inventory.move(listOf("BCDF2347"), emptyList(), box("S1").id)
        inventory.updateBox(box("N1").id, "My drills", KeptIn.Nothing, "")

        val plan = import(shed, nails, drill)
        // The box being in nothing isn’t one of them: that is also how a box looks before anyone says where it is.
        assertEquals(3, plan.disagreements.size, plan.disagreements.toString())
        assertEquals(9, item("BCDF2346").quantity)
        assertEquals(box("S1").id, item("BCDF2347").boxId)
        assertEquals("My drills", box("N1").label.name)

        import(shed, nails, drill, useFile = true)
        assertEquals(2 to "low", item("BCDF2346").run { quantity to confidence })
        assertEquals(box("N1").id, item("BCDF2347").boxId)
        assertEquals("Drill gear", box("N1").label.name)
        assertEquals(emptyList(), inventory.plan(file(shed, nails, drill)).changes(useFile = true))
    }

    @Test
    fun anUpdateToTheNameDoesNotForgetThatAPersonMovedTheItem() = runBlocking {
        import(shed, nails)
        inventory.move(listOf("BCDF2346"), emptyList(), box("S1").id)
        val corrected = nails.replace("Nails", "Clouts")
        import(shed, corrected)
        assertEquals("Clouts", item("BCDF2346").name)
        assertEquals(1, import(shed, corrected).disagreements.size)
        assertEquals(box("S1").id, item("BCDF2346").boxId)
    }

    @Test
    fun checkingAnItemOnThePhoneIsNotADisagreement() = runBlocking {
        import(nails)
        inventory.editItem("BCDF2346", item("BCDF2346").details())
        assertEquals(emptyList(), import(nails).changes(useFile = true))
        assertNull(item("BCDF2346").confidence)
    }

    @Test
    fun anItemInTheBinStaysThere() = runBlocking {
        import(nails)
        inventory.removeItems(listOf("BCDF2346"))
        assertEquals(1, import(nails, useFile = true).inBin)
        assertEquals(1, inventory.bin.first().size)
    }

    @Test
    fun aBoxThatIsAlreadyThereIsFilledInAndKeepsItsItems() = runBlocking {
        val made = assertNotNull(inventory.createBox("N1"))
        val hammer = assertNotNull(inventory.addItem(made, "Hammer"))
        val plan = import(shed, nails)
        assertEquals(1, plan.updatedBoxes)
        assertEquals(made, box("N1").id)
        assertEquals("Drill gear" to "In Right side shed", box("N1").run { label.name to where })
        assertEquals(made, item(hammer).boxId)
    }

    @Test
    fun aPlaceIsFoundByItsName() = runBlocking {
        val garage = assertNotNull(inventory.createBox(null, "Garage"))
        val plan = import("N1,,garage,,,,,,,,,,", ",GARAGE,,BCDF2345,Rake,1,each,Garden,,,,,", ",Loft,,,,,,,,,,,", "N2,,Loft,,,,,,,,,,")
        assertEquals(emptyList(), plan.problems)
        assertEquals("In Garage", box("N1").where)
        assertEquals("In Loft", box("N2").where)
        assertEquals(garage, item("BCDF2345").boxId)
    }

    @Test
    fun twoPlacesWithTheSameNameAreNotGuessedAt() = runBlocking {
        for (code in listOf("N1", "N2")) {
            val outer = assertNotNull(inventory.createBox(code))
            inventory.createBox(null, "Shelf", KeptIn.Box(outer))
        }
        val plan = import(",Shelf,,BCDF2345,Rake,1,each,Garden,,,,,", "N3,,Shelf,,,,,,,,,,")
        assertEquals(2, plan.problems.size)
        assertEquals(0, plan.newItems)
        assertNull(box("N3").where)
    }

    @Test
    fun aBoxKeptInSomethingUnknownIsStillImported() = runBlocking {
        val plan = import(nails)
        assertContains(plan.problems.single(), "kept in S1")
        assertNull(box("N1").where)
        assertEquals(1, box("N1").itemCount)
    }

    @Test
    fun boxesInACircleAreNotPutInsideThemselves() = runBlocking {
        val plan = import("N1,,N2,,,,,,,,,,", "N2,,N1,,,,,,,,,,", "N3,,N3,,,,,,,,,,")
        assertEquals(2, plan.problems.size)
        assertEquals("In Box N2", box("N1").where)
        assertNull(box("N2").where)
    }

    @Test
    fun aFileThatTurnsThePhonesBoxesInsideOutIsRefused() = runBlocking {
        val outer = assertNotNull(inventory.createBox("N1"))
        inventory.createBox("N2", keptIn = KeptIn.Box(outer))
        assertEquals(1, import("N1,,N2,,,,,,,,,,", useFile = true).problems.size)
        assertEquals("In Box N1", box("N2").where)
    }

    @Test
    fun anUndoneMoveIsForgotten() = runBlocking {
        import(shed, nails)
        inventory.undo(assertIs<MoveResult.Moved>(inventory.move(listOf("BCDF2346"), emptyList(), box("S1").id)))
        val plan = import(shed, nails.replace("N1,Drill gear,S1", "S1,,"))
        assertEquals(emptyList(), plan.disagreements)
        assertEquals(box("S1").id, item("BCDF2346").boxId)
    }

    @Test
    fun aBackupKeepsWhatWasImportedAndWhatAPersonChangedSince() = runBlocking {
        import(shed, nails, drill)
        import(shed, nails.replace("Nails", "Clouts"), drill.replace("N1,Drill gear,S1", "S1,,"))
        inventory.editItem("BCDF2346", item("BCDF2346").details().copy(quantity = 9))
        val backup = MemoryFile()
        test.backups.save(backup)

        TestInventory().use { newPhone ->
            newPhone.backups.run { restore(open(backup)) }
            assertEquals(test.everyRow(), newPhone.everyRow())
            assertEquals(0, newPhone.brokenLinks())
            // The same file still knows which changes were a person's.
            val again = file(shed, nails, drill)
            val plan = newPhone.inventory.plan(again)
            assertEquals(inventory.plan(again).changes(useFile = true), plan.changes(useFile = true))
            assertEquals(1 to 1, plan.disagreements.size to plan.updatedItems)
        }
    }
}
