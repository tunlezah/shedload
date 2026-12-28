package io.github.tunlezah.shedload.platform

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import io.github.tunlezah.shedload.scan.FrameCode
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.scan.ScanFrame
import zxingcpp.BarcodeReader

/** Finds QR codes and hands on their raw bytes. It never uses zxing-cpp's text, which can lose data. */
class ZxingCodeReader {
    private val reader = BarcodeReader(
        BarcodeReader.Options(
            formats = setOf(BarcodeReader.Format.QR_CODE),
            tryHarder = true,
            tryRotate = true,
            tryInvert = true,
            tryDownscale = true,
        ),
    )

    /** Reads only the image's crop rectangle, turned upright. */
    fun read(image: ImageProxy): ScanFrame {
        val crop = image.cropRect
        val sideways = image.imageInfo.rotationDegrees % 180 != 0
        return ScanFrame(
            width = if (sideways) crop.height() else crop.width(),
            height = if (sideways) crop.width() else crop.height(),
            codes = reader.read(image).toFrameCodes(),
        )
    }

    fun read(bitmap: Bitmap) = ScanFrame(bitmap.width, bitmap.height, reader.read(bitmap).toFrameCodes())

    private fun List<BarcodeReader.Result>.toFrameCodes() = mapNotNull { result ->
        val bytes = result.bytes?.takeIf { it.isNotEmpty() && result.error == null } ?: return@mapNotNull null
        val corners = with(result.position) { listOf(topLeft, topRight, bottomRight, bottomLeft) }
        FrameCode(bytes, corners.map { FramePoint(it.x.toFloat(), it.y.toFloat()) })
    }
}
