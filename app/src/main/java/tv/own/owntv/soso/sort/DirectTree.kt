package tv.own.owntv.soso.sort

import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * What the first page of Direct can show, in this order: the [usual] ones until the settings say otherwise.
 * Without a [theme], everything of the country; without a [country], what is made for the whole Arab world.
 */
enum class Shelf(val country: Country?, val theme: Theme?, val usual: Boolean = false) {
    FRANCE(Country.FRANCE, Theme.GENERAL, usual = true),
    FRANCE_NEWS(Country.FRANCE, Theme.NEWS, usual = true),
    FRANCE_SPORT(Country.FRANCE, Theme.SPORT, usual = true),
    CINEMA(Country.FRANCE, Theme.CINEMA, usual = true),
    DOCUMENTARY(Country.FRANCE, Theme.DOCUMENTARY, usual = true),
    FRANCE_KIDS(Country.FRANCE, Theme.KIDS),
    FRANCE_ENTERTAINMENT(Country.FRANCE, Theme.ENTERTAINMENT),
    MOROCCO(Country.MOROCCO, Theme.GENERAL, usual = true),
    ALGERIA(Country.ALGERIA, null),
    TUNISIA(Country.TUNISIA, null),
    EGYPT(Country.EGYPT, null),
    LEBANON(Country.LEBANON, null),
    BELGIUM(Country.BELGIUM, null),
    SWITZERLAND(Country.SWITZERLAND, null),
    QUEBEC(Country.QUEBEC, null),
    SENEGAL(Country.SENEGAL, null),
    ARAB_NEWS(null, Theme.NEWS),
    ARAB_SPORT(null, Theme.SPORT),
    ARAB_KIDS(null, Theme.KIDS),
    ;

    companion object {
        val Usual: Set<Shelf> = entries.filter { it.usual }.toSet()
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
 * region and then by country. Categories in other languages than [languages] are left out, as are those
 * whose language is unknown. A child's profile has only the children's categories, on one page.
 */
class DirectTree(val categories: List<LiveCategory>, languages: Set<String>, private val kids: Boolean) {

    private class Placed(val category: LiveCategory, val place: CategoryPlace)

    private val placed = categories
        .map { Placed(it, CategorySorter.live(it.name)) }
        .filter { it.place.languages.any(languages::contains) && (!kids || it.place.theme == Theme.KIDS) }

    val categoryIds: List<Long> = placed.map { it.category.id }

    /** The shelves that have something on them. */
    fun shelves(): List<Shelf> = if (kids) emptyList() else Shelf.entries.filter { on(it).isNotEmpty() }

    /** [shelves] are those chosen for the first page. */
    fun rows(page: DirectPage, shelves: Set<Shelf> = Shelf.Usual): List<DirectRow> = when (page) {
        DirectPage.First -> first(shelves)
        DirectPage.Everything -> Region.entries.mapNotNull { region ->
            val inside = placed.filter { it.place.region == region }
            if (inside.isEmpty()) return@mapNotNull null
            DirectRow(DirectPage.InRegion(region), inside.ids(), inside.mapNotNull { it.place.country }.distinct())
        }
        is DirectPage.InRegion -> {
            val inside = placed.filter { it.place.region == page.region }
            val countries = inside.filter { it.place.country != null }.groupBy { it.place.country!! }
            Country.entries.mapNotNull { country ->
                val own = countries[country] ?: return@mapNotNull null
                // One category needs no page of its own.
                val opens = if (own.size == 1) DirectPage.Channels(Bouquet.Whole(country)) else DirectPage.InCountry(country)
                DirectRow(opens, own.ids())
            } + rows(inside.filter { it.place.country == null }, null)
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
    fun pathTo(category: Long, shelves: Set<Shelf>): List<DirectPage>? {
        val path = mutableListOf<DirectPage>(DirectPage.First)
        while (true) {
            val page = path.last()
            val inside = rows(page, shelves).filter { category in it.categories }
            // A country lists all of its channels first: its own category says more.
            val row = (if (page is DirectPage.InCountry) inside.lastOrNull() else inside.firstOrNull()) ?: return null
            path += row.opens
            if (row.opens is DirectPage.Channels) return path
        }
    }

    private fun on(shelf: Shelf): List<Long> = placed.filter {
        it.place.country == shelf.country && (shelf.theme == null || it.place.theme == shelf.theme) &&
            (shelf.country != null || "ar" in it.place.languages)
    }.ids()

    private fun first(chosen: Set<Shelf>): List<DirectRow> {
        val favorites = DirectRow(DirectPage.Channels(Bouquet.Favorites), emptyList())
        if (kids) return listOf(favorites) + placed.map { it.row() }
        val shelves = Shelf.entries.filter { it in chosen }.mapNotNull { shelf ->
            val bouquet = Bouquet.OnShelf(shelf)
            categoriesOf(bouquet).takeIf { it.isNotEmpty() }?.let { DirectRow(DirectPage.Channels(bouquet), it) }
        }
        return listOf(favorites) + shelves + DirectRow(DirectPage.Everything, categoryIds)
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
