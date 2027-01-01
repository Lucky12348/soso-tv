package tv.own.owntv.soso.matches

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState

/** What is on or still to come, soonest first. A match nobody heard of again three hours after its start is over. */
internal fun toCome(matches: List<Match>, now: Long): List<Match> = matches
    .filter { it.isLive || (it.state == MatchState.PRE && it.startMs > now - OVER_MS) }
    .distinctBy { it.key }
    .sortedWith(compareBy({ it.startMs }, { Competition.of(it.feed)?.ordinal ?: Int.MAX_VALUE }))

private const val OVER_MS = 3 * 3_600_000L

internal fun Match.day(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()

/** The days of the next round of a competition, and how many matches it has. */
internal data class NextDates(val first: LocalDate, val last: LocalDate, val matches: Int)

/** A round goes on while no more than one day passes without a match, for a week at most. */
internal fun nextDates(matches: List<Match>, zone: ZoneId = ZoneId.systemDefault()): NextDates? {
    val days = matches.groupingBy { it.day(zone) }.eachCount().toSortedMap()
    val first = days.keys.firstOrNull() ?: return null
    var last = first
    for (day in days.keys) if (day <= last.plusDays(2) && day < first.plusDays(7)) last = day
    return NextDates(first, last, days.filterKeys { it <= last }.values.sum())
}

/** How far a day is, in the words one would use. */
internal enum class Distance { TODAY, TOMORROW, THIS_WEEK, NEXT_WEEK, DAYS, FAR }

internal fun distance(day: LocalDate, today: LocalDate): Distance {
    val monday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
    return when {
        day <= today -> Distance.TODAY
        day == today.plusDays(1) -> Distance.TOMORROW
        day < monday -> Distance.THIS_WEEK
        day < monday.plusWeeks(1) -> Distance.NEXT_WEEK
        ChronoUnit.DAYS.between(today, day) <= 60 -> Distance.DAYS
        else -> Distance.FAR
    }
}

// The pages are in French or in English.
private val french get() = Locale.getDefault().language == "fr"

private fun word(pattern: String, day: LocalDate) = DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(day)

private fun number(day: LocalDate) = if (french && day.dayOfMonth == 1) "1er" else day.dayOfMonth.toString()

internal fun monthName(day: LocalDate): String = word("MMMM", day).replaceFirstChar { it.titlecase(Locale.getDefault()) }

/** "samedi 2 janvier", "Saturday, January 2". */
internal fun longDay(day: LocalDate): String = word("EEEE", day) + (if (french) " " else ", ") + shortDay(day)

/** "2 janvier", "January 2". */
internal fun shortDay(day: LocalDate, year: Boolean = false): String =
    (if (french) number(day) + " " + word("MMMM", day) else word("MMMM", day) + " " + number(day)) + if (year) (if (french) " " else ", ") + day.year else ""

/** "2 – 3 janvier", or "31 janvier – 2 février". */
internal fun span(first: LocalDate, last: LocalDate): String = when {
    first == last -> shortDay(first)
    first.month == last.month -> if (french) number(first) + " – " + shortDay(last) else shortDay(first) + " – " + number(last)
    else -> shortDay(first) + " – " + shortDay(last)
}

/** The weeks of the month of [day], from Monday: null before the first day and after the last. */
internal fun weeks(day: LocalDate): List<List<LocalDate?>> {
    val first = day.withDayOfMonth(1)
    val blank = List<LocalDate?>(first.dayOfWeek.value - 1) { null }
    return (blank + (0 until first.lengthOfMonth()).map { first.plusDays(it.toLong()) }).chunked(7).map { it + List(7 - it.size) { null } }
}

/** The name of a national side in the language of the app: the service writes them in English. */
internal fun countryName(name: String): String = if (french) countries[plain(name)] ?: name else name

private fun plain(name: String) = Normalizer.normalize(name, Normalizer.Form.NFD).filter { it.isLetter() }.lowercase(Locale.ROOT)

private val countries: Map<String, String> by lazy {
    Locale.getISOCountries().associate { code ->
        val land = Locale.Builder().setRegion(code).build()
        plain(land.getDisplayCountry(Locale.ENGLISH)) to land.getDisplayCountry(Locale.FRENCH)
    } + mapOf(
        "england" to "Angleterre", "scotland" to "Écosse", "wales" to "Pays de Galles", "northernireland" to "Irlande du Nord", "ireland" to "Irlande", "republicofireland" to "Irlande",
        "ivorycoast" to "Côte d'Ivoire", "cotedivoire" to "Côte d'Ivoire", "drcongo" to "RD Congo", "congodr" to "RD Congo", "capeverde" to "Cap-Vert", "capeverdeislands" to "Cap-Vert",
        "usa" to "États-Unis", "unitedstates" to "États-Unis", "czechrepublic" to "Tchéquie", "turkey" to "Turquie", "turkiye" to "Turquie", "netherlands" to "Pays-Bas", "southkorea" to "Corée du Sud",
        "northmacedonia" to "Macédoine du Nord", "bosniaherzegovina" to "Bosnie-Herzégovine", "kosovo" to "Kosovo", "tanzania" to "Tanzanie", "swaziland" to "Eswatini",
    )
}
