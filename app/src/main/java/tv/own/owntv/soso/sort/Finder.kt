package tv.own.owntv.soso.sort

import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * Looks for names the way people type them: no accents, no punctuation, words in any order and only
 * their first letters. The Arabic letters that are often typed one for the other count as the same.
 */
class Finder<T>(items: List<T>, name: (T) -> String) {

    private class Entry<T>(val item: T, val words: List<String>, val joined: String)

    private val entries = items.map { item -> wordsOf(name(item)).let { Entry(item, it, it.joinToString("")) } }

    /** The closest first; of equal ones, in the order they were given. */
    fun find(query: String): List<T> {
        val asked = wordsOf(query)
        if (asked.isEmpty()) return emptyList()
        val joined = asked.joinToString("")
        return entries.mapNotNull { entry -> rank(entry, asked, joined)?.let { entry.item to it } }.sortedBy { it.second }.map { it.first }
    }

    private fun rank(entry: Entry<T>, asked: List<String>, joined: String): Int? = when {
        entry.joined == joined -> 0
        entry.joined.startsWith(joined) -> 1
        asked.all { word -> entry.words.any { it.startsWith(word) } } -> 2
        // "bein" in "xbein": only from three letters on, or everything would answer.
        joined.length >= 3 && joined in entry.joined -> 3
        else -> null
    }

    companion object {
        private val APART = Regex("[^\\p{L}\\p{N}+]+")
        private val ARTICLE = Regex("^(ال)(?=..)")

        internal fun wordsOf(text: String): List<String> = text.plain().map(::letter).joinToString("")
            .split(APART).filter { it.isNotEmpty() }.map { it.replace(ARTICLE, "") }

        private fun letter(c: Char): Char = when (c) {
            'أ', 'إ', 'آ', 'ٱ' -> 'ا'
            'ى', 'ئ' -> 'ي'
            'ة' -> 'ه'
            'ؤ' -> 'و'
            in '٠'..'٩' -> '0' + (c - '٠')
            else -> c
        }
    }
}
