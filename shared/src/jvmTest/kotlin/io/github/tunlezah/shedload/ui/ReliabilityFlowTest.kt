package io.github.tunlezah.shedload.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import io.github.tunlezah.shedload.Screen
import io.github.tunlezah.shedload.data.KeptIn
import io.github.tunlezah.shedload.data.PhotoOwner
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.sticker.StickerReader
import io.github.tunlezah.shedload.sticker.TestStickers
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem

/** What a person sees and keeps when something goes wrong, or is done at an awkward moment. */
@OptIn(ExperimentalTestApi::class)
class ReliabilityFlowTest {
    private val n1 = TestStickers.n1.bytes to FramePoint(500f, 500f)
    private val app = WholeApp()

    @AfterTest
    fun close() = app.close()

    @Test
    fun aBoxFormThatCouldNotBeSavedSaysSoAndKeepsWhatWasTyped() {
        app.box("N1", "Drill gear")
        app.run {
            tap("Drill gear")
            tap("Edit Drill gear")
            type("Name", "Drills")
            app.failToSave("box")
            tap("Save")
            see(NOT_SAVED)
            see("Drills")
        }
    }

    @Test
    fun aNewBoxThatCouldNotBeSavedSaysSoAndKeepsWhatWasTyped() = app.run {
        tap("Add a place")
        type("Name", "Shed")
        app.failToSave("box")
        tap("Make this place")
        see(NOT_SAVED)
        see("Shed")
    }

    @Test
    fun anItemFormThatCouldNotBeSavedSaysSoAndKeepsWhatWasTyped() {
        app.box("N1", "Drill gear", null, "Hammer")
        app.run {
            tap("Drill gear")
            tap("Hammer")
            tap("Edit Hammer")
            type("Name", "Claw hammer")
            app.failToSave("item")
            tap("Save")
            see(NOT_SAVED)
            see("Claw hammer")
        }
    }

    @Test
    fun oneBadPhotoIsReportedEvenIfTheNextOnesAreFine() {
        val box = app.box("N1", "Drill gear")
        app.photoInput.damaged = setOf(1)
        app.run {
            tap("Drill gear")
            tap("Add photos")
            tap("Choose photos")
            see("2 photos added, but 1 couldn’t be saved")
        }
        assertEquals(2, photos(box).size)
    }

    @Test
    fun aPhotoThatFailsInAnUnexpectedWayDoesNotTakeTheOthersWithIt() {
        val box = app.box("N1", "Drill gear")
        app.photoInput.crashing = setOf(1)
        app.run {
            tap("Drill gear")
            tap("Add photos")
            tap("Choose photos")
            see("2 photos added, but 1 couldn’t be saved")
        }
        assertEquals(2, photos(box).size)
    }

    @Test
    fun goingBackWhileAPhotoIsBeingTakenStillKeepsIt() {
        val box = app.box("N1", "Drill gear")
        app.run {
            tap("Drill gear")
            tap("Add photos")
            app.photoInput.slowShutter = true
            tap("Take a photo")
            phoneBack()
            assertIs<Screen.TakePhotos>(app.current)
            app.photoInput.slowShutter = false
            waitUntil { app.current == Screen.Box(box) }
            see("Photo 1 of 1")
        }
    }

    @Test
    fun aSecondBackLeavesACameraThatNeverAnswers() {
        val box = app.box("N1", "Drill gear")
        app.run {
            tap("Drill gear")
            tap("Add photos")
            app.photoInput.slowShutter = true
            tap("Take a photo")
            phoneBack()
            phoneBack()
            assertEquals(Screen.Box(box), app.current)
        }
    }

    @Test
    fun leavingTheFormWhileTheBoxIsBeingMadeKeepsItsPhotos() = app.run {
        tap("Scan a box")
        hold(n1)
        tap("Add a photo")
        tap("Take a photo")
        see("1 photo added")
        tap("Done")
        see("Add more photos")
        val form = assertIs<Screen.NewBox>(app.current)
        val making = runOnUiThread {
            app.model.createBox(form, "Drill gear", KeptIn.Nothing).also { app.model.abandon(form) }
        }
        waitUntil { making.isCompleted }
        val box = runBlocking { app.inventory.boxes.first() }.single()
        // Time for anything that would delete it.
        Thread.sleep(300)
        assertTrue(photos(box.id).all { FileSystem.SYSTEM.exists(app.photos.full(it.fileName)) })
    }

    @Test
    fun aBoxThirtyDeepOpensScansAndIsFound() {
        var inner = app.box(null, "Place 0")
        for (depth in 1..29) inner = app.box(null, "Place $depth", inner)
        runBlocking {
            app.inventory.createBox("N1", "Drill gear", KeptIn.Box(inner), sticker = StickerReader.read(TestStickers.n1.bytes))
                .let { app.inventory.addItem(it!!, "Hammer") }
        }
        val path = (29 downTo 0).joinToString(" in ", prefix = "In ") { "Place $it" }
        app.run {
            tap("Scan a box")
            hold(n1)
            see(path)
            tap("Hammer")
            see(path)
            tap("Edit Hammer")
            tap("Back")
            tap("Back")
            tap("Edit Drill gear")
            tap("Back")
            tap("Back")
            tap("Find an item")
            see("Find an item")
        }
    }

    private fun photos(box: Long) = runBlocking { app.inventory.photosOf(PhotoOwner.Box(box)).first() }

    private fun ComposeUiTest.see(text: String) = with(app) { see(text) }
    private fun ComposeUiTest.tap(text: String) = with(app) { tap(text) }
    private fun ComposeUiTest.type(field: String, text: String) = with(app) { type(field, text) }
    private fun ComposeUiTest.phoneBack() = with(app) { phoneBack() }
    private fun ComposeUiTest.hold(vararg codes: Pair<ByteArray, FramePoint>) = with(app) { hold(*codes) }

    private companion object {
        const val NOT_SAVED = "That couldn’t be saved. Check that the phone has free space."
    }
}
