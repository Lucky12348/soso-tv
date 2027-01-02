package tv.own.owntv.soso.vod

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BroadcastTest {
    private val now = Instant.parse("2027-01-02T10:00:00Z")

    private fun airing(season: Int, number: Int, day: String) = LocalDate.parse(day).let { Airing(season, number, it, it.atTime(18, 0).toInstant(ZoneOffset.UTC).toEpochMilli()) }

    private val first = (1..28).map { airing(1, it, "2025-05-01") }
    private val third = (1..16).map { airing(3, it, "2026-12-28") } + listOf(airing(3, 17, "2027-01-11"), airing(3, 18, "2027-01-18"))
    private val dates = Broadcast(listOf("Uzak Şehir"), false, first + (1..35).map { airing(2, it, "2026-06-01") } + third)

    private fun source(vararg seasons: Pair<Int, Int>) = seasons.flatMap { (s, n) -> (1..n).map { s to it } }

    @Test
    fun `a source that has everything is up to date`() {
        val o = Outlook.of(source(1 to 28, 2 to 35, 3 to 16), dates, now)
        assertTrue(o.upToDate)
        assertEquals(3 to 16, o.last)
        assertEquals(17, o.next?.number)
        assertEquals(listOf(17, 18), o.missing.map { it.number })
    }

    @Test
    fun `what was shown and is not there yet is told`() {
        val o = Outlook.of(source(1 to 28, 2 to 35), dates, now)
        assertFalse(o.upToDate)
        assertEquals((1..18).map { 3 to it }, o.missing.map { it.season to it.number })
        assertEquals(16, o.aired?.number)
    }

    @Test
    fun `a dubbed version cut in other episodes is not compared`() {
        val o = Outlook.of(source(1 to 155, 2 to 175, 3 to 80), dates, now)
        assertFalse(o.sameNumbers)
        assertFalse(o.upToDate)
        assertEquals(emptyList<Airing>(), o.missing)
        assertEquals(3 to 80, o.last)
    }

    @Test
    fun `without dates only the source speaks`() {
        val o = Outlook.of(source(1 to 8, 0 to 3), null, now)
        assertEquals(1 to 8, o.last)
        assertNull(o.aired)
        assertNull(o.next)
    }

    private fun answers(vararg shows: String) = JSONArray(shows.joinToString(",", "[", "]") { "{\"score\":1,\"show\":$it}" })

    @Test
    fun `the series of the same name and year is chosen`() {
        val a = answers(
            """{"id":1,"name":"Uzak Sehrin Masali","premiered":"2021-01-01","language":"Turkish"}""",
            """{"id":2,"name":"Ezel","premiered":"2001-01-01","language":"English"}""",
            """{"id":3,"name":"Ezel","premiered":"2009-09-28","language":"Turkish"}""",
        )
        assertEquals(3L, TvMaze.pick(a, "Ezel", 2009, emptySet()))
        assertEquals(3L, TvMaze.pick(a, "EZEL", null, setOf("tr")))
        assertNull(TvMaze.pick(a, "Uzak Şehir", null, setOf("tr")))
        assertEquals(1L, TvMaze.pick(a, "Uzak Şehrin Masalı", null, emptySet()))
    }

    @Test
    fun `episodes are read with their dates`() {
        val show = JSONObject(
            """{"id":9,"name":"Uzak Şehir","status":"Running","soso_names":["المدينة البعيدة"],"_embedded":{"episodes":[
            {"season":3,"number":17,"airdate":"2027-01-11","airstamp":"2027-01-11T17:00:00+00:00"},
            {"season":3,"number":null,"airdate":"2026-09-01","airstamp":"2026-09-01T17:00:00+00:00"},
            {"season":3,"number":16,"airdate":"","airstamp":null}]}}""",
        )
        val read = TvMaze.broadcast(show)
        assertEquals(listOf("Uzak Şehir", "المدينة البعيدة"), read.names)
        assertEquals(listOf(16, 17), read.airings.map { it.number })
        assertNull(read.airings[0].day)
        assertEquals(LocalDate.parse("2027-01-11"), read.airings[1].day)
        assertFalse(read.ended)
    }
}
