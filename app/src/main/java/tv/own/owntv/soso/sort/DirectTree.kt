package tv.own.owntv.soso.sort

/** The categories on the first page of Direct, in this order. */
enum class Shelf(val country: Country, val theme: Theme) {
    FRANCE(Country.FRANCE, Theme.GENERAL),
    FRANCE_NEWS(Country.FRANCE, Theme.NEWS),
    FRANCE_SPORT(Country.FRANCE, Theme.SPORT),
    CINEMA(Country.FRANCE, Theme.CINEMA),
    DOCUMENTARY(Country.FRANCE, Theme.DOCUMENTARY),
    MOROCCO(Country.MOROCCO, Theme.GENERAL),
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

    fun rows(page: DirectPage): List<DirectRow> = when (page) {
        DirectPage.First -> first()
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
            } + inside.filter { it.place.country == null }.map { it.row() }
        }
        is DirectPage.InCountry -> {
            val own = placed.filter { it.place.country == page.country }
            listOf(DirectRow(DirectPage.Channels(Bouquet.Whole(page.country)), own.ids())) + own.map { it.row() }
        }
        is DirectPage.Channels -> emptyList()
    }

    /** The categories whose channels [bouquet] lists. Favorites have none: they are kept by channel. */
    fun categoriesOf(bouquet: Bouquet): List<Long> = when (bouquet) {
        Bouquet.Favorites -> emptyList()
        is Bouquet.OnShelf -> placed.filter { it.place.country == bouquet.shelf.country && it.place.theme == bouquet.shelf.theme }.ids()
        is Bouquet.Whole -> placed.filter { it.place.country == bouquet.country }.ids()
        is Bouquet.Category -> listOf(bouquet.id)
    }

    private fun first(): List<DirectRow> {
        val favorites = DirectRow(DirectPage.Channels(Bouquet.Favorites), emptyList())
        if (kids) return listOf(favorites) + placed.map { it.row() }
        val shelves = Shelf.entries.mapNotNull { shelf ->
            val bouquet = Bouquet.OnShelf(shelf)
            categoriesOf(bouquet).takeIf { it.isNotEmpty() }?.let { DirectRow(DirectPage.Channels(bouquet), it) }
        }
        return listOf(favorites) + shelves + DirectRow(DirectPage.Everything, categoryIds)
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
