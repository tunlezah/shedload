package io.github.tunlezah.shedload

import io.github.tunlezah.shedload.data.amount
import io.github.tunlezah.shedload.data.categories
import io.github.tunlezah.shedload.data.newItemId
import io.github.tunlezah.shedload.data.units
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ItemListsTest {
    @Test
    fun itemIdsAreSafeInASpreadsheet() {
        val ids = List(20_000) { newItemId(Random(it)) }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { Regex("[A-Z][A-Z2-9]{7}").matches(it) })
        assertTrue(ids.none { id -> id.any { it in "01AEILOU" } })
    }

    @Test
    fun listsMatchTheGuide() {
        assertEquals(11, units.toSet().size)
        assertEquals(19, categories.toSet().size)
    }

    @Test
    fun amountsReadNaturally() {
        assertEquals("50", amount(50, "each"))
        assertEquals("1 pair", amount(1, "pair"))
        assertEquals("3 boxes", amount(3, "box"))
        assertEquals("2 lengths", amount(2, "length"))
    }
}
