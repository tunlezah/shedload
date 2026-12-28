package io.github.tunlezah.shedload.platform

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import androidx.core.graphics.scale
import io.github.tunlezah.shedload.photos.IncomingPhoto
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import okio.Path

/** Sharp enough to read a label when zoomed in, at about 1 MB each. */
private const val FULL_SIDE = 2560
private const val FULL_QUALITY = 88

/** Fills the largest square a list shows, on a sharp screen. */
private const val THUMBNAIL_SIDE = 480
private const val THUMBNAIL_QUALITY = 80

internal fun takenPhoto(file: File) = IncomingPhoto { full, thumbnail ->
    try {
        ImageDecoder.createSource(file).copyTo(full, thumbnail)
        System.currentTimeMillis()
    } finally {
        file.delete()
    }
}

fun pickedPhoto(resolver: ContentResolver, uri: Uri) = IncomingPhoto { full, thumbnail ->
    try {
        ImageDecoder.createSource(resolver, uri).copyTo(full, thumbnail)
        resolver.dateTaken(uri) ?: System.currentTimeMillis()
    } catch (e: RuntimeException) {
        // The app that owns the photo can fail in ways of its own, or take back its permission.
        throw IOException("can't read the chosen photo", e)
    }
}

/**
 * Decodes the photo and encodes it again. That turns it upright, and leaves behind everything in
 * the original that isn't picture, such as where it was taken.
 */
private fun ImageDecoder.Source.copyTo(full: Path, thumbnail: Path) {
    val picture = ImageDecoder.decodeBitmap(this) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val (width, height) = fit(info.size.width, info.size.height, FULL_SIDE)
        decoder.setTargetSize(width, height)
    }
    picture.save(full, FULL_QUALITY)
    val (width, height) = fit(picture.width, picture.height, THUMBNAIL_SIDE)
    picture.scale(width, height).save(thumbnail, THUMBNAIL_QUALITY)
}

/** Shrinks to fit [side], but never enlarges. */
private fun fit(width: Int, height: Int, side: Int): Pair<Int, Int> {
    val scale = minOf(1f, side.toFloat() / maxOf(width, height))
    return maxOf(1, (width * scale).roundToInt()) to maxOf(1, (height * scale).roundToInt())
}

private fun Bitmap.save(path: Path, quality: Int) = path.toFile().outputStream().use { out ->
    if (!compress(Bitmap.CompressFormat.JPEG, quality, out)) throw IOException("can't write $path")
    // On the disk itself before the database mentions it.
    out.fd.sync()
}

private fun ContentResolver.dateTaken(uri: Uri): Long? =
    query(uri, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null)?.use { row ->
        if (row.moveToFirst() && !row.isNull(0)) row.getLong(0).takeIf { it > 0 } else null
    }
