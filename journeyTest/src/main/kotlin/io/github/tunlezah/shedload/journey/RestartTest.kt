package io.github.tunlezah.shedload.journey

import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val APP = "io.github.tunlezah.shedload"
private const val WAIT_MS = 15_000L

/**
 * What stage 2 has to do: a box with 5 photos and 30 items survives a restart and works in flight
 * mode. The photos come from the emulator's made-up camera, so they say nothing about a real one.
 */
@RunWith(AndroidJUnit4::class)
class RestartTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Before
    fun startEmptyInFlightMode() {
        shell("pm clear $APP")
        shell("pm grant $APP android.permission.CAMERA")
        shell("cmd connectivity airplane-mode enable")
        assertEquals("flight mode", "1", shell("settings get global airplane_mode_on"))
        open()
    }

    @After
    fun leaveFlightMode() {
        shell("cmd connectivity airplane-mode disable")
    }

    @Test
    fun aBoxWithFivePhotosAndThirtyItemsSurvivesARestartInFlightMode() {
        tap(By.text("Type a code"))
        find(By.clazz("android.widget.EditText")).text = "n1"
        tap(By.text("Open"))
        find(By.text("New box"))
        find(By.clazz("android.widget.EditText")).text = "Drill gear"
        tap(By.text("Make this box"))

        tap(By.text("Add photos"))
        tap(By.text("Take a photo"))
        find(By.text("1 photo added"))
        for (number in 2..5) {
            tap(By.text("Take a photo"))
            find(By.text("$number photos added"))
        }
        tap(By.text("Done"))
        find(By.desc("Photo 1 of 5"))

        val names = (1..30).map { "Item $it" }
        tap(By.clazz("android.widget.EditText"))
        for ((index, name) in names.withIndex()) {
            find(By.clazz("android.widget.EditText")).text = name
            // Enter, and the field has to be ready for the next name straight away.
            device.pressKeyCode(KeyEvent.KEYCODE_ENTER)
            find(By.text(if (index == 0) "1 item" else "${index + 1} items"))
        }
        val photosBefore = photoFiles()
        assertEquals("full photos", 5, photosBefore.count { it.endsWith(".jpg") && "thumbnails" !in it })

        shell("am force-stop $APP")
        open()

        find(By.text("30 items"))
        tap(By.text("Drill gear"))
        find(By.desc("Photo 1 of 5"))
        assertEquals("every item", names.toSet(), readList())
        assertEquals("the same photo files", photosBefore, photoFiles())
    }

    /** Back has to ask before it throws away typing, and only then. */
    @Test
    fun thePhonesBackButtonAsksBeforeLosingTyping() {
        tap(By.text("Type a code"))
        find(By.clazz("android.widget.EditText")).text = "n1"
        tap(By.text("Open"))
        find(By.clazz("android.widget.EditText")).text = "Drill gear"
        // The first press may only close the keyboard.
        repeat(2) { if (!device.hasObject(By.text("Leave without saving?"))) device.pressBack() }
        tap(By.text("Stay"))
        tap(By.text("Make this box"))
        find(By.text("Nothing listed yet"))
        device.pressBack()
        find(By.text("Scan a box"))
    }

    /** Scrolls down through the list and returns every item seen on the way. */
    private fun readList(): Set<String> {
        val seen = mutableSetOf<String>()
        repeat(MOST_SCROLLS) {
            seen += device.findObjects(By.textStartsWith("Item ")).map { it.text }
            device.swipe(device.displayWidth / 2, device.displayHeight * 6 / 10, device.displayWidth / 2, device.displayHeight * 3 / 10, 40)
            device.waitForIdle()
        }
        return seen
    }

    /** Checksums and names of the photo files. Debug builds let the shell act as the app. */
    private fun photoFiles() =
        shell("run-as $APP find files/photos -type f -size +1k -exec md5sum {} +").lines().filter { it.isNotBlank() }.sorted()

    private fun open() {
        shell("am start -W -n $APP/.MainActivity")
        find(By.text("Scan a box"))
    }

    private fun find(what: BySelector): UiObject2 =
        checkNotNull(device.wait(Until.findObject(what), WAIT_MS)) { "not on screen: $what" }

    private fun tap(what: BySelector) = find(what).click()

    private fun shell(command: String) = device.executeShellCommand(command).trim()

    private companion object {
        const val MOST_SCROLLS = 12
    }
}
