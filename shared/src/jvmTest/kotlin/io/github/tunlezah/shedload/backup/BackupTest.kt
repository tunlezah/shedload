package io.github.tunlezah.shedload.backup

import io.github.tunlezah.shedload.data.BoxLookup
import io.github.tunlezah.shedload.data.BoxRow
import io.github.tunlezah.shedload.data.Everything
import io.github.tunlezah.shedload.data.KeptIn
import io.github.tunlezah.shedload.data.PhotoOwner
import io.github.tunlezah.shedload.data.TestInventory
import io.github.tunlezah.shedload.data.details
import io.github.tunlezah.shedload.data.fakePhoto
import io.github.tunlezah.shedload.data.timeInBin
import io.github.tunlezah.shedload.sticker.StickerReader
import io.github.tunlezah.shedload.sticker.TestStickers
import io.github.tunlezah.shedload.ui.MemoryFile
import java.io.File
import java.util.zip.ZipFile
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.IOException
import okio.Path.Companion.toOkioPath
import okio.buffer
import okio.use

/** Whatever goes wrong, everything has to be either on the phone or in a backup that restores. */
class BackupTest {
    private val phone = TestInventory()
    private val newPhone = TestInventory()
    private val file = MemoryFile()

    @AfterTest
    fun close() {
        phone.close()
        newPhone.close()
    }

    private suspend fun TestInventory.photo(content: String) = assertNotNull(photos.save(fakePhoto(content)))

    /** One of everything the app can hold. */
    private suspend fun fill(test: TestInventory) = with(test.inventory) {
        val shed = assertNotNull(createBox(null, "Right side shed", notes = "Größe “XL” 🔧\nsecond line"))
        // Made before the shelf it goes on, so that numbers and nesting run in opposite directions.
        val tub = assertNotNull(
            createBox("N1", "Drill gear", sticker = StickerReader.read(TestStickers.n1.bytes), photos = listOf(test.photo("tub"), test.photo("tub 2"))),
        )
        val shelf = assertNotNull(createBox(null, "Shelf", KeptIn.Box(shed)))
        updateBox(tub, "Drill gear", KeptIn.Box(shelf), "Heavy")
        createBox("GARAGE-1")
        setCover(tub, photosOf(PhotoOwner.Box(tub)).first().last().id)
        // All in the same moment, so only their order in the table tells them apart.
        val items = List(12) { assertNotNull(addItem(tub, "Item $it")) }
        editItem(items[0], details(test, items[0]).copy(quantity = 3, notes = "Bent"))
        addPhotos(PhotoOwner.Item(items[1]), listOf(test.photo("item")))
        move(listOf(items[2]), emptyList(), shed)
        removeItems(listOf(items[3], items[4]))
        restoreItems(listOf(items[4]))
        // A gap in the numbers.
        deleteBox(assertNotNull(createBox("N9")))
        deletePhoto(photosOf(PhotoOwner.Box(tub)).first().first().id)
        addPhotos(PhotoOwner.Box(tub), listOf(test.photo("tub 3")))
    }

    private suspend fun details(test: TestInventory, id: String) = test.dao.itemRows(listOf(id)).single().details()

    private suspend fun moveToNewPhone() = newPhone.backups.run { restore(open(file)) }

    @Test
    fun everythingComesBackOnANewPhone() = runBlocking {
        fill(phone)
        val before = phone.everyRow()
        assertTrue(before.all { (_, rows) -> rows.isNotEmpty() }, "a table is missing from this test: $before")
        val saved = phone.backups.save(file)
        assertEquals(before, phone.everyRow())

        moveToNewPhone()
        assertEquals(before, newPhone.everyRow())
        newPhone.reopen()
        assertEquals(before, newPhone.everyRow())
        assertEquals(0, newPhone.brokenLinks())
        assertEquals(before.getValue("photo").size * 2, newPhone.photoFiles().size)
        assertEquals(listOf(4, 11, 1, 3, 0), saved.run { listOf(boxes, items, inBin, photos, missing) })

        // The same on screen, and still in working order.
        assertEquals(phone.inventory.boxes.first().map { it.copy(coverFile = null) }, newPhone.inventory.boxes.first().map { it.copy(coverFile = null) })
        assertEquals(phone.inventory.itemsIn(2).first().map { it.id }, newPhone.inventory.itemsIn(2).first().map { it.id })
        assertNotNull(newPhone.inventory.createBox("N9", keptIn = KeptIn.Box(1)))
        assertEquals(emptyList(), newPhone.backups.overview().kept, "an empty phone has nothing worth keeping")
    }

