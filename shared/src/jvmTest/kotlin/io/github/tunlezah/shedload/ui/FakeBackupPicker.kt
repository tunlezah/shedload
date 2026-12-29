package io.github.tunlezah.shedload.ui

import androidx.compose.runtime.Composable
import io.github.tunlezah.shedload.backup.ChosenFile
import io.github.tunlezah.shedload.backup.OutgoingFile
import io.github.tunlezah.shedload.platform.BackupPicker
import okio.ByteString
import okio.FileSystem
import okio.IOException
import okio.Path

/** A file somewhere outside the app. */
class MemoryFile(var content: ByteString = ByteString.EMPTY) : OutgoingFile, ChosenFile {
    var broken = false
    var discarded = false

    override suspend fun write(from: Path) {
        if (broken) throw IOException("no room")
        content = FileSystem.SYSTEM.read(from) { readByteString() }
    }

    override suspend fun discardIfEmpty() {
        discarded = content.size == 0
    }

    override suspend fun copyTo(path: Path) {
        FileSystem.SYSTEM.write(path) { write(content) }
    }
}

/** The person always picks [file]. */
class FakeBackupPicker : BackupPicker {
    val file = MemoryFile()
    var name: String? = null

    @Composable
    override fun rememberSaver(onChosen: (OutgoingFile) -> Unit) = { suggested: String ->
        name = suggested
        onChosen(file)
    }

    @Composable
    override fun rememberOpener(onChosen: (ChosenFile) -> Unit) = { onChosen(file) }
}
