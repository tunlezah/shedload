package io.github.tunlezah.shedload.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import io.github.tunlezah.shedload.HEADER
import io.github.tunlezah.shedload.Screen
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class ImportFlowTest {
    private val app = WholeApp()
    private val rake = "S1,Right side shed,,BCDF2345,Rake,1,each,Garden,,,,,"
    private val nails = "N1,Drill gear,S1,BCDF2346,Nails,1,box,Fasteners,,,,,"

    @AfterTest
    fun close() = app.close()

    @Test
    fun aFileIsShownFirstAndThenImported() {
        choose(rake, nails)
        app.run {
            tap("Import a file")
            tap("Choose a file")
            see("2 new boxes")
            see("Drill gear, in Right side shed")
            see("2 new items")
            assertEquals(0, boxCount())
            tap("Import")
            see("2 boxes and 2 items added")
            assertEquals(Screen.Home, current())
            tap("Drill gear")
            see("In Right side shed")
            tap("Nails")
            see("Added to N1")
        }
    }

    @Test
    fun theSameFileAgainHasNothingToImport() {
        choose(rake, nails)
        app.run {
            repeat(2) { time ->
                tap("Import a file")
                tap("Choose a file")
                if (time == 0) tap("Import")
            }
            see("Everything that can be used from this file is already in the app.")
            onNode(hasText("Import")).assertIsNotEnabled()
        }
    }

    @Test
    fun aDifferenceIsOnlyOverwrittenWhenAskedFor() {
        app.box("N1", "My drills")
        choose("N1,Drill gear,,,,,,,,,,,")
        app.run {
            tap("Import a file")
            tap("Choose a file")
            see("Different on this phone")
            onNode(hasText("Import")).assertIsNotEnabled()
            tap("Use the file for these")
            onNode(hasText("Import")).assertIsEnabled()
            tap("Import")
            see("1 change made")
            see("Drill gear")
        }
    }

    @Test
    fun aFileThatCantBeUsedSaysWhyAndAnotherCanBeChosen() = app.run {
        tap("Import a file")
        tap("Choose a file")
        see("This file couldn’t be opened, or it is too big to be an inventory file.")
        app.fileInput.chosen = "Shopping\nMilk"
        tap("Choose a file")
        see("This isn’t an inventory file. Its first row has to name the columns.")
        choose(rake)
        tap("Choose a file")
        see("1 new item")
    }

    @Test
    fun badRowsAreListed() {
        choose(rake, nails.replace(",box,", ",crate,"))
        app.run {
            tap("Import a file")
            tap("Choose a file")
            see("To fix in the file")
            see("Row 3 was left out: “crate” isn’t one of the app’s units.")
        }
    }

    private fun choose(vararg rows: String) {
        app.fileInput.chosen = (listOf(HEADER) + rows).joinToString("\n")
    }

    private fun boxCount() = runBlocking { app.inventory.boxes.first().size }

    private fun ComposeUiTest.see(text: String) = with(app) { see(text) }
    private fun ComposeUiTest.tap(text: String) = with(app) { tap(text) }

    private fun ComposeUiTest.current(): Screen {
        waitForIdle()
        return app.current
    }
}
