package io.github.tunlezah.shedload.data

import kotlin.random.Random

// No vowels, so no accidental words. No 0, 1, I, L or O, which look alike.
private const val LETTERS = "BCDFGHJKMNPQRSTVWXYZ"
private const val DIGITS = "23456789"

private const val LENGTH = 8

/**
 * A new 8-character item ID. It starts with a letter so that a spreadsheet can't read it as a
 * number, or as a power of ten such as 1234E567.
 */
fun newItemId(random: Random = Random): String = buildString {
    append(LETTERS.random(random))
    repeat(LENGTH - 1) { append((LETTERS + DIGITS).random(random)) }
}

/** Whether [text] could have come from [newItemId]. Catches IDs that a spreadsheet has changed. */
fun isItemId(text: String) = text.length == LENGTH && text[0] in LETTERS && text.all { it in LETTERS || it in DIGITS }
