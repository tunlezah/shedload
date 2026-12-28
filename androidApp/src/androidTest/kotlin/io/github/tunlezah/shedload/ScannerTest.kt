package io.github.tunlezah.shedload

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tunlezah.shedload.platform.ZxingCodeReader
import io.github.tunlezah.shedload.scan.centre
import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.sticker.StickerReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real sticker payloads, drawn as QR images, through Android's scanner and the shared reader. */
@RunWith(AndroidJUnit4::class)
class ScannerTest {
    @Test
    fun readsOneSticker() {
        assertEquals(mapOf("N1" to "1bb8f1e0211253419fff7db2ee7168fe"), read("n1.png").mapValues { it.value.id })
    }

    @Test
    fun readsTwoStickersAtOnceWithOneUpsideDown() {
        val read = read("n1-and-upside-down-n2.png")
        assertEquals("1bb8f1e0211253419fff7db2ee7168fe", read.getValue("N1").id)
        assertEquals("d61fa5082ecdd24cae25b50e417bf451", read.getValue("N2").id)
        assertEquals(2, read.size)

        // Where the picture shows them: N1 top left, N2 bottom right.
        assertTrue(read.getValue("N1").run { x in 195f..215f && y in 175f..195f })
        assertTrue(read.getValue("N2").run { x in 635f..655f && y in 405f..425f })
    }

    private class Found(val id: String, val x: Float, val y: Float)

    private fun read(picture: String): Map<String, Found> {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val bitmap = assets.open(picture).use(BitmapFactory::decodeStream)
        return ZxingCodeReader().read(bitmap).codes.associate {
            val sticker = StickerReader.read(it.bytes) as ScannedCode.Inabox
            val centre = it.corners.centre()
            sticker.printedCode to Found(sticker.id.hex, centre.x, centre.y)
        }
    }
}
