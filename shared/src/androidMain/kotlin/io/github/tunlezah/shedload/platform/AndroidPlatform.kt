package io.github.tunlezah.shedload.platform

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager

fun androidPlatform(context: Context): Platform {
    val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    return Platform(
        camera = CameraXScanCamera(),
        buzzer = { vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)) },
    )
}
