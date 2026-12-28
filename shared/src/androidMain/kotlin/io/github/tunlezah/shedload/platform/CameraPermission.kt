package io.github.tunlezah.shedload.platform

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private const val CAMERA = Manifest.permission.CAMERA

@Composable
internal fun rememberCameraAccess(): CameraAccess {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var status by remember { mutableStateOf(context.cameraStatus()) }
    var settingsIfSilent by remember { mutableStateOf(false) }
    fun canExplain() = activity?.shouldShowRequestPermissionRationale(CAMERA) == true

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        status = context.cameraStatus()
        if (!allowed && settingsIfSilent && !canExplain()) context.openAppSettings()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { status = context.cameraStatus() }

    return object : CameraAccess {
        override val status = status

        override fun ask() {
            settingsIfSilent = false
            launcher.launch(CAMERA)
        }

        override fun askOrOpenSettings() {
            // After repeated refusals Android answers "no" without showing anything. That looks like
            // this being false both before and after asking. If it was true before, the person has
            // just said no, and sending them to settings would be rude.
            settingsIfSilent = !canExplain()
            launcher.launch(CAMERA)
        }
    }
}

private fun Context.openAppSettings() = startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
)

private fun Context.cameraStatus() = when {
    !packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA) -> CameraStatus.Missing
    ContextCompat.checkSelfPermission(this, CAMERA) == PackageManager.PERMISSION_GRANTED -> CameraStatus.Allowed
    else -> CameraStatus.NotAllowed
}