    @Test
    fun anyNestingComesBackWhateverWasThereBefore() = runBlocking {
        for (seed in 1..8) {
            val random = Random(seed)
            val inventory = phone.inventory
            val ids = inventory.boxes.first().map { it.id }.toMutableList()
            repeat(40) { ids += assertNotNull(inventory.createBox(null, "Place $seed $it")) }
            repeat(150) { inventory.move(emptyList(), listOf(ids.random(random)), ids.random(random)) }
            ids.forEach { inventory.addItem(it, "In $it") }
            phone.backups.save(file)
            // From the second time on, this replaces another nesting of the same boxes.
            moveToNewPhone()
            assertEquals(phone.everyRow(), newPhone.everyRow())
            assertEquals(inventory.boxes.first(), newPhone.inventory.boxes.first())
            assertEquals(0, newPhone.brokenLinks())
        }
    }

    @Test
    fun boxesAThousandDeepComeBack() = runBlocking {
        val ids = List(1000) { assertNotNull(phone.inventory.createBox(null, "Place $it")) }
        // The outermost is the newest.
        ids.zipWithNext { inner, outer -> phone.inventory.move(emptyList(), listOf(inner), outer) }
        phone.backups.save(file)
        moveToNewPhone()
        assertEquals(999, newPhone.inventory.boxes.first().single { it.id == ids.first() }.inside.size)
        assertEquals(phone.everyRow(), newPhone.everyRow())
    }

    @Test
    fun aBoxInsideItselfOrInNothingIsRefused() = runBlocking {
        fun box(id: Long, parent: Long?) = BoxRow(id, null, "Place $id", parent, "", null, 0)
        fun problem(vararg boxes: BoxRow) = Everything(boxes.toList(), emptyList(), emptyList(), emptyList(), emptyList()).problem()
        assertNull(problem(box(1, 3), box(2, 1), box(3, null)))
        val inside = "a box is inside itself, or in one that is missing"
        assertEquals(inside, problem(box(1, 1)))
        assertEquals(inside, problem(box(1, 3), box(2, 1), box(3, 2), box(4, null)))
        assertEquals(inside, problem(box(1, 7)))
    }

    @Test
    fun aBackupCutShortAnywhereIsRefusedAndChangesNothing() = runBlocking {
        fill(phone)
        phone.backups.save(file)
        fill(newPhone)
        val before = newPhone.everyRow()
        val whole = file.content
        for (length in 0 until whole.size step 97) {
            file.content = whole.substring(0, length)
            assertFailsWith<UnusableBackup>("$length bytes") { newPhone.backups.open(file) }
        }
        assertEquals(before, newPhone.everyRow())
    }

    @Test
    fun aDamagedBackupIsNeverRestoredWrong() = runBlocking {
        fill(phone)
        phone.backups.save(file)
        val whole = file.content
        val right = Json.encodeToString(newPhone.backups.open(file).contents)
        var refused = 0
        val places = 0 until whole.size step 13
        for (place in places) {
            file.content = whole.toByteArray().also { it[place] = (it[place].toInt() xor 0x41).toByte() }.toByteString()
            try {
                val opened = newPhone.backups.open(file)
                // Some bytes of a ZIP say nothing that matters, such as its dates.
                assertEquals(right, Json.encodeToString(opened.contents), "byte $place")
                opened.contents.inventory.photos.forEach { opened.read(it) }
            } catch (_: UnusableBackup) {
                refused++
            }
        }
        assertTrue(refused > places.count() / 2, "only $refused of ${places.count()} refused")
    }

    @Test
    fun aRestoreThatFailsPartWayChangesNothing() = runBlocking {
        fill(phone)
        phone.backups.save(file)
        newPhone.inventory.createBox("N1", "Something else", photos = listOf(newPhone.photo("mine")))
        val rows = newPhone.everyRow()
        val photos = newPhone.photoFiles()
        for (table in listOf("box", "sticker", "item", "photo", "history")) {
            newPhone.failToSave(table)
            val opened = newPhone.backups.open(file)
            assertFailsWith<Exception>(table) { newPhone.backups.restore(opened) }
            newPhone.saveAgain(table)
            assertEquals(rows, newPhone.everyRow(), table)
            assertEquals(photos, newPhone.photoFiles(), table)
            assertEquals(emptyList(), newPhone.backups.overview().kept, table)
        }
        moveToNewPhone()
        assertEquals(phone.everyRow(), newPhone.everyRow())
    }

