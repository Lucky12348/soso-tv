package tv.own.owntv.soso.sort

/**
 * What the first page of Direct can show, in this order: the [usual] ones until the settings say otherwise.
 * Without a [country], what is made for the whole Arab world.
 */
enum class Shelf(val country: Country?, val theme: Theme, val usual: Boolean = false) {
    FRANCE(Country.FRANCE, Theme.GENERAL, usual = true),
    FRANCE_NEWS(Country.FRANCE, Theme.NEWS, usual = true),
    FRANCE_SPORT(Country.FRANCE, Theme.SPORT, usual = true),
    CINEMA(Country.FRANCE, Theme.CINEMA, usual = true),
    DOCUMENTARY(Country.FRANCE, Theme.DOCUMENTARY, usual = true),
    FRANCE_KIDS(Country.FRANCE, Theme.KIDS),
    FRANCE_ENTERTAINMENT(Country.FRANCE, Theme.ENTERTAINMENT),
    MOROCCO(Country.MOROCCO, Theme.GENERAL, usual = true),
    ARAB_NEWS(null, Theme.NEWS),
    ARAB_SPORT(null, Theme.SPORT),
    ARAB_KIDS(null, Theme.KIDS),
    ;

    companion object {
        val Usual: Set<Shelf> = entries.filter { it.usual }.toSet()
    }
}

/** A country or one of the source's own categories, added by hand to the first page. [on] false keeps it in the settings only. */
sealed interface Pin {
    val on: Boolean

    data class Land(val country: Country, override val on: Boolean = true) : Pin
    /** By its name: its number changes when the source is added again. */
    data class Category(val name: String, override val on: Boolean = true) : Pin

    fun turned(on: Boolean): Pin = when (this) {
        is Land -> copy(on = on)
        is Category -> copy(on = on)
    }

    fun same(other: Pin): Boolean = turned(true) == other.turned(true)

    companion object {
        fun write(pins: List<Pin>): String = pins.joinToString("\n") { (if (it.on) "+" else "-") + if (it is Land) "C" + it.country.name else "N" + (it as Category).name }

        fun read(text: String): List<Pin> = text.split('\n').filter { it.length > 2 }.mapNotNull { line ->
            val on = line[0] == '+'
            if (line[1] == 'C') Country.entries.firstOrNull { it.name == line.drop(2) }?.let { Land(it, on) } else Category(line.drop(2), on)
        }
    }
}

/** A page of Direct: a list of choices, or the channels of one of them. */
sealed interface DirectPage {
    data object First : DirectPage
    data object Everything : DirectPage
    data class InRegion(val region: Region) : DirectPage
    data class InCountry(val country: Country) : DirectPage
    data class Channels(val from: Bouquet) : DirectPage
}

/** What a list of channels is made of. */
sealed interface Bouquet {
    data object Favorites : Bouquet
    data class OnShelf(val shelf: Shelf) : Bouquet
    data class Whole(val country: Country) : Bouquet
    /** The culture categories of [country], or of no country in particular, under one name. */
    data class Culture(val country: Country?) : Bouquet
    data class Category(val id: Long, val name: String) : Bouquet
}

/** One line of a page. [categories] are those that opening it leads to, for its channel count. */
data class DirectRow(val opens: DirectPage, val categories: List<Long>, val countries: List<Country> = emptyList())

data class LiveCategory(val id: Long, val name: String)

/**
 * The provider's live categories as pages: the ones watched most on the first page, everything else by
 * region and then by country. A child's profile has only the children's categories, on one page.
 */
class DirectTree(val categories: List<LiveCategory>, private val kids: Boolean) {

    private class Placed(val category: LiveCategory, val place: CategoryPlace)

    private val placed = categories
        .map { Placed(it, CategorySorter.live(it.name)) }
        .filter { !kids || it.place.theme == Theme.KIDS }

    val categoryIds: List<Long> = placed.map { it.category.id }

    /** Every country of the source, in the order of the list. */
    val countries: List<Country> = placed.mapNotNull { it.place.country }.toSet().sorted()

    /** The shelves that have something on them. */
    fun shelves(): List<Shelf> = if (kids) emptyList() else Shelf.entries.filter { on(it).isNotEmpty() }

