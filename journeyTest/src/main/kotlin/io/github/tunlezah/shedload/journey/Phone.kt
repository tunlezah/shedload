package io.github.tunlezah.shedload.journey

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.ByteArrayOutputStream
import org.junit.rules.TestWatcher
import org.junit.runner.Description

const val APP = "io.github.tunlezah.shedload"
private const val WAIT_MS = 20_000L

/** The phone as a person sees it, with the app freshly installed. Logs the screen if a test fails. */
class Phone : TestWatcher() {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    override fun starting(description: Description) {
        // Other apps on a slow emulator stop responding now and then, and Android says so on top of
        // everything. A crash of this app still fails the test.
        shell("settings put global hide_error_dialogs 1")
        wipe()
    }

    /** Leaves the app as it is right after it was installed. */
    fun wipe() {
        shell("pm clear $APP")
        shell("pm grant $APP android.permission.CAMERA")
        open()
    }

    override fun failed(e: Throwable, description: Description) {
        val screen = ByteArrayOutputStream().also(device::dumpWindowHierarchy).toString()
        Regex("<node [^>]*>").findAll(screen).forEach { node ->
            val parts = Regex("""(text|content-desc|class|package|enabled|bounds)="([^"]+)"""").findAll(node.value)
            Log.e("OnScreen", parts.joinToString(" ") { it.groupValues[2] })
        }
    }

    fun open() {
        shell("am start -W -n $APP/.MainActivity")
        find(By.text("Scan a box"))
    }

    fun stopApp() {
        shell("am force-stop $APP")
    }

    fun find(what: BySelector): UiObject2 =
        checkNotNull(device.wait(Until.findObject(what), WAIT_MS)) { "not on screen: $what" }

    fun find(text: String) = find(By.text(text))

    fun has(what: BySelector) = device.hasObject(what)

    fun tap(text: String) {
        waitUntil("\"$text\" can be tapped") {
            // The words are inside the button, and only the button knows that it is switched off.
            val words = find(text)
            val on = words.isEnabled && words.parent?.isEnabled != false
            if (on) words.click()
            on
        }
    }

    /** The first text field on the page. */
    fun type(text: String) {
        waitUntil("the field takes text") {
            find(field).text = text
            true
        }
    }

    fun focusField() = waitUntil("the field can be tapped") {
        find(field).click()
        true
    }

    fun pressEnter() = device.pressEnter()

    fun pressBack() = device.pressBack()

    /** Scrolls down through a list and returns every text on the way that starts with [prefix]. */
    fun readList(prefix: String): Set<String> {
        val seen = mutableSetOf<String>()
        val middle = device.displayWidth / 2
        repeat(MOST_SCROLLS) {
            waitUntil("the list can be read") {
                seen += device.findObjects(By.textStartsWith(prefix)).map { it.text }
                true
            }
            device.swipe(middle, device.displayHeight * 6 / 10, middle, device.displayHeight * 3 / 10, 40)
            device.waitForIdle()
        }
        return seen
    }

    fun shell(command: String): String = device.executeShellCommand(command).trim()

    /** Tries again if the page changed under [condition], which Android reports before doing anything. */
    fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_MS
        while (System.currentTimeMillis() < end) {
            val done = try {
                condition()
            } catch (_: StaleObjectException) {
                false
            }
            if (done) return
            Thread.sleep(200)
        }
        error("gave up waiting until $what")
    }

    private companion object {
        const val MOST_SCROLLS = 12
        val field: BySelector = By.clazz("android.widget.EditText")
    }
}
