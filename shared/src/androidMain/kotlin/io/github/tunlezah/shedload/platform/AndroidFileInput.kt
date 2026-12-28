package io.github.tunlezah.shedload.platform

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source

class AndroidFileInput : FileInput {
    /** The phone's own picker hands over only the chosen file, so it needs no permission. */
    @Composable
    override fun rememberPicker(onPicked: (IncomingFile) -> Unit): () -> Unit {
        val resolver = LocalContext.current.applicationContext.contentResolver
        val launcher = rememberLauncherForActivityResult(OpenDocument()) { chosen ->
            if (chosen != null) onPicked(pickedFile(resolver, chosen))
        }
        // Apps don't agree on what kind of file a CSV is, and one that is greyed out can't be picked.
        return { launcher.launch(arrayOf("*/*")) }
    }
}

fun pickedFile(resolver: ContentResolver, uri: Uri) = IncomingFile { mostBytes ->
    withContext(Dispatchers.IO) {
        try {
            val stream = resolver.openInputStream(uri) ?: throw IOException("Nothing to read")
            stream.source().buffer().use {
                if (it.request(mostBytes + 1L)) throw IOException("Longer than $mostBytes bytes")
                it.readByteArray()
            }
        } catch (e: SecurityException) {
            throw IOException("Not allowed to read it", e)
        }
    }
}
