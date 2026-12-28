package io.github.tunlezah.shedload.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import io.github.tunlezah.shedload.Reading
import io.github.tunlezah.shedload.platform.CameraStatus
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.scan.ScanDecider
import io.github.tunlezah.shedload.scan.ScanDecision
import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.sticker.StickerReader
import io.github.tunlezah.shedload.sticker.TestStickers
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/** Draws every screen to `shared/build/screens`, to look at. A crash or a blank picture fails. */
class ScreenPictures {
    private val n1 = StickerReader.read(TestStickers.n1.bytes) as ScannedCode.Inabox
    private val n2 = StickerReader.read(TestStickers.n2.bytes) as ScannedCode.Inabox
    private val readings = listOf(Reading("N1", n1), Reading("N2", n2), Reading("N7", null))

    @Test
    fun drawEveryScreen() {
        for ((theme, dark) in listOf("light" to false, "dark" to true)) {
            for ((size, fontScale) in listOf("" to 1f, "-text200" to 2f)) {
                draw("home-$theme$size", dark, fontScale) { HomeScreen(readings, {}, {}, {}) }
                draw("home-empty-$theme$size", dark, fontScale) { HomeScreen(emptyList(), {}, {}, {}) }
                draw("sticker-$theme$size", dark, fontScale) { StickerScreen(readings[0], {}, {}) }
                draw("scan-two-$theme$size", dark, fontScale) { Scan(CameraStatus.Allowed, twoStickers()) }
                draw("scan-sideways-$theme$size", dark, fontScale, sideways = true) { Scan(CameraStatus.Allowed, twoStickers()) }
                draw("scan-not-allowed-$theme$size", dark, fontScale) { Scan(CameraStatus.NotAllowed, ScanDecision.Nothing) }
            }
        }
    }

    private val positions = arrayOf(
        TestStickers.n1.bytes to FramePoint(400f, 350f),
        TestStickers.n2.bytes to FramePoint(620f, 600f),
    )

    private fun twoStickers(): ScanDecision {
        val camera = FakeCamera()
        return ScanDecider().onFrame(camera.frame(*positions), 0)
    }

    @Composable
    private fun Scan(status: CameraStatus, decision: ScanDecision) {
        val camera = remember { FakeCamera(status) }
        ScanScreen(
            camera, decision, null, { (it as? ScannedCode.Inabox)?.printedCode }, {}, {}, {}, {}, {}, {},
        )
        // The camera opens a frame after the screen does.
        LaunchedEffect(camera) {
            while (status == CameraStatus.Allowed) withFrameNanos { if (camera.isOpen) camera.show(*positions) }
        }
    }

    private fun draw(
        name: String,
        dark: Boolean,
        fontScale: Float,
        sideways: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        val (width, height) = if (sideways) 2400 to 1080 else 1080 to 2400
        val scene = ImageComposeScene(width, height, Density(2.625f, fontScale)) { ShedloadTheme(dark, content) }
        try {
            // Lets animations settle. Each frame is 10 MB outside the Java heap, so close it at once.
            for (frame in 0 until 40) scene.render(frame * 16_000_000L).close()
            val png = scene.render(40 * 16_000_000L).use { checkNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes }
            assertTrue(png.size > 5_000, "$name looks blank")
            File("build/screens").apply { mkdirs() }.resolve("$name.png").writeBytes(png)
        } finally {
            scene.close()
        }
    }
}
