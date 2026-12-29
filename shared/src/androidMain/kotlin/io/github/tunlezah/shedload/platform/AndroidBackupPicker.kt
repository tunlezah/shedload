package io.github.tunlezah.shedload.platform

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.github.tunlezah.shedload.backup.ChosenFile
import io.github.tunlezah.shedload.backup.OutgoingFile
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.SyncFailedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.HashingSource
import okio.Path
import okio.blackholeSink
import okio.buffer
import okio.source

/** The phone's own file pages hand over only the chosen file, so this needs no permission. */
class AndroidBackupPicker : BackupPicker {
    @Composable
    override fun rememberSaver(onChosen: (OutgoingFile) -> Unit): (String) -> Unit {
        val resolver = LocalContext.current.applicationContext.contentResolver
        val launcher = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri ->
            if (uri != null) onChosen(outgoingFile(resolver, uri))
        }
        return { name -> openPage { launcher.launch(name) } }
    }

    @Composable
    override fun rememberOpener(onChosen: (ChosenFile) -> Unit): () -> Unit {
        val resolver = LocalContext.current.applicationContext.contentResolver
        val launcher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null) onChosen(chosenFile(resolver, uri))
        }
        // A ZIP that has been through another app can come back as some other kind of file.
        return { openPage { launcher.launch(arrayOf("*/*")) } }
    }

    private fun openPage(open: () -> Unit) = try {
        open()
    } catch (e: ActivityNotFoundException) {
        Log.e("Shedload", "This phone has no page for choosing files", e)
        Unit
    }
}

fun chosenFile(resolver: ContentResolver, uri: Uri) = ChosenFile { path ->
    fromAnotherApp { resolver.read(uri).use { from -> path.toFile().outputStream().use { from.copyTo(it) } } }
}

fun outgoingFile(resolver: ContentResolver, uri: Uri) = object : OutgoingFile {
    override suspend fun write(from: Path) = fromAnotherApp {
        val file = from.toFile()
        resolver.write(uri).use { to ->
            file.inputStream().use { it.copyTo(to) }
            to.flush()
            try {
                (to as? FileOutputStream)?.fd?.sync()
            } catch (_: SyncFailedException) {
                // A cloud app takes the bytes through a pipe, which has no disk to wait for.
            }
        }
        val saved = resolver.read(uri).use { it.hash() }
        if (saved != file.inputStream().use { it.hash() }) throw IOException("The saved file isn't what was written")
    }

    override suspend fun discardIfEmpty() = withContext(Dispatchers.IO) {
        try {
            if (resolver.read(uri).use { it.read() } == -1) DocumentsContract.deleteDocument(resolver, uri)
        } catch (e: Exception) {
            // An empty file is only untidy.
            Log.w("Shedload", "Couldn't remove the empty file", e)
        }
        Unit
    }
}

private fun ContentResolver.read(uri: Uri): InputStream = openInputStream(uri) ?: throw IOException("Nothing to read")

/** Asks for the old contents to go first. Not every app knows how, and then the check afterwards decides. */
private fun ContentResolver.write(uri: Uri): OutputStream = try {
    openOutputStream(uri, "wt")
} catch (e: Exception) {
    if (e !is FileNotFoundException && e !is IllegalArgumentException && e !is UnsupportedOperationException) throw e
    openOutputStream(uri, "w")
} ?: throw IOException("Nowhere to write")

private fun InputStream.hash() = HashingSource.sha256(source()).let {
    it.buffer().readAll(blackholeSink())
    it.hash
}

/** The app behind a file can fail in ways of its own, or take back its permission. */
private suspend fun fromAnotherApp(work: () -> Unit) = withContext(Dispatchers.IO) {
    try {
        work()
    } catch (e: RuntimeException) {
        throw IOException("the app that has the file failed", e)
    }
}
