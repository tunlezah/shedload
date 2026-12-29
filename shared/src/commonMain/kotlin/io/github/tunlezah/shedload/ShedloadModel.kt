package io.github.tunlezah.shedload

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tunlezah.shedload.backup.BackupFacts
import io.github.tunlezah.shedload.backup.BackupOverview
import io.github.tunlezah.shedload.backup.Backups
import io.github.tunlezah.shedload.backup.CheckedBackup
import io.github.tunlezah.shedload.backup.ChosenFile
import io.github.tunlezah.shedload.backup.OutgoingFile
import io.github.tunlezah.shedload.backup.UnusableBackup
import io.github.tunlezah.shedload.backup.facts
import io.github.tunlezah.shedload.data.BinnedItem
import io.github.tunlezah.shedload.data.BoxLookup
import io.github.tunlezah.shedload.data.BoxName
import io.github.tunlezah.shedload.data.ImportPlan
import io.github.tunlezah.shedload.data.Inventory
import io.github.tunlezah.shedload.data.InventoryFile
import io.github.tunlezah.shedload.data.ItemDetails
import io.github.tunlezah.shedload.data.KeptIn
import io.github.tunlezah.shedload.data.MoveResult
import io.github.tunlezah.shedload.data.PhotoOwner
import io.github.tunlezah.shedload.data.StickerLink
import io.github.tunlezah.shedload.data.UnusableFile
import io.github.tunlezah.shedload.data.readInventoryFile
import io.github.tunlezah.shedload.photos.IncomingPhoto
import io.github.tunlezah.shedload.photos.StoredPhoto
import io.github.tunlezah.shedload.platform.IncomingFile
import io.github.tunlezah.shedload.scan.ScanDecider
import io.github.tunlezah.shedload.scan.ScanDecision
import io.github.tunlezah.shedload.scan.ScanFrame
import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.sticker.StickerReader
import io.github.tunlezah.shedload.ui.contents
import io.github.tunlezah.shedload.ui.count
import io.github.tunlezah.shedload.ui.summary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.IOException
import okio.ByteString.Companion.decodeHex

/** Something only the person can answer before a scan can go on. */
sealed interface ScanQuestion {
    data class UnknownCode(val sticker: ScannedCode.Other) : ScanQuestion
    data class CodeTaken(val boxId: Long, val code: String) : ScanQuestion
}

/** How far the import page has got. */
sealed interface ImportState {
    data object NoFile : ImportState
    data object Reading : ImportState
    data class Unusable(val why: String) : ImportState
    data class Ready(val file: InventoryFile, val plan: ImportPlan) : ImportState
}

// Room for tens of thousands of items.
private const val LARGEST_FILE = 10_000_000

/** What the backup page is doing. */
sealed interface BackupState {
    /** Nothing yet, or [result] says how the last thing went. */
    data class Start(val result: String? = null) : BackupState
    data object Saving : BackupState
    data object Checking : BackupState
    data class Ready(val backup: CheckedBackup) : BackupState
    data object Restoring : BackupState
}

