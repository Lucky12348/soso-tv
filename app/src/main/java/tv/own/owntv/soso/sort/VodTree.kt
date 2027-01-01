package tv.own.owntv.soso.sort

import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.key
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.koin.android.ext.android.get

/** What a film or series category is about, in the order of the list on screen. */
enum class VodShelf(vararg words: String) {
    // The order of the names is the order on screen; CHECKED below is the order they are looked for.
    NEW("LATEST", "NEW RELEASES", "جديدة"),
    // Sources name the yearly Arabic series after the month they are first shown in.
    ARAB_SERIES("RAMADAN"),
    UHD("4K"),
    ACTION("ACTION", "اكشن", "حرب"),
    ADVENTURE("AVENTURE", "مغامرة"),
    COMEDY("COMED", "KOMOD", "كوميدي"),
    DRAMA("DRAM", "ROMANC", "دراما", "رومانسي"),
    THRILLER("HORR", "THRILLER", "CRIME", "MAFIA", "رعب"),
    SCIENCE_FICTION("SCI-F"),
    FAMILY("FAMILLE", "FAMILY", "ENFANT", "KIDS", "عائلي", "اطفال", "كرتون"),
    ANIME("ANIME", "MANGA", "أنيمي"),
    HEROES("MARVEL", "- DC", "مارفيل"),
    DOCUMENTARY("DOCUMENTA", "HISTOIRE", "وثائقية"),
    ARAB("ARABIC", "عربية"),
    MAGHREB("مغربية", "جزائرية", "أمازيغية", "تونسية"),
    TURKISH("[TR]", "تركية"),
    ASIAN("[ASIA]", "ASIATIQUE", "اسيويه", "هندية"),
    DUBBED("ARABIC [EN]", "EN - ARABIC"),
    QUEBEC("QUEBEC"),
    NETFLIX("NETFLIX", "نتفليكس"),
    PLATFORMS("DISNEY", "AMAZON", "PARAMOUNT", "HBO", "APPLE", "CANAL+"),
    TELEVISION("TELE REALITE", "TELEFILM"),
    WESTERN("WESTERN"),
    CLASSICS("CLASSIQUE"),
    STAGE("THEATRE", "STAND UP", "مسرحيات"),
    MUSIC("CONCERT", "MUSIQUE"),
    SPORT("SPORT"),
    OTHER,
    ;

    private val words = words.map { it.plain() }

    companion object {
        // The more precise first: "ARABIC [ASIA]" is Asian, "TELE REALITE" is not drama, a play is not a film.
        private val CHECKED = listOf(ARAB_SERIES, STAGE, FAMILY, UHD, DUBBED, TURKISH, ASIAN, MAGHREB, ARAB) +
            entries.filterNot { it in setOf(ARAB_SERIES, STAGE, FAMILY, UHD, DUBBED, TURKISH, ASIAN, MAGHREB, ARAB) }

        fun of(category: String): VodShelf {
            val text = category.plain()
            return CHECKED.firstOrNull { shelf -> shelf.words.any { it in text } } ?: OTHER
        }

        /** The year the category is for, so that the last one comes first. */
        fun yearOf(category: String): Int =
            NUMBER.find(category)?.value?.toInt()?.let { if (it < 100) 2000 + it else it } ?: 0

        private val NUMBER = Regex("\\b(?:20)?\\d{2}$")
    }
}

/** A film or series as listed by the source. */
data class VodItem(
    val id: Long,
    val name: String,
    val poster: String?,
    val categoryId: Long?,
    /** Seconds or milliseconds, as the source gives it: only compared. */
    val addedAt: Long,
)

data class VodVersion(val id: Long, val name: VodName)

/** One film or series, whatever the number of times the source lists it. The best version comes first. */
class VodGroup(val key: String, val title: String, val poster: String?, val versions: List<VodVersion>, val shelves: Set<VodShelf>, val recent: Long, val season: Int) {
    val year: Int? get() = versions.first().name.year
    val languages: Set<String> get() = versions.first().name.languages
}

/**
 * The genres on offer: a source has close to thirty kinds of categories, which is too many to choose from.
 * What is on none of them is still under "everything" and in the search.
 */
enum class Genre(vararg val shelves: VodShelf) {
    ACTION(VodShelf.ACTION, VodShelf.ADVENTURE, VodShelf.HEROES, VodShelf.SCIENCE_FICTION, VodShelf.WESTERN),
    COMEDY(VodShelf.COMEDY, VodShelf.STAGE),
    DRAMA(VodShelf.DRAMA, VodShelf.CLASSICS),
    THRILLER(VodShelf.THRILLER),
    FAMILY(VodShelf.FAMILY),
    ANIME(VodShelf.ANIME),
    DOCUMENTARY(VodShelf.DOCUMENTARY),
    ARAB(VodShelf.ARAB, VodShelf.ARAB_SERIES),
    MAGHREB(VodShelf.MAGHREB),
    ELSEWHERE(VodShelf.TURKISH, VodShelf.ASIAN),
    PLATFORMS(VodShelf.NETFLIX, VodShelf.PLATFORMS),
    MUSIC(VodShelf.MUSIC),
    SPORT(VodShelf.SPORT),
}

