package tv.own.owntv.soso.matches

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.sports.model.Competitor
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.RaceSession
import tv.own.owntv.soso.player.languageName
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.LineShadows
import tv.own.owntv.soso.ui.Notice
import tv.own.owntv.soso.ui.PillButton
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.chosenFrame
import tv.own.owntv.soso.ui.clockText
import tv.own.owntv.soso.ui.follow
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberNow
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.tap
import tv.own.owntv.soso.ui.u

internal enum class MatchesZone { TABS, LIST, CARD }

/** Where the page was left, kept outside it. */
class MatchesPlace {
    internal var zone by mutableStateOf(MatchesZone.LIST)

    /** The dates of the competitions, and not the next matches. */
    internal var cups by mutableStateOf(false)

    /** The one competition whose matches are listed. */
    internal var only by mutableStateOf<Competition?>(null)
    internal var match by mutableStateOf<String?>(null)
    internal var cup by mutableIntStateOf(0)
    internal var button by mutableIntStateOf(0)

    /** One page back. False when this is the first. */
    internal fun back(): Boolean {
        when {
            zone == MatchesZone.CARD -> zone = MatchesZone.LIST
            only != null -> { only = null; match = null; zone = MatchesZone.LIST }
            cups -> { cups = false; zone = MatchesZone.LIST }
            else -> return false
        }
        return true
    }

    fun reset() {
        zone = MatchesZone.LIST
        cups = false
        only = null
        match = null
        cup = 0
        button = 0
    }
}

@Composable
fun MatchesScreen(profileName: String, place: MatchesPlace, onWatch: (ChannelEntity) -> Unit, onLeave: () -> Unit, modifier: Modifier = Modifier, vm: MatchesViewModel = koinViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val later by vm.later.collectAsStateWithLifecycle()
    val channels by vm.channels.collectAsStateWithLifecycle()
    val reminded by vm.reminded.collectAsStateWithLifecycle()
    LaunchedEffect(place.cups, state.followed) { if (place.cups) vm.lookLater() }
    MatchesContent(profileName, state, later, channels, reminded.keys, place, MatchesActions(vm::find, vm::toggleReminder, onWatch, onLeave), modifier)
}

class MatchesActions(val find: (Match) -> Unit, val remind: (Match, String) -> Unit, val watch: (ChannelEntity) -> Unit, val leave: () -> Unit)

