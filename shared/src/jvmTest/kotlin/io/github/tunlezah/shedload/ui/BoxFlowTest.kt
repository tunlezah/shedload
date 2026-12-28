package io.github.tunlezah.shedload.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.tunlezah.shedload.Errand
import io.github.tunlezah.shedload.Navigator
import io.github.tunlezah.shedload.Screen
import io.github.tunlezah.shedload.data.BoxName
import io.github.tunlezah.shedload.data.ItemAction
import io.github.tunlezah.shedload.data.KeptIn
import io.github.tunlezah.shedload.data.PhotoOwner
import io.github.tunlezah.shedload.data.fakePhoto
import io.github.tunlezah.shedload.photos.StoredPhoto
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.sticker.StickerReader
import io.github.tunlezah.shedload.sticker.TestStickers
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem

@OptIn(ExperimentalTestApi::class)
class BoxFlowTest {
    private val n1 = TestStickers.n1.bytes to FramePoint(300f, 300f)
    private val n2 = TestStickers.n2.bytes to FramePoint(700f, 300f)
    private val app = WholeApp()

    @AfterTest
    fun close() = app.close()

    // Quick add

    @Test
    fun enterAddsAnItemAndStaysReadyForTheNext() {
        val box = app.box("N1", "Drill gear")
        app.run {
            tap("Drill gear")
            see("Nothing listed yet")
            for (name in listOf("Cordless drill", "Drill battery", "Battery charger")) {
                onNode(quickAdd).performTextInput(name)
                onNode(quickAdd).performImeAction()
                see(name)
                onNode(quickAdd).assertIsFocused()
            }
            see("3 items")
        }
        assertEquals(listOf("Battery charger", "Drill battery", "Cordless drill"), names(box))
    }

    // Move

    @Test
    fun selectedItemsMoveIntoTheBoxScannedNextAndCanComeBack() {
        val from = linked("N1", "Drill gear", "Hammer", "Pliers", "Saw")
        val to = linked("N2", "Paint")
        app.run {
            tap("Drill gear")
            tap("Select")
            tap("Hammer")
            tap("Pliers")
            tap("Move 2 items")
            see("Moving 2 items out of N1")

            // The box they are leaving is in view too. It must not count as a choice.
            hold(n1)
            assertIs<Screen.Scan>(app.current)
            hold(n1, n2)
            see("Paint")
            see("2 items moved out of N1")
            see("Hammer")
            assertEquals(setOf("Hammer", "Pliers"), names(to).toSet())
            assertEquals(listOf("Saw"), names(from))

            tap("Undo")
            see("Nothing listed yet")
            tap("Back")
            see("3 items")
        }
        assertEquals(setOf("Hammer", "Pliers", "Saw"), names(from).toSet())
    }

    @Test
    fun thePhonesBackButtonEndsSelectingAndAsksBeforeLosingTyping() {
        val box = app.box("N1", "Drill gear", null, "Hammer")
        app.run {
            tap("Drill gear")
            tap("Select")
            phoneBack()
            see("Select")
            assertEquals(Screen.Box(box), app.current)

            tap("Edit Drill gear")
            type("Name", "Drills")
            phoneBack()
            see("Leave without saving?")
            tap("Leave")
            phoneBack()
            assertEquals(Screen.Home, app.current)
        }
    }

    @Test
    fun itemsCanMoveIntoABoxThatDoesNotExistYet() {
        linked("N1", "Drill gear", "Hammer")
        app.run {
            tap("Drill gear")
            tap("Hammer")
            tap("Move to another box")
            hold(n2)
            type("Name", "Paint")
            tap("Make it and move 1 item")
            see("Paint")
            see("Hammer")
        }
        assertEquals(listOf(0, 1), runBlocking { app.inventory.boxes.first() }.sortedBy { it.code }.map { it.itemCount })
    }

    // Remove and restore

    @Test
    fun removedItemsGoToTheBinAndComeBack() {
        val box = app.box("N1", "Drill gear", null, "Hammer", "Saw")
        app.run {
            tap("Drill gear")
            tap("Hammer")
            tap("Remove this item")
            see("1 item removed")
            notSee("Hammer")
            tap("Undo")
            see("Hammer")

            tap("Select")
            tap("Saw")
            tap("Remove")
            notSee("Saw")
            tap("Back")
            tap("Bin, 1 item")
            tap("Restore Saw")
            see("The bin is empty.")
        }
        assertEquals(setOf("Hammer", "Saw"), names(box).toSet())
    }

    // Editing

    @Test
    fun anItemsDetailsCanBeFilledInLater() {
        val box = app.box("N1", "Drill gear", null, "Wood screw")
        app.run {
            tap("Drill gear")
            tap("Wood screw")
            tap("Edit Wood screw")
            repeat(2) { tap("One more") }
            type("Size", "10-32")
            tap("Save")
            see("10-32")
            see("Edited")
        }
        val item = runBlocking { app.inventory.itemsIn(box).first() }.single()
        assertEquals(3, item.quantity)
        assertEquals("10-32", item.sizeSpec)
        assertEquals(ItemAction.Edited, runBlocking { app.inventory.history(item.id).first() }.first().action)
    }

