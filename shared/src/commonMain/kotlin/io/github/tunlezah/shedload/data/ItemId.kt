package io.github.tunlezah.shedload.data

import kotlin.random.Random

// No vowels, so no accidental words. No 0, 1, I, L or O, which look alike.
private const val LETTERS = "BCDFGHJKMNPQRSTVWXYZ"
private const val DIGITS = "23456789"

/**
 * A new 8-character item ID. It starts with a letter so that a spreadsheet can't read it as a
 * number, or as a power of ten such as 1234E567.
 */
fun newItemId(random: Random = Random): String = buildString {
    append(LETTERS.random(random))
    repeat(7) { append((LETTERS + DIGITS).random(random)) }
}