/** The page without its data, so that it can be drawn with sample matches. */
@Composable
fun MatchesContent(
    profileName: String, state: MatchesState, later: Map<Competition, List<Match>>, channels: Map<String, List<MatchChannel>>, reminded: Set<String>,
    place: MatchesPlace, actions: MatchesActions, modifier: Modifier = Modifier,
) {
    val now = rememberNow()
    val today = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate() }
    val only = place.only
    val dates = place.cups && only == null
    val matches = remember(state, later, only) { if (only == null) state.matches.take(MOST) else state.matches.filter { it.feed == only.key }.ifEmpty { later[only].orEmpty() }.take(MOST) }
    val at = matches.indexOfFirst { it.key == place.match }.coerceAtLeast(0)
    val match = matches.getOrNull(at).takeIf { !dates }
    val cups = state.followed
    val cup = place.cup.coerceIn(0, cups.lastIndex.coerceAtLeast(0))
    val title = match?.let { titleOf(it) }.orEmpty()
    val found = match?.let { channels[it.key] }
    // The channels, then the reminder: a match that is on has nothing to be reminded of.
    val canRemind = match != null && !match.isLive && match.startMs > now
    val buttons = (found?.size ?: 0) + if (canRemind) 1 else 0
    val button = place.button.coerceIn(0, (buttons - 1).coerceAtLeast(0))
    val zone = when {
        place.zone == MatchesZone.CARD && buttons == 0 -> MatchesZone.LIST
        // With nothing listed, the keys stay on the tabs.
        place.zone == MatchesZone.LIST && only == null && (if (dates) cups.isEmpty() else matches.isEmpty()) -> MatchesZone.TABS
        else -> place.zone
    }
    LaunchedEffect(match?.key) { match?.let(actions.find) }

    fun turn(toCups: Boolean) { place.cups = toCups }
    fun choose(index: Int) { place.match = matches[index].key; place.button = 0 }
    fun move(key: Key) {
        when (zone) {
            MatchesZone.TABS -> when (key) {
                Key.DirectionLeft -> turn(false)
                Key.DirectionRight -> turn(true)
                Key.DirectionDown -> place.zone = MatchesZone.LIST
            }
            MatchesZone.LIST -> if (dates) {
                when (key) {
                    Key.DirectionUp -> if (cup < 2) place.zone = MatchesZone.TABS else place.cup = cup - 2
                    Key.DirectionDown -> if (cup / 2 < cups.lastIndex / 2) place.cup = (cup + 2).coerceAtMost(cups.lastIndex)
                    Key.DirectionLeft -> if (cup % 2 == 1) place.cup = cup - 1
                    Key.DirectionRight -> if (cup % 2 == 0 && cup < cups.lastIndex) place.cup = cup + 1
                }
            } else {
                when (key) {
                    Key.DirectionUp -> if (at > 0) choose(at - 1) else if (only == null) place.zone = MatchesZone.TABS
                    Key.DirectionDown -> if (at < matches.lastIndex) choose(at + 1)
                    Key.DirectionRight -> if (buttons > 0) { place.button = 0; place.zone = MatchesZone.CARD }
                }
            }
            MatchesZone.CARD -> when (key) {
                Key.DirectionRight, Key.DirectionDown -> place.button = (button + 1).coerceAtMost(buttons - 1)
                Key.DirectionUp -> place.button = (button - 1).coerceAtLeast(0)
                Key.DirectionLeft -> if (button == 0 || button == found?.size) place.zone = MatchesZone.LIST else place.button = button - 1
            }
        }
    }
    fun pressButton(i: Int) {
        val channel = found?.getOrNull(i)
        if (channel != null) actions.watch(channel.channel) else if (match != null && canRemind) actions.remind(match, title)
    }
    fun open(index: Int) { place.cup = index; place.only = cups[index]; place.match = null; place.zone = MatchesZone.LIST }
    fun press() {
        when {
            zone == MatchesZone.TABS -> place.zone = MatchesZone.LIST
            zone == MatchesZone.CARD -> pressButton(button)
            dates -> cups.getOrNull(cup)?.let { open(cup) }
            match == null -> Unit
            canRemind -> actions.remind(match, title)
            else -> found?.firstOrNull()?.let { actions.watch(it.channel) }
        }
    }
    BackHandler { if (!place.back()) actions.leave() }

    val keys = rememberPageKeys()
    val next = stringResource(R.string.soso_matches_next)
    val cupsName = stringResource(R.string.soso_matches_cups)
    val remindName = stringResource(if (match?.key in reminded) R.string.soso_matches_reminded else R.string.soso_matches_remind)
    val said = when {
        zone == MatchesZone.TABS -> if (place.cups) cupsName else next
        zone == MatchesZone.CARD -> found?.getOrNull(button)?.name ?: remindName
        dates -> cups.getOrNull(cup)?.let { stringResource(it.title) }
        else -> match?.let { "$title, ${clockText(it.startMs)}" }
    }
    SosoScreen(
        title = listOfNotNull(stringResource(R.string.soso_home_matches), only?.let { stringResource(it.title) }).joinToString("  ›  "),
        profile = profileName, hintAtStart = true,
        hint = when {
            zone == MatchesZone.TABS -> stringResource(R.string.soso_matches_hint_tabs)
            dates -> stringResource(R.string.soso_matches_hint_cups)
            zone == MatchesZone.CARD -> stringResource(R.string.soso_matches_hint_card)
            match == null -> ""
            canRemind -> stringResource(if (match.key in reminded) R.string.soso_matches_hint_forget else R.string.soso_matches_hint_list) + if (found.isNullOrEmpty()) "" else "  ·  " + stringResource(R.string.soso_matches_hint_channels)
            else -> stringResource(R.string.soso_matches_hint_live)
        },
        modifier = modifier.pageKeys(keys, said.orEmpty(), ::move, ::press),
    ) {
        val top = if (only == null) 12.9 else 8.2
        if (only == null) {
            Row(Modifier.offset(x = u(4), y = u(7.6)), horizontalArrangement = Arrangement.spacedBy(u(1))) {
                // Gold where the remote is, lighter for the page on screen.
                PillButton(next, zone == MatchesZone.TABS && !place.cups, on = !place.cups) { turn(false) }
                PillButton(cupsName, zone == MatchesZone.TABS && place.cups, on = place.cups) { turn(true) }
            }
        }
        Column(Modifier.offset(x = u(4), y = u(top)).width(u(59.6)).height(u(53.2 - top))) {
            when {
                dates && cups.isNotEmpty() -> Cups(cups, cup, zone == MatchesZone.LIST, state, later, today) { open(it) }
                matches.isNotEmpty() -> {
                    if (matches.first().day() > today) NothingToday(matches.first(), today)
                    Matches(matches, at, zone, today, reminded, one = only != null, list = only ?: "all") { place.zone = MatchesZone.LIST; choose(it) }
                }
                !state.loading && state.followed.isEmpty() -> Notice(stringResource(R.string.soso_matches_none_followed), Modifier.padding(top = u(2)))
                state.loading || (only != null && only !in later && !state.failed) -> LineShadows(Modifier.fillMaxWidth())
                state.failed -> Notice(stringResource(R.string.soso_matches_failed), Modifier.padding(top = u(2)))
                else -> Notice(stringResource(if (only == null) R.string.soso_matches_none else R.string.soso_matches_none_cup), Modifier.padding(top = u(2)))
            }
        }
        val side = Modifier.offset(x = u(65.6), y = u(top)).width(u(30.4)).height(u(51.6 - top)).clip(RoundedCornerShape(u(1.2))).background(SosoColors.Panel)
        if (dates) {
            cups.getOrNull(cup)?.let { Month(matchesOf(it, state, later), today, side) }
        } else if (match != null) {
            About(match, title, now, found, if (zone == MatchesZone.CARD) button else -1, remindName.takeIf { canRemind }, match.key in reminded, { pressButton(it) }, side)
        }
    }
}

