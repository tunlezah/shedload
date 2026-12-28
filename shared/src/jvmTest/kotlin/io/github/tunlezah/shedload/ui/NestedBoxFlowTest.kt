package io.github.tunlezah.shedload.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import io.github.tunlezah.shedload.Screen
import io.github.tunlezah.shedload.data.BoxSummary
import io.github.tunlezah.shedload.data.KeptIn
import io.github.tunlezah.shedload.scan.FramePoint
import io.github.tunlezah.shedload.sticker.StickerReader
import io.github.tunlezah.shedload.sticker.TestStickers
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class NestedBoxFlowTest {
    private val n1 = TestStickers.n1.bytes to FramePoint(500f, 500f)
    private val app = WholeApp()

    @AfterTest
    fun close() = app.close()

    @Test
    fun aShedNeedsNoStickerButItNeedsAName() = app.run {
        tap("Add a place")
        see("New place")
        onNode(hasText("Make this place")).assertIsNotEnabled()
        type("Name", "Right side shed")
        onNode(hasText("Make this place")).assertIsEnabled()
        tap("Make this place")
        see("Nothing listed yet")
        assertNull(box("Right side shed").code)
        tap("Back")
        see("Right side shed")
    }

    @Test
    fun tappingMakeThisPlaceAgainWhileItFadesAwayMakesOnlyOne() = app.run {
        tap("Add a place")
        type("Name", "Right side shed")
        val form = assertIs<Screen.NewBox>(app.current)
        tap("Make this place")
        see("Nothing listed yet")
        // The old page can still take a tap until it has gone.
        val page = app.current
        val again = runOnUiThread { app.model.createBox(form, "Right side shed", KeptIn.Nothing) }
        waitUntil { again.isCompleted }
        assertEquals(1, boxes().size)
        assertEquals(page, app.current)
    }

    @Test
    fun aHammerSaysWhichToolBoxAndWhichShedItIsIn() {
        val shed = app.box(null, "Right side shed")
        val toolBox = app.box(null, "Grey tool box", shed)
        app.box("N1", "Small hand tools", toolBox, "Hammer")
        app.run {
            tap("Small hand tools")
            see("In Grey tool box in Right side shed")
            tap("Hammer")
            see("Small hand tools")
            see("In Grey tool box in Right side shed")
        }
    }

    @Test
    fun aNewBoxScannedFromTheShedsPageGoesInTheShed() {
        app.box(null, "Right side shed")
        app.run {
            tap("Right side shed")
            tap("Put a box in here")
            see("Putting a box into Right side shed")
            hold(n1)
            see("New box")
            see("Right side shed")
            tap("Make this box")
            see("In Right side shed")
            tap("Back")
            see("1 box")
            assertEquals("In Right side shed", app.boxWithCode("N1").where)
        }
    }

    @Test
    fun aKnownBoxScannedFromTheShedsPageMovesInAndCanComeBack() {
        app.box(null, "Right side shed")
        linkedN1("Drill gear")
        app.run {
            tap("Right side shed")
            tap("Put a box in here")
            hold(n1)
            see("1 box moved in here")
            see("Drill gear")
            assertEquals(listOf(Screen.Home, Screen.Box(box("Right side shed").id)), app.model.navigator.backStack.toList())
            tap("Undo")
            see("Nothing listed yet")
            assertNull(box("Drill gear").where)
        }
    }

    @Test
    fun aBoxesOwnStickerIsIgnoredWhilePuttingABoxIntoIt() {
        linkedN1("Drill gear")
        app.run {
            tap("Drill gear")
            tap("Put a box in here")
            hold(n1)
            hold(n1)
            assertIs<Screen.Scan>(app.current)
            assertEquals(0, app.buzzes)
        }
    }

    @Test
    fun aPlaceWithoutAStickerIsChosenFromAList() {
        val shed = app.box(null, "Right side shed")
        app.box(null, "Left side shed")
        app.box(null, "Grey tool box", shed)
        app.run {
            tap("Left side shed")
            tap("Put a box in here")
            tap("Choose from a list")
            see("What goes in here?")
            notSee("Left side shed")
            type("Find or name a place", "tool right")
            notSee("Right side shed")
            tap("Grey tool box")
            see("1 box moved in here")
            assertEquals("In Left side shed", box("Grey tool box").where)
        }
    }

    @Test
    fun tappingABoxInTheListTwiceStillEndsOnTheShed() {
        val shed = app.box(null, "Right side shed")
        app.box(null, "Grey tool box")
        app.run {
            tap("Right side shed")
            tap("Put a box in here")
            tap("Choose from a list")
            see("What goes in here?")
            val row = onNode(hasText("Grey tool box")).fetchSemanticsNode().config[SemanticsActions.OnClick]
            runOnUiThread { repeat(2) { row.action?.invoke() } }
            see("1 box moved in here")
            waitForIdle()
            assertEquals(Screen.Box(shed), app.current)
        }
    }

    @Test
    fun itemsCanMoveToAShedFromAList() {
        app.box(null, "Right side shed")
        app.box("N1", "Drill gear", null, "Rake", "Hammer")
        app.run {
            tap("Drill gear")
            tap("Rake")
            tap("Move to another box")
            tap("Choose from a list")
            see("Where to?")
            notSee("Drill gear")
            tap("Right side shed")
            see("1 item moved out of N1")
            see("Rake")
            assertIs<Screen.Box>(app.current)
            tap("Undo")
            see("Nothing listed yet")
        }
    }

    @Test
    fun boxesAndItemsMoveTogetherIntoANewPlace() {
        val shed = app.box(null, "Right side shed", null, "Rake")
        app.box("N1", "Drill gear", shed, "Hammer")
        app.run {
            tap("Right side shed")
            see("1 box and 1 item")
            tap("Select")
            tap("Rake")
            see("Remove")
            tap("Drill gear")
            notSee("Remove")
            tap("Move 1 box and 1 item")
            tap("Choose from a list")
            type("Find or name a place", "Garage")
            tap("Make a new place, “Garage”")
            see("New place")
            see("Garage")
            tap("Make it and move 1 box and 1 item")
            see("1 box and 1 item moved out of Right side shed")
            assertEquals("In Garage", box("Drill gear").where)
            assertEquals(2, box("Garage").itemCount)
        }
    }

    @Test
    fun aBoxIsNeverOfferedItselfOrWhatIsInIt() {
        val shed = app.box(null, "Right side shed")
        val toolBox = app.box(null, "Grey tool box", shed)
        app.box("N1", "Drill gear", toolBox)
        app.run {
            tap("Grey tool box")
            tap("Edit Grey tool box")
            tap("Kept in")
            see("Not in another box")
            see("Right side shed")
            notSee("Drill gear")
            notSee("Grey tool box")
            tap("Not in another box")
            tap("Save")
            see("Drill gear")
            assertNull(box("Grey tool box").where)
        }
    }

    @Test
    fun theShedCannotBeOfferedForTheBoxInsideIt() {
        val shed = app.box(null, "Right side shed")
        app.box(null, "Grey tool box", shed)
        app.box(null, "Garage")
        app.run {
            tap("Grey tool box")
            tap("Put a box in here")
            tap("Choose from a list")
            see("Garage")
            notSee("Right side shed")
        }
    }

    @Test
    fun leavingTheListKeepsTheFormAndLeavingTheFormMakesNoPlace() = app.run {
        tap("Type a code")
        type("Box code", "N1")
        tap("Open")
        type("Name", "Drill gear")
        tap("Kept in")
        phoneBack()
        see("Drill gear")
        see("Not in another box")
        tap("Kept in")
        type("Find or name a place", "Garage")
        tap("Make a new place, “Garage”")
        see("Garage, a new place")
        see("Drill gear")
        phoneBack()
        tap("Leave")
        see("Add a place")
        assertEquals(emptyList(), boxes())
    }

    @Test
    fun thePathOpensTheBoxAround() {
        val shed = app.box(null, "Right side shed")
        app.box("N1", "Drill gear", shed)
        app.run {
            tap("Drill gear")
            tap("In Right side shed")
            see("1 box")
            assertEquals(Screen.Box(shed), app.current)
            tap("Drill gear")
            see("In Right side shed")
        }
    }

    @Test
    fun aNewItemIsInSightBelowAShedFullOfBoxes() {
        val shed = app.box(null, "Right side shed")
        repeat(30) { app.box("A$it", "Tub $it", shed) }
        app.run {
            waitForIdle()
            runOnUiThread { app.model.openBox(shed) }
            see("30 boxes")
            for (name in listOf("Rake", "Spade")) {
                onNode(quickAdd).performTextInput(name)
                onNode(quickAdd).performImeAction()
                see(name)
                waitForIdle()
                onNode(hasText(name)).assertIsDisplayed()
            }
        }
    }

    private val quickAdd = hasSetTextAction() and hasText("Add an item")

    private fun linkedN1(name: String) = runBlocking {
        assertNotNull(app.inventory.createBox("N1", name, sticker = StickerReader.read(TestStickers.n1.bytes)))
    }

    private fun boxes(): List<BoxSummary> = runBlocking { app.inventory.boxes.first() }
    private fun box(name: String) = boxes().single { it.label.name == name }
    private fun WholeApp.boxWithCode(code: String) = boxes().single { it.code == code }

    private fun ComposeUiTest.see(text: String) = with(app) { see(text) }
    private fun ComposeUiTest.notSee(text: String) = with(app) { notSee(text) }
    private fun ComposeUiTest.tap(text: String) = with(app) { tap(text) }
    private fun ComposeUiTest.type(field: String, text: String) = with(app) { type(field, text) }
    private fun ComposeUiTest.phoneBack() = with(app) { phoneBack() }
    private fun ComposeUiTest.hold(vararg codes: Pair<ByteArray, FramePoint>) = with(app) { hold(*codes) }
}
