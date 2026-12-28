package io.github.tunlezah.shedload.scan

import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.sticker.TestStickers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScanDeciderTest {
    private val n1 = TestStickers.n1.bytes
    private val n2 = TestStickers.n2.bytes
    private val decider = ScanDecider()

    @Test
    fun oneStickerOpensByItselfWithinTheSpeedTarget() {
        assertNull(show(0, n1).open, "a single frame is not enough: a second sticker may be about to appear")
        val opened = framesUntilOpen(from = 33, n1)
        assertEquals("N1", opened.code)
        assertTrue(opened.at <= 200, "took ${opened.at} ms of the 300 ms allowed for the whole scan")
    }

    @Test
    fun twoStickersAreOutlinedAndNeverOpenByThemselves() {
        for (at in 0L..5_000L step 33) {
            val decision = show(at, n1, n2)
            assertNull(decision.open)
            assertEquals(listOf("N1", "N2"), decision.choices.codes())
            assertEquals(2, decision.outlines.size)
        }
    }

    @Test
    fun aSecondStickerArrivingLateStopsTheFirstFromOpening() {
        show(0, n1)
        show(33, n1)
        val decision = show(66, n1, n2)
        assertNull(decision.open)
        assertEquals(listOf("N1", "N2"), decision.choices.codes())
    }

    @Test
    fun aStickerThatDropsOutForAMomentStillCounts() {
        show(0, n1, n2)
        for (at in 33L..500L step 33) {
            val decision = show(at, n1)
            assertNull(decision.open, "opened N1 at $at ms although N2 was just there")
            assertEquals(listOf("N1", "N2"), decision.choices.codes())
        }
    }

    @Test
    fun movingInOnOneOfSeveralOpensIt() {
        show(0, n1, n2)
        assertEquals("N2", framesUntilOpen(from = 33, n2).code)
    }

    @Test
    fun outlinesDisappearSoonAfterTheStickerDoes() {
        show(0, n1, n2)
        assertEquals(2, show(100, n1).outlines.size)
        assertEquals(listOf("N1"), show(300, n1).outlines.map { it.code }.codes())
    }

    @Test
    fun anEmptyViewOffersNothing() {
        show(0, n1, n2)
        val decision = show(2_000)
        assertEquals(ScanDecision.Nothing, decision)
    }

    @Test
    fun theStickerJustOpenedWaitsForATapUntilItLeavesTheView() {
        val opened = StickerSeen.first(show(0, n1))
        decider.start(holding = opened.id)
        for (at in 10_000L..13_000L step 33) {
            val decision = show(at, n1)
            assertNull(decision.open)
            assertEquals(listOf("N1"), decision.choices.codes())
        }
        for (at in 13_033L..15_000L step 33) show(at)
        assertEquals("N1", framesUntilOpen(from = 15_033, n1).code)
    }

    @Test
    fun aDifferentStickerOpensWhileAnotherIsHeld() {
        decider.start(holding = StickerSeen.first(show(0, n1)).id)
        assertEquals("N2", framesUntilOpen(from = 1_000, n2).code)
    }

    @Test
    fun startingAgainForgetsWhatWasInView() {
        show(0, n1, n2)
        decider.start(holding = null)
        assertEquals(listOf("N1"), show(33, n1).outlines.map { it.code }.codes())
    }

    private class Opened(val code: String, val at: Long)

    private fun framesUntilOpen(from: Long, vararg payloads: ByteArray): Opened {
        for (at in from..from + 5_000 step 33) {
            show(at, *payloads).open?.let { return Opened(listOf(it).codes().single(), at) }
        }
        error("never opened")
    }

    private fun show(at: Long, vararg payloads: ByteArray): ScanDecision {
        val corners = listOf(FramePoint(0f, 0f), FramePoint(9f, 0f), FramePoint(9f, 9f), FramePoint(0f, 9f))
        return decider.onFrame(ScanFrame(100, 100, payloads.map { FrameCode(it, corners) }), at)
    }

    private fun List<ScannedCode>.codes() = map { (it as ScannedCode.Inabox).printedCode }

    private object StickerSeen {
        fun first(decision: ScanDecision) = decision.outlines.first().code
    }
}
