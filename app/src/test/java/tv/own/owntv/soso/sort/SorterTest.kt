package tv.own.owntv.soso.sort

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SorterTest {

    @Test
    fun `reads region, country and theme`() {
        val sport = CategorySorter.live("EU | FR | SPORTS")
        assertEquals(CategoryPlace(Region.EUROPE, Country.FRANCE, Theme.SPORT, setOf("fr")), sport)
        assertEquals(Theme.GENERAL, CategorySorter.live("EU | FR | GÉNÉRAL").theme)
        assertEquals(CategoryPlace(Region.ARAB_WORLD, Country.MOROCCO, Theme.GENERAL, setOf("ar")), CategorySorter.live("AR | MOROCCO"))
        assertEquals(CategoryPlace(Region.AMERICAS, Country.QUEBEC, Theme.GENERAL, setOf("fr")), CategorySorter.live("AM | CA | QUÉBEC"))
        assertEquals(Country.BELGIUM, CategorySorter.live("EU | BELGIUM DAZN PPV").country)
    }

    @Test
    fun `arabic bouquets without a country go to themes`() {
        assertEquals(CategoryPlace(Region.ARAB_WORLD, null, Theme.CULTURE, setOf("ar")), CategorySorter.live("AR | ISLAMIC"))
        assertEquals(Theme.KIDS, CategorySorter.live("AR | ARABIC KIDS").theme)
    }

    @Test
    fun `reads where films and series come from`() {
        fun origin(name: String) = CategorySorter.origin(name)
        assertEquals(Origin.From(Country.FRANCE), origin("VOD | FR - COMÉDIE"))
        assertEquals(Origin.ArabWorld, origin("VOD | AR - أفلام"))
        assertEquals(Origin.ArabWorld, origin("SRS | RAMADAN MAGHREB 26"))
        assertEquals(Origin.From(Country.MOROCCO), origin("VOD | AR - أفلام مغربية"))
        assertEquals(Origin.From(Country.EGYPT), origin("SRS | RAMADAN EGYPT 26"))
        assertEquals(Origin.From(Country.SPAIN), origin("VOD | SPANISH"))
        assertEquals(Origin.From(Country.UNITED_KINGDOM), origin("VOD | EN - ACTION"))
        assertNull(origin("VOD | SPORTS"))
        listOf(Origin.ArabWorld, Origin.Elsewhere, Origin.From(Country.MOROCCO)).forEach { assertEquals(it, Origin.of(it.id)) }
    }

    @Test
    fun `title lines and empty event slots are not channels`() {
        assertNull(ChannelSorter.parse("##### FRANCE GENERAL FHD #####"))
        assertNull(ChannelSorter.parse("FR - NO MATCH"))
        assertNull(ChannelSorter.parse("FR - PRIME 02 :"))
        assertNull(ChannelSorter.parse("SE - MAX PPV 1 : NO EVENT STREAMING"))
    }

    @Test
    fun `merges the versions of a channel, best first`() {
        val names = listOf("FR - UNE SD", "FR - UNE HD", "FR - UNE FHD [BK]", "FR - UNE FHD ◉", "FR - UNE 4K", "FR - UNE 8K", "FR - UNE +1 FHD", "FR - DEUX HEVC")
        val groups = ChannelSorter.group(names) { it }
        assertEquals(listOf("UNE", "UNE +1", "DEUX"), groups.map { it.title })
        assertEquals(
            listOf("FR - UNE 4K", "FR - UNE FHD ◉", "FR - UNE FHD [BK]", "FR - UNE HD", "FR - UNE SD", "FR - UNE 8K"),
            groups.first().versions.map { it.item },
        )
        assertEquals("FR - UNE HD", ChannelSorter.group(names) { it }.first().upTo(TopQuality.HD).versions.first().item)
        assertEquals(names.size, ChannelSorter.group(names, merge = false) { it }.size)
    }

    @Test
    fun `same name in two languages stays two channels`() {
        assertEquals(2, ChannelSorter.group(listOf("FR - SPORT 1 HD", "AR - SPORT 1 HD")) { it }.size)
    }

    @Test
    fun `hevc is used before hd, and overseas feeds stay apart`() {
        val groups = ChannelSorter.group(listOf("FR - UNE HD", "FR - UNE HEVC", "FR - UNE FHD", "FR-REU - UNE HD")) { it }
        assertEquals(listOf("FR - UNE FHD", "FR - UNE HEVC", "FR - UNE HD"), groups.first().versions.map { it.item })
        assertEquals(2, groups.size)
    }

    @Test
    fun `names keep what is not technical`() {
        assertEquals("AL AOULA INTER", ChannelSorter.parse("MA - AL AOULA INTER FHD")?.title)
        assertEquals("UNE", ChannelSorter.parse("FR-CAR - UNE HD")?.title)
        assertEquals("القناة", ChannelSorter.parse("AR - القناة HD")?.title)
        assertEquals("SERIES INFO", ChannelSorter.parse("ES| SERIES INFO ᴴᴰ")?.title)
        assertEquals("beIN 1", ChannelSorter.parse("beIN 1")?.title)
    }

    @Test
    fun `reads a film name`() {
        val film = VodSorter.parse("FR - Le Film : La suite - 2026 [4K] [VOSTFR]")
        assertEquals("Le Film : La suite", film.title)
        assertEquals(2026, film.year)
        assertTrue(film.uhd && film.subtitled)
        assertFalse(film.camera)
        assertTrue(VodSorter.parse("CH - Film - 2026").languages.isEmpty())
        assertEquals("1917", VodSorter.parse("FR - 1917 - 2019").title)
    }

    @Test
    fun `merges a film, keeps remakes apart`() {
        val names = listOf("FR - Film - 2026 [HDCAM]", "FR - Film - 2026 [VOSTFR]", "FR - Film - 2026", "FR - Film - 2026 [4K]", "FR - Film - 1999")
        val groups = VodSorter.group(names) { it }
        assertEquals(2, groups.size)
        assertEquals(listOf(names[3], names[2], names[1], names[0]), groups.first())
    }
}
