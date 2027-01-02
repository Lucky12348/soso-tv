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
    /** The season that this listing is, when its name says so: 12 for "باب الحارة ج12". Then [title] is that of the series. */
    val part: Int? = null,
    /** [title] as the source writes it, with its season. */
    val full: String = title,
)

/** Reads names such as `FR - Some Film - 2026 [4K] [VOSTFR]`. */
object VodSorter {

    /** [series] also looks for the season that some sources put in the name, one listing for each. */
    fun parse(raw: String, series: Boolean = false): VodName {
        val name = raw.trim()
        val code = PREFIX.find(name)?.groupValues?.get(1).orEmpty()
        val country = if (code in ARABIC_CODES) null else CODES[code] ?: Country.ofPrefix(code)
        val languages = if (code in ARABIC_CODES) setOf("ar") else country?.languages ?: emptySet()
        val body = if (country == null && languages.isEmpty() && code !in OTHER_CODES) name else name.replaceFirst(PREFIX, "")
        val tags = TAG.findAll(body).map { it.value.plain() }.toList()
        val plain = body.replace(TAG, " ").replace(VOICES, " ")
        val year = YEAR.find(plain)?.groupValues?.get(1)?.toInt()
        val uhd = tags.any { "4K" in it } || LOOSE_4K.containsMatchIn(plain)
        val full = plain.replace(YEAR, "").replace(LOOSE_4K, "").replace(SPACES, " ").trim(' ', '-')
            .ifEmpty { name }
        val season = if (series) seasonIn(full) else null
        val title = season?.first ?: full
        return VodName(
            title = title,
            // Each season has the year it was shown in: it does not tell one series from another.
            key = title.plain().replace(NOT_KEY, "") + "/" + (year?.takeIf { season == null } ?: ""),
            year = year,
            uhd = uhd,
            subtitled = tags.any { tag -> SUBTITLES.any { it in tag } } || SUBTITLED in body,
            dubbed = DUBBED in body,
            camera = tags.any { tag -> CAMERA.any { it in tag } },
            languages = languages,
            country = country,
            part = season?.second,
            full = full,
        )
    }

    /** The name of the series and its season, in "باب الحارة ج12", "X الجزء الثاني" or "X Saison 2". What follows the number is the title of the season. */
    private fun seasonIn(title: String): Pair<String, Int>? {
        // Written from right to left, the number of "ج3" can end up at the other end of the name.
        TURNED.matchEntire(title)?.let { return it.groupValues[2].trim() to it.groupValues[1].toInt() }
        val found = SEASON.find(title) ?: return null
        val name = title.substring(0, found.range.first).trim(' ', '-', ':', ',').ifEmpty { return null }
        val said = found.groupValues.drop(1).first { it.isNotEmpty() }
        val number = said.toIntOrNull() ?: (ORDER.indexOf(said.removePrefix("ال").replace('أ', 'ا')) + 1)
        return if (number in 1..60) name to number else null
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
    private val ORDER = listOf("اول", "ثاني", "ثالث", "رابع", "خامس", "سادس", "سابع", "ثامن", "تاسع", "عاشر")
    private val SEASON = Regex(
        "(?<!\\p{L})(?:ج\\s*(\\d{1,2})|(?:الجزء|الموسم|جزء|موسم)\\s+(\\d{1,2}|${ORDER.joinToString("|") { "ال" + it.replace("ا", "[اأ]") }}))(?![\\p{L}\\d])" +
            "|(?i:(?<!\\p{L})(?:saison|season|sezon)\\s*(\\d{1,2})(?![\\p{L}\\d]))|(?<!\\p{L})S(\\d{2})\\s*$",
    )
    private val TURNED = Regex("^(\\d{1,2})\\s*(\\p{L}.*?)\\s+ج$")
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
