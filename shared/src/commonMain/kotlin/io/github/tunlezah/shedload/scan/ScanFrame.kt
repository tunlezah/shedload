package io.github.tunlezah.shedload.scan

data class FramePoint(val x: Float, val y: Float)

/** One QR code as the scanner found it. [bytes] is the raw payload, never text made from it. */
class FrameCode(val bytes: ByteArray, val corners: List<FramePoint>)

/**
 * What the scanner saw in one camera frame. The frame is upright and covers exactly the part of
 * the camera picture that is on screen, and corners are measured in its pixels.
 */
class ScanFrame(val width: Int, val height: Int, val codes: List<FrameCode>)
