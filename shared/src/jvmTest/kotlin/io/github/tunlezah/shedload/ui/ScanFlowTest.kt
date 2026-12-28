package io.github.tunlezah.shedload.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import io.github.tunlezah.shedload.Screen
import io.github.tunlezah.shedload.ShedloadApp
import io.github.tunlezah.shedload.ShedloadModel
import io.github.tunlezah.shedload.platform.CameraStatus
import io.github.tunlezah.shedload.platform.Platform
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.sticker.TestStickers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalTestApi::class)
class ScanFlowTest {
    private val n1 = TestStickers.n1.bytes to FramePoint(300f, 300f)
    private val n2 = TestStickers.n2.bytes to FramePoint(700f, 300f)
    private val webAddress = "https://example.com/how-to".encodeToByteArray() to FramePoint(500f, 500f)

    private val clock = TestTimeSource()
    private val camera = FakeCamera()
    private val model = ShedloadModel(clock)
    private var buzzes = 0

    @Test
    fun aLoneStickerOpensWithNoTapAndVibratesOnce() = app {
        startScanning()
        hold(n1)
        onNodeWithText("1bb8 f1e0 2112 5341 9fff 7db2 ee71 68fe").assertIsDisplayed()
        assertEquals(1, buzzes)
    }

    @Test
    fun withTwoStickersTheOneTappedInThePictureOpens() = app {
        startScanning()
        hold(n1, n2)
        onNodeWithText("More than one sticker. Tap the one you want.").assertIsDisplayed()
        assertEquals(0, buzzes)

        // The 1000-pixel square picture fills the view from the top of the screen, cropped evenly.
        val view = camera.sizes.last()
        val scale = maxOf(view.width, view.height) / 1000f
        val n2OnScreen = Offset(
            x = view.width / 2 + (700 - 500) * scale,
            y = view.height / 2 + (300 - 500) * scale,
        )
        onNode(isRoot()).performTouchInput { click(n2OnScreen) }
        waitForIdle()
        onNodeWithText("d61f a508 2ecd d24c ae25 b50e 417b f451").assertIsDisplayed()
    }

    @Test
    fun withTwoStickersTheListWorksTooForScreenReaders() = app {
        startScanning()
        hold(n1, n2)
        onNodeWithContentDescription("Open N2").performClick()
        waitForIdle()
        assertEquals("N2", openReading())
    }

    @Test
    fun aWebAddressIsNeverOpenedButCanStillBeUsed() = app {
        startScanning()
        hold(webAddress)
        onNodeWithText("This isn’t a box sticker").assertIsDisplayed()
        onNode(hasSetTextAction()).performTextInput("q7")
        onNodeWithText("Use it").performClick()
        waitForIdle()
        assertEquals("Q7", openReading())

        // The next scan of the same code goes straight to it.
        onNodeWithText("Scan another").performClick()
        waitForIdle()
        hold()
        clock += 2_000.milliseconds
        hold()
        hold(webAddress)
        assertEquals("Q7", openReading())
    }

    @Test
    fun turningDownAnUnknownCodeGoesBackToScanningWithoutAskingAgain() = app {
        startScanning()
        hold(webAddress)
        onNodeWithText("Keep scanning").performClick()
        waitForIdle()
        hold(webAddress)
        assertEquals(Screen.Scan, model.backStack.last())
        assertEquals(null, model.unknownCode)
    }

    @Test
    fun scanAnotherDoesNotReopenTheStickerStillInView() = app {
        startScanning()
        hold(n1)
        onNodeWithText("Scan another").performClick()
        waitForIdle()
        hold(n1)
        assertEquals(Screen.Scan, model.backStack.last())
        onNodeWithText("Still in view. Tap to open it again.").assertIsDisplayed()
        hold(n2)
        hold(n2)
        hold(n2)
        assertEquals("N2", openReading())
    }

    @Test
    fun backFromAStickerGoesHomeNotToTheCamera() = app {
        startScanning()
        hold(n1)
        onNodeWithContentDescription("Back").performClick()
        waitForIdle()
        assertEquals(Screen.Home, model.backStack.last())
        onNodeWithText("Sticker ID 1bb8f1e0…").assertIsDisplayed()
    }

    @Test
    fun typingTheCodeIsAlwaysOffered() {
        for (status in CameraStatus.entries) {
            camera.status = status
            app {
                onNodeWithText("Scan").performClick()
                waitForIdle()
                onNodeWithText("Type the code instead").performClick()
                onNode(hasSetTextAction()).performTextInput("n2")
                onNodeWithText("Open").performClick()
                waitForIdle()
                assertEquals("N2", openReading())
                while (model.backStack.size > 1) model.back()
            }
        }
    }

    @Test
    fun asksForTheCameraOnceAndTheButtonAsksAgain() {
        camera.status = CameraStatus.NotAllowed
        app {
            onNodeWithText("Scan").performClick()
            waitForIdle()
            assertEquals(1, camera.timesAsked)
            assertTrue(!camera.isOpen)
            onNodeWithText("Allow the camera").performClick()
            waitForIdle()
            assertTrue(camera.isOpen)
        }
    }

    @Test
    fun theTorchButtonTurnsTheTorchOn() = app {
        startScanning()
        onNodeWithContentDescription("Torch").performClick()
        waitForIdle()
        assertTrue(camera.torchOn)
    }

    @Test
    fun thePictureNeverChangesSizeWhileScanning() {
        for ((phone, fontScale) in listOf(portrait to 1f, portrait to 1.5f, portrait to 2f, landscape to 1f)) {
            val before = camera.sizes.size
            app(phone, fontScale) {
                startScanning()
                hold()
                hold(n1, n2)
                onNodeWithContentDescription("Open N2").performClick()
                waitForIdle()
                onNodeWithText("Scan another").performClick()
                waitForIdle()
                hold(n2)
                onNodeWithText("Still in view. Tap to open it again.").assertIsDisplayed()
                hold()
                while (model.backStack.size > 1) model.back()
            }
            val seen = camera.sizes.drop(before)
            assertEquals(1, seen.distinct().size, "on $phone at text size $fontScale the picture was $seen")
        }
    }

    private fun app(
        phone: Size = portrait,
        fontScale: Float = 1f,
        test: ComposeUiTest.() -> Unit,
    ) = runSkikoComposeUiTest(phone, Density(PHONE_DENSITY, fontScale)) {
        setContent { ShedloadApp(Platform(camera) { buzzes++ }, model) }
        test()
    }

    private fun ComposeUiTest.startScanning() {
        onNodeWithText("Scan").performClick()
        waitForIdle()
    }

    /** Points the camera at [codes] for a third of a second. */
    private fun ComposeUiTest.hold(vararg codes: Pair<ByteArray, FramePoint>) {
        repeat(10) {
            runOnUiThread { camera.show(*codes) }
            clock += 33.milliseconds
        }
        waitForIdle()
    }

    private fun openReading() = assertIs<Screen.Sticker>(model.backStack.last()).reading.printedCode

    private companion object {
        // A Motorola Edge 60 Fusion, roughly.
        const val PHONE_DENSITY = 2.75f
        val portrait = Size(1220f, 2712f)
        val landscape = Size(2712f, 1220f)
    }
}