/** What the screens do. Runs on the main thread, and hands every save to [Shedload.scope]. */
class ShedloadModel(
    private val app: Shedload,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    val navigator = Navigator()
    val messages = SnackbarHostState()

    var decision by mutableStateOf(ScanDecision.Nothing)
        private set
    var question by mutableStateOf<ScanQuestion?>(null)
        private set

    /** Photos on their way to storage. A new box waits for them, so that none is left out. */
    var savingPhotos by mutableIntStateOf(0)
        private set

    var importing by mutableStateOf<ImportState>(ImportState.NoFile)
        private set
    private var reading: Job? = null

    var backingUp by mutableStateOf<BackupState>(BackupState.Start())
        private set
    var backups by mutableStateOf<BackupOverview?>(null)
        private set

    private var links by mutableStateOf(emptyMap<String, StickerLink>())
    private val decider = ScanDecider()
    private val started = app.time.markNow()
    private var lastOpened: ScannedCode? = null
    private var lookUp: Job? = null
    private var tapped: Pair<String, Job>? = null

    init {
        viewModelScope.launch {
            app.inventory.stickers.collect { all -> links = all.associateBy { it.stickerId } }
        }
        app.scope.launch {
            runCatching { app.inventory.tidy() }.onFailure { it.printStackTrace() }
            runCatching { app.withBackups { tidy() } }.onFailure { it.printStackTrace() }
        }
    }

    // Scanning

    fun startScan(errand: Errand? = null) {
        stopScan()
        // Move on from a box page, so that scanning box after box doesn't build up a pile of them.
        if (errand == null && navigator.current is Screen.Box) navigator.back()
        navigator.open(Screen.Scan(errand))
    }

    fun onFrame(frame: ScanFrame) {
        val scan = navigator.current as? Screen.Scan ?: return
        if (question != null || lookUp?.isActive == true) return
        // The box that things are leaving is usually right there. It can't be where they are going.
        val ignored = scan.errand?.notThese.orEmpty()
        decision = decider.onFrame(frame, started.elapsedNow().inWholeMilliseconds) { sticker ->
            links[sticker.hex]?.boxId in ignored
        }
        val found = decision.open ?: return
        app.buzzer.buzz()
        choose(found)
    }

    /** The code to show for a sticker, or null if nobody has typed one yet. */
    fun nameOf(code: ScannedCode): String? =
        links[code.id.hex]?.boxCode ?: (code as? ScannedCode.Inabox)?.printedCode

    fun choose(code: ScannedCode) {
        lastOpened = code
        val known = links[code.id.hex]
        if (known != null) arrive(known.boxId) else lookUp(code) { find(code) }
    }

    /** Gives a code from another brand its printed code. */
    fun useUnknownCode(printedCode: String) {
        val code = (question as? ScanQuestion.UnknownCode)?.sticker ?: return
        question = null
        lookUp(code, printedCode) { find(code, printedCode) }
    }

    fun openTaken() {
        val taken = question as? ScanQuestion.CodeTaken ?: return
        question = null
        arrive(taken.boxId)
    }

    fun openTyped(printedCode: String) = lookUp(sticker = null, printedCode) { find(printedCode) }

    fun keepScanning() = stopScan()

    private fun stopScan() {
        decider.start(holding = lastOpened?.id)
        decision = ScanDecision.Nothing
        question = null
    }

    private fun lookUp(
        sticker: ScannedCode?,
        printedCode: String? = (sticker as? ScannedCode.Inabox)?.printedCode,
        find: suspend Inventory.() -> BoxLookup,
    ) {
        if (lookUp?.isActive == true) return
        val from = navigator.current
        lookUp = save(find) { result ->
            // The person may have pressed Back in the meantime.
            if (navigator.current != from) return@save
            when (result) {
                is BoxLookup.Found -> arrive(result.boxId)
                is BoxLookup.CodeTaken -> question = ScanQuestion.CodeTaken(result.boxId, result.code)
                BoxLookup.New -> if (printedCode != null) {
                    navigator.arrive(Screen.NewBox(printedCode, sticker?.payload?.hex(), from.errand))
                } else if (sticker is ScannedCode.Other) {
                    question = ScanQuestion.UnknownCode(sticker)
                }
            }
        }
    }

    /** The person has picked a box, by its sticker, its code or its name. */
    fun arrive(boxId: Long) {
        when (val errand = navigator.current.errand) {
            null -> navigator.arrive(Screen.Box(boxId))
            is Errand.Move -> {
                navigator.arrive(Screen.Box(boxId))
                move(errand, boxId)
            }
            is Errand.PutInto -> {
                navigator.arrive(Screen.Box(errand.box.id))
                putInto(errand.box, boxId)
            }
        }
    }

    // Boxes

    fun openBox(id: Long) {
        navigator.open(Screen.Box(id))
    }

    fun opened(boxId: Long) = save({ opened(boxId) })

    /** @param name already typed, when it comes from a search that found nothing */
    fun startPlace(errand: Errand? = null, name: String = "") =
        navigator.arrive(Screen.NewBox(code = null, errand = errand, name = name))

    fun createBox(form: Screen.NewBox, name: String, keptIn: KeptIn) = once(making(form)) {
        if (!isOpen(form)) return@once Job().apply { complete() }
        save({
            createBox(
                code = form.code,
                name = name,
                keptIn = keptIn,
                sticker = form.sticker?.let { StickerReader.read(it.decodeHex().toByteArray()) },
                photos = form.photos,
            )
        }) { boxId ->
            if (!isOpen(form)) return@save
            if (boxId == null) {
                say("Box ${form.code} already exists")
            } else {
                navigator.replace(Screen.Box(boxId))
                (form.errand as? Errand.Move)?.let { move(it, boxId) }
            }
        }
    }

    private fun making(form: Screen.NewBox) = "make ${form.code}"

    /** A form can still be tapped while it fades away, after the box was made. */
    private fun isOpen(form: Screen.NewBox) = navigator.current.let { it is Screen.NewBox && it.code == form.code }

    /** Leaves the form, and the photos taken for a box that will never exist. */
    fun abandon(form: Screen.NewBox) {
        if (!isOpen(form)) return
        navigator.back()
        // A box that is being made this very moment does exist, and the photos are its own.
        if (!isBusy(making(form))) discard(form.photos)
    }

    private fun discard(photos: List<StoredPhoto>) {
        app.scope.launch { app.photos.delete(photos.map { it.fileName }) }
    }

    fun saveBox(id: Long, name: String, keptIn: KeptIn, notes: String) {
        save({ updateBox(id, name, keptIn, notes) }) { navigator.leave(Screen.EditBox(id)) }
    }

    fun deleteBox(box: BoxName) = once("delete ${box.id}") {
        val id = box.id
        save({ deleteBox(id) }) { deleted ->
            if (deleted) {
                navigator.close { it == Screen.Box(id) || it == Screen.EditBox(id) || (it as? Screen.TakePhotos)?.owner == PhotoOwner.Box(id) }
                say("${box.title} deleted")
            } else if (navigator.current == Screen.EditBox(id)) {
                say("${box.title} isn’t empty, so it can’t be deleted")
            }
        }
    }

    // Items

    fun addItem(boxId: Long, name: String) = save({ addItem(boxId, name) })

    fun saveItem(id: String, details: ItemDetails) = save({ editItem(id, details) }) { navigator.leave(Screen.EditItem(id)) }

    fun removeItems(ids: List<String>) = save({ removeItems(ids) }) {
        navigator.close { it is Screen.Item && it.id in ids }
        say("${count(ids.size, "item")} removed", "Undo") { save({ restoreItems(ids) }) }
    }

    fun restoreItem(item: BinnedItem) = save({ restoreItems(listOf(item.id)) }) {
        say("${item.name} is back in ${item.boxCode ?: item.boxName}")
    }

    private fun move(errand: Errand.Move, toBox: Long) = save({ move(errand.items, errand.boxes, toBox) }) { result ->
        report(result) { "${contents(it.boxCount, it.itemCount)} moved out of ${errand.from.short}" }
    }

    private fun putInto(box: BoxName, boxId: Long) = save({ move(emptyList(), listOf(boxId), box.id) }) { result ->
        report(result) { "1 box moved in here" }
    }

    private fun report(result: MoveResult, describe: (MoveResult.Moved) -> String) = when (result) {
        is MoveResult.Moved -> say(describe(result), "Undo") { save({ undo(result) }) }
        MoveResult.AlreadyThere -> say("Already in here")
        MoveResult.IntoItself -> say("A box can’t go inside itself, or inside a box that it holds")
    }

    // Importing

    fun startImport() {
        importing = ImportState.NoFile
        navigator.open(Screen.Import)
    }

    fun readFile(incoming: IncomingFile) {
        reading?.cancel()
        importing = ImportState.Reading
        reading = viewModelScope.launch {
            importing = try {
                val file = withContext(Dispatchers.Default) { readInventoryFile(incoming.read(LARGEST_FILE)) }
                ImportState.Ready(file, app.inventory.plan(file))
            } catch (e: UnusableFile) {
                ImportState.Unusable(e.message.orEmpty())
            } catch (e: IOException) {
                e.printStackTrace()
                ImportState.Unusable("This file couldn’t be opened, or it is too big to be an inventory file.")
            }
        }
    }

    /** @param useFile whether the file wins where it disagrees with the phone */
    fun importFile(ready: ImportState.Ready, useFile: Boolean) = once("import") {
        // The page can still be tapped while it fades away.
        if (importing != ready) return@once Job().apply { complete() }
        save({ import(ready.file, useFile) }) { done ->
            importing = ImportState.NoFile
            navigator.leave(Screen.Import)
            say(done.summary(useFile))
        }
    }

    // Photos

    /** @param onSaved gets null for a photo that couldn't be saved */
    fun addPhotos(owner: PhotoOwner?, photos: List<IncomingPhoto>, onSaved: (StoredPhoto?) -> Unit) {
        val done = Channel<StoredPhoto?>(Channel.UNLIMITED)
        savingPhotos++
        // Undispatched, so that photos taken one after another also queue up in that order.
        app.scope.launch(start = CoroutineStart.UNDISPATCHED) {
            app.addPhotos(photos, owner) { done.trySend(it) }
            done.close()
        }
        viewModelScope.launch {
            var failed = 0
            for (stored in done) {
                if (stored == null) failed++
                if (stored != null && owner == null && !navigator.addToNewBox(stored)) discard(listOf(stored))
                onSaved(stored)
            }
            savingPhotos--
            // The camera page says so itself, if it is still there.
            if (failed > 0 && navigator.current !is Screen.TakePhotos) say("${count(failed, "photo")} couldn’t be saved")
        }
    }

    fun deletePhoto(id: Long, isLast: Boolean): Job {
        val page = navigator.current
        return save({ deletePhoto(id) }) { if (isLast) navigator.leave(page) }
    }

    fun setCover(boxId: Long, photoId: Long) = save({ setCover(boxId, photoId) }) { say("This is the box’s cover now") }

    // Backups

    fun openBackupPage() {
        forgetBackup()
        navigator.open(Screen.Backup)
    }

    fun lookAtBackups() {
        viewModelScope.launch {
            backups = app.scope.async { runCatching { app.backups.overview() } }.await().onFailure { it.printStackTrace() }.getOrNull()
        }
    }

    /** Back to the start of the page, unless something is still going on. */
    fun forgetBackup() {
        if (backingUp is BackupState.Ready || backingUp is BackupState.Start) backingUp = BackupState.Start()
    }

    fun saveBackup(to: OutgoingFile) = backUp(
        BackupState.Saving,
        { save(to) },
        failed = "The backup couldn’t be saved and checked, so don’t rely on that file. Check that there is free space, or choose another place.",
    ) { BackupState.Start(it.saved()) }

    fun openBackup(file: ChosenFile) = backUp(BackupState.Checking, { open(file) }, CANT_OPEN) { BackupState.Ready(it) }

    fun openKept(time: Long) = backUp(BackupState.Checking, { openKept(time) }, CANT_OPEN) { BackupState.Ready(it) }

    fun restoreBackup(ready: BackupState.Ready) {
        // The page can still be tapped while it fades away.
        if (backingUp != ready) return
        // An Undo from before would now undo something else.
        messages.currentSnackbarData?.dismiss()
        backUp(
            BackupState.Restoring,
            { restore(ready.backup) },
            failed = "The backup couldn’t be restored, so nothing has changed. Check that the phone has free space.",
        ) {
            navigator.close { it != Screen.Home }
            say("${ready.backup.contents.facts.run { contents(boxes, items) }} restored")
            BackupState.Start()
        }
    }

    private fun <T> backUp(doing: BackupState, work: suspend Backups.() -> T, failed: String, after: (T) -> BackupState) {
        if (backingUp !is BackupState.Start && backingUp !is BackupState.Ready) return
        backingUp = doing
        viewModelScope.launch {
            val done = app.scope.async { runCatching { app.withBackups(work) } }.await()
            backingUp = done.fold(after) {
                it.printStackTrace()
                BackupState.Start((it as? UnusableBackup)?.message ?: failed)
            }
            (backingUp as? BackupState.Start)?.result?.let { if (navigator.current != Screen.Backup) say(it) }
            lookAtBackups()
        }
    }

    private fun BackupFacts.saved() = "Backup saved and checked: ${contents(boxes, items)}${if (photos > 0) ", with ${count(photos, "photo")}" else ""}." +
        if (missing > 0) " ${count(missing, "photo")} couldn’t be read on this phone, so the backup doesn’t have all of ${if (missing == 1) "it" else "them"}." else ""

    /** Runs [work] to its end even if the person leaves, then [after] if the app is still open. */
    private fun <T> save(work: suspend Inventory.() -> T, after: (T) -> Unit = {}): Job = viewModelScope.launch {
        app.scope.async { runCatching { app.inventory.work() } }.await().onSuccess(after).onFailure {
            it.printStackTrace()
            say("That couldn’t be saved. Check that the phone has free space.")
        }
    }

    /** Ignores a second tap while the first is still being saved. */
    private fun once(what: String, start: () -> Job): Job {
        tapped?.let { (_, job) -> if (isBusy(what)) return job }
        return start().also { tapped = what to it }
    }

    private fun isBusy(what: String) = tapped?.let { (before, job) -> before == what && job.isActive } == true

    private fun say(text: String, action: String? = null, onAction: () -> Unit = {}) {
        viewModelScope.launch {
            // The newest message matters most, and its Undo has to be the one on screen.
            messages.currentSnackbarData?.dismiss()
            val duration = if (action == null) SnackbarDuration.Short else SnackbarDuration.Long
            if (messages.showSnackbar(text, action, duration = duration) == SnackbarResult.ActionPerformed) onAction()
        }
    }

    private companion object {
        const val CANT_OPEN = "That file couldn’t be opened. Check that the phone has free space for a copy of it."
    }
}
