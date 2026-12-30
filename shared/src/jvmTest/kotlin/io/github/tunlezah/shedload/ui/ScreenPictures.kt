package io.github.tunlezah.shedload.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import io.github.tunlezah.shedload.BackupState
import io.github.tunlezah.shedload.Errand
import io.github.tunlezah.shedload.ImportState
import io.github.tunlezah.shedload.Screen
import io.github.tunlezah.shedload.backup.BackupFacts
import io.github.tunlezah.shedload.backup.BackupOverview
import io.github.tunlezah.shedload.data.BinnedItem
import io.github.tunlezah.shedload.data.BoxName
import io.github.tunlezah.shedload.data.BoxRow
import io.github.tunlezah.shedload.data.BoxSummary
import io.github.tunlezah.shedload.data.FoundItem
import io.github.tunlezah.shedload.data.HistoryEntry
import io.github.tunlezah.shedload.data.ItemAction
import io.github.tunlezah.shedload.data.ItemRow
import io.github.tunlezah.shedload.data.ItemSummary
import io.github.tunlezah.shedload.data.OnPhone
import io.github.tunlezah.shedload.data.PhotoRow
import io.github.tunlezah.shedload.data.TestInventory
import io.github.tunlezah.shedload.data.planImport
import io.github.tunlezah.shedload.data.readInventoryFile
import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.platform.CameraStatus
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.scan.ScanDecider
import io.github.tunlezah.shedload.scan.ScanDecision
import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.sticker.TestStickers
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import org.jetbrains.skia.Color as SkiaColor
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/** Draws every screen to `shared/build/screens`, to look at. A crash or a blank picture fails. */
class ScreenPictures {
    private val store = TestInventory()
    private val photos = runBlocking { List(3) { assertNotNull(store.photos.save(colouredPhoto(it))) } }

    @AfterTest
    fun close() = store.close()

    @Test
    fun light() = drawAll("light", dark = false, fontScale = 1f)

    @Test
    fun dark() = drawAll("dark", dark = true, fontScale = 1f)

    @Test
    fun lightWithLargeText() = drawAll("light-text200", dark = false, fontScale = 2f)

    @Test
    fun darkWithLargeText() = drawAll("dark-text200", dark = true, fontScale = 2f)

    private fun drawAll(variant: String, dark: Boolean, fontScale: Float) {
        fun draw(name: String, sideways: Boolean = false, content: @Composable () -> Unit) =
            draw("$name-$variant", dark, fontScale, sideways, content)

        val messages = SnackbarHostState()
        draw("home") { HomeScreen(boxes, 2, messages, {}, {}, {}, {}, {}, {}, {}, {}) }
        draw("home-empty") { HomeScreen(emptyList(), 0, messages, {}, {}, {}, {}, {}, {}, {}, {}) }
        draw("home-message") {
            HomeScreen(boxes, 0, messages, {}, {}, {}, {}, {}, {}, {}, {})
            LaunchedEffect(Unit) { messages.showSnackbar("2 items moved out of N1", "Undo") }
        }
        draw("find") { FindScreen(found, "drill", {}, messages, {}, {}) }
        draw("find-nothing") { FindScreen(found, "rake", {}, messages, {}, {}) }
        draw("find-start") { FindScreen(found, "", {}, messages, {}, {}) }
        draw("box") { Box(items, rows) }
        draw("box-empty") { Box(emptyList(), emptyList()) }
        draw("shed") { Box(items.take(2), rows.take(1), shed, boxes.take(2)) }
        draw("shed-empty") { Box(emptyList(), emptyList(), shed) }
        draw("choose") { ChooseBoxScreen("Where to?", boxes, {}, {}, {}) }
        draw("choose-nothing") { ChooseBoxScreen("Kept in", emptyList(), {}, {}, {}, {}) }
        draw("new-place") { NewBoxScreen(Screen.NewBox(code = null), true, boxes, SnackbarHostState(), {}, { _, _ -> }, {}) }
        draw("edit-place") { EditBoxScreen(shed, boxes, SnackbarHostState(), { _, _, _ -> }, {}, {}) }
        draw("scan-put-in") { Scan(CameraStatus.Allowed, ScanDecision.Nothing, Errand.PutInto(shed.label)) }
        draw("new-box") { NewBoxScreen(Screen.NewBox("N1", errand = Errand.PutInto(shed.label), photos = photos), true, boxes, SnackbarHostState(), {}, { _, _ -> }, {}) }
        draw("edit-box") { EditBoxScreen(box, boxes + summary(5, null, "Grey tool box", listOf(shedName), 1, 14, null), SnackbarHostState(), { _, _, _ -> }, {}, {}) }
        draw("item") { ItemScreen(item, box, rows.take(1), history, {}, {}, {}, {}, {}, {}, {}) }
        draw("edit-item") { EditItemScreen(item, SnackbarHostState(), {}, {}) }
        draw("import") { Import(ImportState.NoFile) }
        draw("import-ready") { Import(ImportState.Ready(imported, planImport(imported, phone))) }
        draw("bin") { BinScreen(binned, messages, {}, {}) }
        draw("backup") { Backup(BackupState.Start("Backup saved and checked: 4 boxes and 340 items, with 12 photos."), now) }
        draw("backup-first") { Backup(BackupState.Start(), BackupOverview(now.now, null, emptyList())) }
        draw("backup-compare") { Backup(BackupState.Ready(backup), now) }
        draw("backup-saving") { Backup(BackupState.Saving, now) }
        draw("photo") { PhotoScreen(rows, 1, {}, {}, {}) }
        draw("take-photos") { TakePhotosScreen(remember { FakeCamera() }, remember { FakePhotoInput() }, 2, 0, {}, {}, {}) }
        draw("take-photos-sideways", sideways = true) {
            TakePhotosScreen(remember { FakeCamera() }, remember { FakePhotoInput() }, 0, 0, {}, {}, {})
        }
        draw("scan-two") { Scan(CameraStatus.Allowed, twoStickers()) }
        draw("scan-sideways", sideways = true) { Scan(CameraStatus.Allowed, twoStickers()) }
        draw("scan-moving") { Scan(CameraStatus.Allowed, ScanDecision.Nothing, Errand.Move(listOf("a", "b"), listOf(2), box.label)) }
        draw("scan-not-allowed") { Scan(CameraStatus.NotAllowed, ScanDecision.Nothing) }
    }

