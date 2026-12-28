package io.github.tunlezah.shedload.sticker

import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Checks every sticker in `sticker-test-data.csv`, the stage 1 gate. Skipped, not passed, until
 * that file is in `shared/src/jvmTest/resources`.
 *
 * Cells are recognised by their shape, so column names and order don't matter: the payload is 180
 * hex digits, the sticker ID is 32 and the printed code is 2 characters.
 */
class AllStickersTest {
    @Test
    fun all34StickersGiveTheRightIdAndCode() {
        val csv = javaClass.getResource("/sticker-test-data.csv")
        assumeTrue("sticker-test-data.csv is missing, so the 34-sticker check did not run", csv != null)

        val rows = csv!!.readText().lines()
            .map { line -> line.split(',').map { it.trim().trim('"', '\uFEFF') } }
            .filter { cells -> cells.any { it.isHex(180) } }
        assertEquals(34, rows.size, "rows with a payload")

        val read = rows.map { cells ->
            val payload = cells.single { it.isHex(180) }
            val sticker = assertIs<ScannedCode.Inabox>(StickerReader.read(payload.hexToByteArray()), payload)
            assertEquals(cells.single { it.isHex(32) }.lowercase(), sticker.id.hex)
            assertEquals(cells.single { it.length == 2 && !it.all(Char::isDigit) }, sticker.printedCode)
            sticker
        }
        assertEquals(34, read.distinctBy { it.id }.size, "different sticker IDs")
        assertEquals(34, read.distinctBy { it.printedCode }.size, "different printed codes")
    }

    private fun String.isHex(length: Int) =
        this.length == length && all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
}
