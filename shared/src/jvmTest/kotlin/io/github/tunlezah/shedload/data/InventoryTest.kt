package io.github.tunlezah.shedload.data

import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.sticker.StickerReader
import io.github.tunlezah.shedload.sticker.TestStickers
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.IOException

class InventoryTest {
    private val test = TestInventory()
    private val inventory get() = test.inventory
    private val n1 = StickerReader.read(TestStickers.n1.bytes)
    private val n2 = StickerReader.read(TestStickers.n2.bytes)

    @AfterTest
    fun close() = test.close()

    // Finding boxes

    @Test
    fun aStickerFindsItsBoxOnceTheBoxExists() = runBlocking {
        assertEquals(BoxLookup.New, inventory.find(n1))
        val box = assertNotNull(inventory.createBox("N1", "Drill gear", sticker = n1))
        assertEquals(BoxLookup.Found(box), inventory.find(n1))
        assertEquals(BoxLookup.New, inventory.find(n2))
    }

    @Test
    fun theRawPayloadIsKept() = runBlocking {
        inventory.createBox("N1", sticker = n1)
        val link = inventory.stickers.first().single()
        assertEquals(TestStickers.n1.id, link.stickerId)
        assertContentEquals(TestStickers.n1.bytes, n1.payload.toByteArray())
    }

