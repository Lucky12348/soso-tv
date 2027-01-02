package tv.own.owntv.soso.sort

enum class Theme { GENERAL, NEWS, SPORT, CINEMA, DOCUMENTARY, KIDS, MUSIC, CULTURE, ENTERTAINMENT, REGIONAL, EVENTS, OTHER }

/** Where a live category belongs. [languages] is empty when the name does not tell. */
data class CategoryPlace(
    val region: Region,
    val country: Country?,
    val theme: Theme,
    val languages: Set<String>,
)

/** Reads names such as `EU | FR | SPORTS`, `AR | MOROCCO` or `VOD | FR - DRAMA`. */
object CategorySorter {

    fun live(name: String): CategoryPlace {
        val parts = name.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val head = parts.firstOrNull()?.plain().orEmpty()
        val rest = if (head in ZONES) parts.drop(1) else parts
        // Two levels at most hold the country: `AM | CA | QUÉBEC` is Québec, not Canada.
        val country = rest.getOrNull(1)?.let(Country::ofSegment)?.takeIf { it == Country.QUEBEC }
            ?: rest.firstOrNull()?.let(Country::ofSegment)
        val words = if (country == null) rest else rest.drop(1).filter { Country.ofSegment(it) == null }
        // "BELGIUM DAZN PPV" holds its theme in the country part.
        val theme = theme((words.ifEmpty { rest }).joinToString(" "), alone = words.isEmpty() && country != null)
        val languages = country?.languages ?: when {
            head == "AR" -> setOf("ar")
            head == "AF" && rest.firstOrNull()?.plain()?.startsWith("C+") == true -> setOf("fr")
            else -> emptySet()
        }
        val region = country?.region ?: when (head) {
            "EU" -> Region.EUROPE
            "AR" -> Region.ARAB_WORLD
            "AF" -> Region.AFRICA
            "AM" -> Region.AMERICAS
            "AS" -> Region.ASIA
            else -> Region.THEMES
        }
        return CategoryPlace(region, country, if (head == "VIP" && theme == Theme.OTHER) Theme.EVENTS else theme, languages)
    }

    /** Where a film or series category comes from. Null when the name does not tell: its titles then say it one by one. */
    fun origin(name: String): Origin? {
        val label = name.substringAfter('|', name).trim()
        val text = label.plain()
        val code = label.substringBefore(" - ").substringBefore('|').trim()
        if ("ARABIC" in text || text.startsWith("RAMADAN") || code.plain() == "AR") {
            return ARAB_COUNTRIES.entries.firstOrNull { (_, words) -> words.any { it in text } }?.let { Origin.From(it.key) } ?: Origin.ArabWorld
        }
        if ("QUEBEC" in text) return Origin.From(Country.QUEBEC)
        return (Country.ofPrefix(code) ?: Country.ofSegment(code) ?: Country.NORDIC.takeIf { code.plain() == "SC" })?.let { Origin.From(it) }
    }

    private fun theme(text: String, alone: Boolean): Theme {
        val plain = text.plain()
        KEYWORDS.forEach { (theme, words) -> if (words.any { it in plain }) return theme }
        return if (alone) Theme.GENERAL else Theme.OTHER
    }

    private val ARAB_COUNTRIES = linkedMapOf(
        Country.MOROCCO to listOf("مغربية", "MOROCC"), Country.ALGERIA to listOf("جزائرية", "ALGERIA"), Country.TUNISIA to listOf("تونسية", "TUNISIA"),
        Country.EGYPT to listOf("مصرية", "EGYPT"), Country.SYRIA to listOf("سورية", "SYRIA"), Country.LEBANON to listOf("لبنانية", "LEBAN"),
        Country.IRAQ to listOf("عراقية", "IRAQ"),
    ).mapValues { (_, words) -> words.map { it.plain() } }

    private val ZONES = setOf("EU", "AR", "AM", "AF", "AS", "VIP")

    // Order matters: "SPORTS PPV" is an event list, "KIDS MOVIES" is for children.
    private val KEYWORDS = listOf(
        Theme.EVENTS to listOf("PPV", "EVENT", "REPLAY"),
        Theme.KIDS to listOf("KIDS", "ENFANT", "JEUNESSE", "CHILDREN"),
        Theme.SPORT to listOf("SPORT", "LIGUE 1", "LEAGUE", "DAZN", "UFC", "LIGA", "BUNDES", "FORMULA", "FOOTBALL", "SERIE A", "EUROLEAGUE", "CRICKET", "KAYO", "STAN PPV", "NBA", "NHL", "NFL"),
        Theme.NEWS to listOf("NEWS", "INFO"),
        Theme.DOCUMENTARY to listOf("DOCU"),
        Theme.CINEMA to listOf("CINE", "MOVIE", "FILM", "NETFLIX", "OSN", "ROTANA", "SHAHID", "24/7"),
        Theme.MUSIC to listOf("MUSIC", "MUSIQUE", "CONCERT"),
        Theme.CULTURE to listOf("ISLAM", "CHRISTIAN", "RELIGIO"),
        Theme.REGIONAL to listOf("REGIONAL", "CARAIBES", "REUNION"),
        Theme.ENTERTAINMENT to listOf("ENTERTAIN", "DIVERTISSEMENT"),
        Theme.GENERAL to listOf("GENERAL"),
    )
}
