package io.github.tunlezah.shedload.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performTouchInput
import io.github.tunlezah.shedload.Screen
import io.github.tunlezah.shedload.platform.CameraStatus
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.sticker.TestStickers
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ScanFlowTest {
    private val n1 = TestStickers.n1.bytes to FramePoint(300f, 300f)
    private val n2 = TestStickers.n2.bytes to FramePoint(700f, 300f)
    private val otherN1 = TestStickers.n1.bytes.copyOf().also { it[4] = 0 } to FramePoint(500f, 500f)
    private val webAddress = "https://example.com/how-to".encodeToByteArray() to FramePoint(500f, 500f)
    private val app = WholeApp()

    @AfterTest
    fun close() = app.close()

    @Test
    fun aKnownStickerOpensItsBoxWithNoTapAndVibratesOnce() = scanning {
        app.box("N1", "Drill gear")
        hold(n1)
        see("Drill gear")
        assertEquals(1, app.buzzes)
    }

    @Test
    fun aNewStickerOpensAFormWithItsCodeFilledIn() = scanning {
        hold(n1)
        see("New box")
        see("Code N1")
        type("Name", "Drill gear")
        tap("Kept in")
        type("Find or name a place", "Left wall, shelf 2")
        tap("Make a new place, “Left wall, shelf 2”")
        see("Left wall, shelf 2, a new place")
        tap("Make this box")
        see("Drill gear")
        see("In Left wall, shelf 2")

        tap("Scan another box")
        lookAway()
        hold(n1)
        see("Nothing listed yet")
        assertIs<Screen.Box>(app.current)
    }

    @Test
    fun withTwoStickersTheOneTappedInThePictureOpens() = scanning {
        app.box("N1", "Drill gear")
        app.box("N2", "Paint")
        hold(n1, n2)
        see("More than one sticker. Tap the one you want.")
        assertEquals(0, app.buzzes)

        // The 1000-pixel square picture fills the view from the top of the screen, cropped evenly.
        val view = app.camera.sizes.last()
        val scale = maxOf(view.width, view.height) / 1000f
        val n2OnScreen = Offset(
            x = view.width / 2 + (700 - 500) * scale,
            y = view.height / 2 + (300 - 500) * scale,
        )
        onNode(isRoot()).performTouchInput { click(n2OnScreen) }
        see("Paint")
    }

    @Test
    fun withTwoStickersTheListWorksTooForScreenReaders() = scanning {
        app.box("N2", "Paint")
        hold(n1, n2)
        tap("Open N2")
        see("Paint")
    }

    @Test
    fun aWebAddressIsNeverOpenedButCanStillBeUsed() = scanning {
        hold(webAddress)
        see("This isn’t a box sticker")
        type("Box code", "q7")
        tap("Use it")
        see("Code Q7")
        tap("Make this box")
        see("Box Q7")

        // The next scan of the same code goes straight to it.
        tap("Scan another box")
        lookAway()
        hold(webAddress)
        see("Box Q7")
    }

    @Test
    fun turningDownAnUnknownCodeGoesBackToScanningWithoutAskingAgain() = scanning {
        hold(webAddress)
        tap("Keep scanning")
        hold(webAddress)
        assertIs<Screen.Scan>(app.current)
        assertNull(app.model.question)
    }

    @Test
    fun aSecondPacksStickerIsExplainedNotOpened() = scanning {
        app.box("N1", "Drill gear")
        hold(n1)
        see("Drill gear")
        tap("Scan another box")
        hold(otherN1)
        hold(otherN1)
        hold(otherN1)
        see("Another sticker is already N1")
        tap("Open box N1")
        see("Drill gear")
    }

    @Test
    fun scanningAgainDoesNotReopenTheStickerStillInView() = scanning {
        app.box("N1", "Drill gear")
        app.box("N2", "Paint")
        hold(n1)
        tap("Scan another box")
        hold(n1)
        see("Still in view. Tap to open it again.")
        assertIs<Screen.Scan>(app.current)
        hold(n2)
        hold(n2)
        hold(n2)
        see("Paint")
    }

    @Test
    fun backFromAScannedBoxGoesHomeNotToTheCamera() = scanning {
        app.box("N1", "Drill gear")
        hold(n1)
        see("Drill gear")
        tap("Back")
        assertEquals(Screen.Home, app.current)
        see("Drill gear")
    }

    @Test
    fun typingTheCodeIsAlwaysOffered() {
        app.box("N2", "Paint")
        for (status in CameraStatus.entries) {
            app.camera.status = status
            scanning {
                tap("Type the code instead")
                type("Box code", "n2")
                tap("Open")
                see("Paint")
            }
        }
    }

    @Test
    fun asksForTheCameraOnceAndTheButtonAsksAgain() {
        app.camera.status = CameraStatus.NotAllowed
        scanning {
            assertEquals(1, app.camera.timesAsked)
            assertTrue(!app.camera.isOpen)
            tap("Allow the camera")
            assertTrue(app.camera.isOpen)
        }
    }

    @Test
    fun theTorchButtonTurnsTheTorchOn() = scanning {
        tap("Torch")
        assertTrue(app.camera.torchOn)
    }

    @Test
    fun thePictureNeverChangesSizeWhileScanning() {
        app.box("N1", "Drill gear")
        app.box("N2", "Paint")
        val phones = with(WholeApp) { listOf(portrait to 1f, portrait to 1.5f, portrait to 2f, landscape to 1f) }
        for ((phone, fontScale) in phones) {
            val before = app.camera.sizes.size
            app.run(phone, fontScale) {
                tap("Scan a box")
                hold()
                hold(n1, n2)
                tap("Open N2")
                tap("Scan another box")
                hold(n2)
                see("Still in view. Tap to open it again.")
                hold()
            }
            val seen = app.camera.sizes.drop(before)
            assertEquals(1, seen.distinct().size, "on $phone at text size $fontScale the picture was $seen")
        }
    }

    private fun ComposeUiTest.see(text: String) = with(app) { see(text) }
    private fun ComposeUiTest.tap(text: String) = with(app) { tap(text) }
    private fun ComposeUiTest.type(field: String, text: String) = with(app) { type(field, text) }
    private fun ComposeUiTest.hold(vararg codes: Pair<ByteArray, FramePoint>) = with(app) { hold(*codes) }
    private fun ComposeUiTest.lookAway() = with(app) { lookAway() }

    private fun scanning(test: ComposeUiTest.() -> Unit) = app.run {
        tap("Scan a box")
        test()
    }
}
