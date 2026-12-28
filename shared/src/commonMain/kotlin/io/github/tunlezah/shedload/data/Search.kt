package io.github.tunlezah.shedload.data

/** An item as search shows it. */
data class FoundItem(
    val id: String,
    val name: String,
    val searchWords: String,
    val photoFile: String?,
    /** The box it is directly in, which knows what that one is in. */
    val box: BoxSummary,
)

/** Every word has to be somewhere in one of [texts], in any order and whatever its case. */
fun hasEveryWord(typed: String, texts: List<String>): Boolean =
    typed.split(' ').all { word -> texts.any { it.contains(word, ignoreCase = true) } }

/** The items [typed] could mean, by name or search words. The ones whose own name fits come first. */
fun List<FoundItem>.matching(typed: String): List<FoundItem> {
    if (typed.isBlank()) return emptyList()
    return filter { hasEveryWord(typed, listOf(it.name, it.searchWords)) }
        .sortedWith(compareBy({ !hasEveryWord(typed, listOf(it.name)) }, { it.name.lowercase() }))
}
