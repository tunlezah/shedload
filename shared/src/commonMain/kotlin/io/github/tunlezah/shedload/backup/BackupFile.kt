package io.github.tunlezah.shedload.backup

import io.github.tunlezah.shedload.data.Everything
import io.github.tunlezah.shedload.data.PhotoRow
import io.github.tunlezah.shedload.photos.PhotoStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.HashingSource
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.blackholeSink
import okio.buffer
import okio.openZip
import okio.use

/**
 * Raise this whenever the tables change in a way that an older app would get wrong, and keep reading
 * every format there has been. BackupTest has a file in each one.
 */
const val BACKUP_FORMAT = 1

private const val INVENTORY = "inventory.json"
private const val CHECKSUMS = "checksums.txt"

/** Nothing in the file can be trusted, so none of it is used. The message says why. */
class UnusableBackup(message: String) : Exception(message)

@Serializable
class BackupContents(
    val format: Int,
    val madeAt: Long,
    /** Photo files that were already gone when this was made. Any other that is missing means damage. */
    val missing: List<String>,
    val inventory: Everything,
)

/** Only this much is sure to make sense in a backup from a newer app. */
@Serializable
private class BackupHeader(val format: Int)

private val lenient = Json { ignoreUnknownKeys = true }

/** Where a photo's two files are in a backup: the photo itself, then the small one. */
internal fun PhotoRow.filesInBackup() = listOf("photos/$fileName", "photos/thumbnails/$fileName")

/**
 * Writes a backup: `inventory.json`, the photos, and last `checksums.txt`, which `sha256sum -c` on a
 * computer understands too.
 */
internal fun writeBackup(files: FileSystem, path: Path, inventory: Everything, madeAt: Long, photos: PhotoStore) {
    val missing = mutableListOf<String>()
    val sums = StringBuilder()
    files.openReadWrite(path, mustCreate = true).use { file ->
        file.sink().buffer().use { sink ->
            val zip = ZipWriter(sink)
            fun add(name: String, content: ByteString) {
                zip.add(name, content)
                sums.append(content.sha256().hex()).append("  ").append(name).append('\n')
            }
            for (photo in inventory.photos) {
                val (full, thumbnail) = photo.filesInBackup()
                for ((name, from) in listOf(full to photos.full(photo.fileName), thumbnail to photos.thumbnail(photo.fileName))) {
                    // One lost photo must not stand in the way of saving all the rest.
                    val content = try {
                        files.read(from) { readByteString() }
                    } catch (_: IOException) {
                        null
                    }
                    if (content == null) missing += name else add(name, content)
                }
            }
            add(INVENTORY, Json.encodeToString(BackupContents(BACKUP_FORMAT, madeAt, missing, inventory)).encodeUtf8())
            zip.add(CHECKSUMS, sums.toString().encodeUtf8())
            zip.finish()
        }
        file.flush()
    }
}

/** A backup whose every byte has been checked. */
class CheckedBackup internal constructor(
    private val files: FileSystem,
    internal val path: Path,
    val contents: BackupContents,
    private val sums: Map<String, String>,
) {
    /**
     * Reads the photo's files. One is null if it was gone before the backup was made. Checks them
     * again, in case the file has changed since.
     */
    internal fun read(photo: PhotoRow): List<ByteString?> {
        val zip = files.openZip(path)
        return photo.filesInBackup().map { name ->
            if (name in contents.missing) return@map null
            zip.read("/$name".toPath()) { readByteString() }.also {
                if (it.sha256().hex() != sums[name]) throw IOException("$name has changed")
            }
        }
    }
}

/** Reads all of a backup and checks it. Throws [UnusableBackup] if anything at all is wrong. */
internal fun checkBackup(files: FileSystem, path: Path): CheckedBackup {
    val sums: Map<String, String>
    val json: String
    try {
        val zip = files.openZip(path)
        val list = zip.metadataOrNull("/$CHECKSUMS".toPath())
        if (list == null) throw UnusableBackup("This isn’t a Shedload backup.")
        sums = zip.read("/$CHECKSUMS".toPath()) { readUtf8() }.lines().filter { it.isNotEmpty() }
            .associate { it.substringAfter("  ") to it.substringBefore("  ") }
        for ((name, sum) in sums) {
            val hash = HashingSource.sha256(zip.source("/$name".toPath()))
            hash.buffer().use { it.readAll(blackholeSink()) }
            if (hash.hash.hex() != sum) throw damaged()
        }
        if (INVENTORY !in sums) throw damaged()
        json = zip.read("/$INVENTORY".toPath()) { readUtf8() }
    } catch (e: UnusableBackup) {
        throw e
    } catch (e: Exception) {
        // A damaged file can trip up the ZIP reader in any number of ways.
        e.printStackTrace()
        throw UnusableBackup("This isn’t a complete Shedload backup. It may be damaged, or only partly copied.")
    }

    val contents = try {
        val format = lenient.decodeFromString<BackupHeader>(json).format
        if (format > BACKUP_FORMAT) throw newer()
        // Strict, because skipping something this app doesn't know would lose it.
        Json.decodeFromString<BackupContents>(json)
    } catch (e: SerializationException) {
        e.printStackTrace()
        throw newer()
    }
    val photoFiles = contents.inventory.photos.flatMap { it.filesInBackup() }
    if (photoFiles.any { it !in sums && it !in contents.missing }) throw damaged()
    contents.inventory.problem()?.let { throw UnusableBackup("This backup can’t be used, because $it.") }
    return CheckedBackup(files, path, contents, sums)
}

private fun damaged() = UnusableBackup("This backup is damaged, so it can’t be used.")

private fun newer() = UnusableBackup("This backup is from a newer version of the app. Update the app, then try again.")