    @Test
    fun aBackupThatChangesAfterItWasCheckedIsRefused() = runBlocking {
        fill(phone)
        phone.backups.save(file)
        fill(newPhone)
        val rows = newPhone.everyRow()
        val opened = newPhone.backups.open(file)
        val bytes = file.content.toByteArray()
        bytes[file.content.indexOf("tub 3".encodeUtf8())] = 'T'.code.toByte()
        FileSystem.SYSTEM.write(opened.path) { write(bytes) }
        assertFailsWith<IOException> { newPhone.backups.restore(opened) }
        assertEquals(rows, newPhone.everyRow())
    }

    @Test
    fun aRestoreNeverReplacesSomethingItHasNoCopyOf() = runBlocking {
        fill(phone)
        val old = phone.inventory.everything()
        phone.inventory.createBox("N5")
        val rows = phone.everyRow()
        assertFailsWith<IllegalStateException> { phone.inventory.replaceEverything(old, old) }
        assertEquals(rows, phone.everyRow())
    }

    @Test
    fun whatARestoreReplacedCanBePutBackForThirtyDays() = runBlocking {
        fill(phone)
        phone.backups.save(file)
        val mine = assertNotNull(newPhone.inventory.createBox("Z1", "Mine", photos = listOf(newPhone.photo("mine"))))
        newPhone.inventory.addItem(mine, "Lamp")
        val before = newPhone.everyRow()

        moveToNewPhone()
        assertEquals(phone.everyRow(), newPhone.everyRow())
        // A second one in the same moment must not overwrite the first copy.
        moveToNewPhone()
        val kept = newPhone.backups.overview().kept
        assertEquals(2, kept.size)

        newPhone.clock += 29.days
        newPhone.backups.tidy()
        newPhone.inventory.tidy()
        newPhone.backups.restore(newPhone.backups.openKept(kept.last()))
        assertEquals(before, newPhone.everyRow())
        assertEquals(2, newPhone.photoFiles().size)

        newPhone.clock += 2.days
        newPhone.backups.tidy()
        assertEquals(1, newPhone.backups.overview().kept.size, "only the copy made two days ago is left")
    }

    @Test
    fun aPhotoDeletedDuringABackupIsStillInIt() = runBlocking {
        val box = assertNotNull(phone.inventory.createBox("N1", photos = listOf(phone.photo("one"))))
        val photo = phone.inventory.photosOf(PhotoOwner.Box(box)).first().single()
        phone.photos.keepingAll {
            phone.inventory.deletePhoto(photo.id)
            assertEquals(2, phone.photoFiles().size)
        }
        assertEquals(emptySet(), phone.photoFiles())
    }

    @Test
    fun aLostPhotoIsReportedAndDoesNotStopTheRest() = runBlocking {
        fill(phone)
        val lost = phone.inventory.everything().photos.first().fileName
        FileSystem.SYSTEM.delete(phone.photos.full(lost))
        assertEquals(1, phone.backups.save(file).missing)
        moveToNewPhone()
        assertEquals(phone.everyRow(), newPhone.everyRow())
        // And that phone can be backed up in turn.
        assertEquals(1, newPhone.backups.save(file).missing)
    }

    @Test
    fun aBackupThatCouldNotBeWrittenIsNotCountedAsOne() = runBlocking {
        fill(phone)
        file.broken = true
        assertFailsWith<IOException> { phone.backups.save(file) }
        assertNull(phone.backups.overview().lastSaved)
        file.broken = false
        phone.backups.save(file)
        val saved = assertNotNull(phone.backups.overview().lastSaved)
        file.broken = true
        phone.clock += 5.minutes
        assertFailsWith<IOException> { phone.backups.save(file) }
        assertEquals(saved, phone.backups.overview().lastSaved)
        assertEquals(listOf("last-saved"), FileSystem.SYSTEM.list(phone.directory / "backups").map { it.name })
    }

