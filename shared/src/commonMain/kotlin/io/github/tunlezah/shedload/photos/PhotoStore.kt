package io.github.tunlezah.shedload.photos

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.ByteString
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer
import okio.use

/** A photo that was just taken or picked, before the app has its own copy. */
fun interface IncomingPhoto {
    /**
     * Writes an upright JPEG to [full] and a small one to [thumbnail], both without the original's
     * metadata, which can hold a location. Returns when it was taken, in milliseconds since 1970.
     */
    suspend fun writeTo(full: Path, thumbnail: Path): Long
}

@Serializable
data class StoredPhoto(val fileName: String, val takenAt: Long)

/** The picture files. The database knows them only by name. */
class PhotoStore(
    private val directory: Path,
    private val files: FileSystem,
    private val io: CoroutineDispatcher,
) {
    private val thumbnails = directory / "thumbnails"
    private val deleting = Mutex()
    private var keepers = 0
    private val deleteLater = mutableSetOf<String>()

    fun full(fileName: String): Path = directory / fileName

    fun thumbnail(fileName: String): Path = thumbnails / fileName

    /** Returns null if the photo can't be read, for example because the file is damaged. */
    suspend fun save(photo: IncomingPhoto): StoredPhoto? = withContext(io) {
        files.createDirectories(thumbnails)
        val name = newName()
        try {
            StoredPhoto(name, photo.writeTo(full(name), thumbnail(name)))
        } catch (_: IOException) {
            remove(name)
            null
        }
    }

    /**
     * Saves a photo from a backup, under a new name so that it can't replace one that is here already.
     * Returns the name. Null means that the backup hasn't got that file.
     */
    suspend fun saveCopy(full: ByteString?, thumbnail: ByteString?): String = withContext(io) {
        files.createDirectories(thumbnails)
        val name = newName()
        try {
            if (full != null) write(full(name), full)
            if (thumbnail != null) write(thumbnail(name), thumbnail)
            name
        } catch (e: IOException) {
            remove(name)
            throw e
        }
    }

    private fun write(path: Path, content: ByteString) = files.openReadWrite(path, mustCreate = true).use { file ->
        file.sink().buffer().use { it.write(content) }
        // On the disk itself before the database mentions it.
        file.flush()
    }

    private fun newName() = Random.nextBytes(8).toHexString() + ".jpg"

    suspend fun delete(fileNames: List<String>) = withContext(io) {
        deleting.withLock { if (keepers > 0) deleteLater += fileNames else fileNames.forEach(::remove) }
    }

    /** While [work] runs, photos that get deleted keep their files. They go once it is done. */
    suspend fun <T> keepingAll(work: suspend () -> T): T {
        deleting.withLock { keepers++ }
        try {
            return work()
        } finally {
            withContext(NonCancellable + io) {
                deleting.withLock {
                    keepers--
                    if (keepers == 0) {
                        deleteLater.forEach(::remove)
                        deleteLater.clear()
                    }
                }
            }
        }
    }

    /**
     * Deletes pictures the database doesn't know, left behind when the app was stopped between
     * saving a picture and recording it. The rest may belong to a form that is still open, and Android
     * can bring one of those back after days.
     */
    suspend fun sweep(known: Set<String>, now: Long, olderThan: Duration = 30.days) = withContext(io) {
        for (path in files.listOrNull(directory).orEmpty()) {
            val info = files.metadataOrNull(path) ?: continue
            val age = now - (info.lastModifiedAtMillis ?: now)
            if (info.isRegularFile && path.name !in known && age > olderThan.inWholeMilliseconds) remove(path.name)
        }
    }

    private fun remove(fileName: String) {
        files.delete(full(fileName), mustExist = false)
        files.delete(thumbnail(fileName), mustExist = false)
    }
}
