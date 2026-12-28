package io.github.tunlezah.shedload.sticker

import okio.ByteString
import okio.ByteString.Companion.toByteString

/** Identifies a physical sticker for good. Lower-case hex: 32 digits for Inabox, 64 for others. */
data class StickerId(val hex: String)

/** A QR code turned into something the app can link to a box. */
sealed interface ScannedCode {
    val id: StickerId

    /** Exactly what the QR code holds. Kept so IDs can be worked out again if the rules change. */
    val payload: ByteString

    data class Inabox(
        override val id: StickerId,
        val printedCode: String,
        override val payload: ByteString,
    ) : ScannedCode

    /** Any other layout. The person has to supply the printed code. */
    data class Other(
        override val id: StickerId,
        val isWebAddress: Boolean,
        override val payload: ByteString,
    ) : ScannedCode
}

/**
 * Turns the raw bytes of a QR code into a [ScannedCode]. Sticker payloads are not valid text, so
 * nothing here, or before here, may convert a whole payload to a String.
 *
 * An Inabox payload is always 90 bytes:
 * ```
 * 12 16 0a 10  <sticker ID: 16>  12 02  <printed code: 2>  1a 40  <not used: 64>
 * ```
 * The match is exact on purpose. A near miss may be a newer sticker whose layout nobody has
 * checked, and guessing at it would give a box an ID that a later version would not reproduce.
 */
object StickerReader {
    private const val INABOX_SIZE = 90
    private val beforeId = byteArrayOf(0x12, 0x16, 0x0a, 0x10)
    private val beforeCode = byteArrayOf(0x12, 0x02)
    private val beforeRest = byteArrayOf(0x1a, 0x40)
    private const val ID_START = 4
    private const val CODE_TAG = 20
    private const val CODE_START = 22
    private const val REST_TAG = 24

    fun read(raw: ByteArray): ScannedCode {
        val payload = raw.toByteString()
        return readInabox(payload)
            ?: ScannedCode.Other(StickerId(payload.sha256().hex()), holdsWebAddress(payload), payload)
    }

    private fun readInabox(payload: ByteString): ScannedCode.Inabox? {
        val matches = payload.size == INABOX_SIZE &&
            payload.rangeEquals(0, beforeId, 0, beforeId.size) &&
            payload.rangeEquals(CODE_TAG, beforeCode, 0, beforeCode.size) &&
            payload.rangeEquals(REST_TAG, beforeRest, 0, beforeRest.size)
        if (!matches) return null

        val code = payload.substring(CODE_START, REST_TAG).utf8()
        if (!code.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }) return null
        return ScannedCode.Inabox(StickerId(payload.substring(ID_START, CODE_TAG).hex()), code, payload)
    }

    // Any scheme, "www.", or a bare domain followed by a path.
    private val webAddress =
        Regex("""([a-z][a-z0-9+.-]*://|www\.|([a-z0-9-]+\.)+[a-z]{2,}/)\S*""", RegexOption.IGNORE_CASE)

    private fun holdsWebAddress(payload: ByteString): Boolean {
        val isAscii = (0 until payload.size).all { payload[it] >= 0 }
        return isAscii && webAddress.matches(payload.utf8().trim())
    }
}
