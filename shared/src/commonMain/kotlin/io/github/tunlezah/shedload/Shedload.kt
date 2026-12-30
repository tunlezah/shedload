package io.github.tunlezah.shedload

import io.github.tunlezah.shedload.backup.Backups
import io.github.tunlezah.shedload.data.Inventory
import io.github.tunlezah.shedload.data.PhotoOwner
import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.photos.PhotoStore
import io.github.tunlezah.shedload.photos.StoredPhoto
import io.github.tunlezah.shedload.platform.BackupPicker
import io.github.tunlezah.shedload.platform.Buzzer
import io.github.tunlezah.shedload.platform.FileInput
import io.github.tunlezah.shedload.platform.PhotoInput
import io.github.tunlezah.shedload.platform.ScanCamera
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The parts every screen uses. There is one for as long as the app runs.
 *
 * @property scope outlives screens, so leaving one never cuts a save short
 */
class Shedload(
    val camera: ScanCamera,
    val photoInput: PhotoInput,
    val fileInput: FileInput,
    val buzzer: Buzzer,
    val inventory: Inventory,
    val photos: PhotoStore,
    val backups: Backups,
    val backupPicker: BackupPicker,
    val scope: CoroutineScope,
    val time: TimeSource = TimeSource.Monotonic,
) {
    private val oneAtATime = Mutex()

    /**
     * Saves photos and records whose they are, in the order they were taken. Hands each to [onSaved]
     * as it is done, or null for one that couldn't be saved.
     */
    suspend fun addPhotos(incoming: List<IncomingPhoto>, owner: PhotoOwner?, onSaved: (StoredPhoto?) -> Unit) =
        oneAtATime.withLock {
            for (photo in incoming) {
                // Whatever goes wrong with one, the others still get their turn.
                onSaved(runCatching { save(photo, owner) }.onFailure { it.printStackTrace() }.getOrNull())
            }
        }

    /**
     * Waits for photos on their way to storage, and keeps new ones waiting. A backup then has them all,
     * and a restore can't leave one on a box that isn't the box it was taken for.
     */
    suspend fun <T> withBackups(work: suspend Backups.() -> T): T = oneAtATime.withLock { backups.work() }

    private suspend fun save(photo: IncomingPhoto, owner: PhotoOwner?): StoredPhoto? {
        val stored = photos.save(photo)
        if (stored != null && owner != null) inventory.addPhotos(owner, listOf(stored))
        return stored
    }
}
