package io.github.tunlezah.shedload.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import io.github.tunlezah.shedload.Screen
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.encodeUtf8

@OptIn(ExperimentalTestApi::class)
class BackupFlowTest {
    private val app = WholeApp()

    @AfterTest
    fun close() = app.close()

    @Test
    fun aBackupIsSavedShownAndRestored() {
        val shed = app.box(null, "Shed")
        val drills = app.box("N1", "Drill gear", shed, "Drill", "Bits")
        app.run {
            tap("Back up or restore")
            see("No backup has been saved from this phone yet.")
            tap("Save a backup")
            see("Backup saved and checked: 2 boxes and 2 items.")
            assertTrue(Regex("Shedload backup \\d{4}-\\d\\d-\\d\\d \\d{4}\\.zip").matches(app.backupPicker.name!!))

            runBlocking {
                app.inventory.move(emptyList(), listOf(shed), app.box(null, "Farm"))
                app.inventory.addItem(drills, "Rake")
            }
            tap("Restore a backup")
            see("Restore this?")
            // Looking is not restoring.
            tap("Cancel")
            tap("Restore a backup")
            tap("Replace what is here")
            see("2 boxes and 2 items restored")
            assertEquals(Screen.Home, app.current)
            assertEquals(listOf("Drill gear", "Shed"), names())

            // And back again.
            tap("Back up or restore")
            see("From before a restore")
            tap("Put back")
            see("3 boxes and 3 items")
            tap("Replace what is here")
            see("3 boxes and 3 items restored")
            assertEquals(listOf("Drill gear", "Farm", "Shed"), names())
            tap("Drill gear")
            see("In Shed in Farm")
        }
    }

    @Test
    fun anEmptyAppHasNothingToSave() = app.run {
        tap("Back up or restore")
        see("Save a backup")
        onNode(hasText("Save a backup")).assertIsNotEnabled()
    }

    @Test
    fun aFileThatIsNoBackupSaysWhyAndChangesNothing() {
        app.box("N1", "Drill gear")
        app.backupPicker.file.content = "holiday photo".encodeUtf8()
        app.run {
            tap("Back up or restore")
            tap("Restore a backup")
            see("This isn’t a complete Shedload backup. It may be damaged, or only partly copied.")
        }
        assertEquals(listOf("Drill gear"), names())
    }

    @Test
    fun aBackupThatCouldNotBeSavedSaysNotToRelyOnIt() {
        app.box("N1", "Drill gear")
        app.backupPicker.file.broken = true
        app.run {
            tap("Back up or restore")
            tap("Save a backup")
            see("The backup couldn’t be saved and checked, so don’t rely on that file. Check that there is free space, or choose another place.")
            see("No backup has been saved from this phone yet.")
        }
    }

    @Test
    fun aRestoreThatFailsSaysSoAndChangesNothing() {
        app.box("N1", "Drill gear")
        app.run {
            tap("Back up or restore")
            tap("Save a backup")
            see("Backup saved and checked: 1 box.")
            app.box("N2", "Paint")
            tap("Restore a backup")
            see("Restore this?")
            app.failToSave("box")
            tap("Replace what is here")
            see("The backup couldn’t be restored, so nothing has changed. Check that the phone has free space.")
        }
        assertEquals(listOf("Drill gear", "Paint"), names())
    }

    private fun names() = runBlocking { app.inventory.boxes.first() }.map { it.label.title }.sorted()

    private fun ComposeUiTest.see(text: String) = with(app) { see(text) }
    private fun ComposeUiTest.tap(text: String) = with(app) { tap(text) }
}
