package io.github.tunlezah.shedload.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import io.github.tunlezah.shedload.Screen
import io.github.tunlezah.shedload.data.details
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class FindFlowTest {
    private val app = WholeApp()

    @AfterTest
    fun close() = app.close()

    @Test
    fun aHammerIsFoundThroughEveryBoxAroundIt() {
        val shed = app.box(null, "Right side shed")
        val toolBox = app.box(null, "Grey tool box", shed)
        app.box("N1", "Small hand tools", toolBox, "Claw hammer", "Pliers")
        app.run {
            tap("Find an item")
            onNode(hasSetTextAction() and hasText(FIELD)).assertIsFocused()
            type(FIELD, "hammer")
            see("Claw hammer")
            see("In Small hand tools in Grey tool box in Right side shed")
            see("Code N1")
            notSee("Pliers")
            tap("Claw hammer")
            see("Move to another box")
            tap("Small hand tools")
            see("2 items")
        }
    }

    @Test
    fun searchWordsFindAnItemByItsOtherName() {
        val box = app.box("N1", "Drill gear", null, "Cordless drill")
        runBlocking {
            val id = app.inventory.itemsIn(box).first().single().id
            val row = assertNotNull(app.inventory.item(id).first())
            app.inventory.editItem(id, row.details().copy(searchWords = "screwdriver; driver"))
        }
        app.run {
            tap("Find an item")
            type(FIELD, "screwdriver")
            see("Cordless drill")
        }
    }

    @Test
    fun comingBackFromAnItemKeepsTheSearch() {
        app.box("N1", "Drill gear", null, "Wood drill", "Masonry drill")
        app.run {
            tap("Find an item")
            type(FIELD, "drill")
            tap("Wood drill")
            see("Move to another box")
            tap("Back")
            see("Masonry drill")
            assertEquals(listOf(Screen.Home, Screen.Find), app.model.navigator.backStack.toList())
        }
    }

    @Test
    fun anItemRemovedFromItsPageLeavesTheResultsAndCanComeBack() {
        app.box("N1", "Drill gear", null, "Wood drill")
        app.run {
            tap("Find an item")
            type(FIELD, "wood")
            tap("Wood drill")
            tap("Remove this item")
            see("1 item removed")
            notSee("Wood drill")
            tap("Undo")
            see("Wood drill")
        }
    }

    @Test
    fun findingNothingSaysSo() {
        app.run {
            tap("Find an item")
            see("No box has any items in it yet.")
            app.box("N1", "Drill gear", null, "Wood drill")
            see("Type part of its name, or one of its search words.")
            type(FIELD, "gear")
            see("No item has that in its name or search words.")
        }
    }

    private fun ComposeUiTest.see(text: String) = with(app) { see(text) }
    private fun ComposeUiTest.notSee(text: String) = with(app) { notSee(text) }
    private fun ComposeUiTest.tap(text: String) = with(app) { tap(text) }
    private fun ComposeUiTest.type(field: String, text: String) = with(app) { type(field, text) }

    private companion object {
        const val FIELD = "What are you looking for?"
    }
}
