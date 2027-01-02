package tv.own.owntv.soso.sort

data class VodName(
    val title: String,
    /** Equal for two versions of the same film. */
    val key: String,
    val year: Int?,
    val uhd: Boolean,
    /** Original sound with subtitles, not dubbed. */
    val subtitled: Boolean,
    /** In the language of its viewers, and the source says so. */
    val dubbed: Boolean = false,
    /** Filmed in a cinema: always the last choice. */
    val camera: Boolean,
    val languages: Set<String>,
    /** From the name's own code; null when it has none that is known, or an Arabic one. */
    val country: Country? = null,
)

/** Reads names such as `FR - Some Film - 2026 [4K] [VOSTFR]`. */
object VodSorter {

    fun parse(raw: String): VodName {
        val name = raw.trim()
        val code = PREFIX.find(name)?.groupValues?.get(1).orEmpty()
        val country = if (code in ARABIC_CODES) null else CODES[code] ?: Country.ofPrefix(code)
        val languages = if (code in ARABIC_CODES) setOf("ar") else country?.languages ?: emptySet()
        val body = if (country == null && languages.isEmpty() && code !in OTHER_CODES) name else name.replaceFirst(PREFIX, "")
        val tags = TAG.findAll(body).map { it.value.plain() }.toList()
        val plain = body.replace(TAG, " ").replace(VOICES, " ")
        val year = YEAR.find(plain)?.groupValues?.get(1)?.toInt()
        val uhd = tags.any { "4K" in it } || LOOSE_4K.containsMatchIn(plain)
        val title = plain.replace(YEAR, "").replace(LOOSE_4K, "").replace(SPACES, " ").trim(' ', '-')
            .ifEmpty { name }
        return VodName(
            title = title,
            key = title.plain().replace(NOT_KEY, "") + "/" + (year ?: ""),
            year = year,
            uhd = uhd,
            subtitled = tags.any { tag -> SUBTITLES.any { it in tag } } || SUBTITLED in body,
            dubbed = DUBBED in body,
            camera = tags.any { tag -> CAMERA.any { it in tag } },
            languages = languages,
            country = country,
        )
    }

    /** What a category says of all that it holds. */
    fun inCategory(name: VodName, category: String): VodName = when {
        name.subtitled || name.dubbed -> name
        SUBTITLED in category -> name.copy(subtitled = true)
        DUBBED in category -> name.copy(dubbed = true)
        else -> name
    }

    /** Films seen in several categories become one, best version first. */
    fun <T> group(items: List<T>, name: (T) -> String): List<List<T>> =
        items.map { it to parse(name(it)) }
            .groupBy { (_, v) -> v.languages.joinToString() + "/" + v.key }
            .values.map { same ->
                same.sortedWith(best { it.second }).map { it.first }
            }

    /** A dubbed film before a subtitled one, then the sharper picture. */
    fun <T> best(name: (T) -> VodName): Comparator<T> =
        compareBy({ name(it).camera }, { name(it).subtitled }, { !name(it).uhd })

    private val PREFIX = Regex("^([A-Z]{2,4})\\s*-\\s*")
    private val ARABIC_CODES = setOf("AR", "EAR", "TAR")

    /** Codes that mean something else for films than for channels. */
    private val CODES = mapOf(
        "SC" to Country.NORDIC, "LT" to Country.LATIN_AMERICA, "SP" to Country.SPAIN, "PR" to Country.IRAN, "AL" to Country.ALBANIA,
        "AF" to Country.AFRICA, "BL" to Country.INDIA, "SIN" to Country.INDIA, "PUN" to Country.INDIA,
    )

    /** Codes that tell neither a country nor a language. */
    private val OTHER_CODES = setOf("NF", "AS", "KD", "DOC", "TM")
    private val TAG = Regex("\\[[^\\]]*]")
    private val YEAR = Regex("\\s-\\s?((?:19|20)\\d{2})\\s*$")
    private val LOOSE_4K = Regex("\\b4K\\b")
    private const val DUBBED = "مدبلج"
    private const val SUBTITLED = "مترجم"
    private val VOICES = Regex("(?<!\\p{L})(مدبلج|مترجم)[ةه]?(?!\\p{L})")
    private val SUBTITLES = listOf("VOST", "SUB")
    private val CAMERA = listOf("CAM", "HDTS", "[TS]")
    private val SPACES = Regex("\\s+")
    internal val NOT_KEY = Regex("[^\\p{L}\\p{N}+&]")
}

/** Equal for two ways to write the same title. */
fun String.titleKey(): String = Finder.wordsOf(this).joinToString("").replace(VodSorter.NOT_KEY, "")

/** The title in `FR - Some Series - S01E02 - The return`, or null when the name has none. */
fun episodeTitle(raw: String): String? {
    val number = EPISODE.findAll(raw).lastOrNull() ?: return raw.trim().ifEmpty { null }
    return raw.substring(number.range.last + 1).trim(' ', '-', ':', '.', '_').ifEmpty { null }
}

private val EPISODE = Regex("(?i)\\bS\\d{1,3}\\s?[ .x-]?E\\d{1,4}\\b")
