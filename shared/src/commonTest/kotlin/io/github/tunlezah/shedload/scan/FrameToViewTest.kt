package io.github.tunlezah.shedload.scan

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FrameToViewTest {
    @Test
    fun scalesWhenTheShapesMatch() {
        val map = FrameToView(1080, 1920, viewWidth = 540f, viewHeight = 960f)
        assertEquals(FramePoint(270f, 480f), map(FramePoint(540f, 960f)))
        assertEquals(FramePoint(540f, 0f), map(FramePoint(1080f, 0f)))
    }

    @Test
    fun cropsEvenlyFromBothSidesWhenTheViewIsNarrower() {
        val map = FrameToView(1000, 1000, viewWidth = 500f, viewHeight = 1000f)
        assertEquals(FramePoint(250f, 500f), map(FramePoint(500f, 500f)))
        assertEquals(FramePoint(-250f, 0f), map(FramePoint(0f, 0f)))
    }

    @Test
    fun cropsEvenlyFromTopAndBottomWhenTheViewIsWider() {
        val map = FrameToView(1000, 1000, viewWidth = 1000f, viewHeight = 500f)
        assertEquals(FramePoint(0f, -250f), map(FramePoint(0f, 0f)))
    }

    @Test
    fun aTapPicksTheStickerUnderTheFinger() {
        val left = square(100f, 100f, side = 80f)
        val right = square(200f, 100f, side = 80f)
        assertEquals(0, stickerAt(FramePoint(140f, 140f), listOf(left, right), reach = 24f))
        assertEquals(1, stickerAt(FramePoint(240f, 140f), listOf(left, right), reach = 24f))
    }

    @Test
    fun aTapJustOutsideASmallStickerStillCounts() {
        val small = square(100f, 100f, side = 10f)
        assertEquals(0, stickerAt(FramePoint(120f, 105f), listOf(small), reach = 24f))
        assertEquals(null, stickerAt(FramePoint(160f, 105f), listOf(small), reach = 24f))
    }

    @Test
    fun betweenTwoStickersTheNearestCentreWins() {
        val outlines = listOf(square(0f, 0f, side = 20f), square(40f, 0f, side = 20f))
        assertEquals(0, stickerAt(FramePoint(27f, 10f), outlines, reach = 24f))
        assertEquals(1, stickerAt(FramePoint(33f, 10f), outlines, reach = 24f))
    }

    @Test
    fun knowsWhatIsInsideATiltedSticker() {
        val diamond = listOf(FramePoint(50f, 0f), FramePoint(100f, 50f), FramePoint(50f, 100f), FramePoint(0f, 50f))
        assertTrue(FramePoint(50f, 50f).isInside(diamond))
        assertFalse(FramePoint(5f, 5f).isInside(diamond))
        assertTrue(FramePoint(50f, 50f).isInside(diamond.reversed()))
    }

    private fun square(x: Float, y: Float, side: Float) =
        listOf(FramePoint(x, y), FramePoint(x + side, y), FramePoint(x + side, y + side), FramePoint(x, y + side))
}