private const val MOST = 200

private fun matchesOf(cup: Competition, state: MatchesState, later: Map<Competition, List<Match>>) = state.matches.filter { it.feed == cup.key }.ifEmpty { later[cup].orEmpty() }

/** "Lens – Lille", or the name of the event when it does not set two sides against each other. */
@Composable
fun titleOf(match: Match): String {
    val home = match.home
    val away = match.away
    return if (home != null && away != null) nameOf(match, home) + " – " + nameOf(match, away) else listOfNotNull(match.title, sessionOf(match)).joinToString(", ")
}

private fun nameOf(match: Match, side: Competitor): String = if (Competition.of(match.feed)?.national == true) countryName(side.team.name) else side.team.shortName

/** The part of a race weekend. */
@Composable
private fun sessionOf(match: Match): String? = when (RaceSession.of(match.subtitle)) {
    RaceSession.PRACTICE_1, RaceSession.PRACTICE_2, RaceSession.PRACTICE_3 -> stringResource(R.string.soso_race_practice)
    RaceSession.SPRINT_QUALIFYING, RaceSession.QUALIFYING -> stringResource(R.string.soso_race_qualifying)
    RaceSession.SPRINT -> stringResource(R.string.soso_race_sprint)
    RaceSession.RACE -> stringResource(R.string.soso_race_race)
    null -> null
}

@Composable
private fun cupOf(match: Match): String = Competition.of(match.feed)?.let { stringResource(it.title) } ?: match.leagueName

/** "Aujourd'hui, vendredi 1er janvier". */
@Composable
private fun dayName(day: LocalDate, today: LocalDate): String = when (day) {
    today -> stringResource(R.string.soso_matches_today, longDay(day))
    today.plusDays(1) -> stringResource(R.string.soso_matches_tomorrow, longDay(day))
    else -> longDay(day).replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

@Composable
private fun NothingToday(first: Match, today: LocalDate) {
    Row(
        Modifier.padding(bottom = u(0.6)).fillMaxWidth().height(u(4.2)).background(SosoColors.Panel, RoundedCornerShape(u(0.8))).padding(horizontal = u(1.4)),
        horizontalArrangement = Arrangement.spacedBy(u(1.2)), verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.soso_face_matches), null, Modifier.size(u(2.6)))
        Line(stringResource(R.string.soso_matches_nothing_today), 1.6, Modifier.weight(1f), 500)
        val day = first.day()
        val time = clockText(first.startMs)
        Line(
            if (day == today.plusDays(1)) stringResource(R.string.soso_matches_next_tomorrow, time) else stringResource(R.string.soso_matches_next_day, longDay(day), time),
            1.35, color = SosoColors.Soft,
        )
    }
}