    @Test
    fun anOldBackupOfTheBinGetsAnotherThirtyDays() = runBlocking {
        val box = assertNotNull(phone.inventory.createBox("N1"))
        phone.inventory.removeItems(listOf(assertNotNull(phone.inventory.addItem(box, "Torch"))))
        phone.backups.save(file)
        newPhone.clock += timeInBin * 3
        moveToNewPhone()
        newPhone.inventory.tidy()
        assertEquals("Torch", newPhone.inventory.bin.first().single().name)
    }

    @Test
    fun aBackupFromANewerAppOrAnotherFileSaysSo() = runBlocking {
        suspend fun why(content: ByteString) = assertFailsWith<UnusableBackup> { phone.backups.open(MemoryFile(content)) }.message!!
        fun zip(vararg entries: Pair<String, String>) = okio.Buffer().also { out ->
            ZipWriter(out).apply {
                entries.forEach { (name, text) -> add(name, text.encodeUtf8()) }
                finish()
            }
        }.readByteString()
        fun backup(json: String) = zip("inventory.json" to json, "checksums.txt" to "${json.encodeUtf8().sha256().hex()}  inventory.json\n")
        val empty = """"madeAt":1,"missing":[],"inventory":{"boxes":[],"stickers":[],"items":[],"photos":[],"history":[]"""

        assertContains(why(backup("""{"format":2,"shelves":[]}""")), "newer version")
        assertContains(why(backup("""{"format":1,$empty,"labels":[]}}""")), "newer version")
        assertContains(why(zip("photo.jpg" to "x")), "isn’t a Shedload backup")
        assertContains(why("not a zip".encodeUtf8()), "isn’t a complete")
        phone.backups.open(MemoryFile(backup("""{"format":1,$empty}}""")))
        Unit
    }

    /** Never change or replace this file. Add one for each new format. */
    @Test
    fun aBackupInTheFirstFormatStillOpens() = runBlocking {
        file.content = File("src/jvmTest/resources/backup-format-1.zip").readBytes().toByteString()
        moveToNewPhone()
        val expected = File("src/jvmTest/resources/backup-format-1.txt").readText()
        assertEquals(expected, newPhone.everyRow().entries.joinToString("\n") { (table, rows) -> "$table\n" + rows.joinToString("\n") })
    }

    /** The web app writes backups too. This one comes from web/test/backup.test.js, with one photo file missing. */
    @Test
    fun aBackupFromTheWebAppOpens() = runBlocking {
        file.content = File("src/jvmTest/resources/backup-format-1-web.zip").readBytes().toByteString()
        val made = newPhone.backups.open(file).contents
        assertEquals(1, made.missing.size)
        moveToNewPhone()
        val restored = newPhone.inventory.everything()
        fun withoutFileNames(all: Everything) = all.copy(photos = all.photos.map { it.copy(fileName = "") })
        assertTrue(withoutFileNames(made.inventory).isSameAs(withoutFileNames(restored)))
        val box = restored.boxes.single { it.code == "N1" }
        assertEquals("Top shelf, left", box.notes)
        assertEquals(BoxLookup.Found(box.id), newPhone.inventory.find(StickerReader.read(TestStickers.n1.bytes)))
    }

    @Test
    fun aComputerCanOpenIt() = runBlocking {
        fill(phone)
        phone.backups.save(file)
        val path = File(phone.directory.toFile(), "copy.zip").apply { writeBytes(file.content.toByteArray()) }
        ZipFile(path).use { zip ->
            // Reading an entry to its end checks its checksum too.
            val contents = zip.entries().asSequence().associate { it.name to zip.getInputStream(it).readBytes().decodeToString() }
            assertEquals(3 * 2 + 2, contents.size)
            assertContains(contents.getValue("inventory.json"), "Größe “XL” 🔧")
        }
    }

    @Test
    fun moreFilesThanAnOldZipCanCount() {
        val path = File(phone.directory.toFile(), "many.zip").toOkioPath()
        FileSystem.SYSTEM.sink(path).buffer().use { out ->
            ZipWriter(out).apply {
                repeat(70_000) { add("$it", "$it".encodeUtf8()) }
                finish()
            }
        }
        ZipFile(path.toFile()).use { zip ->
            assertEquals(70_000, zip.size())
            assertEquals("69999", zip.getInputStream(zip.getEntry("69999")).readBytes().decodeToString())
        }
    }
}
