package io.github.tunlezah.shedload.sticker

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PrintedCodeTest {
    @Test
    fun typedCodesMatchThePrintedOnes() {
        assertEquals("N1", printedCodeFromTyping("n1"))
        assertEquals("N1", printedCodeFromTyping(" N 1 "))
        assertEquals("AB12CD", printedCodeFromTyping("ab12cd"))
        assertEquals("BOX-42", printedCodeFromTyping("box-42"))
    }

    @Test
    fun rejectsWhatCannotBeACode() {
        for (typed in listOf("", "  ", "N1!", "É1", "-", "ABCDEFGHIJKLM")) {
            assertNull(printedCodeFromTyping(typed), typed)
        }
    }
}
