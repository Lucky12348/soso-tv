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
    private val tree = DirectTree(categories, kids = false)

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
            listOf(Region.EUROPE, Region.ARAB_WORLD, Region.AFRICA),
            tree.rows(DirectPage.Everything).map { (it.opens as DirectPage.InRegion).region },
        )
        assertEquals(listOf(DirectPage.InCountry(Country.FRANCE), DirectPage.Channels(Bouquet.Whole(Country.SPAIN))), tree.rows(DirectPage.InRegion(Region.EUROPE)).map { it.opens })
        assertEquals(
            listOf(DirectPage.Channels(Bouquet.Whole(Country.MOROCCO)), DirectPage.Channels(Bouquet.Culture(null)), DirectPage.Channels(Bouquet.Whole(Country.ALGERIA)), DirectPage.Channels(Bouquet.Category(9, "ARABIC KIDS"))),
            tree.rows(DirectPage.InRegion(Region.ARAB_WORLD)).map { it.opens },
        )
        val france = tree.rows(DirectPage.InCountry(Country.FRANCE))
        assertEquals(5, france.size)
        assertEquals(DirectPage.Channels(Bouquet.Category(3, "CANAL+ SPORTS")), france[3].opens)
    }

    @Test
    fun `first page follows the choice made in the settings`() {
        assertEquals(
            listOf(DirectPage.Channels(Bouquet.Favorites), shelf(Shelf.FRANCE_KIDS), DirectPage.Channels(Bouquet.Whole(Country.ALGERIA)), DirectPage.Channels(Bouquet.Category(3, "CANAL+ SPORTS")), DirectPage.Everything),
            tree.rows(DirectPage.First, setOf(Shelf.FRANCE_KIDS), listOf(Pin.Land(Country.ALGERIA), Pin.Land(Country.SPAIN, on = false), Pin.Category("EU | FR | CANAL+ SPORTS"), Pin.Land(Country.TUNISIA))).map { it.opens },
        )
        assertEquals(
            listOf(Shelf.FRANCE, Shelf.FRANCE_SPORT, Shelf.FRANCE_KIDS, Shelf.MOROCCO, Shelf.ARAB_KIDS),
            tree.shelves(),
        )
    }

    @Test
    fun `back from a channel goes to the list that holds it`() {
        assertEquals(listOf(DirectPage.First, shelf(Shelf.FRANCE_SPORT)), tree.pathTo(2, Shelf.Usual))
        val algeria = tree.pathTo(7, Shelf.Usual)!!
        assertEquals(listOf(DirectPage.First, DirectPage.Everything, DirectPage.InRegion(Region.ARAB_WORLD)), algeria.dropLast(1))
        assertTrue(7L in tree.categoriesOf((algeria.last() as DirectPage.Channels).from))
        assertEquals(DirectPage.Channels(Bouquet.Whole(Country.SPAIN)), tree.pathTo(5, Shelf.Usual)!!.last())
    }

    @Test
    fun `culture categories share one neutral line`() {
        val line = tree.rows(DirectPage.InRegion(Region.ARAB_WORLD)).single { it.opens == DirectPage.Channels(Bouquet.Culture(null)) }
        assertEquals(listOf(8L), line.categories)
        assertEquals(listOf(8L), tree.categoriesOf(Bouquet.Culture(null)))
    }

    @Test
    fun `every category is within reach, whatever its language`() {
        assertEquals(categories.size, tree.categoryIds.size)
        fun under(page: DirectPage): Set<Long> = tree.rows(page).flatMap { it.categories }.toSet()
        assertEquals(tree.categoryIds.toSet(), tree.rows(DirectPage.Everything).flatMap { under(it.opens) }.toSet())
    }

    @Test
    fun `a source from elsewhere opens on its own countries`() {
        val other = DirectTree(listOf(LiveCategory(1, "EU | ES | GENERAL"), LiveCategory(2, "EU | IT | GENERAL")), kids = false)
        assertEquals(listOf(Country.SPAIN, Country.ITALY).map { DirectPage.Channels(Bouquet.Whole(it)) }, other.rows(DirectPage.First).drop(1).map { it.opens })
    }

    @Test
    fun `what was added is kept as text`() {
        val pins = listOf(Pin.Land(Country.SPAIN), Pin.Category("EU | FR | C+ 1", on = false))
        assertEquals(pins, Pin.read(Pin.write(pins)))
        assertEquals(emptyList<Pin>(), Pin.read(""))
    }

    @Test
    fun `a child sees only the children's categories`() {
        val rows = DirectTree(categories, kids = true).rows(DirectPage.First)
        assertEquals(listOf(4L, 9L), rows.flatMap { it.categories })
    }

    private val arab = listOf(
        "AR | OSN", "AR | MBC", "AR | MYHD PREMIUM", "AR | SHAHID", "AR | SHAHID BUNDESLIGA", "AR | BEIN SPORTS SA", "AR | LEBANON", "AR | EGYPT", "AR | IRAQ",
        "AR | MAURITANIA", "AR | MOROCCO", "AR | ARABIC NEWS", "AS | IRAN",
    ).mapIndexed { i, name -> LiveCategory(i + 1L, name) }
    private val world = DirectTree(arab, kids = false)
    private val mbc = Bouquet.Together(Pack.MBC_SHAHID)

    @Test
    fun `the Arab world is one list, in the order families know`() {
        assertEquals(listOf(Region.ARAB_WORLD, Region.ASIA), world.rows(DirectPage.Everything).map { (it.opens as DirectPage.InRegion).region })
        assertEquals(
            listOf(
                DirectPage.Channels(Bouquet.Whole(Country.MOROCCO)), DirectPage.InPack(Pack.PREMIUM), DirectPage.Channels(mbc), DirectPage.InRegion(Region.MIDDLE_EAST),
                DirectPage.Channels(Bouquet.Whole(Country.LEBANON)), DirectPage.Channels(Bouquet.Whole(Country.MAURITANIA)), DirectPage.InPack(Pack.SPORT),
                DirectPage.Channels(Bouquet.Category(12, "ARABIC NEWS")),
            ),
            world.rows(DirectPage.InRegion(Region.ARAB_WORLD)).map { it.opens },
        )
        assertEquals(listOf(Country.EGYPT, Country.IRAQ), world.rows(DirectPage.InRegion(Region.ARAB_WORLD))[3].countries)
        assertEquals(listOf(5L, 6L), world.categoriesOf(Bouquet.Together(Pack.SPORT)))
    }

    @Test
    fun `the MBC channels of a mixed bouquet are with the others`() {
        assertEquals(listOf(2L, 3L, 4L), world.categoriesOf(mbc))
        assertTrue(world.shows(mbc, 3, "MYHD - MBC 1 FHD"))
        assertEquals(false, world.shows(mbc, 3, "MYHD - FOX LIFE FHD"))
        assertEquals(false, world.shows(Bouquet.Together(Pack.PREMIUM), 3, "MYHD - MBC 1 FHD"))
        assertTrue(world.shows(Bouquet.Category(3, "MYHD PREMIUM"), 3, "MYHD - FOX LIFE FHD"))
        assertTrue(world.shows(mbc, 2, "MBC - DOCUBOX HD"))
        assertEquals(DirectPage.Channels(mbc), world.pathTo(3, Shelf.Usual, channel = "MYHD - MBC 1 FHD")!!.last())
        assertEquals(DirectPage.Channels(Bouquet.Category(3, "MYHD PREMIUM")), world.pathTo(3, Shelf.Usual, channel = "MYHD - FOX LIFE FHD")!!.last())
    }

    @Test
    fun `MBC 1 comes first and the later showings last`() {
        val names = listOf("SHAHID AFLAM", "MBC 1 +6H", "DOCUBOX", "MBC MASR", "MBC IRAQ", "MBC DRAMA PLUS", "MBC DRAMA", "MBC5", "MBC 1", "MBC PERSIA")
        assertEquals(listOf("MBC 1", "MBC5", "MBC DRAMA", "MBC DRAMA PLUS", "MBC MASR", "MBC IRAQ", "MBC PERSIA", "SHAHID AFLAM", "DOCUBOX", "MBC 1 +6H"), names.sortedBy(DirectTree::rank))
    }
}
