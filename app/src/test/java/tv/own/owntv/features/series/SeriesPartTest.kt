package tv.own.owntv.features.series

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity

class SeriesPartTest {
    private fun season(series: Long, season: Int, count: Int) = (1..count).map { EpisodeEntity(id = series * 1_000 + season * 100 + it, seriesId = series, seasonNumber = season, episodeNumber = it, name = "", streamUrl = "") }

    @Test
    fun `a listing that is one season takes its number`() {
        assertEquals(setOf(12), numbered(season(2, 1, 3), 12).map { it.seasonNumber }.toSet())
        assertEquals(setOf(1), numbered(season(2, 1, 3), null).map { it.seasonNumber }.toSet())
        // One that holds several knows better.
        assertEquals(setOf(1, 2), numbered(season(2, 1, 3) + season(2, 2, 3), 12).map { it.seasonNumber }.toSet())
    }

    @Test
    fun `a season found twice is the fuller one`() {
        val all = joined(listOf(season(1, 1, 30) + season(1, 3, 23), numbered(season(2, 1, 32), 3), numbered(season(3, 1, 26), 12)))
        assertEquals(mapOf(1 to 30, 3 to 32, 12 to 26), all.groupingBy { it.seasonNumber }.eachCount())
        assertEquals(setOf(2L), all.filter { it.seasonNumber == 3 }.map { it.seriesId }.toSet())
    }
}
