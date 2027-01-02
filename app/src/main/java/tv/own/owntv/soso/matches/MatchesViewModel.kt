package tv.own.owntv.soso.matches

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.ReminderEntity
import tv.own.owntv.core.reminder.ReminderManager
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sports.CalendarStatus
import tv.own.owntv.core.sports.Demand
import tv.own.owntv.core.sports.SportsCalendar
import tv.own.owntv.core.sports.SportsRepository
import tv.own.owntv.core.sports.WatchOption
import tv.own.owntv.core.sports.WatchReader
import tv.own.owntv.core.sports.WatchTier
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.sort.CategorySorter
import tv.own.owntv.soso.sort.ChannelSorter

/** The competitions of a profile. The first time, those most people follow. */
class FollowedCompetitions(private val settings: SettingsRepository, private val soso: SosoSettings) {

    @OptIn(ExperimentalCoroutinesApi::class)
    val all: Flow<List<Competition>> = settings.activeProfileId.flatMapLatest { id ->
        if (id < 0) return@flatMapLatest flowOf(emptyList())
        flow {
            if (soso.firstMatches(id)) settings.updateSportsConfig(id) { it.copy(leagues = Competition.Usual.map(Competition::key), allSports = false) }
            settings.sportsConfig(id).collect { emit(it.leagues) }
        }.map { keys -> Competition.entries.filter { it.key in keys } }
    }.distinctUntilChanged()

    val lead: Flow<Int> = settings.activeSportsConfig.map { it.reminderLeadMinutes }.distinctUntilChanged()

    suspend fun toggle(competition: Competition) = settings.updateSportsConfig(settings.activeProfileId.first()) { c ->
        c.copy(leagues = if (competition.key in c.leagues) c.leagues - competition.key else c.leagues + competition.key)
    }

    suspend fun setLead(minutes: Int) = settings.updateSportsConfig(settings.activeProfileId.first()) { it.copy(reminderLeadMinutes = minutes) }
}

/** [matches] are on or to come, soonest first. */
data class MatchesState(val followed: List<Competition> = emptyList(), val matches: List<Match> = emptyList(), val loading: Boolean = true, val failed: Boolean = false)

/** A channel for a match, in its best version. [sure] when the guide or the name of the channel says so. */
class MatchChannel(val name: String, val channel: ChannelEntity, val sure: Boolean, val language: String?)

/** Where a match can be watched, the surest first. */
class MatchChannels(private val reader: WatchReader, private val categories: CategoryDao) {
    suspend fun of(match: Match): List<MatchChannel> {
        val options = reader.watchFor(listOf(match))[match.key].orEmpty()
        val (likely, sure) = options.partition { it.tier == WatchTier.LIKELY }
        val order = (listOf(Locale.getDefault().language) + USUAL).distinct()
        val known = HashMap<Long, Set<String>>()
        suspend fun read(options: List<WatchOption>, sure: Boolean): List<MatchChannel> {
            val spoken = options.associate { it.channel.id to languagesOf(it.channel, known) }
            val sorted = options.map { it.channel }.sortedBy { rankOf(spoken[it.id].orEmpty(), order) }
            return ChannelSorter.group(sorted) { it.name }.map { group ->
                val channel = group.versions.first().item
                val languages = spoken[channel.id].orEmpty()
                MatchChannel(group.title, channel, sure, order.firstOrNull { it in languages } ?: languages.firstOrNull())
            }
        }
        val announced = read(sure, true).take(MOST)
        // The guide only names it in another language: the channels that usually show it come after.
        val more = if (announced.any { it.language == order.first() }) emptyList() else read(likely, false).filter { announced.isEmpty() || it.language == order.first() }
        return if (announced.isEmpty()) more.take(MOST) else announced.take(MOST - more.size.coerceAtMost(MORE)) + more.take(MORE)
    }

    /** What the name of the channel says, or else that of its category. */
    private suspend fun languagesOf(channel: ChannelEntity, known: HashMap<Long, Set<String>>): Set<String> =
        ChannelSorter.parse(channel.name)?.languages.orEmpty().ifEmpty {
            val id = channel.categoryId ?: return emptySet()
            known.getOrPut(id) { categories.getById(id)?.let { CategorySorter.live(it.name).languages }.orEmpty() }
        }

    private companion object {
        const val MOST = 4
        const val MORE = 2
        val USUAL = listOf("fr", "ar", "en")
    }
}

/** The place of a channel among those of a match: the languages one understands best come first. */
internal fun rankOf(languages: Set<String>, order: List<String>): Int = order.indexOfFirst { it in languages }.let { if (it >= 0) it else order.size }

