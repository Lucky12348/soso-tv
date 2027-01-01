package tv.own.owntv.soso.matches

import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.sports.SportsCatalog
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState

class MatchDaysTest {

    private val today = LocalDate.of(2027, 1, 1)
    private val before = Locale.getDefault()

    @Before
    fun inFrench() = Locale.setDefault(Locale.FRENCH)

    @After
    fun asBefore() = Locale.setDefault(before)

    private fun match(day: LocalDate, hour: Int = 20, id: String = "$day/$hour", state: MatchState = MatchState.PRE, feed: String = "soccer/fra.1") = Match(
        id, tv.own.owntv.core.sports.model.Sport.SOCCER, feed, feed.substringAfter('/'), "", day.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), state, "", "",
    )

    @Test
    fun everyCompetitionIsKnownToTheCalendar() = Competition.entries.forEach { assertTrue(it.name, SportsCatalog.league(it.key) != null) }

    @Test
    fun aRoundHoldsTheDaysThatFollowEachOther() {
        val matches = listOf(2, 3, 3, 9, 10).map { match(today.withDayOfMonth(it), id = "$it") } + match(today.withDayOfMonth(3), 15, "late")
        assertEquals(NextDates(today.withDayOfMonth(2), today.withDayOfMonth(3), 4), nextDates(matches.sortedBy { it.startMs }, ZoneOffset.UTC))
        assertNull(nextDates(emptyList(), ZoneOffset.UTC))
    }

    @Test
    fun aRoundDoesNotGoOnForever() {
        val all = (1..31).map { match(today.withDayOfMonth(it)) }
        assertEquals(NextDates(today, today.plusDays(6), 7), nextDates(all, ZoneOffset.UTC))
    }

    @Test
    fun whatIsOverIsLeftOut() {
        val now = today.atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val left = toCome(
            listOf(match(today, 22), match(today, 19, state = MatchState.IN), match(today, 15), match(today, 14, state = MatchState.POST), match(today.plusDays(1), state = MatchState.POSTPONED)), now,
        )
        assertEquals(listOf(19, 22), left.map { ((it.startMs / 3_600_000) % 24).toInt() })
    }

    @Test
    fun daysAreToldInFrench() {
        assertEquals("vendredi 1er janvier", longDay(today))
        assertEquals("2 – 3 janvier", span(today.plusDays(1), today.plusDays(2)))
        assertEquals("30 janvier – 1er février", span(LocalDate.of(2027, 1, 30), LocalDate.of(2027, 2, 1)))
        assertEquals("Janvier", monthName(today))
        // Friday: the week ends on Sunday the 3rd.
        assertEquals(
            listOf(Distance.TODAY, Distance.TOMORROW, Distance.THIS_WEEK, Distance.NEXT_WEEK, Distance.DAYS, Distance.FAR),
            listOf(0L, 1, 2, 3, 18, 90).map { distance(today.plusDays(it), today) },
        )
    }

    @Test
    fun daysAreToldInEnglish() {
        Locale.setDefault(Locale.US)
        assertEquals("Friday, January 1", longDay(today))
        assertEquals("January 31, 2027", shortDay(today.withDayOfMonth(31), year = true))
        assertEquals("January 2 – 3", span(today.plusDays(1), today.plusDays(2)))
        assertEquals("January 30 – February 1", span(LocalDate.of(2027, 1, 30), LocalDate.of(2027, 2, 1)))
        assertEquals("Morocco", countryName("Morocco"))
    }

    @Test
    fun theLanguageOneSpeaksComesFirst() {
        val order = listOf("fr", "ar", "en")
        assertEquals(listOf(setOf("fr", "nl"), setOf("ar"), setOf("en"), setOf("es"), emptySet()), listOf(setOf("es"), setOf("ar"), emptySet(), setOf("en"), setOf("fr", "nl")).sortedBy { rankOf(it, order) })
    }

    @Test
    fun theMonthStartsOnItsDay() {
        val weeks = weeks(today.plusDays(10))
        assertEquals(listOf(null, null, null, null, 1, 2, 3), weeks.first().map { it?.dayOfMonth })
        assertEquals(31, weeks.last().last()?.dayOfMonth)
    }

    @Test
    fun countriesHaveTheirFrenchName() {
        assertEquals(listOf("Maroc", "Angleterre", "Côte d'Ivoire", "Corée du Sud", "Lens"), listOf("Morocco", "England", "Ivory Coast", "South Korea", "Lens").map(::countryName))
    }
}
