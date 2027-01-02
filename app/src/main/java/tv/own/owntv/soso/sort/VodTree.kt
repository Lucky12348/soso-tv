package tv.own.owntv.soso.sort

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
class VodGroup(val key: String, val title: String, val poster: String?, val versions: List<VodVersion>, val shelves: Set<VodShelf>, val recent: Long, val season: Int, val origin: Origin = Origin.Elsewhere,
    /** The listings that hold other seasons of the same series, in their order. */
    val parts: List<VodVersion> = emptyList(),
) {
    /** Every listing of the source behind this title. */
    val all: List<VodVersion> get() = versions + parts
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

/** What each category of films or series holds. */
class VodPlan(categories: List<VodCategory>, val kids: Boolean, private val series: Boolean = false) {

    class Place(val origin: Origin?, val shelf: VodShelf, val season: Int, val name: String = "")

    val places: Map<Long, Place> = categories.associate { category ->
        val shelf = VodShelf.of(category.name)
        category.id to Place(CategorySorter.origin(category.name), shelf, if (shelf == VodShelf.ARAB_SERIES) VodShelf.yearOf(category.name) else 0, category.name)
    }.filterValues { !kids || it.shelf == VodShelf.FAMILY }

    /** The categories whose titles say one by one where they are from. */
    val untold: Set<Long> = places.filterValues { it.origin == null }.keys

    /** The categories that can hold something from [origin]. */
    fun categoriesOf(origin: Origin): Set<Long> = places.filterValues { it.origin == null || it.origin == origin }.keys

    /**
     * How many titles each origin has, the same title counted as often as it is listed. [counts] are those of the
     * categories, [told] those of the origins found in the titles of the [untold] ones. [home] comes first.
     */
    fun origins(counts: Map<Long, Int>, told: Map<Origin, Int>, home: Country = Country.FRANCE): List<Pair<Origin, Int>> {
        val sums = HashMap<Origin, Int>()
        told.forEach { (origin, n) -> sums.merge(origin, n, Int::plus) }
        places.forEach { (id, place) -> place.origin?.let { sums.merge(it, counts[id] ?: 0, Int::plus) } }
        return sums.filterValues { it > 0 }.toList()
            .sortedWith(compareBy({ (origin, _) -> if (origin == Origin.From(home)) 0 else if (origin == Origin.Elsewhere) 2 else 1 }, { (_, n) -> -n }))
    }

    /** Takes titles one by one, so that the screen can say how far it is, and then makes the lists. [only] null keeps every origin. */
    inner class Sorter(private val only: Origin?) {
        private val read = ArrayList<Read>()

        fun add(item: VodItem) {
            val place = places[item.categoryId] ?: return
            val name = VodSorter.inCategory(VodSorter.parse(item.name, series), place.name)
            val origin = place.origin ?: Origin.of(name)
            if (only != null && origin != only) return
            read += Read(item, if (name.languages.isEmpty()) name.copy(languages = languagesOf(origin)) else name, place, origin)
        }

        fun groups(): List<VodGroup> = read.groupBy { it.origin.id + "/" + it.name.languages.sorted().joinToString("+") + "/" + it.name.key }.map { (key, same) ->
            val sorted = same.sortedWith(VodSorter.best { it.name })
            // A series whose seasons are listed one by one: the listing without a number leads, or else the first season.
            val lead = if (sorted.any { it.name.part == null }) null else sorted.minOf { it.name.part!! }
            val best = sorted.filter { it.name.part == lead }
            val voice = best.first().name
            val others = sorted.filter { it.name.part != lead }.sortedBy { it.name.dubbed != voice.dubbed || it.name.subtitled != voice.subtitled }
                .distinctBy { it.name.part }.sortedBy { it.name.part }
            VodGroup(
                key = key,
                title = if (others.isEmpty()) voice.full else voice.title,
                poster = (best + others).firstNotNullOfOrNull { it.item.poster?.takeIf(String::isNotBlank) },
                versions = best.map { VodVersion(it.item.id, it.name) },
                shelves = same.mapTo(LinkedHashSet()) { it.place.shelf },
                recent = same.maxOf { it.item.addedAt },
                season = same.maxOf { it.place.season },
                origin = best.first().origin,
                parts = others.map { VodVersion(it.item.id, it.name) },
            )
        }

        fun library() = VodLibrary(groups().sortedByDescending { it.recent })
    }

    fun sort(items: List<VodItem>, only: Origin?): VodLibrary = Sorter(only).apply { items.forEach(::add) }.library()

    private class Read(val item: VodItem, val name: VodName, val place: Place, val origin: Origin)

    private companion object {
        fun languagesOf(origin: Origin): Set<String> = when (origin) {
            is Origin.From -> origin.country.languages
            Origin.ArabWorld -> setOf("ar")
            Origin.Elsewhere -> emptySet()
        }
    }
}

/** The titles of one origin, films or series, the newest first. */
class VodLibrary(val groups: List<VodGroup>) {

    private val lists = java.util.concurrent.ConcurrentHashMap<Genre, List<VodGroup>>()
    private val named by lazy { groups.sortedBy { it.title.plain() } }

    /** The titles of [genre], or all of them. */
    fun list(genre: Genre?, byName: Boolean = false): List<VodGroup> {
        if (byName) return if (genre == null) named else list(genre).toSet().let { inside -> named.filter { it in inside } }
        if (genre == null) return groups
        return lists.getOrPut(genre) {
            val inside = groups.filter { group -> genre.shelves.any { it in group.shelves } }
            // The series of the year come before those of the years before it.
            if (genre == Genre.ARAB) inside.sortedByDescending { it.season } else inside
        }
    }

    /** The genres with something in them. */
    val genres: List<Genre> by lazy { Genre.entries.filter { list(it).isNotEmpty() } }

    private val byId: Map<Long, VodGroup> by lazy { HashMap<Long, VodGroup>().also { map -> groups.forEach { g -> g.all.forEach { map[it.id] = g } } } }

    /** The title that holds the film or series [id]. */
    fun groupOf(id: Long): VodGroup? = byId[id]

    companion object {
        val Empty = VodLibrary(emptyList())
    }
}
