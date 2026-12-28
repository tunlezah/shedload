package io.github.tunlezah.shedload.sticker

private const val LONGEST_CODE = 12

/** Tidies a typed code so it matches the printed one, or returns null if it can't be a code. */
fun printedCodeFromTyping(typed: String): String? {
    val code = typed.filterNot(Char::isWhitespace).uppercase()
    val allowed = code.all { it in 'A'..'Z' || it in '0'..'9' || it == '-' }
    return code.takeIf { allowed && it.length <= LONGEST_CODE && it.any(Char::isLetterOrDigit) }
}