@Composable
private fun Matches(matches: List<Match>, at: Int, zone: MatchesZone, today: LocalDate, reminded: Set<String>, one: Boolean, list: Any, onPick: (Int) -> Unit) {
    val state = remember(list) { LazyListState((at - 2).coerceAtLeast(0)) }
    LaunchedEffect(at, state, matches) {
        // A list that grows from the top keeps the lines it showed: wait for it to be laid out, then go back to the chosen one.
        withFrameNanos { }
        withFrameNanos { }
        if (at == 0) state.scrollToItem(0) else state.follow(at)
    }
    LazyColumn(Modifier.fillMaxSize(), state, userScrollEnabled = false, verticalArrangement = Arrangement.spacedBy(u(0.6))) {
        itemsIndexed(matches, key = { _, m -> m.key }) { i, match ->
            val day = match.day()
            Column {
                if (i == 0 || matches[i - 1].day() != day) Line(dayName(day, today), 1.5, Modifier.padding(start = u(0.8), top = u(0.9), bottom = u(0.5)), 600, SosoColors.Gold)
                MatchLine(match, zone == MatchesZone.LIST && i == at, zone == MatchesZone.CARD && i == at, match.key in reminded, one) { onPick(i) }
            }
        }
    }
}

/** [open] is the one whose channels are being chosen: the remote is no longer on it. */
@Composable
private fun MatchLine(match: Match, chosen: Boolean, open: Boolean, reminded: Boolean, one: Boolean, onTap: () -> Unit) {
    val shape = RoundedCornerShape(u(0.8))
    Row(
        Modifier.fillMaxWidth().height(u(4.8)).clip(shape).background(if (chosen) SosoColors.Wine else if (open) SosoColors.Chip else SosoColors.Panel).chosenFrame(chosen, shape, 0.25).tap(onTap).padding(horizontal = u(1.4)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (match.isLive) Line(liveClock(match), 1.5, Modifier.width(u(7)), 700, SosoColors.Gold) else Line(clockText(match.startMs), 1.6, Modifier.width(u(7)), 600)
        val home = match.home
        val away = match.away
        if (home != null && away != null) {
            Row(Modifier.weight(1f), Arrangement.spacedBy(u(0.8), Alignment.End), Alignment.CenterVertically) {
                Line(nameOf(match, home), 1.6, Modifier.weight(1f), 500, align = TextAlign.End)
                Badge(home)
            }
            val score = if (match.isLive && home.score != null && away.score != null) "${home.score?.text} – ${away.score?.text}" else "–"
            Line(score, 1.6, Modifier.width(u(if (match.isLive) 7 else 4)), 700, if (match.isLive) SosoColors.Gold else SosoColors.Faint, TextAlign.Center)
            Row(Modifier.weight(1f), Arrangement.spacedBy(u(0.8)), Alignment.CenterVertically) {
                Badge(away)
                Line(nameOf(match, away), 1.6, Modifier.weight(1f), 500)
            }
        } else {
            Line(titleOf(match), 1.6, Modifier.weight(1f), 500)
        }
        Box(Modifier.width(u(2.3)), contentAlignment = Alignment.CenterEnd) { if (reminded) SosoIconView(SosoIcon.BELL, u(1.7), color = SosoColors.Gold) }
        if (!one) Line(cupOf(match), 1.25, Modifier.padding(start = u(0.6)).width(u(13.6)), 500, SosoColors.Soft, TextAlign.End)
    }
}

@Composable
private fun liveClock(match: Match): String = when {
    match.clock?.halfTime == true -> stringResource(R.string.soso_matches_half_time)
    else -> match.clock?.display?.takeIf { it.isNotBlank() && it.length <= 8 } ?: stringResource(R.string.soso_matches_live)
}

/** The badge of a side, or the start of its name while there is none. */
@Composable
private fun Badge(side: Competitor, size: Double = 2.9) {
    val team = side.team
    Box(Modifier.size(u(size)).clip(CircleShape).background(SosoColors.Chip), contentAlignment = Alignment.Center) {
        Line(team.abbreviation.ifBlank { team.name }.take(3).uppercase(Locale.ROOT), size * 0.32, weight = 700)
        // The badges are drawn for a light page.
        team.logoUrl?.let { AsyncImage(it, null, Modifier.fillMaxSize().background(BADGE).padding(u(size * 0.13)), contentScale = ContentScale.Fit) }
    }
}

private val BADGE = Color(0xFFEFF1F5)

/** The chosen match: when, on which channels, and the reminder. [button] is the one the remote is on, or below 0. */
@Composable
private fun About(match: Match, title: String, now: Long, channels: List<MatchChannel>?, button: Int, remind: String?, reminded: Boolean, onButton: (Int) -> Unit, modifier: Modifier) {
    Column(modifier) {
        Image(painterResource(R.drawable.soso_scene_stade), null, Modifier.fillMaxWidth().height(u(9)), contentScale = ContentScale.Crop)
        Column(Modifier.padding(horizontal = u(1.8), vertical = u(1.4))) {
            Line(title, 2.1, weight = 600)
            Line(cupOf(match) + "  ·  " + if (match.isLive) stringResource(R.string.soso_matches_on_now) else until(match.startMs - now), 1.4, Modifier.padding(top = u(0.3)), color = SosoColors.Soft)
            val said = when {
                channels == null -> R.string.soso_matches_channels_looking
                channels.isEmpty() -> R.string.soso_matches_channels_none
                channels.first().sure -> R.string.soso_matches_channels
                else -> R.string.soso_matches_channels_maybe
            }
            Text(stringResource(said), Modifier.padding(top = u(1.5)), SosoColors.Soft, style = sosoText(1.4, 500, 1.4))
            if (!channels.isNullOrEmpty()) {
                val mixed = channels.any { it.sure } && channels.any { !it.sure }
                Column(Modifier.padding(top = u(0.8)), verticalArrangement = Arrangement.spacedBy(u(0.5))) {
                    channels.forEachIndexed { i, c -> ChannelLine(c, i == button, unsure = mixed && !c.sure) { onButton(i) } }
                }
            }
            remind?.let {
                val last = channels?.size ?: 0
                PillButton(it, button == last, Modifier.padding(top = u(1.5)), on = reminded, size = 1.45, icon = SosoIcon.BELL) { onButton(last) }
            }
        }
    }
}

/** A channel and the language it speaks. */
@Composable
private fun ChannelLine(channel: MatchChannel, chosen: Boolean, unsure: Boolean, onTap: () -> Unit) {
    val ink = if (chosen) SosoColors.Ground else Color.White
    Row(
        Modifier.fillMaxWidth().height(u(3.3)).clip(RoundedCornerShape(u(0.8))).background(if (chosen) SosoColors.Gold else SosoColors.Chip).tap(onTap).padding(horizontal = u(1.1)),
        horizontalArrangement = Arrangement.spacedBy(u(1)), verticalAlignment = Alignment.CenterVertically,
    ) {
        Line(channel.name, 1.35, Modifier.weight(1f), 600, ink)
        val language = languageName(channel.language)
        val said = if (unsure) stringResource(R.string.soso_matches_perhaps, language.orEmpty()) else language
        said?.let { Line(it, 1.15, weight = 500, color = if (chosen) SosoColors.Ground else SosoColors.Soft) }
    }
}

/** "dans 1 jour et 11 h". */
@Composable
private fun until(ms: Long): String {
    val minutes = (ms / 60_000).coerceAtLeast(1).toInt()
    val hours = minutes / 60
    val days = hours / 24
    return when {
        days >= 2 -> pluralStringResource(R.plurals.soso_matches_in_days, days, days)
        days == 1 && hours % 24 == 0 -> pluralStringResource(R.plurals.soso_matches_in_days, 1, 1)
        days == 1 -> stringResource(R.string.soso_matches_in_day_hours, hours % 24)
        hours > 0 -> stringResource(R.string.soso_matches_in_hours, hours, minutes % 60)
        else -> stringResource(R.string.soso_matches_in_minutes, minutes)
    }
}

@Composable
private fun Cups(cups: List<Competition>, at: Int, active: Boolean, state: MatchesState, later: Map<Competition, List<Match>>, today: LocalDate, onPick: (Int) -> Unit) {
    val rows = cups.chunked(2)
    val list = remember { LazyListState((at / 2 - 1).coerceAtLeast(0)) }
    LaunchedEffect(at) {
        val shown = list.layoutInfo.visibleItemsInfo
        val row = at / 2
        // The last row in sight may be cut.
        if (shown.isEmpty() || row <= shown.first().index) list.scrollToItem((row - 1).coerceAtLeast(0)) else if (row >= shown.last().index) list.scrollToItem((row - 2).coerceAtLeast(0))
    }
    LazyColumn(Modifier.fillMaxSize(), list, userScrollEnabled = false, verticalArrangement = Arrangement.spacedBy(u(1.2))) {
        itemsIndexed(rows) { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(u(1.2))) {
                row.forEachIndexed { c, cup ->
                    val index = r * 2 + c
                    CupCard(cup, active && index == at, matchesOf(cup, state, later), today, searching = state.loading || (cup !in later && !state.failed)) { onPick(index) }
                }
            }
        }
    }
}

