package tv.own.owntv.soso.sort

data class VodName(
    val title: String,
    /** Equal for two versions of the same film. */
    val key: String,
    val year: Int?,
    val uhd: Boolean,
    /** Original sound with subtitles, not dubbed. */
    val subtitled: Boolean,
    /** Filmed in a cinema: always the last choice. */
    val camera: Boolean,
    val languages: Set<String>,
)

/** Reads names such as `FR - Some Film - 2026 [4K] [VOSTFR]`. */
object VodSorter {

    fun parse(raw: String): VodName {
        val name = raw.trim()
        val code = PREFIX.find(name)?.groupValues?.get(1).orEmpty()
        val languages = if (code in ARABIC_CODES) setOf("ar") else Country.ofPrefix(code)?.languages ?: emptySet()
        val body = if (languages.isEmpty()) name else name.replaceFirst(PREFIX, "")
        val tags = TAG.findAll(body).map { it.value.plain() }.toList()
        val plain = body.replace(TAG, " ")
        val year = YEAR.find(plain)?.groupValues?.get(1)?.toInt()
        val uhd = tags.any { "4K" in it } || LOOSE_4K.containsMatchIn(plain)
        val title = plain.replace(YEAR, "").replace(LOOSE_4K, "").replace(SPACES, " ").trim(' ', '-')
            .ifEmpty { name }
        return VodName(
            title = title,
            key = title.plain().replace(NOT_KEY, "") + "/" + (year ?: ""),
            year = year,
            uhd = uhd,
            subtitled = tags.any { tag -> SUBTITLES.any { it in tag } },
            camera = tags.any { tag -> CAMERA.any { it in tag } },
            languages = languages,
        )
    }

    /** Films seen in several categories become one, best version first. */
    fun <T> group(items: List<T>, name: (T) -> String): List<List<T>> =
        items.map { it to parse(name(it)) }
            .groupBy { (_, v) -> v.languages.joinToString() + "/" + v.key }
            .values.map { same ->
                same.sortedWith(compareBy({ it.second.camera }, { it.second.subtitled }, { !it.second.uhd })).map { it.first }
            }

    private val PREFIX = Regex("^([A-Z]{2,4})\\s*-\\s*")
    private val ARABIC_CODES = setOf("AR", "EAR", "TAR")
    private val TAG = Regex("\\[[^\\]]*]")
    private val YEAR = Regex("\\s-\\s?((?:19|20)\\d{2})\\s*$")
    private val LOOSE_4K = Regex("\\b4K\\b")
    private val SUBTITLES = listOf("VOST", "SUB")
    private val CAMERA = listOf("CAM", "HDTS", "[TS]")
    private val SPACES = Regex("\\s+")
    private val NOT_KEY = Regex("[^\\p{L}\\p{N}+&]")
}
