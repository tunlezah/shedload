package io.github.tunlezah.shedload

import android.Manifest
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app starts and its camera opens. An emulator's camera shows a made-up scene, so this says
 * nothing about reading a real sticker. That needs a phone.
 */
@RunWith(AndroidJUnit4::class)
class AppTest {
    @get:Rule
    val camera: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.CAMERA)

    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test
    fun startsAndOpensTheCamera() {
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("Scan a box")
            assertNotNull("the scan screen", find("Point the camera at a sticker"))
            Thread.sleep(CAMERA_START_MS)
            assertNull("the camera failed", device.findObject(By.textStartsWith("The camera didn")))
            assertNotNull("still scanning", find("Point the camera at a sticker"))
        }
    }

    @Test
    fun aTypedCodeOpensTheNewBoxForm() {
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("Type a code")
            val field = checkNotNull(device.wait(Until.findObject(By.clazz("android.widget.EditText")), WAIT_MS))
            field.text = "n2"
            tap("Open")
            assertNotNull(find("New box"))
        }
    }

    private fun find(text: String) = device.wait(Until.findObject(By.text(text)), WAIT_MS)

    private fun tap(text: String) = checkNotNull(find(text)) { "no \"$text\" on screen" }.click()

    private companion object {
        const val WAIT_MS = 10_000L
        const val CAMERA_START_MS = 4_000L
    }
}