data class VodCategory(val id: Long, val name: String)

/** The categories worth reading for [languages], and what each holds. */
class VodPlan(categories: List<VodCategory>, val languages: Set<String>, val kids: Boolean) {

    class Place(val languages: Set<String>, val shelf: VodShelf, val season: Int)

    val places: Map<Long, Place> = categories.mapNotNull { category ->
        val spoken = CategorySorter.vodLanguages(category.name)
        val shelf = VodShelf.of(category.name)
        // A category that does not tell its language can hold anything: its titles are read one by one.
        val kept = (spoken.isEmpty() || spoken.any { it in languages }) && (!kids || shelf == VodShelf.FAMILY)
        if (kept) category.id to Place(spoken, shelf, if (shelf == VodShelf.ARAB_SERIES) VodShelf.yearOf(category.name) else 0) else null
    }.toMap()

    fun sort(items: List<VodItem>): VodLibrary {
        val read = items.mapNotNull { item ->
            val place = places[item.categoryId] ?: return@mapNotNull null
            val name = VodSorter.parse(item.name)
            val spoken = name.languages.ifEmpty { place.languages }
            if (spoken.none { it in languages }) null else Read(item, name.copy(languages = spoken), place)
        }
        val groups = read.groupBy { it.name.languages.sorted().joinToString("+") + "/" + it.name.key }.map { (key, same) ->
            val best = same.sortedWith(VodSorter.best { it.name })
            VodGroup(
                key = key,
                title = best.first().name.title,
                poster = best.firstNotNullOfOrNull { it.item.poster?.takeIf(String::isNotBlank) },
                versions = best.map { VodVersion(it.item.id, it.name) },
                shelves = same.mapTo(LinkedHashSet()) { it.place.shelf },
                recent = same.maxOf { it.item.addedAt },
                season = same.maxOf { it.place.season },
            )
        }
        // The sort is stable: titles without a date keep the order of the source.
        return VodLibrary(groups.sortedByDescending { it.recent }, languages)
    }

    private class Read(val item: VodItem, val name: VodName, val place: Place)
}

/** Every title of one side, films or series. [groups] has one entry for each language of a title, the newest first. */
class VodLibrary(val groups: List<VodGroup>, chosen: Set<String>) {

    /** A title that exists in several languages is one title here, the first chosen language leading. */
    private val merged: List<VodGroup> = run {
        val order = chosen.sortedByDescending { it == "fr" }
        groups.groupBy { it.key.substringAfter('/') }.values.map { same ->
            if (same.size == 1) return@map same.single()
            val sorted = same.sortedBy { group -> order.indexOfFirst { it in group.languages }.let { if (it < 0) order.size else it } }
            val first = sorted.first()
            VodGroup(
                first.key, first.title, sorted.firstNotNullOfOrNull { it.poster }, sorted.flatMap { it.versions },
                sorted.flatMapTo(LinkedHashSet()) { it.shelves }, sorted.maxOf { it.recent }, sorted.maxOf { it.season },
            )
        }.sortedByDescending { it.recent }
    }

    private val spoken: Map<String, List<VodGroup>> =
        chosen.sortedByDescending { it == "fr" }.associateWith { code -> groups.filter { code in it.languages } }.filterValues { it.isNotEmpty() }

    /** The languages that have something, French first. With only one there is nothing to choose between. */
    val languages: List<String> = spoken.keys.toList().takeIf { it.size > 1 }.orEmpty()

    private val lists = java.util.concurrent.ConcurrentHashMap<Pair<Genre?, String?>, List<VodGroup>>()

    /** The titles of [genre], or all of them, in [language], or in any. */
    fun list(genre: Genre?, language: String?): List<VodGroup> = lists.getOrPut(genre to language) {
        val all = if (language == null) merged else spoken[language].orEmpty()
        if (genre == null) return@getOrPut all
        val inside = all.filter { group -> genre.shelves.any { it in group.shelves } }
        // The series of the year come before those of the years before it.
        if (genre == Genre.ARAB) inside.sortedByDescending { it.season } else inside
    }

    /** The genres with something in [language]. */
    fun genres(language: String?): List<Genre> = Genre.entries.filter { list(it, language).isNotEmpty() }

    private val byId: Map<Long, VodGroup> by lazy { HashMap<Long, VodGroup>().also { map -> merged.forEach { g -> g.versions.forEach { map[it.id] = g } } } }

    /** The title that holds the film or series [id]. */
    fun groupOf(id: Long): VodGroup? = byId[id]

    /** The titles of [ids], in their order, each once. */
    fun of(ids: Collection<Long>, language: String? = null): List<VodGroup> =
        ids.mapNotNull(::groupOf).distinct().filter { group -> language == null || group.versions.any { language in it.name.languages } }

    private val finder by lazy { Finder(merged) { it.title } }

    fun find(query: String, language: String? = null): List<VodGroup> =
        finder.find(query).filter { group -> language == null || group.versions.any { language in it.name.languages } }

    companion object {
        val Empty = VodLibrary(emptyList(), emptySet())
    }
}
