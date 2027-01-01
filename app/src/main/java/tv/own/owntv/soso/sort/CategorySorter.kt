package tv.own.owntv.soso.sort

import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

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
            "AF" -> Region.AFRICA
            "AM" -> Region.AMERICAS
            "AS" -> Region.ASIA
            else -> Region.THEMES
        }
        return CategoryPlace(region, country, if (head == "VIP" && theme == Theme.OTHER) Theme.EVENTS else theme, languages)
    }

    /** The languages of a film or series category. Empty when the name does not tell. */
    fun vodLanguages(name: String): Set<String> {
        val label = name.substringAfter('|', name).trim()
        val text = label.plain()
        if ("ARABIC" in text || text.startsWith("RAMADAN")) return setOf("ar")
        val code = label.substringBefore(" - ").trim()
        if (code.plain() == "AR") return setOf("ar")
        if ("QUEBEC" in text) return setOf("fr")
        return (Country.ofPrefix(code) ?: Country.ofSegment(label.substringBefore('|')))?.languages ?: emptySet()
    }

    private fun theme(text: String, alone: Boolean): Theme {
        val plain = text.plain()
        KEYWORDS.forEach { (theme, words) -> if (words.any { it in plain }) return theme }
        return if (alone) Theme.GENERAL else Theme.OTHER
    }

    private val ZONES = setOf("EU", "AR", "AM", "AF", "AS", "VIP")

    // Order matters: "SPORTS PPV" is an event list, "KIDS MOVIES" is for children.
    private val KEYWORDS = listOf(
        Theme.EVENTS to listOf("PPV", "EVENT", "REPLAY"),
        Theme.KIDS to listOf("KIDS", "ENFANT", "JEUNESSE", "CHILDREN"),
        Theme.SPORT to listOf("SPORT", "LIGUE 1", "LEAGUE", "DAZN", "UFC", "LIGA", "BUNDES", "FORMULA", "FOOTBALL", "NBA", "NHL", "NFL"),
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