    // Made-up contents

    private val shedName = BoxName(4, null, "Right side shed")
    private val toolBoxName = BoxName(5, null, "Grey tool box")

    private fun summary(id: Long, code: String?, name: String, inside: List<BoxName>, boxes: Int, items: Int, cover: String?) =
        BoxSummary(BoxName(id, code, name), "", inside, boxes, items, cover, canDelete = false)

    private val boxes = listOf(
        summary(1, "N1", "Drill gear", listOf(toolBoxName, shedName), 0, 14, photos[0].fileName),
        summary(2, "N2", "", emptyList(), 0, 1, null),
        summary(4, null, "Right side shed", emptyList(), 12, 340, photos[2].fileName),
        summary(3, "GARAGE-TOP-1", "Camping and everything for the lake", listOf(shedName), 0, 230, photos[1].fileName),
    )
    private val box = boxes[0].copy(notes = "Too heavy for the top shelf", canDelete = true)
    private val shed = boxes[2].copy(canDelete = true)
    private val items = listOf(
        ItemSummary("a", "Cordless drill", 1, "each", "Makita DF333D", "12 V", photos[2].fileName),
        ItemSummary("b", "Drill battery", 2, "each", "", "", null),
        ItemSummary("c", "Countersunk wood screw", 3, "box", "", "8G x 32 mm", null),
        ItemSummary("d", "Safety glasses", 1, "pair", "", "", null),
    )
    private val found = listOf(
        FoundItem("a", "Cordless drill", "screwdriver; driver", photos[2].fileName, boxes[0]),
        FoundItem("b", "Drill battery", "", null, boxes[3]),
        FoundItem("c", "Drill press", "", null, boxes[2]),
        FoundItem("d", "Masonry bits", "drill bits; concrete", null, boxes[1]),
    )
    private val rows = photos.mapIndexed { i, photo -> PhotoRow(i + 1L, 1, null, photo.fileName, i, photo.takenAt) }
    private val item = ItemRow(
        "a", 1, "Cordless drill", 1, "each", "Power tools", "Makita DF333D", "12 V",
        "screwdriver; driver", "Chuck sticks when cold", null, NOW, null,
    )
    private val history = listOf(
        HistoryEntry(3, ItemAction.Edited, null, null, NOW),
        HistoryEntry(2, ItemAction.Moved, "N2", "N1", NOW - 86_400_000),
        HistoryEntry(1, ItemAction.Added, null, "N2", NOW - 9 * 86_400_000),
    )
    private val binned = listOf(
        BinnedItem("x", "Broken torch", "N1", "Drill gear", NOW),
        BinnedItem("y", "Rusty hinge", null, "Right side shed", NOW),
    )

