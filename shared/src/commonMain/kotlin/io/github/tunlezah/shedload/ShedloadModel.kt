package io.github.tunlezah.shedload

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import io.github.tunlezah.shedload.scan.ScanDecider
import io.github.tunlezah.shedload.scan.ScanDecision
import io.github.tunlezah.shedload.scan.ScanFrame
import io.github.tunlezah.shedload.sticker.ScannedCode
import kotlin.time.TimeSource

/** A code that was read or typed. Stage 2 replaces this with a box from the database. */
data class Reading(val printedCode: String, val sticker: ScannedCode?)

sealed interface Screen {
    data object Home : Screen
    data object Scan : Screen
    data class Sticker(val reading: Reading) : Screen
}

class ShedloadModel(private val clock: TimeSource = TimeSource.Monotonic) : ViewModel() {
    val backStack = mutableStateListOf<Screen>(Screen.Home)

    /** This session only, newest first. */
    val readings = mutableStateListOf<Reading>()

    var decision by mutableStateOf(ScanDecision.Nothing)
        private set

    /** A code that isn't an Inabox sticker, waiting for its printed code or to be turned down. */
    var unknownCode by mutableStateOf<ScannedCode.Other?>(null)
        private set

    private val started = clock.markNow()
    private val decider = ScanDecider()
    private var lastOpened: ScannedCode? = null

    fun startScan() {
        decider.start(holding = lastOpened?.id)
        decision = ScanDecision.Nothing
        unknownCode = null
        if (backStack.last() is Screen.Sticker) backStack.removeLast()
        if (backStack.last() != Screen.Scan) backStack.add(Screen.Scan)
    }

    /** Returns true if this frame found a sticker, so the phone should vibrate. */
    fun onFrame(frame: ScanFrame): Boolean {
        if (backStack.last() != Screen.Scan || unknownCode != null) return false
        decision = decider.onFrame(frame, started.elapsedNow().inWholeMilliseconds)
        val found = decision.open ?: return false
        choose(found)
        return true
    }

    /** Opens a code, or asks for its printed code if it has never been seen before. */
    fun choose(code: ScannedCode) {
        lastOpened = code
        val known = readings.firstOrNull { it.sticker?.id == code.id }
        when {
            known != null -> open(known)
            code is ScannedCode.Inabox -> open(Reading(code.printedCode, code))
            code is ScannedCode.Other -> unknownCode = code
        }
    }

    fun useUnknownCode(printedCode: String) {
        val code = unknownCode ?: return
        unknownCode = null
        open(Reading(printedCode, code))
    }

    fun keepScanning() {
        unknownCode = null
        decider.start(holding = lastOpened?.id)
    }

    fun openTyped(printedCode: String) {
        open(readings.firstOrNull { it.printedCode == printedCode } ?: Reading(printedCode, sticker = null))
    }

    fun open(reading: Reading) {
        readings.remove(reading)
        readings.add(0, reading)
        // The sticker page replaces the camera, so Back never lands on a scan that reopens it.
        if (backStack.last() == Screen.Scan) backStack.removeLast()
        backStack.add(Screen.Sticker(reading))
    }

    fun back() {
        if (backStack.size > 1) backStack.removeLast()
    }
}
