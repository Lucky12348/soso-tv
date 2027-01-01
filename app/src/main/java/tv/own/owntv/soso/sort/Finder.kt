package tv.own.owntv.soso.sort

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
        /** Letters that can be typed for one another, for [patterns]. Names are stored in small letters, with their accents. */
        private val SAME = listOf("aàáâãäå", "cç", "eéèêë", "iíìîï", "nñ", "oóòôõöø", "uúùûü", "yýÿ", "اأإآٱ", "يىئ", "هة", "وؤ")
            .flatMap { same -> same.map { it to "[$same]" } }.toMap()

        /** GLOB patterns that every name found by [query] answers to, save for a name whose words were typed as one. */
        fun patterns(query: String): List<String> = wordsOf(query).map { word -> "*" + word.lowercase().map(::pattern).joinToString("") + "*" }

        /** The same for a name whose spaces and dashes were taken out. */
        fun joinedPattern(query: String): String = "*" + wordsOf(query).joinToString("").lowercase().map(::pattern).joinToString("") + "*"

        private fun pattern(c: Char): String = SAME[c] ?: c.toString()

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
