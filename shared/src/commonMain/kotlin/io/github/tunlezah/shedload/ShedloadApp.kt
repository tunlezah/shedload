package io.github.tunlezah.shedload

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import io.github.tunlezah.shedload.data.BoxSummary
import io.github.tunlezah.shedload.data.PhotoOwner
import io.github.tunlezah.shedload.ui.BackupScreen
import io.github.tunlezah.shedload.ui.BinScreen
import io.github.tunlezah.shedload.ui.BoxScreen
import io.github.tunlezah.shedload.ui.ChooseBoxScreen
import io.github.tunlezah.shedload.ui.EditBoxScreen
import io.github.tunlezah.shedload.ui.EditItemScreen
import io.github.tunlezah.shedload.ui.FindScreen
import io.github.tunlezah.shedload.ui.HomeScreen
import io.github.tunlezah.shedload.ui.ImportScreen
import io.github.tunlezah.shedload.ui.ItemScreen
import io.github.tunlezah.shedload.ui.LocalPhotoMotion
import io.github.tunlezah.shedload.ui.LocalPhotoStore
import io.github.tunlezah.shedload.ui.NewBoxScreen
import io.github.tunlezah.shedload.ui.PhotoScreen
import io.github.tunlezah.shedload.ui.ScanScreen
import io.github.tunlezah.shedload.ui.ShedloadTheme
import io.github.tunlezah.shedload.ui.TakePhotosScreen
import kotlinx.coroutines.flow.Flow

// Quick, because a scanned box has to be open within 0.3 seconds.
private const val PAGE_MS = 200

private val pageChange: ContentTransform
    get() = fadeIn(tween(PAGE_MS)) togetherWith fadeOut(tween(PAGE_MS))

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ShedloadApp(app: Shedload, model: ShedloadModel = viewModel { ShedloadModel(app) }) {
    val navigator = rememberSaveable(saver = model.navigator.saver) { model.navigator }

    ShedloadTheme {
        CompositionLocalProvider(LocalPhotoStore provides app.photos) {
            SharedTransitionLayout {
                CompositionLocalProvider(LocalPhotoMotion provides this) {
                    NavDisplay(
                        backStack = navigator.backStack,
                        onBack = navigator::back,
                        transitionSpec = { pageChange },
                        popTransitionSpec = { pageChange },
                        predictivePopTransitionSpec = { pageChange },
                        sharedTransitionScope = this,
                        entryProvider = screens(app, model),
                    )
                }
            }
        }
    }
}

