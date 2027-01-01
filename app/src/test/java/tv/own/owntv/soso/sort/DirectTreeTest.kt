package tv.own.owntv.soso.sort

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectTreeTest {

    private val names = listOf(
        "EU | FR | GÉNÉRAL", "EU | FR | SPORTS", "EU | FR | CANAL+ SPORTS", "EU | FR | ENFANTS", "EU | ES | GENERAL",
        "AR | MOROCCO", "AR | ALGERIA", "AR | ISLAMIC", "AR | ARABIC KIDS", "AF | AFRICA",
    )
    private val categories = names.mapIndexed { i, name -> LiveCategory(i + 1L, name) }
    private val tree = DirectTree(categories, setOf("fr", "ar"), kids = false)

    private fun shelf(shelf: Shelf) = DirectPage.Channels(Bouquet.OnShelf(shelf))

    @Test
    fun `first page has only the usual categories`() {
        assertEquals(
            listOf(DirectPage.Channels(Bouquet.Favorites), shelf(Shelf.FRANCE), shelf(Shelf.FRANCE_SPORT), shelf(Shelf.MOROCCO), DirectPage.Everything),
            tree.rows(DirectPage.First).map { it.opens },
        )
        assertEquals(listOf(2L, 3L), tree.categoriesOf(Bouquet.OnShelf(Shelf.FRANCE_SPORT)))
    }

    @Test
    fun `everything goes by region, then by country`() {
        assertEquals(
            listOf(Region.EUROPE, Region.MAGHREB, Region.THEMES),
            tree.rows(DirectPage.Everything).map { (it.opens as DirectPage.InRegion).region },
        )
        assertEquals(listOf(DirectPage.InCountry(Country.FRANCE)), tree.rows(DirectPage.InRegion(Region.EUROPE)).map { it.opens })
        assertEquals(
            listOf(DirectPage.Channels(Bouquet.Whole(Country.MOROCCO)), DirectPage.Channels(Bouquet.Whole(Country.ALGERIA))),
            tree.rows(DirectPage.InRegion(Region.MAGHREB)).map { it.opens },
        )
        val france = tree.rows(DirectPage.InCountry(Country.FRANCE))
        assertEquals(5, france.size)
        assertEquals(DirectPage.Channels(Bouquet.Category(3, "CANAL+ SPORTS")), france[3].opens)
    }

    @Test
    fun `first page follows the choice made in the settings`() {
        assertEquals(
            listOf(DirectPage.Channels(Bouquet.Favorites), shelf(Shelf.FRANCE_KIDS), shelf(Shelf.ALGERIA), DirectPage.Everything),
            tree.rows(DirectPage.First, setOf(Shelf.ALGERIA, Shelf.FRANCE_KIDS, Shelf.TUNISIA)).map { it.opens },
        )
        assertEquals(
            listOf(Shelf.FRANCE, Shelf.FRANCE_SPORT, Shelf.FRANCE_KIDS, Shelf.MOROCCO, Shelf.ALGERIA, Shelf.ARAB_KIDS),
            tree.shelves(),
        )
    }

    @Test
    fun `back from a channel goes to the list that holds it`() {
        assertEquals(listOf(DirectPage.First, shelf(Shelf.FRANCE_SPORT)), tree.pathTo(2, Shelf.Usual))
        val algeria = tree.pathTo(7, Shelf.Usual)!!
        assertEquals(listOf(DirectPage.First, DirectPage.Everything, DirectPage.InRegion(Region.MAGHREB)), algeria.dropLast(1))
        assertTrue(7L in tree.categoriesOf((algeria.last() as DirectPage.Channels).from))
        assertEquals(null, tree.pathTo(5, Shelf.Usual))
    }

    @Test
    fun `culture categories share one neutral line`() {
        val themes = tree.rows(DirectPage.InRegion(Region.THEMES))
        assertEquals(DirectPage.Channels(Bouquet.Culture(null)), themes.last().opens)
        assertEquals(listOf(8L), themes.last().categories)
        assertEquals(listOf(8L), tree.categoriesOf(Bouquet.Culture(null)))
    }

    @Test
    fun `other languages never appear`() {
        assertEquals(8, tree.categoryIds.size)
        assertTrue(DirectTree(categories, setOf("es"), kids = false).rows(DirectPage.InRegion(Region.EUROPE)).isNotEmpty())
    }

    @Test
    fun `a child sees only the children's categories`() {
        val rows = DirectTree(categories, setOf("fr", "ar"), kids = true).rows(DirectPage.First)
        assertEquals(listOf(4L, 9L), rows.flatMap { it.categories })
    }
}
