package tv.own.owntv.soso.sort

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VodTreeTest {

    private val names = listOf(
        "VOD | FR - ACTION & WAR", "VOD | FR - FILMS 4K", "VOD | EN - ACTION & WAR", "VOD | AR - أفلام اجنبي اكشن",
        "VOD | SPORTS", "VOD | FR - FAMILLE & ENFANTS", "SRS | RAMADAN MAGHREB 25", "SRS | RAMADAN 2021",
    )
    private val categories = names.mapIndexed { i, name -> VodCategory(i + 1L, name) }
    private val items = listOf(
        VodItem(1, "FR - Le Film - 2026 [VOSTFR]", "a", 1, 10),
        VodItem(2, "FR - Le Film - 2026 [4K]", null, 2, 30),
        VodItem(3, "EN - Movie - 2026", null, 3, 99),
        VodItem(4, "AR - فيلم - 2024", null, 4, 20),
        VodItem(5, "EN - Match", null, 5, 99),
        VodItem(6, "FR - Match", null, 5, 5),
        VodItem(7, "FR - Petit Ours - 2020", null, 6, 1),
        VodItem(8, "Dar", null, 7, 2),
        VodItem(9, "Bab", null, 8, 3),
    )
    private val france = Origin.From(Country.FRANCE)
    private fun library(only: Origin? = null, kids: Boolean = false) = VodPlan(categories, kids).sort(items, only)

    @Test
    fun `categories are read by what they are about`() {
        assertEquals(VodShelf.ACTION, VodShelf.of("VOD | AR - أفلام اجنبي حرب"))
        assertEquals(VodShelf.ASIAN, VodShelf.of("VOD | ARABIC [ASIA]"))
        assertEquals(VodShelf.ARAB, VodShelf.of("VOD | AR - أفلام عربية جديدة"))
        assertEquals(VodShelf.STAGE, VodShelf.of("VOD | AR - مسرحيات عربية"))
        assertEquals(VodShelf.HEROES, VodShelf.of("VOD | FR - DC"))
        assertEquals(VodShelf.TELEVISION, VodShelf.of("SRS | FR - TELE REALITE"))
        assertEquals(VodShelf.TURKISH, VodShelf.of("SRS | ARABIC [TR] مدبلج"))
        assertEquals(VodShelf.PLATFORMS, VodShelf.of("VOD | FR - DISNEY+"))
        assertEquals(VodShelf.UHD, VodShelf.of("VOD | AR -  [4K] أفلام اجنبية"))
        assertEquals(VodShelf.OTHER, VodShelf.of("VOD | FR - DIVERS"))
        assertEquals(2026, VodShelf.yearOf("SRS | RAMADAN EGYPT 26"))
        assertEquals(2021, VodShelf.yearOf("SRS | RAMADAN 2021"))
    }

    @Test
    fun `one film is listed once, in each of its categories, dubbed first`() {
        val library = library()
        val film = library.groupOf(1)!!
        assertEquals(listOf(2L, 1L), film.versions.map { it.id })
        assertEquals("a", film.poster)
        assertTrue(film in library.list(Genre.ACTION))
        assertEquals(film, library.groupOf(2))
    }

    @Test
    fun `a country lists its own titles, the latest first`() {
        assertEquals(listOf("Le Film", "Match", "Petit Ours"), library(france).groups.map { it.title })
        assertEquals(listOf("فيلم", "Bab", "Dar"), library(Origin.ArabWorld).groups.map { it.title })
        assertEquals(listOf("Le Film", "Match", "Petit Ours"), library(france).list(null, byName = true).map { it.title })
        // The series of the last year lead.
        assertEquals(listOf("Dar", "Bab"), library(Origin.ArabWorld).list(Genre.ARAB).map { it.title })
        assertEquals(listOf(Genre.ACTION, Genre.ARAB), library(Origin.ArabWorld).genres)
    }

    @Test
    fun `countries are counted without reading the titles`() {
        val plan = VodPlan(categories, kids = false)
        val english = Origin.From(Country.UNITED_KINGDOM)
        assertEquals(setOf(5L), plan.untold)
        assertEquals(setOf(1L, 2L, 5L, 6L), plan.categoriesOf(france))
        assertEquals(
            listOf(france to 4, Origin.ArabWorld to 3, english to 2),
            plan.origins(mapOf(1L to 1, 2L to 1, 3L to 1, 4L to 1, 5L to 2, 6L to 1, 7L to 1, 8L to 1), mapOf(france to 1, english to 1)),
        )
    }

    @Test
    fun `a title from two countries is listed in both`() {
        val plan = VodPlan(categories, kids = false)
        val atlas = listOf(VodItem(1, "FR - Atlas - 2025", "a", 1, 10), VodItem(2, "AR - Atlas - 2025", null, 4, 20))
        assertEquals(listOf(1L), plan.sort(atlas, france).groups.single().versions.map { it.id })
        assertEquals(listOf(2L), plan.sort(atlas, Origin.ArabWorld).groups.single().versions.map { it.id })
        assertEquals(2, plan.sort(atlas, null).groups.size)
    }

    @Test
    fun `a child sees only films for children`() {
        assertEquals(listOf("Petit Ours"), library(kids = true).groups.map { it.title })
    }
}

class EpisodeTitleTest {
    @Test
    fun `only the title is left`() {
        assertEquals("Le retour", episodeTitle("FR - Bab - S01E02 - Le retour"))
        assertEquals(null, episodeTitle("FR - Bab - S01 E02"))
        assertEquals("Le retour", episodeTitle(" Le retour "))
    }

    @Test
    fun `a dubbed and a subtitled version are told apart`() {
        val plan = VodPlan(listOf(VodCategory(1, "SRS | ARABIC [TR] مدبلج"), VodCategory(2, "SRS | ARABIC [TR] مترجم")), kids = false)
        val group = plan.sort(listOf(VodItem(1, "TAR - [مدبلج] المدينة البعيدة", null, 1, 0), VodItem(2, "TAR - المدينة البعيدة", null, 2, 0), VodItem(3, "AR - اشرف تيك مترجم", null, 2, 0)), null).groups
        val city = group.single { it.title == "المدينة البعيدة" }
        assertEquals(listOf(true to false, false to true), city.versions.map { it.name.dubbed to it.name.subtitled })
        assertEquals("اشرف تيك", group.single { it !== city }.title)
        assertEquals("Uzak Şehir".titleKey(), "UZAK SEHIR".titleKey())
    }
}
