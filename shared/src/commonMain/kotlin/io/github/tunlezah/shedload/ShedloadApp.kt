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
import io.github.tunlezah.shedload.data.PhotoOwner
import io.github.tunlezah.shedload.ui.BinScreen
import io.github.tunlezah.shedload.ui.BoxScreen
import io.github.tunlezah.shedload.ui.EditBoxScreen
import io.github.tunlezah.shedload.ui.EditItemScreen
import io.github.tunlezah.shedload.ui.HomeScreen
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
            onBin = { navigator.open(Screen.Bin) },
        )
    }

    entry<Screen.Scan> { screen ->
        ScanScreen(
            camera = app.camera,
            decision = model.decision,
            question = model.question,
            moving = screen.moving,
            nameOf = model::nameOf,
            onFrame = model::onFrame,
            onChoose = model::choose,
            onTyped = model::openTyped,
            onUseUnknown = model::useUnknownCode,
            onOpenTaken = model::openTaken,
            onKeepScanning = model::keepScanning,
            onBack = navigator::back,
        )
    }

    // The photos in this key change while the form is open, so it can't identify the page.
    entry<Screen.NewBox>(clazzContentKey = { "NewBox ${it.sticker ?: it.code}" }) { screen ->
        val locations by latest { inventory.locations }
        NewBoxScreen(
            code = screen.code,
            moving = screen.moving?.items.orEmpty().size,
            photos = screen.photos,
            canSave = model.savingPhotos == 0,
            locations = locations.orEmpty(),
            onTakePhotos = { navigator.open(Screen.TakePhotos(owner = null)) },
            onSave = { name, location -> model.createBox(screen, name, location) },
            onBack = { model.abandon(screen) },
        )
    }

    entry<Screen.Box> { screen ->
        val owner = PhotoOwner.Box(screen.id)
        val box by latest { inventory.box(screen.id) }
        val items by latest { inventory.itemsIn(screen.id) }
        val photos by latest { inventory.photosOf(owner) }
        LaunchedEffect(Unit) { model.opened(screen.id) }
        BoxScreen(
            box = box ?: return@entry,
            items = items ?: return@entry,
            photos = photos ?: return@entry,
            messages = model.messages,
            onAddItem = { model.addItem(screen.id, it) },
            onOpenItem = { navigator.open(Screen.Item(it)) },
            onMove = { ids -> model.startScan(Moving(ids, screen.id, box?.code.orEmpty())) },
            onRemove = model::removeItems,
            onOpenPhoto = { navigator.open(Screen.Photos(owner, it.id)) },
            onAddPhotos = { navigator.open(Screen.TakePhotos(owner)) },
            onEdit = { navigator.open(Screen.EditBox(screen.id)) },
            onScan = model::startScan,
            onBack = navigator::back,
        )
    }

    entry<Screen.EditBox> { screen ->
        val box by latest { inventory.box(screen.id) }
        val locations by latest { inventory.locations }
        EditBoxScreen(
            box = box ?: return@entry,
            locations = locations.orEmpty(),
            onSave = { name, location, notes -> model.saveBox(screen.id, name, location, notes) },
            onDelete = { model.deleteBox(screen.id, box?.code.orEmpty()) },
            onBack = navigator::back,
        )
    }

    entry<Screen.Item> { screen ->
        val owner = PhotoOwner.Item(screen.id)
        val item = latest { inventory.item(screen.id) }.value ?: return@entry
        val box by latest(item.boxId) { inventory.box(item.boxId) }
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
            onMove = { model.startScan(Moving(listOf(screen.id), item.boxId, box?.code.orEmpty())) },
            onRemove = { model.removeItems(listOf(screen.id)) },
            onBack = navigator::back,
        )
    }

    entry<Screen.EditItem> { screen ->
        val item by latest { inventory.item(screen.id) }
        EditItemScreen(item ?: return@entry, { model.saveItem(screen.id, it) }, navigator::back)
    }

    entry<Screen.TakePhotos> { screen ->
        var added by rememberSaveable { mutableIntStateOf(0) }
        var failed by remember { mutableStateOf(false) }
        TakePhotosScreen(
            camera = app.camera,
            input = app.photoInput,
            added = added,
            failed = failed,
            onPhotos = { photos ->
                model.addPhotos(screen.owner, photos) { stored ->
                    failed = stored == null
                    if (stored != null) added++
                }
            },
            onFailed = { failed = true },
            onDone = navigator::back,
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

    entry<Screen.Bin> {
        val items by latest { inventory.bin }
        BinScreen(items, model.messages, { model.restoreItem(it.id, it.name, it.boxCode) }, navigator::back)
    }
}

/** The newest value from the database, or null until the first one arrives. */
@Composable
private fun <T> latest(key: Any? = Unit, flow: () -> Flow<T>) = remember(key) { flow() }.collectAsState(null)
