package io.github.tunlezah.shedload.journey

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An emulator's camera shows a made-up scene, so nothing here proves that a real one works. */
@RunWith(AndroidJUnit4::class)
class JourneyTest {
    @get:Rule
    val phone = Phone()

    /** What stage 2 has to do. */
    @Test
    fun aBoxWithFivePhotosAndThirtyItemsSurvivesARestartInFlightMode() = with(phone) {
        shell("cmd connectivity airplane-mode enable")
        try {
            assertEquals("flight mode", "1", shell("settings get global airplane_mode_on"))
            newBox("n1", "Drill gear")

            tap("Add photos")
            for (number in 1..5) {
                tap("Take a photo")
                find(if (number == 1) "1 photo added" else "$number photos added")
            }
            tap("Done")
            find(By.desc("Photo 1 of 5"))

            val names = (1..30).map { "Item $it" }
            focusField()
            for ((index, name) in names.withIndex()) {
                type(name)
                // The field has to be ready for the next name straight away.
                pressEnter()
                find(if (index == 0) "1 item" else "${index + 1} items")
            }
            val photosBefore = photoFiles()
            assertEquals("photos and thumbnails", 10, photosBefore.size)

            stopApp()
            open()

            find("30 items")
            tap("Drill gear")
            find(By.desc("Photo 1 of 5"))
            assertEquals("every item", names.toSet(), readList("Item "))
            assertEquals("the same photo files", photosBefore, photoFiles())
        } finally {
            shell("cmd connectivity airplane-mode disable")
        }
    }

    @Test
    fun aHammerInAToolBoxInAShedIsStillThereAfterARestart() = with(phone) {
        tap("Add a place")
        type("Right side shed")
        tap("Make this place")
        find("Nothing listed yet")

        tap("Put a box in here")
        tap("Choose from a list")
        type("Grey tool box")
        tap("Make a new place, “Grey tool box”")
        find("New place")
        tap("Make this place")
        find("In Right side shed")
        focusField()
        type("Hammer")
        pressEnter()
        find("1 item")

        stopApp()
        open()

        find("1 box and 1 item")
        tap("Right side shed")
        tap("Grey tool box")
        tap("Hammer")
        find("In Right side shed")
        Unit
    }

    /** What stage 3 has to do. */
    @Test
    fun aHammerIsFoundWithoutOpeningAnyBox() = with(phone) {
        newBox("n1", "Small hand tools")
        focusField()
        type("Claw hammer")
        pressEnter()
        find("1 item")

        stopApp()
        open()

        tap("Find an item")
        find("Type part of its name, or one of its search words.")
        type("hammer")
        find("In Small hand tools")
        tap("Claw hammer")
        find("Move to another box")
        Unit
    }

    /** Goes through the phone's own file pages, and starts again as a phone that never had the app. */
    @Test
    fun aBackupBringsEverythingBackAfterTheAppIsWiped() = with(phone) {
        tap("Add a place")
        type("Right side shed")
        tap("Make this place")
        find("Nothing listed yet")
        tap("Put a box in here")
        tap("Choose from a list")
        type("Grey tool box")
        tap("Make a new place, “Grey tool box”")
        find("New place")
        tap("Make this place")
        find("In Right side shed")
        tap("Add photos")
        tap("Take a photo")
        find("1 photo added")
        tap("Done")
        focusField()
        type("Hammer")
        pressEnter()
        find("1 item")
        val pictures = photoFiles().map { it.substringBefore(" ") }.sorted()
        assertEquals("a photo and its thumbnail", 2, pictures.size)

        stopApp()
        open()
        find(By.desc("Back up or restore")).click()
        tap("Save a backup")
        find(By.res("android:id/button1")).click()
        find("Backup saved and checked: 2 boxes and 1 item, with 1 photo.")

        wipe()
        find(By.desc("Back up or restore")).click()
        tap("Restore a backup")
        find(By.textStartsWith("Shedload backup")).click()
        tap("Restore")
        find("1 box and 1 item")
        assertEquals("the same photos", pictures, photoFiles().map { it.substringBefore(" ") }.sorted())

        // It has to be on the disk too, not only on the screen.
        stopApp()
        open()
        tap("Right side shed")
        tap("Grey tool box")
        find(By.desc("Photo 1 of 1"))
        tap("Hammer")
        find("In Right side shed")
        Unit
    }

    @Test
    fun theScannerOpensTheCamera() = with(phone) {
        tap("Scan a box")
        waitUntil("the app has the camera open") {
            Regex("Active Camera Clients:[^\\]]*${Regex.escape(APP)}").containsMatchIn(shell("dumpsys media.camera"))
        }
        find("Point the camera at a sticker")
        assertTrue("the camera failed", !has(By.textStartsWith("The camera didn")))
    }

    @Test
    fun thePhonesBackButtonAsksBeforeLosingTyping() = with(phone) {
        tap("Type a code")
        type("n1")
        tap("Open")
        find("New box")
        type("Drill gear")
        // The first press may only close the keyboard.
        repeat(2) { if (!has(By.text("Leave without saving?"))) pressBack() }
        tap("Stay")
        tap("Make this box")
        find("Nothing listed yet")
        pressBack()
        find("Scan a box")
        Unit
    }

    private fun Phone.newBox(code: String, name: String) {
        tap("Type a code")
        type(code)
        tap("Open")
        find("New box")
        type(name)
        tap("Make this box")
        // The form shows the name too, and stays for a moment while it fades. A tap on its field is lost.
        find("Nothing listed yet")
        waitUntil("the form has gone") { !has(By.text("Make this box")) }
        find(name)
    }

    /** Checksums and names of the photo files. Debug builds let the shell act as the app. */
    private fun Phone.photoFiles() =
        shell("run-as $APP find files/photos -type f -exec md5sum {} +").lines().filter { it.isNotBlank() }.sorted()
}