@Composable
private fun CupCard(cup: Competition, chosen: Boolean, matches: List<Match>, today: LocalDate, searching: Boolean, onTap: () -> Unit) {
    val shape = RoundedCornerShape(u(1.1))
    val next = remember(matches) { nextDates(matches) }
    Column(
        Modifier.width(u(29.2)).height(u(11.2)).clip(shape).background(if (chosen) SosoColors.Wine else SosoColors.Panel).chosenFrame(chosen, shape, 0.3).tap(onTap).padding(horizontal = u(1.5)),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(u(1)), verticalAlignment = Alignment.CenterVertically) {
            CupMark(cup, 2.9)
            Line(stringResource(cup.title), 1.8, weight = 600)
        }
        val count = next?.let { pluralStringResource(R.plurals.soso_matches_count, it.matches, it.matches) }.orEmpty()
        val (date, text) = when {
            next != null -> when (distance(next.first, today)) {
                Distance.TODAY -> stringResource(R.string.soso_matches_at_today)
                Distance.TOMORROW -> stringResource(R.string.soso_matches_at_tomorrow)
                Distance.THIS_WEEK -> stringResource(R.string.soso_matches_at_this_week)
                Distance.NEXT_WEEK -> stringResource(R.string.soso_matches_at_next_week)
                Distance.DAYS -> ChronoUnit.DAYS.between(today, next.first).toInt().let { pluralStringResource(R.plurals.soso_matches_at_days, it, it) }
                Distance.FAR -> null
            }.let { words -> if (words == null) stringResource(R.string.soso_matches_from, shortDay(next.first)) to count else span(next.first, next.last) to "$words  ·  $count" }
            searching -> stringResource(R.string.soso_matches_looking) to stringResource(R.string.soso_matches_looking_text)
            else -> stringResource(R.string.soso_matches_no_date) to stringResource(R.string.soso_matches_no_date_text)
        }
        Line(date, 1.6, Modifier.padding(top = u(0.8)), 600, SosoColors.Gold)
        Line(text, 1.25, Modifier.padding(top = u(0.1)), color = SosoColors.Soft)
    }
}