    @Test
    fun leavingAChangedFormAsksFirst() {
        app.box("N1", "Drill gear")
        app.run {
            tap("Drill gear")
            tap("Edit Drill gear")
            type("Name", "Drills")
            tap("Back")
            see("Leave without saving?")
            tap("Stay")
            tap("Save")
            see("Drills")
            tap("Edit Drills")
            tap("Back")
            see("Nothing listed yet")
        }
    }

    @Test
    fun tappingSaveTwiceLeavesOnlyTheForm() {
        val box = app.box("N1", "Drill gear", null, "Hammer")
        app.run {
            tap("Drill gear")
            tap("Hammer")
            tap("Edit Hammer")
            type("Name", "Claw hammer")
            onNode(hasText("Save")).performTouchInput { doubleClick() }
            see("Claw hammer")
            waitForIdle()
            assertIs<Screen.Item>(app.current)
            tap("Back")
            tap("Edit Drill gear")
            type("Name", "Tools")
            onNode(hasText("Save")).performTouchInput { doubleClick() }
            see("Tools")
            waitForIdle()
            assertEquals(Screen.Box(box), app.current)
        }
    }

    /** Two saves at once can finish in either order, so this tries many times. */
    @Test
    fun repeatedTapsMakeOrDeleteOneBoxWithoutComplaint() = app.run {
        see("Scan a box")
        val model = app.model
        fun tapThreeTimes(tap: () -> Job) = repeat(2) { late ->
            val saves = runOnUiThread { List(2 - late) { tap() } }
            waitUntil(timeoutMillis = 5_000) { saves.all { it.isCompleted } }
        }
        repeat(40) { number ->
            val form = Screen.NewBox("N$number", sticker = null)
            runOnUiThread { model.navigator.open(form) }
            tapThreeTimes { model.createBox(form, "", KeptIn.Nothing) }
            val box = assertIs<Screen.Box>(app.current)
            assertEquals(null, model.messages.currentSnackbarData?.visuals?.message)

            tapThreeTimes { model.deleteBox(BoxName(box.id, form.code, "")) }
            assertEquals(Screen.Home, app.current)
            waitUntil { model.messages.currentSnackbarData != null }
            assertEquals("Box N$number deleted", model.messages.currentSnackbarData?.visuals?.message)
            runOnUiThread { model.messages.currentSnackbarData?.dismiss() }
            waitUntil { model.messages.currentSnackbarData == null }
        }
    }

    @Test
    fun anUnusedBoxCanBeDeletedFromItsForm() {
        app.box("N1", "Drill gear")
        app.run {
            tap("Drill gear")
            tap("Edit Drill gear")
            tap("Delete this box")
            tap("Delete")
            see("Drill gear deleted")
            assertEquals(Screen.Home, app.current)
        }
    }

    // Photos

    @Test
    fun severalPhotosInARowGoToTheBoxInOrder() {
        val box = app.box("N1", "Drill gear")
        app.run {
            tap("Drill gear")
            tap("Add photos")
            repeat(2) {
                tap("Take a photo")
                see(count(it + 1, "photo") + " added")
            }
            tap("Choose photos")
            see("5 photos added")
            tap("Done")
            see("Photo 1 of 5")
        }
        assertEquals(listOf("1", "2", "3", "4", "5"), pictures(PhotoOwner.Box(box)))
    }

    @Test
    fun aPhotoTakenOnTheNewBoxFormIsKeptWithWhatWasTyped() = app.run {
        tap("Scan a box")
        hold(n1)
        type("Name", "Drill gear")
        tap("Add a photo")
        tap("Take a photo")
        see("1 photo added")
        tap("Done")
        see("Add more photos")
        tap("Make this box")
        see("Drill gear")
        see("Photo 1 of 1")
    }

    @Test
    fun aNewBoxWaitsForAPhotoThatIsStillBeingSaved() = app.run {
        tap("Type a code")
        type("Box code", "N1")
        tap("Open")
        tap("Add a photo")
        val storage = CompletableDeferred<Unit>()
        app.photoInput.slowStorage = storage
        tap("Take a photo")
        tap("Done")
        see("Add a photo")
        onNode(hasText("Make this box")).assertIsNotEnabled()
        storage.complete(Unit)
        see("Add more photos")
        tap("Make this box")
        see("Photo 1 of 1")
    }

    @Test
    fun abandoningANewBoxDeletesItsPhotos() = app.run {
        tap("Scan a box")
        hold(n1)
        tap("Add a photo")
        tap("Take a photo")
        see("1 photo added")
        tap("Done")
        see("Add more photos")
        val file = (app.current as Screen.NewBox).photos.single().fileName
        tap("Back")
        tap("Leave")
        assertEquals(Screen.Home, app.current)
        waitUntil(timeoutMillis = 5_000) { !FileSystem.SYSTEM.exists(app.photos.full(file)) }
    }

