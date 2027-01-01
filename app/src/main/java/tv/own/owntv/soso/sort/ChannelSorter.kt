package tv.own.owntv.soso.sort

/** Declared from the best automatic choice to the last resort: TV boxes rarely play a real 8K stream. */
enum class Quality { UHD, FHD, HD, UNKNOWN, SD, EIGHT_K }

data class ChannelName(
    /** What the screen shows, without the country code or the technical words. */
    val title: String,
    /** Equal for two versions of the same channel. */
    val key: String,
    val quality: Quality,
    val hevc: Boolean,
    val backup: Boolean,
    /** The overseas feed of a channel, such as `FR-REU`: its hours differ, so it is never merged with the main one. */
    val feed: String?,
    /** From the name's own code; null when it has none that is known. */
    val country: Country?,
    val languages: Set<String>,
)

/** One line on the screen: a channel and its versions, best first. */
data class ChannelGroup<T>(
    /** Stable across refreshes: what a choice of version is remembered by. */
    val id: String,
    val title: String,
    val versions: List<Version<T>>,
) {
    data class Version<T>(val item: T, val name: ChannelName)
}

object ChannelSorter {

    /** Null for what is not a channel: a `#### TITLE ####` line or an event slot with nothing on. */
    fun parse(raw: String): ChannelName? {
        val name = raw.trim()
        if (name.isEmpty() || name.startsWith("##") || EMPTY_SLOT.containsMatchIn(name)) return null
        val code = PREFIX.find(name)?.groupValues?.get(1)?.trim().orEmpty()
        val arabic = code.plain() in ARABIC_CODES
        val country = if (arabic) null else Country.ofPrefix(code)
        // An unknown code stays in the name: "A - B" may be the real title.
        val known = arabic || country != null || code.plain() in OTHER_CODES
        val body = (if (known) name.replaceFirst(PREFIX, "") else name)
        val backup = BACKUP.containsMatchIn(body)
        val clean = body.replace(BACKUP, " ").replace(DECORATION, " ")
        val words = clean.plain()
        val quality = when {
            EIGHT_K.containsMatchIn(words) -> Quality.EIGHT_K
            UHD.containsMatchIn(words) -> Quality.UHD
            FHD.containsMatchIn(words) -> Quality.FHD
            HD.containsMatchIn(words) -> Quality.HD
            SD.containsMatchIn(words) -> Quality.SD
            // Providers list HEVC beside FHD and SD: it is their Full HD stream in a lighter format.
            HEVC.containsMatchIn(words) -> Quality.FHD
            else -> Quality.UNKNOWN
        }
        val title = clean.replace(SMALL_TECH, " ").replace(TECH, " ").replace(SPACES, " ").trim(' ', '-', '|', ':', '/')
        if (title.isEmpty()) return null
        return ChannelName(
            title = title,
            key = title.plain().replace(NOT_KEY, ""),
            quality = quality,
            hevc = HEVC.containsMatchIn(words),
            backup = backup,
            feed = code.plain().takeIf { it in FEEDS },
            country = country,
            languages = if (arabic) setOf("ar") else country?.languages ?: emptySet(),
        )
    }

    /**
     * One group for each channel, in the provider's order. [merge] off gives each version its own line.
     */
    fun <T> group(items: List<T>, merge: Boolean = true, name: (T) -> String): List<ChannelGroup<T>> {
        val parsed = items.mapNotNull { item -> parse(name(item))?.let { ChannelGroup.Version(item, it) } }
        if (!merge) return parsed.mapIndexed { i, it -> ChannelGroup("$i/" + name(it.item), name(it.item).trim(), listOf(it)) }
        return parsed
            .groupBy { (it.name.country?.name ?: it.name.languages.joinToString()) + "/" + it.name.feed.orEmpty() + "/" + it.name.key.ifEmpty { it.name.title } }
            .map { (id, versions) ->
                val sorted = versions.sortedWith(
                    compareBy({ it.name.quality }, { it.name.backup }, { it.name.hevc }),
                )
                ChannelGroup(id, versions.first().name.title, sorted)
            }
    }

    private val PREFIX = Regex("^([\\p{L}+][\\p{L}+ -]{0,10}?)\\s*(?: - |-\\s|\\|)\\s*")
    private val ARABIC_CODES = setOf("AR", "EAR", "TAR", "MBC", "MYHD", "OSN", "JAWY-HD", "STARZPLAY")
    private val OTHER_CODES = setOf("VIP", "AF", "SC", "PPV", "XMAS", "F1", "SP")
    // One name can stand for several peoples or languages: their channels of the same name are not the same channel.
    private val FEEDS = setOf("FR-CAR", "FR-REU") + listOf(Country.EX_YUGOSLAVIA, Country.LATIN_AMERICA, Country.CARIBBEAN, Country.INDIA).flatMap { it.prefixes }
    private val EMPTY_SLOT = Regex("\\bNO (EVENT|MATCH)\\b|:\\s*$", RegexOption.IGNORE_CASE)
    private val BACKUP = Regex("\\[BK]|\\(BK\\)|\\bBACKUP\\b", RegexOption.IGNORE_CASE)
    private val DECORATION = Regex("[◉●★¹²³]")
    private val EIGHT_K = Regex("\\b8K\\b")
    private val UHD = Regex("\\b(4K|UHD)\\b")
    private val FHD = Regex("\\bFHD\\b")
    private val HD = Regex("\\bHD\\b")
    private val SD = Regex("\\bSD\\b")
    private val HEVC = Regex("\\b(HEVC|H265)\\b")
    private val SMALL_TECH = Regex("ᴿᴬᵂ|ᴴᴰ|ᶠᴴᴰ|ᵁᴴᴰ|⁴ᴷ")
    private val TECH = Regex("\\b(8K|4K|UHD\\+?|FHD|HD|SD|HEVC|H265|RAW)\\b", RegexOption.IGNORE_CASE)
    private val SPACES = Regex("\\s+")
    private val NOT_KEY = Regex("[^\\p{L}\\p{N}+&]")
}