/** The flag of a competition, or a cup on its color. */
@Composable
internal fun CupMark(cup: Competition, size: Double) {
    if (cup.flag != null) Image(painterResource(cup.flag), null, Modifier.size(u(size)).clip(CircleShape), contentScale = ContentScale.Crop)
    else Box(Modifier.size(u(size)).background(cup.color, CircleShape), contentAlignment = Alignment.Center) { SosoIconView(SosoIcon.CUP, u(size * 0.62)) }
}

/** The month of the next match, with the days that have one. */
@Composable
private fun Month(matches: List<Match>, today: LocalDate, modifier: Modifier) {
    val first = matches.firstOrNull()?.day() ?: today
    val played = remember(matches) { matches.mapTo(HashSet()) { it.day() } }
    Column(modifier.padding(horizontal = u(1.8), vertical = u(1.6))) {
        Line(monthName(first) + " " + first.year, 1.9, weight = 600)
        Line(stringResource(if (matches.isEmpty()) R.string.soso_matches_month_none else R.string.soso_matches_month), 1.35, color = SosoColors.Soft)
        Row(Modifier.padding(top = u(1.4))) {
            stringResource(R.string.soso_matches_days).forEach { Line(it.toString(), 1.15, Modifier.weight(1f), 500, SosoColors.Faint, TextAlign.Center) }
        }
        weeks(first).forEach { week ->
            Row(Modifier.padding(top = u(0.5))) {
                week.forEach { day ->
                    Box(Modifier.weight(1f).height(u(3.1)), contentAlignment = Alignment.Center) {
                        if (day == null) return@Box
                        val on = day in played
                        Box(
                            Modifier.size(u(3.1)).then(if (on) Modifier.background(SosoColors.Gold, CircleShape) else Modifier).then(if (day == today) Modifier.border(u(0.2), Color.White, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) { Line(day.dayOfMonth.toString(), 1.35, weight = if (on) 700 else 500, color = if (on) SosoColors.Ground else Color.White) }
                    }
                }
            }
        }
    }
}
