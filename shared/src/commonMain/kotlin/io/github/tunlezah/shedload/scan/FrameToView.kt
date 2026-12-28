package io.github.tunlezah.shedload.scan

import kotlin.math.hypot
import kotlin.math.max

/** Maps camera frame pixels to screen pixels for a picture that fills the view, centred. */
class FrameToView(frameWidth: Int, frameHeight: Int, viewWidth: Float, viewHeight: Float) {
    private val scale = max(viewWidth / frameWidth, viewHeight / frameHeight)
    private val left = (viewWidth - frameWidth * scale) / 2
    private val top = (viewHeight - frameHeight * scale) / 2

    operator fun invoke(point: FramePoint) = FramePoint(left + point.x * scale, top + point.y * scale)
}

/**
 * The index of the outline a tap was meant for, or null. Taps up to [reach] outside an outline
 * count, because a sticker across the shed is smaller than a fingertip.
 */
fun stickerAt(tap: FramePoint, outlines: List<List<FramePoint>>, reach: Float): Int? =
    outlines.indices
        .filter { tap.isInside(outlines[it]) || tap.distanceTo(outlines[it].centre()) <= outlines[it].radius() + reach }
        .minByOrNull { tap.distanceTo(outlines[it].centre()) }

fun List<FramePoint>.centre() =
    FramePoint(sumOf { it.x.toDouble() }.toFloat() / size, sumOf { it.y.toDouble() }.toFloat() / size)

/** Distance from the centre to the middle of the nearest side, for a square sticker. */
private fun List<FramePoint>.radius(): Float {
    val centre = centre()
    return indices.minOf { i ->
        val next = this[(i + 1) % size]
        FramePoint((this[i].x + next.x) / 2, (this[i].y + next.y) / 2).distanceTo(centre)
    }
}

private fun FramePoint.distanceTo(other: FramePoint) = hypot(x - other.x, y - other.y)

/** Works for corners listed in either direction, as long as the shape is convex. */
fun FramePoint.isInside(corners: List<FramePoint>): Boolean {
    val sides = corners.indices.map { i ->
        val from = corners[i]
        val to = corners[(i + 1) % corners.size]
        (to.x - from.x) * (y - from.y) - (to.y - from.y) * (x - from.x)
    }
    return sides.all { it >= 0 } || sides.all { it <= 0 }
}