@OptIn(ExperimentalCoroutinesApi::class)
class MatchesViewModel(
    private val settings: SettingsRepository,
    followed: FollowedCompetitions,
    private val calendar: SportsCalendar,
    private val sports: SportsRepository,
    private val finder: MatchChannels,
    private val reminders: ReminderManager,
) : ViewModel() {

    val state: StateFlow<MatchesState> = followed.all.flatMapLatest { all ->
        if (all.isEmpty()) return@flatMapLatest flowOf(MatchesState(loading = false))
        val keys = all.mapTo(LinkedHashSet()) { it.key }
        val month = YearMonth.now()
        // The live scores come with the board: it is asked for, and the calendar lays it over its own days.
        combine(calendar.month(keys, month), calendar.month(keys, month.plusMonths(1)), sports.observe(Demand.Calendar)) { a, b, _ ->
            val matches = toCome(a.days.values.flatten() + b.days.values.flatten(), System.currentTimeMillis())
            MatchesState(
                all, matches,
                loading = a.status == CalendarStatus.Loading || b.status == CalendarStatus.Loading,
                failed = a.status == CalendarStatus.Failed || b.status == CalendarStatus.Failed,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MatchesState())

    private val _later = MutableStateFlow<Map<Competition, List<Match>>>(emptyMap())

    /** The first matches of the competitions that have none soon. A competition is missing while it is looked for. */
    val later: StateFlow<Map<Competition, List<Match>>> = _later.asStateFlow()
    private var looking: Job? = null

    /** Looks month after month for the competitions that have nothing in the next two. */
    fun lookLater() {
        if (looking?.isActive == true) return
        looking = viewModelScope.launch {
            val now = state.first { !it.loading }
            if (now.failed) return@launch
            val with = now.matches.mapTo(HashSet()) { it.feed }
            for (competition in now.followed.filter { it.key !in with && it !in _later.value }) {
                var found = emptyList<Match>()
                for (ahead in 2L..MONTHS_AHEAD) {
                    val page = withTimeoutOrNull(20_000) { calendar.month(setOf(competition.key), YearMonth.now().plusMonths(ahead)).first { it.status != CalendarStatus.Loading } } ?: break
                    found = toCome(page.days.values.flatten(), System.currentTimeMillis())
                    if (found.isNotEmpty() || page.status == CalendarStatus.Failed) break
                }
                _later.update { it + (competition to found) }
            }
        }
    }

    private val _channels = MutableStateFlow<Map<String, List<MatchChannel>>>(emptyMap())

    /** The channels found for each match already looked at. */
    val channels: StateFlow<Map<String, List<MatchChannel>>> = _channels.asStateFlow()
    private val foundAt = HashMap<String, Long>()
    private var finding: Job? = null

    fun find(match: Match) {
        finding?.cancel()
        // Asked again after a while: the guide may have been read since.
        if (match.key in _channels.value && SystemClock.elapsedRealtime() - (foundAt[match.key] ?: 0) < FRESH_MS) return
        finding = viewModelScope.launch {
            // Not for each match one goes past.
            delay(300)
            val found = finder.of(match)
            foundAt[match.key] = SystemClock.elapsedRealtime()
            _channels.update { it + (match.key to found) }
        }
    }

    /** The reminders set, by match. */
    val reminded: StateFlow<Map<String, ReminderEntity>> = settings.activeProfileId.flatMapLatest { id -> if (id < 0) flowOf(emptyList()) else reminders.observe(id) }
        .map { list -> list.mapNotNull { r -> r.epgChannelId?.let { it to r } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val lead = followed.lead.stateIn(viewModelScope, SharingStarted.Eagerly, 10)

    /** Sets a reminder, or takes it away. [title] is what it will say. */
    fun toggleReminder(match: Match, title: String) {
        viewModelScope.launch {
            val set = reminded.value[match.key]
            if (set != null) reminders.dismiss(set.id) else reminders.add(
                settings.activeProfileId.first(),
                // No channel yet: it is looked for again when the time comes. Below 0, and one for each match.
                channelId = -1L - (match.key.hashCode().toLong() and 0x7fffffff), channelName = "",
                epgChannelId = match.key, title = title, startMs = match.startMs, stopMs = match.startMs + LENGTH_MS, leadMinutes = lead.value,
            )
        }
    }

    private companion object {
        const val MONTHS_AHEAD = 8L
        const val LENGTH_MS = 120 * 60_000L
        const val FRESH_MS = 5 * 60_000L
    }
}

/** What has to be said when a match someone asked about is near, whatever page is open. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReminderViewModel(settings: SettingsRepository, private val reminders: ReminderManager, private val calendar: SportsCalendar, private val finder: MatchChannels) : ViewModel() {

    private val clock = flow { while (true) { emit(System.currentTimeMillis()); delay(10_000) } }

    val due: StateFlow<ReminderEntity?> = settings.activeProfileId.flatMapLatest { id -> if (id < 0) flowOf(emptyList()) else reminders.observe(id) }
        .flatMapLatest { set -> if (set.isEmpty()) flowOf(null) else clock.map { now -> set.firstOrNull { it.epgChannelId != null && now in it.remindAtMs until it.stopMs } } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun dismiss(reminder: ReminderEntity) { viewModelScope.launch { reminders.dismiss(reminder.id) } }

    /** The best channel for the match, null when none is known. */
    suspend fun channel(reminder: ReminderEntity): MatchChannel? = withTimeoutOrNull(8_000) {
        val key = reminder.epgChannelId ?: return@withTimeoutOrNull null
        val month = YearMonth.from(Instant.ofEpochMilli(reminder.startMs).atZone(ZoneId.systemDefault()))
        val match = calendar.month(setOf(key.substringBefore('#')), month).map { page -> page.days.values.flatten().firstOrNull { it.key == key } to (page.status == CalendarStatus.Loading) }
            .first { (match, loading) -> match != null || !loading }.first
        match?.let { finder.of(it).firstOrNull() }
    }
}
