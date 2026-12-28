package io.github.tunlezah.shedload

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tunlezah.shedload.platform.pickedFile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PickedFileTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = File(context.cacheDir, "picked.csv")
    private val content = "box_code,name\nN1,Größe 5 × 10\n".encodeToByteArray()

    @After
    fun clean() {
        file.delete()
    }

    private fun read(mostBytes: Int) = runBlocking { pickedFile(context.contentResolver, Uri.fromFile(file)).read(mostBytes) }

    @Test
    fun aFileThatJustFitsIsReadWhole() {
        file.writeBytes(content)
        assertArrayEquals(content, read(content.size))
    }

    @Test
    fun aFileThatIsTooLongOrGoneIsRefused() {
        file.writeBytes(content)
        assertThrows(IOException::class.java) { read(content.size - 1) }
        file.delete()
        assertThrows(IOException::class.java) { read(content.size) }
    }
}
