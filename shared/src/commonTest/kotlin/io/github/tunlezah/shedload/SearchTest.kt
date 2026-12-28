package io.github.tunlezah.shedload

import io.github.tunlezah.shedload.data.BoxName
import io.github.tunlezah.shedload.data.BoxSummary
import io.github.tunlezah.shedload.data.FoundItem
import io.github.tunlezah.shedload.data.matching
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchTest {
    private val box = BoxSummary(BoxName(1, "N1", "Drill gear"), "", emptyList(), 0, 4, null, canDelete = false)
    private val items = listOf(
        item("Wood screws", "fasteners"),
        item("Phillips screwdriver", "plus; crosshead"),
        item("Cordless drill", "Screwdriver; driver"),
        item("Écrou papillon", "wing nut"),
    )

    @Test
    fun partOfANameIsEnoughWhateverItsCase() {
        assertEquals(listOf("Wood screws"), find("WOOD"))
        assertEquals(listOf("Écrou papillon"), find("écrou"))
    }

    @Test
    fun searchWordsCountAfterNames() =
        assertEquals(listOf("Phillips screwdriver", "Wood screws", "Cordless drill"), find("screw"))

    @Test
    fun everyWordHasToFitButTheOrderDoesNotMatter() {
        assertEquals(listOf("Phillips screwdriver"), find("driver phil"))
        assertEquals(listOf("Cordless drill"), find("driver drill"), "one from each field")
        assertEquals(emptyList(), find("wood drill"))
    }

    @Test
    fun spacesChangeNothing() = assertEquals(listOf("Wood screws"), find("  wood   screws "))

    @Test
    fun typingNothingFindsNothing() {
        assertEquals(emptyList(), find(""))
        assertEquals(emptyList(), find("  "))
    }

    @Test
    fun theBoxesOwnNameIsNotAnItem() = assertEquals(emptyList(), find("gear"))

    private fun item(name: String, searchWords: String) = FoundItem(name, name, searchWords, null, box)
    private fun find(typed: String) = items.matching(typed).map { it.name }
}