private fun screens(
    app: Shedload,
    model: ShedloadModel,
): (Screen) -> NavEntry<Screen> = entryProvider {
    val inventory = app.inventory
    val navigator = model.navigator

    entry<Screen.Home> {
        val boxes by latest { inventory.boxes }
        val bin by latest { inventory.bin }
        HomeScreen(
            boxes = boxes,
            binCount = bin.orEmpty().size,
            messages = model.messages,
            onScan = model::startScan,
            onTyped = model::openTyped,
            onOpen = { model.openBox(it.id) },
            onAddPlace = model::startPlace,
            onFind = { navigator.open(Screen.Find) },
            onImport = model::startImport,
            onBin = { navigator.open(Screen.Bin) },
            onBackup = model::openBackupPage,
        )
    }

    entry<Screen.Find> {
        val items by latest { inventory.items }
        var typed by rememberSaveable { mutableStateOf("") }
        FindScreen(
            items = items,
            typed = typed,
            onType = { typed = it },
            messages = model.messages,
            onOpen = { navigator.open(Screen.Item(it.id)) },
            onBack = navigator::back,
        )
    }

    entry<Screen.Scan> { screen ->
        ScanScreen(
            camera = app.camera,
            decision = model.decision,
            question = model.question,
            errand = screen.errand,
            nameOf = model::nameOf,
            onFrame = model::onFrame,
            onChoose = model::choose,
            onTyped = model::openTyped,
            onUseUnknown = model::useUnknownCode,
            onOpenTaken = model::openTaken,
            onKeepScanning = model::keepScanning,
            onList = { screen.errand?.let { navigator.open(Screen.Choose(it)) } },
            onBack = navigator::back,
        )
    }

    entry<Screen.Choose> { screen ->
        val boxes by latest { inventory.boxes }
        ChooseBoxScreen(
            title = when (screen.errand) {
                is Errand.Move -> "Where to?"
                is Errand.PutInto -> "What goes in here?"
            },
            boxes = boxes?.let(screen.errand::candidates),
            // Once the page has changed, a second tap would open the box instead.
            onChoose = { if (navigator.current == screen) model.arrive(it.id) },
            onNewPlace = { model.startPlace(screen.errand, it) },
            onBack = navigator::back,
        )
    }

    // The photos in this key change while the form is open, so it can't identify the page.
    entry<Screen.NewBox>(clazzContentKey = { "NewBox ${it.sticker ?: it.code ?: it.name}" }) { screen ->
        val boxes by latest { inventory.boxes }
        NewBoxScreen(
            form = screen,
            canSave = model.savingPhotos == 0,
            boxes = boxes ?: return@entry,
            messages = model.messages,
            onTakePhotos = { navigator.open(Screen.TakePhotos(owner = null)) },
            onSave = { name, keptIn -> model.createBox(screen, name, keptIn) },
            onBack = { model.abandon(screen) },
        )
    }

    entry<Screen.Box> { screen ->
        val owner = PhotoOwner.Box(screen.id)
        val all by latest { inventory.boxes }
        val box = all?.find { it.id == screen.id } ?: return@entry
        val items by latest { inventory.itemsIn(screen.id) }
        val photos by latest { inventory.photosOf(owner) }
        LaunchedEffect(Unit) { model.opened(screen.id) }
        BoxScreen(
            box = box,
            boxes = all.orEmpty().filter { it.isDirectlyIn(screen.id) },
            items = items ?: return@entry,
            photos = photos ?: return@entry,
            messages = model.messages,
            onAddItem = { model.addItem(screen.id, it) },
            onOpenItem = { navigator.open(Screen.Item(it)) },
            onOpenBox = model::openBox,
            onPutBoxIn = { model.startScan(Errand.PutInto(box.label)) },
            onMove = { ids, boxIds -> model.startScan(Errand.Move(ids, boxIds, box.label)) },
            onRemove = model::removeItems,
            onOpenPhoto = { navigator.open(Screen.Photos(owner, it.id)) },
            onAddPhotos = { navigator.open(Screen.TakePhotos(owner)) },
            onEdit = { navigator.open(Screen.EditBox(screen.id)) },
            onScan = model::startScan,
            onBack = navigator::back,
        )
    }

    entry<Screen.EditBox> { screen ->
        val all by latest { inventory.boxes }
        val box = all?.find { it.id == screen.id } ?: return@entry
        EditBoxScreen(
            box = box,
            boxes = all.orEmpty().filter { it.id != screen.id && !it.isIn(screen.id) },
            messages = model.messages,
            onSave = { name, keptIn, notes -> model.saveBox(screen.id, name, keptIn, notes) },
            onDelete = { model.deleteBox(box.label) },
            onBack = navigator::back,
        )
    }

    entry<Screen.Item> { screen ->
        val owner = PhotoOwner.Item(screen.id)
        val item = latest { inventory.item(screen.id) }.value ?: return@entry
        val all by latest { inventory.boxes }
        val box = all?.find { it.id == item.boxId } ?: return@entry
        val photos by latest { inventory.photosOf(owner) }
        val history by latest { inventory.history(screen.id) }
        ItemScreen(
            item = item,
            box = box,
            photos = photos ?: return@entry,
            history = history.orEmpty(),
            onOpenPhoto = { navigator.open(Screen.Photos(owner, it.id)) },
            onAddPhotos = { navigator.open(Screen.TakePhotos(owner)) },
            onOpenBox = { model.openBox(item.boxId) },
            onEdit = { navigator.open(Screen.EditItem(screen.id)) },
            onMove = { model.startScan(Errand.Move(listOf(screen.id), emptyList(), box.label)) },
            onRemove = { model.removeItems(listOf(screen.id)) },
            onBack = navigator::back,
        )
    }

    entry<Screen.EditItem> { screen ->
        val item by latest { inventory.item(screen.id) }
        EditItemScreen(item ?: return@entry, model.messages, { model.saveItem(screen.id, it) }, navigator::back)
    }

    entry<Screen.TakePhotos> { screen ->
        var added by rememberSaveable { mutableIntStateOf(0) }
        var failed by remember { mutableIntStateOf(0) }
        TakePhotosScreen(
            camera = app.camera,
            input = app.photoInput,
            added = added,
            failed = failed,
            onPhotos = { photos ->
                failed = 0
                model.addPhotos(screen.owner, photos) { stored -> if (stored == null) failed++ else added++ }
            },
            onFailed = { failed = 1 },
            // A photo that arrives late must not close the page underneath as well.
            onDone = { navigator.leave(screen) },
        )
    }

    entry<Screen.Photos> { screen ->
        val photos = latest { inventory.photosOf(screen.owner) }.value ?: return@entry
        PhotoScreen(
            photos = photos,
            startId = screen.startId,
            onCover = (screen.owner as? PhotoOwner.Box)?.let { box -> { model.setCover(box.id, it.id) } },
            onDelete = { model.deletePhoto(it.id, isLast = photos.size == 1) },
            onBack = navigator::back,
        )
    }

    entry<Screen.Import> {
        ImportScreen(
            input = app.fileInput,
            state = model.importing,
            messages = model.messages,
            onPicked = model::readFile,
            onImport = model::importFile,
            onBack = navigator::back,
        )
    }

    entry<Screen.Bin> {
        val items by latest { inventory.bin }
        BinScreen(items, model.messages, model::restoreItem, navigator::back)
    }

    entry<Screen.Backup> {
        // Android may have stopped the app behind this page, which leaves nothing loaded.
        LaunchedEffect(Unit) { model.lookAtBackups() }
        BackupScreen(
            picker = app.backupPicker,
            overview = model.backups,
            state = model.backingUp,
            messages = model.messages,
            onSave = model::saveBackup,
            onOpen = model::openBackup,
            onOpenKept = model::openKept,
            onRestore = model::restoreBackup,
            onStart = model::forgetBackup,
            onBack = navigator::back,
        )
    }
}

/** The boxes that can be the answer. A box can't go into itself, or where it already is. */
private fun Errand.candidates(all: List<BoxSummary>): List<BoxSummary> {
    val possible = all.filter { it.id !in notThese }
    return when (this) {
        is Errand.Move -> possible.filter { boxes.none(it::isIn) }
        is Errand.PutInto -> {
            val around = all.find { it.id == box.id }?.inside.orEmpty().map { it.id }
            possible.filter { !it.isDirectlyIn(box.id) && it.id !in around }
        }
    }
}

/** The newest value from the database, or null until the first one arrives. */
@Composable
private fun <T> latest(flow: () -> Flow<T>) = remember { flow() }.collectAsState(null)
