package io.github.tunlezah.shedload

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import io.github.tunlezah.shedload.platform.Platform
import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.ui.HomeScreen
import io.github.tunlezah.shedload.ui.ScanScreen
import io.github.tunlezah.shedload.ui.ShedloadTheme
import io.github.tunlezah.shedload.ui.StickerScreen

@Composable
fun ShedloadApp(platform: Platform, model: ShedloadModel = viewModel { ShedloadModel() }) {
    ShedloadTheme {
        NavDisplay(
            backStack = model.backStack,
            onBack = model::back,
            entryProvider = entryProvider {
                entry<Screen.Home> {
                    HomeScreen(model.readings, model::startScan, model::openTyped, model::open)
                }
                entry<Screen.Scan> {
                    ScanScreen(
                        camera = platform.camera,
                        decision = model.decision,
                        unknownCode = model.unknownCode,
                        nameOf = { code ->
                            (code as? ScannedCode.Inabox)?.printedCode
                                ?: model.readings.firstOrNull { it.sticker?.id == code.id }?.printedCode
                        },
                        onFrame = { if (model.onFrame(it)) platform.buzzer.stickerFound() },
                        onChoose = model::choose,
                        onTyped = model::openTyped,
                        onUseUnknown = model::useUnknownCode,
                        onKeepScanning = model::keepScanning,
                        onBack = model::back,
                    )
                }
                entry<Screen.Sticker> { StickerScreen(it.reading, model::startScan, model::back) }
            },
        )
    }
}
