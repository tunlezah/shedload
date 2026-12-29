package io.github.tunlezah.shedload

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.tunlezah.shedload.platform.chosenFile
import io.github.tunlezah.shedload.platform.outgoingFile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupFileTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory = File(context.cacheDir, "backup-test")
    private val made = File(directory, "made.zip")
    private val outside = File(directory, "outside.zip")
    private val content = ByteArray(300_000) { (it * 31).toByte() }

    @Before
    fun start() {
        directory.deleteRecursively()
        directory.mkdirs()
        made.writeBytes(content)
    }

    private fun save(to: File) = runBlocking { outgoingFile(context.contentResolver, Uri.fromFile(to)).write(made.toOkioPath()) }

    @Test
    fun aBackupReplacesALongerFileCompletelyAndComesBackTheSame() {
        outside.writeBytes(ByteArray(500_000))
        save(outside)
        assertArrayEquals(content, outside.readBytes())
        val back = File(directory, "back.zip")
        runBlocking { chosenFile(context.contentResolver, Uri.fromFile(outside)).copyTo(back.toOkioPath()) }
        assertArrayEquals(content, back.readBytes())
    }

    @Test
    fun aPlaceThatCannotBeWrittenIsReported() {
        assertThrows(IOException::class.java) { save(File(directory, "missing/outside.zip")) }
        // Takes every byte and keeps none, so only reading it back shows that.
        assertThrows(IOException::class.java) { save(File("/dev/null")) }
    }

    @Test
    fun aFileThatHoldsSomethingIsNeverDiscarded() {
        outside.writeBytes(content)
        runBlocking { outgoingFile(context.contentResolver, Uri.fromFile(outside)).discardIfEmpty() }
        assertTrue(outside.exists())
    }
}
