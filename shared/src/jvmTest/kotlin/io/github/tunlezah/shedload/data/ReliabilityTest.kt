package io.github.tunlezah.shedload.data

import io.github.tunlezah.shedload.sticker.ScannedCode
import io.github.tunlezah.shedload.sticker.StickerReader
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem

/** Nothing may be lost, whatever a person does and in whatever order. */
class ReliabilityTest {
    private val test = TestInventory()
    private val inventory get() = test.inventory

    @AfterTest
    fun close() = test.close()

    @Test
    fun aSavedChangeIsOnTheDiskBeforeTheAppSaysSo() = runBlocking {
        inventory.createBox("N1")
        assertEquals("2", test.setting("synchronous"), "2 is FULL. With less, a flat battery can undo the last changes.")
        assertEquals("1", test.setting("foreign_keys"))
    }

    @Test
    fun aPlaceCanGoIntoANewPlaceWithTheSameName() = runBlocking {
        val shed = assertNotNull(inventory.createBox(code = null, name = "Shed"))
        inventory.updateBox(shed, "Shed", KeptIn.NewPlace("shed"), "")
        assertEquals("In shed", box(shed).where)
        assertEquals(2, inventory.boxes.first().size)
    }

    @Test
    fun photosOnAFormLeftOpenForAWeekAreNotSweptUp() = runBlocking {
        val photo = assertNotNull(test.photos.save(fakePhoto()))
        test.photos.sweep(emptySet(), Clock.System.now().toEpochMilliseconds() + 7.days.inWholeMilliseconds)
        assertTrue(FileSystem.SYSTEM.exists(test.photos.full(photo.fileName)))
    }

    /**
     * Makes, moves, edits, undoes, removes and deletes at random, and keeps its own simple record of
     * what should be where. The app has to agree with it all the way.
     */
    @Test
    fun noOrderOfNestingLosesAnything() = runBlocking { for (seed in 1..4) nestAtRandom(Random(seed)) }

    private suspend fun nestAtRandom(random: Random) {
        val parents = inventory.boxes.first().associateTo(mutableMapOf()) { it.id to it.inside.firstOrNull()?.id }
        val items = inventory.items.first().associateTo(mutableMapOf()) { it.id to it.box.id }
        val binned = mutableMapOf<String, Long>()
        fun around(id: Long) = generateSequence(id) { parents[it] }

        repeat(250) { step ->
            val some = parents.keys.randomOrNull(random)
            val other = parents.keys.randomOrNull(random)
            val what = random.nextInt(10)
            if (some == null || other == null || what == 0) {
                val name = "Place ${random.nextLong()}"
                parents[assertNotNull(inventory.createBox(null, name, other?.let { KeptIn.Box(it) } ?: KeptIn.Nothing))] = other
            } else if (what <= 2) {
                items[assertNotNull(inventory.addItem(some, "Item $step"))] = some
            } else if (what <= 6) {
                // Several at once, some of which may hold each other or the place they are going to.
                val boxes = parents.keys.shuffled(random).take(random.nextInt(4))
                val moving = items.keys.shuffled(random).take(random.nextInt(4))
                val result = inventory.move(moving, boxes, other)
                if (boxes.any { it in around(other) }) {
                    assertEquals(MoveResult.IntoItself, result)
                } else if (result is MoveResult.Moved && random.nextBoolean()) {
                    inventory.undo(result)
                } else {
                    boxes.forEach { parents[it] = other }
                    moving.forEach { items[it] = other }
                }
            } else if (what == 7) {
                val name = box(some).label.name
                val saved = runCatching { inventory.updateBox(some, name, KeptIn.Box(other), "Step $step") }.isSuccess
                assertEquals(some !in around(other), saved)
                if (saved) parents[some] = other
            } else if (what == 8) {
                val empty = some !in parents.values && some !in items.values && some !in binned.values
                assertEquals(empty, inventory.deleteBox(some))
                if (empty) parents -= some
            } else {
                items.keys.randomOrNull(random)?.let {
                    inventory.removeItems(listOf(it))
                    binned[it] = items.remove(it)!!
                }
                binned.keys.randomOrNull(random)?.takeIf { random.nextBoolean() }?.let {
                    inventory.restoreItems(listOf(it))
                    items[it] = binned.remove(it)!!
                }
            }

            val boxes = inventory.boxes.first()
            assertEquals(parents, boxes.associate { it.id to it.inside.firstOrNull()?.id }, "step $step")
            assertEquals(items, inventory.items.first().associate { it.id to it.box.id }, "step $step")
            for (box in boxes) {
                assertEquals(around(box.id).drop(1).toList(), box.inside.map { it.id })
                assertEquals(items.values.count { box.id in around(it) }, box.itemCount)
                assertEquals(parents.keys.count { it != box.id && box.id in around(it) }, box.boxCount)
            }
        }
        inventory.restoreItems(binned.keys.toList())
        test.reopen()
        assertEquals(items + binned, inventory.items.first().associate { it.id to it.box.id })
        assertEquals(0, test.brokenLinks())
    }

    @Test
    fun boxesFiveHundredDeepStillWork() = runBlocking {
        var inner: Long? = null
        val ids = List(500) { depth ->
            assertNotNull(inventory.createBox(null, "Place $depth", inner?.let { KeptIn.Box(it) } ?: KeptIn.Nothing)).also { inner = it }
        }
        assertNotNull(inventory.addItem(ids.last(), "Needle"))
        assertEquals(500, inventory.items.first().single().box.let { it.inside.size + 1 })
        assertEquals(499 to 1, box(ids.first()).let { it.boxCount to it.itemCount })
        assertEquals(MoveResult.IntoItself, inventory.move(emptyList(), listOf(ids.first()), ids.last()))
        assertIs<MoveResult.Moved>(inventory.move(emptyList(), listOf(ids[250]), ids[0]))
        assertEquals(499 to 1, box(ids.first()).let { it.boxCount to it.itemCount })
    }

    /** Every code an Inabox sticker can carry, each with an ID that isn't valid text. */
    @Test
    fun everyStickerOpensItsOwnBoxAndNoOther() = runBlocking {
        val random = Random(1)
        val codes = ('A'..'Z').flatMap { letter -> ('0'..'9').map { "$letter$it" } }
        val stickers = codes.map { code -> sticker(code, random.nextBytes(16), random.nextBytes(64)) }
        val boxes = stickers.map { assertNotNull(inventory.createBox(it.printedCode, sticker = it)) }
        test.reopen()
        assertEquals(boxes.map { BoxLookup.Found(it) }, stickers.map { inventory.find(it) })
        // A second pack has the same codes with other IDs.
        for ((i, code) in codes.withIndex()) {
            assertEquals(BoxLookup.CodeTaken(boxes[i], code), inventory.find(sticker(code, random.nextBytes(16), random.nextBytes(64))))
        }
    }

    private fun sticker(code: String, id: ByteArray, rest: ByteArray) = assertIs<ScannedCode.Inabox>(
        StickerReader.read("12160a10".hexToByteArray() + id + "1202".hexToByteArray() + code.encodeToByteArray() + "1a40".hexToByteArray() + rest),
    )

    private suspend fun box(id: Long) = inventory.boxes.first().single { it.id == id }
}