    @Test
    fun newItemsAreInSightEvenIfTheKeyboardOpensLate() = app.run {
        app.box("N1", "Drill gear")
        tap("Drill gear")
        tap("Add photos")
        tap("Take a photo")
        see("1 photo added")
        tap("Done")
        for ((index, name) in listOf("Hammer", "Drill", "Saw").withIndex()) {
            onNode(quickAdd).performTextInput(name)
            onNode(quickAdd).performImeAction()
            see(name)
            app.keyboard = 480.dp
            waitForIdle()
            onNode(hasText(name)).assertIsDisplayed()
            onNode(hasText(count(index + 1, "item"))).assertIsDisplayed()
        }
    }

    @Test
    fun theShutterWaitsForTheCamera() = app.run {
        app.photoInput.ready = false
        app.box("N1", "Drill gear")
        tap("Drill gear")
        tap("Add photos")
        see("Take a photo")
        onNode(hasText("Take a photo")).assertIsNotEnabled()
        app.photoInput.ready = true
        waitForIdle()
        onNode(hasText("Take a photo")).assertIsEnabled()
    }

    @Test
    fun aPhotoThatFailsIsReported() = app.run {
        app.photoInput.broken = true
        app.box("N1", "Drill gear")
        tap("Drill gear")
        tap("Add photos")
        tap("Take a photo")
        see("That photo couldn’t be saved. Try again.")
        app.photoInput.broken = false
        tap("Take a photo")
        see("1 photo added")
    }

    @Test
    fun aPhotoCanBecomeTheCoverOrBeDeleted() {
        val box = app.box("N1", "Drill gear")
        val files = runBlocking {
            List(2) { assertNotNull(app.photos.save(fakePhoto("$it"))) }.also {
                app.inventory.addPhotos(PhotoOwner.Box(box), it)
            }
        }
        app.run {
            tap("Drill gear")
            tap("Photo 1 of 2")
            assertIs<Screen.Photos>(app.current)
            tap("Use as the box’s cover")
            tap("Delete this photo")
            tap("Delete")
            see("Photo 1 of 1")
            tap("Delete this photo")
            tap("Delete")
            see("Nothing listed yet")
        }
        assertTrue(files.none { FileSystem.SYSTEM.exists(app.photos.full(it.fileName)) })
    }

    // Being stopped in the background

    @Test
    fun openPagesSurviveAndroidStoppingTheApp() {
        val move = Errand.Move(listOf("BCDF2345"), listOf(3), BoxName(1, "N1", ""))
        val pages = listOf(
            Screen.Home,
            Screen.Box(1),
            Screen.Item("BCDF2345"),
            Screen.Photos(PhotoOwner.Item("BCDF2345"), 4),
            Screen.Scan(move),
            Screen.Choose(Errand.PutInto(BoxName(2, null, "Shed"))),
            Screen.NewBox("N2", "1216", move, listOf(StoredPhoto("a.jpg", 1))),
            Screen.TakePhotos(owner = null),
        )
        val before = Navigator().apply { pages.drop(1).forEach(::open) }
        val saved = with(before.saver) { with(androidx.compose.runtime.saveable.SaverScope { true }) { save(before) } }
        val after = Navigator()
        after.saver.restore(assertNotNull(saved))
        assertEquals(pages, after.backStack.toList())
    }

    @Test
    fun pagesSavedByAnotherVersionOfTheAppOpenHomeInstead() {
        val old = """[{"type":"${Screen.Home::class.qualifiedName}"},{"type":"a.page.that.is.gone"}]"""
        val after = Navigator()
        after.saver.restore(old)
        assertEquals(listOf<Screen>(Screen.Home), after.backStack.toList())
    }

    private val quickAdd = hasSetTextAction() and hasText("Add an item")

    private fun linked(code: String, name: String, vararg items: String): Long {
        val sticker = if (code == "N1") TestStickers.n1 else TestStickers.n2
        return runBlocking {
            val id = assertNotNull(app.inventory.createBox(code, name, sticker = StickerReader.read(sticker.bytes)))
            items.forEach { app.inventory.addItem(id, it) }
            id
        }
    }

    private fun names(box: Long) = runBlocking { app.inventory.itemsIn(box).first() }.map { it.name }

    private fun pictures(owner: PhotoOwner) = runBlocking { app.inventory.photosOf(owner).first() }
        .map { photo -> FileSystem.SYSTEM.read(app.photos.full(photo.fileName)) { readUtf8() } }

    private fun ComposeUiTest.see(text: String) = with(app) { see(text) }
    private fun ComposeUiTest.phoneBack() = with(app) { phoneBack() }
    private fun ComposeUiTest.notSee(text: String) = with(app) { notSee(text) }
    private fun ComposeUiTest.tap(text: String) = with(app) { tap(text) }
    private fun ComposeUiTest.type(field: String, text: String) = with(app) { type(field, text) }
    private fun ComposeUiTest.hold(vararg codes: Pair<ByteArray, FramePoint>) = with(app) { hold(*codes) }
}
