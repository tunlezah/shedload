package io.github.tunlezah.shedload

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.core.graphics.get
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tunlezah.shedload.platform.pickedPhoto
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.cacheDir, "photo-test")
    private val original = File(directory, "original.jpg")
    private val full = File(directory, "full.jpg")
    private val thumbnail = File(directory, "thumbnail.jpg")

    @Before
    fun start() {
        directory.deleteRecursively()
        directory.mkdirs()
    }

    @Test
    fun theSavedCopyIsUprightSmallerAndHasNoLocation() {
        // Lying on its side, red at the top once it is upright.
        val picture = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888)
        picture.eraseColor(Color.BLUE)
        Canvas(picture).drawRect(0f, 0f, 1000f, 3000f, Paint().apply { color = Color.RED })
        original.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(original).run {
            setAttribute(ExifInterface.TAG_ORIENTATION, "${ExifInterface.ORIENTATION_ROTATE_90}")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "35/1,18/1,27/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "S")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "149/1,7/1,27/1")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
            setAttribute(ExifInterface.TAG_MODEL, "Test phone")
            saveAttributes()
        }
        assertNotNull("the original has a location", location(original))

        save()
        for (copy in listOf(full, thumbnail)) {
            assertNull("location in ${copy.name}", location(copy))
            assertNull("phone model in ${copy.name}", ExifInterface(copy).getAttribute(ExifInterface.TAG_MODEL))
            assertFalse("Exif in ${copy.name}", "Exif" in copy.readBytes().toString(Charsets.ISO_8859_1))
        }

        val saved = BitmapFactory.decodeFile(full.path)
        assertEquals(1920 to 2560, saved.width to saved.height)
        assertTrue("red at the top", Color.red(saved[960, 100]) > 200)
        assertTrue("blue at the bottom", Color.blue(saved[960, 2400]) > 200)
        val small = BitmapFactory.decodeFile(thumbnail.path)
        assertEquals(360 to 480, small.width to small.height)
    }

    @Test
    fun aFileThatIsNotAPhotoIsRefused() {
        original.writeText("not a photo")
        assertThrows(IOException::class.java) { save() }
        original.delete()
        assertThrows(IOException::class.java) { save() }
    }

    private fun save() = runBlocking {
        pickedPhoto(context.contentResolver, Uri.fromFile(original))
            .writeTo(full.toOkioPath(), thumbnail.toOkioPath())
    }

    private fun location(file: File) = ExifInterface(file).getAttribute(ExifInterface.TAG_GPS_LATITUDE)
}
