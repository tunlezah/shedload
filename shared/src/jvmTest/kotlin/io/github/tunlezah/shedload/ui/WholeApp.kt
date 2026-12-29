package io.github.tunlezah.shedload.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import io.github.tunlezah.shedload.Screen
import io.github.tunlezah.shedload.Shedload
import io.github.tunlezah.shedload.ShedloadApp
import io.github.tunlezah.shedload.ShedloadModel
import io.github.tunlezah.shedload.data.KeptIn
import io.github.tunlezah.shedload.data.TestInventory
import io.github.tunlezah.shedload.scan.FramePoint
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

/** The whole app at phone size, with its real database. Only the camera and photos are pretend. */
@OptIn(ExperimentalTestApi::class)
class WholeApp : AutoCloseable {
    private val store = TestInventory()
    private val clock = TestTimeSource()
    val camera = FakeCamera()
    val photoInput = FakePhotoInput()
    val fileInput = FakeFileInput()
    val backupPicker = FakeBackupPicker()
    var buzzes = 0
        private set
    val inventory get() = store.inventory
    val photos get() = store.photos
    lateinit var model: ShedloadModel
        private set
    val current: Screen get() = model.navigator.current

    /** How much of the screen an open keyboard takes. */
    var keyboard by mutableStateOf(0.dp)
    private val backGesture = DirectNavigationEventInput()
    private val phone = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(backGesture) }
    }

    private val shedload = Shedload(
        camera = camera,
        photoInput = photoInput,
        fileInput = fileInput,
        buzzer = { buzzes++ },
        inventory = store.inventory,
        photos = store.photos,
        backups = store.backups,
        backupPicker = backupPicker,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        time = clock,
    )

    fun run(screen: Size = portrait, fontScale: Float = 1f, test: ComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(screen, Density(PHONE_DENSITY, fontScale)) {
            setContent {
                val scope = rememberCoroutineScope()
                CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides phone) {
                    Box(Modifier.padding(bottom = keyboard)) {
                        ShedloadApp(shedload, remember { ShedloadModel(shedload, scope).also { model = it } })
                    }
                }
            }
            test()
        }

    fun failToSave(table: String) = runBlocking { store.failToSave(table) }

    /** @param code null for a place */
    fun box(code: String?, name: String = "", keptIn: Long? = null, vararg items: String): Long = runBlocking {
        val id = checkNotNull(inventory.createBox(code, name, keptIn?.let { KeptIn.Box(it) } ?: KeptIn.Nothing))
        items.forEach { inventory.addItem(id, it) }
        id
    }

    fun ComposeUiTest.see(text: String) = waitUntil("\"$text\" to be on screen", 10_000) {
        onAllNodes(hasText(text) or hasContentDescription(text)).fetchSemanticsNodes().isNotEmpty()
    }

    fun ComposeUiTest.notSee(text: String) = waitUntil("\"$text\" to be gone", 10_000) {
        onAllNodes(hasText(text) or hasContentDescription(text)).fetchSemanticsNodes().isEmpty()
    }

    fun ComposeUiTest.tap(text: String) {
        see(text)
        onNode(hasText(text) or hasContentDescription(text)).performClick()
        waitForIdle()
    }

    /** The phone's own Back gesture. */
    fun ComposeUiTest.phoneBack() {
        runOnUiThread { backGesture.backCompleted() }
        waitForIdle()
    }

    fun ComposeUiTest.type(field: String, text: String) {
        see(field)
        onNode(hasSetTextAction() and hasText(field)).run {
            performTextClearance()
            performTextInput(text)
        }
        waitForIdle()
    }

    /** Points the camera at [codes] for a third of a second. */
    fun ComposeUiTest.hold(vararg codes: Pair<ByteArray, FramePoint>) {
        repeat(10) {
            runOnUiThread { if (camera.isOpen) camera.show(*codes) }
            clock += 33.milliseconds
        }
        waitForIdle()
    }

    /** Points the camera at nothing for long enough to forget the last sticker. */
    fun ComposeUiTest.lookAway() {
        hold()
        clock += 2_000.milliseconds
        hold()
    }

    override fun close() = store.close()

    companion object {
        // A Motorola Edge 60 Fusion, roughly.
        const val PHONE_DENSITY = 2.75f
        val portrait = Size(1220f, 2712f)
        val landscape = Size(2712f, 1220f)
    }
}
