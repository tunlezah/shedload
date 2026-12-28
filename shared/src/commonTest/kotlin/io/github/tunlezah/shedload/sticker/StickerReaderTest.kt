package io.github.tunlezah.shedload.sticker

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class StickerReaderTest {
    @Test
    fun readsIdAndPrintedCodeFromRealStickers() {
        for (sticker in listOf(TestStickers.n1, TestStickers.n2)) {
            val read = assertIs<ScannedCode.Inabox>(StickerReader.read(sticker.bytes))
            assertEquals(sticker.id, read.id.hex)
            assertEquals(sticker.code, read.printedCode)
        }
    }

    @Test
    fun keepsTheRawPayloadUnchanged() {
        val read = StickerReader.read(TestStickers.n1.bytes)
        assertEquals(TestStickers.n1.bytes.toHexString(), read.payload.hex())
    }

    @Test
    fun sameStickerAlwaysGivesAnEqualResult() {
        assertEquals(StickerReader.read(TestStickers.n1.bytes), StickerReader.read(TestStickers.n1.bytes))
        assertNotEquals(StickerReader.read(TestStickers.n1.bytes), StickerReader.read(TestStickers.n2.bytes))
    }

    @Test
    fun aChangedLayoutIsNotAnInaboxSticker() {
        val n1 = TestStickers.n1.bytes
        val broken = mapOf(
            "one byte short" to n1.copyOf(n1.size - 1),
            "one byte long" to n1 + 0,
            "empty" to byteArrayOf(),
            "outer length" to n1.changed(1, 0x17),
            "ID length" to n1.changed(3, 0x0f),
            "code tag" to n1.changed(20, 0x1a),
            "code length" to n1.changed(21, 0x06),
            "rest tag" to n1.changed(24, 0x22),
            "rest length" to n1.changed(25, 0x3f),
            "unprintable code" to n1.changed(22, 0x00),
            "code outside ASCII" to n1.changed(22, 0xce),
        )
        for ((why, bytes) in broken) {
            assertIs<ScannedCode.Other>(StickerReader.read(bytes), why)
        }
    }

    @Test
    fun otherCodesUseTheSha256OfTheirRawBytes() {
        // FIPS 180-2 test vector.
        val read = assertIs<ScannedCode.Other>(StickerReader.read("abc".encodeToByteArray()))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", read.id.hex)
        assertFalse(read.isWebAddress)
    }

    @Test
    fun otherCodesHashBytesThatAreNotValidText() {
        // Both turn into the same replacement characters if anything decodes them as UTF-8.
        val a = StickerReader.read(byteArrayOf(0xff.toByte(), 0xfe.toByte()))
        val b = StickerReader.read(byteArrayOf(0xfe.toByte(), 0xff.toByte()))
        assertNotEquals(a.id, b.id)
    }

    @Test
    fun spotsWebAddresses() {
        val addresses = listOf(
            "https://example.com/how-to",
            "http://example.com",
            "HTTPS://EXAMPLE.COM/HOWTO",
            "  https://example.com\n",
            "www.example.com",
            "example.com/video",
            "intent://scan/#Intent;end",
        )
        for (address in addresses) {
            assertTrue(readOther(address).isWebAddress, address)
        }
    }

    @Test
    fun doesNotCallOtherTextAWebAddress() {
        for (text in listOf("BOX-0042", "N1", "", "Left wall, shelf 2", "1/4 in. bolts", "3.5/4", "see https rules")) {
            assertFalse(readOther(text).isWebAddress, text)
        }
        assertFalse(StickerReader.read(TestStickers.n1.bytes) is ScannedCode.Other)
    }

    private fun readOther(text: String) =
        assertIs<ScannedCode.Other>(StickerReader.read(text.encodeToByteArray()), text)

    private fun ByteArray.changed(index: Int, value: Int) = copyOf().also { it[index] = value.toByte() }
}