    /** [shelves] and [pins] are those chosen for the first page. */
    fun rows(page: DirectPage, shelves: Set<Shelf> = Shelf.Usual, pins: List<Pin> = emptyList()): List<DirectRow> = when (page) {
        DirectPage.First -> first(shelves, pins)
        DirectPage.Everything -> Region.entries.mapNotNull { region ->
            val inside = placed.filter { it.place.region == region }
            if (inside.isEmpty()) return@mapNotNull null
            DirectRow(DirectPage.InRegion(region), inside.ids(), inside.mapNotNull { it.place.country }.distinct())
        }
        is DirectPage.InRegion -> {
            val inside = placed.filter { it.place.region == page.region }
            countries.filter { it.region == page.region }.mapNotNull(::row) + rows(inside.filter { it.place.country == null }, null)
        }
        is DirectPage.InCountry -> {
            val own = placed.filter { it.place.country == page.country }
            listOf(DirectRow(DirectPage.Channels(Bouquet.Whole(page.country)), own.ids())) + rows(own, page.country)
        }
        is DirectPage.Channels -> emptyList()
    }

    /** The categories whose channels [bouquet] lists. Favorites have none: they are kept by channel. */
    fun categoriesOf(bouquet: Bouquet): List<Long> = when (bouquet) {
        Bouquet.Favorites -> emptyList()
        is Bouquet.OnShelf -> on(bouquet.shelf)
        is Bouquet.Whole -> placed.filter { it.place.country == bouquet.country }.ids()
        is Bouquet.Culture -> placed.filter { it.place.country == bouquet.country && it.place.theme == Theme.CULTURE }.ids()
        is Bouquet.Category -> listOf(bouquet.id)
    }

    /** The pages that lead from the first one to the channels of [category], those of a shelf if it is on one of [shelves]. */
    fun pathTo(category: Long, shelves: Set<Shelf>, pins: List<Pin> = emptyList()): List<DirectPage>? {
        val path = mutableListOf<DirectPage>(DirectPage.First)
        while (true) {
            val page = path.last()
            val inside = rows(page, shelves, pins).filter { category in it.categories }
            // A country lists all of its channels first: its own category says more.
            val row = (if (page is DirectPage.InCountry) inside.lastOrNull() else inside.firstOrNull()) ?: return null
            path += row.opens
            if (row.opens is DirectPage.Channels) return path
        }
    }

    private fun on(shelf: Shelf): List<Long> = placed.filter {
        it.place.country == shelf.country && it.place.theme == shelf.theme &&
            (shelf.country != null || "ar" in it.place.languages)
    }.ids()

    /** [country] as one line, or null when the source has nothing from it. */
    private fun row(country: Country): DirectRow? {
        val own = placed.filter { it.place.country == country }
        // One category needs no page of its own.
        val opens = if (own.size == 1) DirectPage.Channels(Bouquet.Whole(country)) else DirectPage.InCountry(country)
        return if (own.isEmpty()) null else DirectRow(opens, own.ids())
    }

    fun row(pin: Pin): DirectRow? = when (pin) {
        is Pin.Land -> row(pin.country)
        is Pin.Category -> placed.firstOrNull { it.category.name == pin.name }?.row()
    }

    private fun first(chosen: Set<Shelf>, pins: List<Pin>): List<DirectRow> {
        val favorites = DirectRow(DirectPage.Channels(Bouquet.Favorites), emptyList())
        if (kids) return listOf(favorites) + placed.map { it.row() }
        val shelves = Shelf.entries.filter { it in chosen }.mapNotNull { shelf ->
            val bouquet = Bouquet.OnShelf(shelf)
            categoriesOf(bouquet).takeIf { it.isNotEmpty() }?.let { DirectRow(DirectPage.Channels(bouquet), it) }
        }
        val added = pins.filter { it.on }.mapNotNull(::row)
        val everything = DirectRow(DirectPage.Everything, categoryIds, countries)
        if (shelves.isNotEmpty() || added.isNotEmpty()) return listOf(favorites) + shelves + added + everything
        // Nothing of what is usual here: the regions come at once, or the source's own categories when it names no country.
        val regions = rows(DirectPage.Everything)
        return listOf(favorites) + (regions.singleOrNull()?.let { rows(it.opens) } ?: regions)
    }

    private fun rows(inside: List<Placed>, country: Country?): List<DirectRow> {
        val (culture, others) = inside.partition { it.place.theme == Theme.CULTURE }
        return others.map { it.row() } + listOfNotNull(culture.takeIf { it.isNotEmpty() }?.let { DirectRow(DirectPage.Channels(Bouquet.Culture(country)), it.ids()) })
    }

    private fun Placed.row() = DirectRow(DirectPage.Channels(Bouquet.Category(category.id, shortName(category.name))), listOf(category.id))

    private fun List<Placed>.ids() = map { it.category.id }

    /** `EU | FR | DAZN PPV` is listed under France: "DAZN PPV" is enough. */
    private fun shortName(name: String): String {
        val parts = name.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val rest = if (parts.size > 1) parts.drop(1) else parts
        return (if (rest.size > 1 && Country.ofSegment(rest.first()) != null) rest.drop(1) else rest).joinToString(" ")
    }
}
