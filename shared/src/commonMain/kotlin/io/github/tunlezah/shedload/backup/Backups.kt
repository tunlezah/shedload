package io.github.tunlezah.shedload.backup

import io.github.tunlezah.shedload.data.Everything
import io.github.tunlezah.shedload.data.Inventory
import io.github.tunlezah.shedload.data.timeInBin
import io.github.tunlezah.shedload.photos.PhotoStore
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path

/** A place outside the app that the person picked for a backup. */
interface OutgoingFile {
    /** Copies [from] there, reads it back and compares. Throws an [okio.IOException] unless both match. */
    suspend fun write(from: Path)

    /** Removes the file if nothing has been written to it. One that held something is never touched. */
    suspend fun discardIfEmpty()
}

/** A file outside the app that the person picked to restore. */
fun interface ChosenFile {
    suspend fun copyTo(path: Path)
}

data class BackupFacts(val madeAt: Long, val boxes: Int, val items: Int, val inBin: Int, val photos: Int, val missing: Int)

val BackupContents.facts
    get() = inventory.facts(madeAt, inventory.photos.count { photo -> photo.filesInBackup().any { it in missing } })

private fun Everything.facts(at: Long, missing: Int = 0) = BackupFacts(
    madeAt = at,
    boxes = boxes.size,
    items = items.count { it.removedAt == null },
    inBin = items.count { it.removedAt != null },
    photos = photos.size,
    missing = missing,
)

/** What the page shows before anything is picked. */
class BackupOverview(
    val now: BackupFacts,
    /** Null if no backup has been saved from this phone. */
    val lastSaved: Long?,
    /** When each restore happened that can still be taken back, newest first. */
    val kept: List<Long>,
)

/**
 * Makes backups and restores them. A restore first keeps a backup of whatever it is about to replace,
 * in the app's own storage, for as long as things stay in the bin. Run one of these at a time.
 */
class Backups(
    private val inventory: Inventory,
    private val photos: PhotoStore,
    private val directory: Path,
    private val files: FileSystem,
    private val io: CoroutineDispatcher,
    private val clock: Clock = Clock.System,
) {
    private val outgoing = directory / "outgoing.zip"
    private val chosen = directory / "chosen.zip"
    private val lastSaved = directory / "last-saved"

    suspend fun overview(): BackupOverview = withContext(io) {
        BackupOverview(
            now = inventory.everything().facts(now()),
            lastSaved = if (files.exists(lastSaved)) files.read(lastSaved) { readUtf8() }.toLongOrNull() else null,
            kept = kept().sortedDescending(),
        )
    }

    /** Makes a backup, checks it, and only then lets it near [to]. */
    suspend fun save(to: OutgoingFile): BackupFacts = withContext(io) {
        try {
            val made = try {
                photos.keepingAll { make(inventory.everything(), outgoing) }
            } catch (e: Throwable) {
                withContext(NonCancellable) { to.discardIfEmpty() }
                throw e
            }
            to.write(made.path)
            files.write(lastSaved) { writeUtf8("${made.contents.madeAt}") }
            made.contents.facts
        } finally {
            files.delete(outgoing)
        }
    }

    /** Copies a file into the app and checks all of it. Changes nothing. Throws [UnusableBackup]. */
    suspend fun open(file: ChosenFile): CheckedBackup = withContext(io) {
        files.createDirectories(directory)
        files.delete(chosen)
        try {
            file.copyTo(chosen)
            checkBackup(files, chosen)
        } catch (e: Throwable) {
            files.delete(chosen)
            throw e
        }
    }

    /** Opens what was here before the restore at [time]. */
    suspend fun openKept(time: Long): CheckedBackup = withContext(io) { checkBackup(files, keptAt(time)) }

    /** Puts [backup] in place of everything in the app. If it throws, nothing has changed. */
    suspend fun restore(backup: CheckedBackup) = withContext(io + NonCancellable) {
        photos.keepingAll {
            val before = inventory.everything()
            val keeping = if (before.boxes.isEmpty()) null else make(before, outgoing)
            val keptAt = keeping?.let { generateSequence(it.contents.madeAt) { time -> time + 1 }.first { time -> time !in kept() } }
            if (keeping != null && keptAt != null) files.atomicMove(keeping.path, keptAt(keptAt))

            val added = mutableListOf<String>()
            val inventoryBefore = before.photos.map { it.fileName }
            try {
                val new = backup.contents.inventory
                val renamed = new.photos.map { photo ->
                    val (full, thumbnail) = backup.read(photo)
                    photo.copy(fileName = photos.saveCopy(full, thumbnail).also { added += it })
                }
                inventory.replaceEverything(before, new.copy(photos = renamed))
            } catch (e: Throwable) {
                // Only tidies up if the inventory is known to be the old one. Otherwise the files may be in use.
                if (runCatching { inventory.everything().photos.none { it.fileName in added } }.getOrDefault(false)) {
                    photos.delete(added)
                    if (keptAt != null) files.delete(keptAt(keptAt))
                }
                throw e
            }
            val notKept = keeping?.contents?.missing.orEmpty()
            photos.delete(inventoryBefore.filter { name -> notKept.none { it.endsWith("/$name") } })
            files.delete(chosen)
        }
    }

    /** Deletes files that a stopped backup left, and what has been kept for long enough. */
    suspend fun tidy() = withContext(io) {
        files.delete(outgoing)
        files.delete(chosen)
        kept().filter { now() - it > timeInBin.inWholeMilliseconds }.forEach { files.delete(keptAt(it)) }
    }

    private fun make(contents: Everything, path: Path): CheckedBackup {
        files.createDirectories(directory)
        files.delete(path)
        writeBackup(files, path, contents, now(), photos)
        return checkBackup(files, path).also {
            check(it.contents.inventory.isSameAs(contents)) { "the backup isn't the same as the inventory" }
        }
    }

    private fun kept() = files.listOrNull(directory).orEmpty().mapNotNull {
        it.name.removeSurrounding("before-", ".zip").toLongOrNull()
    }

    private fun keptAt(time: Long) = directory / "before-$time.zip"

    private fun now() = clock.now().toEpochMilliseconds()
}
