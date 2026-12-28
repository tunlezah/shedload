package io.github.tunlezah.shedload.scan

import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.sticker.StickerId
import io.github.tunlezah.shedload.sticker.StickerReader

class Outline(val code: ScannedCode, val corners: List<FramePoint>)

/**
 * @property outlines what to draw over the camera picture
 * @property choices what a tap can open, in a steady order. Empty while nothing needs a tap.
 * @property open the one code in view, once it is clear that it is the only one
 */
data class ScanDecision(
    val outlines: List<Outline>,
    val choices: List<ScannedCode>,
    val open: ScannedCode?,
) {
    companion object {
        val Nothing = ScanDecision(emptyList(), emptyList(), null)
    }
}

/**
 * Decides, frame by frame, whether to open a sticker or wait for a tap.
 *
 * Stickers come and go between frames as focus and glare change. So a lone sticker has to stay
 * alone for a moment before it opens, and one that was just in view still counts as in view.
 * Without both, pointing at two boxes would sometimes open whichever was read first.
 */
class ScanDecider {
    private class Seen(val code: ScannedCode, val since: Long) {
        var last = since
        var corners = emptyList<List<FramePoint>>()
    }

    private val seen = mutableMapOf<StickerId, Seen>()
    private var held: StickerId? = null
    private var heldLastSeen: Long? = null

    /**
     * Call when the camera opens. The sticker in [holding] won't open by itself until it has left
     * the view, so leaving a box page while still pointing at the box doesn't reopen it.
     */
    fun start(holding: StickerId?) {
        seen.clear()
        held = holding
        heldLastSeen = null
    }

    /**
     * [now] is in milliseconds from any fixed point, and never goes backwards. Stickers that
     * [ignore] picks out count as not there at all.
     */
    fun onFrame(frame: ScanFrame, now: Long, ignore: (StickerId) -> Boolean = { false }): ScanDecision {
        val inFrame = frame.codes
            .groupBy({ StickerReader.read(it.bytes) }, { it.corners })
            .filterKeys { !ignore(it.id) }
        for ((code, corners) in inFrame) {
            val entry = seen.getOrPut(code.id) { Seen(code, since = now) }
            entry.last = now
            entry.corners = corners
        }
        seen.values.removeAll { now - it.last > REMEMBER_MS }
        releaseHeld(now)

        val only = seen.values.singleOrNull()
        val open = only?.takeIf { it.last == now && now - it.since >= SETTLE_MS && it.code.id != held }
        val needsTap = seen.size > 1 || only?.code?.id == held
        return ScanDecision(
            outlines = seen.values
                .filter { now - it.last <= OUTLINE_MS }
                .flatMap { entry -> entry.corners.map { Outline(entry.code, it) } },
            choices = if (needsTap) seen.values.map { it.code }.sortedWith(steadyOrder) else emptyList(),
            open = open?.code,
        )
    }

    private fun releaseHeld(now: Long) {
        val id = held ?: return
        val last = heldLastSeen
        if (last == null || seen[id]?.last == now) {
            heldLastSeen = now
        } else if (now - last > RELEASE_MS) {
            held = null
        }
    }

    private companion object {
        /** Part of the 300 ms budget from a clear view to an open box. */
        const val SETTLE_MS = 120L
        const val OUTLINE_MS = 200L
        const val REMEMBER_MS = 600L
        const val RELEASE_MS = 1_000L

        val steadyOrder = compareBy<ScannedCode>({ (it as? ScannedCode.Inabox)?.printedCode ?: "~" }, { it.id.hex })
    }
}