    private val imported = readInventoryFile(
        """
        box_code,box_name,box_kept_in,item_id,name,quantity,unit,category,brand_model,size_spec,search_words,notes,confidence
        S1,Right side shed,,BCDF2345,Rake,1,each,Garden,,,,,high
        N2,Wooden box,S1,BCDF2346,Nails,1,box,Fasteners,,,,,high
        N1,Drills,S1,BCDF2347,Drill press,1,crate,Power tools,,,,,high
        """.trimIndent().encodeToByteArray(),
    )
    private val phone = OnPhone(listOf(BoxRow(1, "N1", "Drill gear", null, "", null, NOW)), emptyList(), emptySet(), emptySet())

    @Composable
    private fun Import(state: ImportState) =
        ImportScreen(remember { FakeFileInput() }, state, remember { SnackbarHostState() }, {}, { _, _ -> }, {})

    @Composable
    private fun Box(
        items: List<ItemSummary>,
        photos: List<PhotoRow>,
        box: BoxSummary = this.box,
        boxes: List<BoxSummary> = emptyList(),
    ) = BoxScreen(
        box, boxes, items, photos, remember { SnackbarHostState() },
        {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {},
    )

    private val now = BackupOverview(BackupFacts(NOW, 4, 340, 2, 12, 0), NOW, listOf(NOW - 86_400_000))
    private val backup = runBlocking {
        store.inventory.createBox("N1", "Drill gear")!!.let { store.inventory.addItem(it, "Hammer") }
        val file = MemoryFile()
        store.backups.save(file)
        store.backups.open(file)
    }

    @Composable
    private fun Backup(state: BackupState, overview: BackupOverview) =
        BackupScreen(remember { FakeBackupPicker() }, overview, state, remember { SnackbarHostState() }, {}, {}, {}, {}, {}, {})

    private val positions = arrayOf(
        TestStickers.n1.bytes to FramePoint(400f, 350f),
        TestStickers.n2.bytes to FramePoint(620f, 600f),
    )

    private fun twoStickers(): ScanDecision {
        val camera = FakeCamera()
        return ScanDecider().onFrame(camera.frame(*positions), 0)
    }

    @Composable
    private fun Scan(status: CameraStatus, decision: ScanDecision, errand: Errand? = null) {
        val camera = remember { FakeCamera(status) }
        ScanScreen(
            camera, decision, null, errand, { (it as? ScannedCode.Inabox)?.printedCode }, {}, {}, {}, {}, {}, {}, {}, {},
        )
        // The camera opens a frame after the screen does.
        LaunchedEffect(camera) {
            while (status == CameraStatus.Allowed) withFrameNanos { if (camera.isOpen) camera.show(*positions) }
        }
    }

    private fun draw(name: String, dark: Boolean, fontScale: Float, sideways: Boolean, content: @Composable () -> Unit) {
        val (width, height) = if (sideways) 2400 to 1080 else 1080 to 2400
        val scene = ImageComposeScene(width, height, Density(2.625f, fontScale)) {
            CompositionLocalProvider(LocalPhotoStore provides store.photos) { ShedloadTheme(dark, content) }
        }
        try {
            // Lets photos load and animations settle. Each frame is 10 MB outside the Java heap, so
            // close it at once.
            for (frame in 0 until FRAMES) {
                scene.render(frame * 16_000_000L).close()
                Thread.sleep(4)
            }
            val png = scene.render(FRAMES * 16_000_000L).use { checkNotNull(it.encodeToData(EncodedImageFormat.PNG)).bytes }
            assertTrue(png.size > 5_000, "$name looks blank")
            File("build/screens").apply { mkdirs() }.resolve("$name.png").writeBytes(png)
        } finally {
            scene.close()
        }
    }

    private fun colouredPhoto(number: Int) = IncomingPhoto { full, thumbnail ->
        for ((path, width) in listOf(full to 1200, thumbnail to 480)) {
            val jpeg = Surface.makeRasterN32Premul(width, width * 3 / 4).use { surface ->
                val shade = listOf(SkiaColor.makeRGB(196, 160, 110), SkiaColor.makeRGB(90, 130, 150), SkiaColor.makeRGB(120, 140, 90))
                surface.canvas.clear(shade[number])
                val dark = Paint().apply { color = SkiaColor.makeRGB(60, 50, 45) }
                surface.canvas.drawRect(Rect.makeXYWH(width * 0.2f, width * 0.2f, width * 0.6f, width * 0.3f), dark)
                surface.makeImageSnapshot().use { checkNotNull(it.encodeToData(EncodedImageFormat.JPEG)).bytes }
            }
            FileSystem.SYSTEM.write(path) { write(jpeg) }
        }
        NOW
    }

    private companion object {
        const val NOW = 1_798_400_000_000
        const val FRAMES = 40
    }
}
