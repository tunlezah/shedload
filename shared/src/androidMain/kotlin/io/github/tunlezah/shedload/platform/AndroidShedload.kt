package io.github.tunlezah.shedload.platform

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.room3.Room
import io.github.tunlezah.shedload.Shedload
import io.github.tunlezah.shedload.data.Inventory
import io.github.tunlezah.shedload.data.ShedloadDatabase
import io.github.tunlezah.shedload.data.open
import io.github.tunlezah.shedload.photos.PhotoStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okio.FileSystem
import okio.Path.Companion.toOkioPath

/** Call once: two copies would open the same database twice. */
fun androidShedload(context: Context): Shedload {
    val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    val database = Room
        .databaseBuilder<ShedloadDatabase>(context, context.getDatabasePath("shedload.db").absolutePath)
        .open(Dispatchers.IO)
    val photos = PhotoStore(context.filesDir.toOkioPath() / "photos", FileSystem.SYSTEM, Dispatchers.IO)
    return Shedload(
        camera = CameraXScanCamera(),
        photoInput = AndroidPhotoInput(),
        fileInput = AndroidFileInput(),
        buzzer = { vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)) },
        inventory = Inventory(database, photos),
        photos = photos,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )
}