    @Test
    fun aBoxMadeByTypingItsCodeIsLinkedToTheFirstStickerWithThatCode() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        assertEquals(BoxLookup.Found(box), inventory.find(n1))
        assertEquals("N1", inventory.stickers.first().single().boxCode)
    }

    @Test
    fun aSecondStickerWithTheSameCodeNeverOpensTheFirstOnesBox() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1", sticker = n1))
        val secondPack = n1.payload.toByteArray().also { it[4] = 0 }
        assertEquals(BoxLookup.CodeTaken(box, "N1"), inventory.find(StickerReader.read(secondPack)))
        assertEquals(1, inventory.stickers.first().size)
    }

    @Test
    fun otherBrandsAreFoundByTheirBytesAfterOneTyping() = runBlocking {
        val other = assertIs<ScannedCode.Other>(StickerReader.read("BOX-0042".encodeToByteArray()))
        assertEquals(BoxLookup.New, inventory.find(other))
        assertEquals(BoxLookup.New, inventory.find(other, "Q7"))
        val box = assertNotNull(inventory.createBox("Q7", sticker = other))
        assertEquals(BoxLookup.Found(box), inventory.find(other))
    }

    @Test
    fun codesAreUniqueWhateverTheirCase() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        assertNull(inventory.createBox("n1"))
        assertEquals(BoxLookup.Found(box), inventory.find("n1"))
    }

    // Boxes

    @Test
    fun editingChangesTheNameNotesAndWhereItIs() = runBlocking {
        val shed = place("Right side shed")
        val a = assertNotNull(inventory.createBox("N1", "Drills", KeptIn.Box(shed)))
        inventory.updateBox(a, " Drill gear ", KeptIn.NewPlace("Under the bench"), " Heavy ")
        assertEquals("Drill gear", box(a).label.name)
        assertEquals("Heavy", box(a).notes)
        assertEquals("In Under the bench", box(a).where)
        inventory.updateBox(a, "Drill gear", KeptIn.Nothing, "")
        assertNull(box(a).where)
    }

    @Test
    fun theBoxOpenedLastComesFirst() = runBlocking {
        val a = assertNotNull(inventory.createBox("N1"))
        test.clock += 1.minutes
        inventory.createBox("N2")
        assertEquals(listOf("N2", "N1"), inventory.boxes.first().map { it.code })
        test.clock += 1.minutes
        inventory.opened(a)
        assertEquals(listOf("N1", "N2"), inventory.boxes.first().map { it.code })
    }

    @Test
    fun onlyAnUnusedBoxCanBeDeleted() = runBlocking {
        val photo = assertNotNull(test.photos.save(fakePhoto()))
        val box = assertNotNull(inventory.createBox("N1", sticker = n1, photos = listOf(photo)))
        val item = assertNotNull(inventory.addItem(box, "Hammer"))
        assertFalse(inventory.deleteBox(box))
        inventory.removeItems(listOf(item))
        assertFalse(box(box).canDelete, "its item is still in the bin")
        assertFalse(inventory.deleteBox(box))

        test.clock += 31.days
        inventory.tidy()
        assertTrue(inventory.deleteBox(box))
        assertEquals(BoxLookup.New, inventory.find(n1))
        assertFalse(FileSystem.SYSTEM.exists(test.photos.full(photo.fileName)))
    }

    // Boxes in boxes

    @Test
    fun aBoxKnowsEverythingItIsInFromTheNearestOutwards() = runBlocking {
        val shed = place("Right side shed")
        val toolBox = place("Grey tool box", KeptIn.Box(shed))
        val tub = assertNotNull(inventory.createBox("N1", keptIn = KeptIn.Box(toolBox)))
        assertEquals("In Grey tool box in Right side shed", box(tub).where)
        assertEquals("In Right side shed", box(toolBox).where)
        assertNull(box(shed).where)
        assertTrue(box(tub).isDirectlyIn(toolBox))
        assertTrue(box(tub).isIn(shed) && !box(tub).isDirectlyIn(shed))
    }

    @Test
    fun aBoxCountsWhatIsInTheBoxesInsideIt() = runBlocking {
        val shed = place("Right side shed")
        val toolBox = place("Grey tool box", KeptIn.Box(shed))
        val tub = assertNotNull(inventory.createBox("N1", keptIn = KeptIn.Box(toolBox)))
        inventory.addItem(shed, "Rake")
        inventory.addItem(toolBox, "Hammer")
        inventory.addItem(tub, "Nails")
        val lost = assertNotNull(inventory.addItem(tub, "Tacks"))
        inventory.removeItems(listOf(lost))
        assertEquals(listOf(2 to 3, 1 to 2, 0 to 1), listOf(shed, toolBox, tub).map { box(it).boxCount to box(it).itemCount })
        assertEquals(listOf("Rake"), inventory.itemsIn(shed).first().map { it.name }, "its own items only")
    }

    @Test
    fun aNewPlaceIsMadeWithTheBoxAndReusedWhateverItsCase() = runBlocking {
        inventory.createBox("N1", keptIn = KeptIn.NewPlace("Right side shed"))
        inventory.createBox("N2", keptIn = KeptIn.NewPlace(" right SIDE shed "))
        assertEquals(listOf("In Right side shed", "In Right side shed"), listOf("N1", "N2").map { boxCalled(it).where })
        assertEquals(3, inventory.boxes.first().size)
    }

    @Test
    fun shelvesInDifferentShedsCanShareAName() = runBlocking {
        val shelves = listOf("Left shed", "Right shed").map { place("Shelf 1", KeptIn.Box(place(it))) }
        assertEquals(listOf("In Left shed", "In Right shed"), shelves.map { box(it).where })
    }

    @Test
    fun aPlaceNeedsAName() = runBlocking {
        val shed = place("Shed")
        assertTrue(runCatching { inventory.createBox(code = null, name = "  ") }.isFailure)
        assertTrue(runCatching { inventory.updateBox(shed, " ", KeptIn.Nothing, "") }.isFailure)
        assertTrue(runCatching { inventory.createBox("N1", keptIn = KeptIn.NewPlace(" ")) }.isFailure)
        assertEquals(listOf("Shed"), inventory.boxes.first().map { it.label.name })
    }

    @Test
    fun movingABoxTakesEverythingInItAlong() = runBlocking {
        val left = place("Left shed")
        val right = place("Right shed")
        val toolBox = place("Grey tool box", KeptIn.Box(left))
        val tub = assertNotNull(inventory.createBox("N1", keptIn = KeptIn.Box(toolBox)))
        val nails = assertNotNull(inventory.addItem(tub, "Nails"))
        val rake = assertNotNull(inventory.addItem(left, "Rake"))

        val moved = assertIs<MoveResult.Moved>(inventory.move(listOf(rake), listOf(toolBox), right))
        assertEquals(1 to 1, moved.boxCount to moved.itemCount)
        assertEquals("In Grey tool box in Right shed", box(tub).where)
        assertEquals(0 to 0, box(left).boxCount to box(left).itemCount)
        assertEquals(listOf(ItemAction.Added), actions(nails), "the nails are still in the same box")

        inventory.undo(moved)
        assertEquals("In Grey tool box in Left shed", box(tub).where)
        assertEquals(listOf(rake), inventory.itemsIn(left).first().map { it.id })
        assertEquals(listOf(ItemAction.Added), actions(rake))
    }

    @Test
    fun undoPutsABoxThatWasInNothingBackInNothing() = runBlocking {
        val shed = place("Shed")
        val tub = assertNotNull(inventory.createBox("N1"))
        inventory.undo(assertIs<MoveResult.Moved>(inventory.move(emptyList(), listOf(tub), shed)))
        assertNull(box(tub).where)
    }

    @Test
    fun aBoxNeverEndsUpInsideItself() = runBlocking {
        val shed = place("Shed")
        val toolBox = place("Grey tool box", KeptIn.Box(shed))
        val tub = assertNotNull(inventory.createBox("N1", keptIn = KeptIn.Box(toolBox)))
        val rake = assertNotNull(inventory.addItem(shed, "Rake"))
        val before = inventory.boxes.first()

        assertEquals(MoveResult.IntoItself, inventory.move(emptyList(), listOf(shed), shed))
        assertEquals(MoveResult.IntoItself, inventory.move(listOf(rake), listOf(shed), tub), "nothing moves, not even the rake")
        assertTrue(runCatching { inventory.updateBox(shed, "Shed", KeptIn.Box(tub), "") }.isFailure)
        assertTrue(runCatching { inventory.updateBox(shed, "Shed", KeptIn.Box(shed), "") }.isFailure)
        assertEquals(before, inventory.boxes.first())
    }

    @Test
    fun aBoxThatHoldsABoxCantBeDeleted() = runBlocking {
        val shed = place("Shed")
        val tub = assertNotNull(inventory.createBox("N1", keptIn = KeptIn.Box(shed)))
        assertFalse(box(shed).canDelete)
        assertFalse(inventory.deleteBox(shed))
        assertTrue(inventory.deleteBox(tub))
        assertTrue(box(shed).canDelete)
        assertTrue(inventory.deleteBox(shed))
        assertEquals(emptyList(), inventory.boxes.first())
    }

    @Test
    fun historyAndTheBinNameAPlace() = runBlocking {
        val shed = place("Shed")
        val tub = assertNotNull(inventory.createBox("N1", "Drill gear"))
        val id = assertNotNull(inventory.addItem(shed, "Rake"))
        inventory.move(listOf(id), emptyList(), tub)
        val entry = inventory.history(id).first().first()
        assertEquals(listOf("Shed", "N1"), listOf(entry.fromBox, entry.toBox))
        inventory.move(listOf(id), emptyList(), shed)
        inventory.removeItems(listOf(id))
        assertEquals(null to "Shed", inventory.bin.first().single().let { it.boxCode to it.boxName })
    }

    @Test
    fun aDamagedDatabaseWithALoopStillOpens() {
        fun box(id: Long, parentId: Long) = BoxFacts(id, null, "$id", "", parentId, 1, hasItems = true, coverFile = null)
        assertEquals(3, arrange(listOf(box(1, 2), box(2, 1), box(3, 1))).size)
    }

    // Items

    @Test
    fun quickAddFillsInWhatTheSpreadsheetNeeds() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        val id = assertNotNull(inventory.addItem(box, "  Phillips screwdriver "))
        val item = assertNotNull(inventory.item(id).first())
        assertEquals("Phillips screwdriver", item.name)
        assertEquals(1, item.quantity)
        assertTrue(item.unit in units && item.category in categories)
        assertNull(inventory.addItem(box, "   "))
        assertEquals(1, inventory.itemsIn(box).first().size)
    }

    @Test
    fun newItemsComeFirst() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        for (name in listOf("One", "Two", "Three")) inventory.addItem(box, name)
        assertEquals(listOf("Three", "Two", "One"), inventory.itemsIn(box).first().map { it.name })
    }

    @Test
    fun editingClearsTheConfidenceRatingAndIsLogged() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        val id = assertNotNull(inventory.addItem(box, "Bracket"))
        val row = assertNotNull(inventory.item(id).first())
        test.dao.updateItems(listOf(row.copy(confidence = "low")))

        inventory.editItem(id, row.details().copy(quantity = 4, sizeSpec = " 10-32 "))
        val edited = assertNotNull(inventory.item(id).first())
        assertEquals(4, edited.quantity)
        assertEquals("10-32", edited.sizeSpec)
        assertNull(edited.confidence)
        assertEquals(listOf(ItemAction.Edited, ItemAction.Added), actions(id))
    }

    @Test
    fun savingWithoutAChangeIsNotLogged() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        val id = assertNotNull(inventory.addItem(box, "Bracket"))
        inventory.editItem(id, assertNotNull(inventory.item(id).first()).details())
        assertEquals(listOf(ItemAction.Added), actions(id))
    }

    @Test
    fun movingKeepsTheIdAndRecordsBothBoxesAndTheDate() = runBlocking {
        val from = assertNotNull(inventory.createBox("N1"))
        val to = assertNotNull(inventory.createBox("N2"))
        val ids = listOf("Hammer", "Pliers").map { assertNotNull(inventory.addItem(from, it)) }
        val stays = assertNotNull(inventory.addItem(from, "Saw"))
        test.clock += 1.days

        assertEquals(2, assertIs<MoveResult.Moved>(inventory.move(ids, emptyList(), to)).itemCount)
        assertEquals(ids.toSet(), inventory.itemsIn(to).first().map { it.id }.toSet())
        assertEquals(listOf(stays), inventory.itemsIn(from).first().map { it.id })
        val entry = inventory.history(ids[0]).first().first()
        assertEquals(listOf("N1", "N2"), listOf(entry.fromBox, entry.toBox))
        assertEquals(test.clock.now().toEpochMilliseconds(), entry.at)
    }

    @Test
    fun undoingAMovePutsEverythingBack() = runBlocking {
        val a = assertNotNull(inventory.createBox("N1"))
        val b = assertNotNull(inventory.createBox("N2"))
        val c = assertNotNull(inventory.createBox("N3"))
        val ids = listOf(assertNotNull(inventory.addItem(a, "Hammer")), assertNotNull(inventory.addItem(b, "Saw")))
        val before = test.dao.itemRows(ids).toSet()

        inventory.undo(assertIs<MoveResult.Moved>(inventory.move(ids, emptyList(), c)))
        assertEquals(before, test.dao.itemRows(ids).toSet())
        assertEquals(listOf(ItemAction.Added), actions(ids[0]))
    }

    @Test
    fun movingToTheSameBoxDoesNothing() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        val id = assertNotNull(inventory.addItem(box, "Hammer"))
        assertEquals(MoveResult.AlreadyThere, inventory.move(listOf(id), emptyList(), box))
        assertEquals(listOf(ItemAction.Added), actions(id))
    }

    @Test
    fun movingToABoxThatDoesNotExistChangesNothing() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        val id = assertNotNull(inventory.addItem(box, "Hammer"))
        assertTrue(runCatching { inventory.move(listOf(id), emptyList(), 999) }.isFailure)
        assertEquals(listOf(id), inventory.itemsIn(box).first().map { it.id })
        assertEquals(listOf(ItemAction.Added), actions(id))
    }

    @Test
    fun searchReadsEveryItemAndTheBoxesAroundItButNotTheBin() = runBlocking {
        val shed = place("Right side shed")
        val tub = assertNotNull(inventory.createBox("N1", keptIn = KeptIn.Box(shed)))
        inventory.addItem(shed, "Rake")
        inventory.addItem(tub, "Nails")
        val lost = assertNotNull(inventory.addItem(tub, "Tacks"))
        inventory.removeItems(listOf(lost))
        suspend fun places() = inventory.items.first().associate { it.name to it.box.path }
        assertEquals(mapOf("Rake" to "Right side shed", "Nails" to "Box N1 in Right side shed"), places())

        inventory.move(emptyList(), listOf(tub), place("Garage"))
        assertEquals("Box N1 in Garage", places()["Nails"])
    }

    // The bin

    @Test
    fun removedItemsCanBeRestoredForThirtyDays() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        val id = assertNotNull(inventory.addItem(box, "Hammer"))
        inventory.removeItems(listOf(id))
        assertEquals(0, inventory.boxes.first().single().itemCount)
        assertEquals("N1", inventory.bin.first().single().boxCode)

        test.clock += 29.days
        inventory.tidy()
        inventory.restoreItems(listOf(id))
        assertEquals(listOf(id), inventory.itemsIn(box).first().map { it.id })
        assertEquals(listOf(ItemAction.Restored, ItemAction.Removed, ItemAction.Added), actions(id))
    }

    @Test
    fun afterThirtyDaysAnItemAndItsPhotosAreGone() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        val id = assertNotNull(inventory.addItem(box, "Hammer"))
        val kept = assertNotNull(inventory.addItem(box, "Saw"))
        val files = listOf(id, kept).map { owner ->
            assertNotNull(test.photos.save(fakePhoto())).also { inventory.addPhotos(PhotoOwner.Item(owner), listOf(it)) }.fileName
        }
        inventory.removeItems(listOf(id))
        test.clock += 31.days
        inventory.tidy()
        assertEquals(emptyList(), inventory.bin.first())
        assertNull(inventory.item(id).first())
        assertEquals(listOf(false, true), files.map { FileSystem.SYSTEM.exists(test.photos.full(it)) })
        assertEquals(listOf(false, true), files.map { FileSystem.SYSTEM.exists(test.photos.thumbnail(it)) })
    }

    // Photos

    @Test
    fun theCoverIsTheFirstPhotoUntilAnotherIsChosen() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        val names = List(3) { assertNotNull(test.photos.save(fakePhoto("$it"))) }
        inventory.addPhotos(PhotoOwner.Box(box), names.take(1))
        inventory.addPhotos(PhotoOwner.Box(box), names.drop(1))
        val photos = inventory.photosOf(PhotoOwner.Box(box)).first()
        assertEquals(names.map { it.fileName }, photos.map { it.fileName })
        assertEquals(names[0].fileName, cover())

        inventory.setCover(box, photos[2].id)
        assertEquals(names[2].fileName, cover())
        inventory.deletePhoto(photos[2].id)
        assertEquals(names[0].fileName, cover())
        assertFalse(FileSystem.SYSTEM.exists(test.photos.full(names[2].fileName)))
    }

    @Test
    fun aDamagedPhotoLeavesNothingBehind() = runBlocking {
        val damaged = IncomingPhoto { full, _ ->
            FileSystem.SYSTEM.write(full) { writeUtf8("half a pict") }
            throw IOException("damaged")
        }
        assertNull(test.photos.save(damaged))
        assertEquals(emptyList(), FileSystem.SYSTEM.list(test.photos.full("x").parent!!).filter { it.name.endsWith(".jpg") })
    }

    @Test
    fun picturesNobodyRecordedAreSweptUpAfterAMonth() = runBlocking {
        val lost = assertNotNull(test.photos.save(fakePhoto())).fileName
        val realNow = kotlin.time.Clock.System.now().toEpochMilliseconds()
        test.photos.sweep(emptySet(), realNow)
        assertTrue(FileSystem.SYSTEM.exists(test.photos.full(lost)), "it may belong to an open form")
        test.photos.sweep(emptySet(), realNow + 31.days.inWholeMilliseconds)
        assertFalse(FileSystem.SYSTEM.exists(test.photos.full(lost)))
    }

    // Stage 2's own test, as far as it goes without a phone

    @Test
    fun aBoxWithFivePhotosAndThirtyItemsSurvivesARestart() = runBlocking {
        val photos = List(5) { assertNotNull(test.photos.save(fakePhoto("$it"))) }
        val box = assertNotNull(inventory.createBox("N1", "Drill gear", KeptIn.NewPlace("Left wall, shelf 2"), "Heavy", n1, photos))
        for (i in 1..30) inventory.addItem(box, "Item $i")
        suspend fun everything() = listOf(
            inventory.boxes.first(),
            inventory.itemsIn(box).first(),
            inventory.photosOf(PhotoOwner.Box(box)).first(),
            inventory.find(n1),
        )
        val before = everything()

        test.reopen()
        assertEquals(before, everything())
        assertEquals(30, inventory.itemsIn(box).first().size)
        val pictures = inventory.photosOf(PhotoOwner.Box(box)).first().map { photo ->
            FileSystem.SYSTEM.read(test.photos.full(photo.fileName)) { readUtf8() }
        }
        assertEquals(listOf("0", "1", "2", "3", "4"), pictures)
    }

    @Test
    fun writesAtTheSameTimeAreAllKept() = runBlocking {
        val box = assertNotNull(inventory.createBox("N1"))
        List(50) { async { inventory.addItem(box, "Item $it") } }.awaitAll()
        assertEquals(50, inventory.itemsIn(box).first().size)
    }

    private suspend fun place(name: String, keptIn: KeptIn = KeptIn.Nothing) =
        assertNotNull(inventory.createBox(code = null, name, keptIn))

    private suspend fun box(id: Long) = inventory.boxes.first().single { it.id == id }

    private suspend fun boxCalled(code: String) = inventory.boxes.first().single { it.code == code }

    private suspend fun cover() = inventory.boxes.first().single().coverFile

    private suspend fun actions(id: String) = inventory.history(id).first().map { it.action }
}
