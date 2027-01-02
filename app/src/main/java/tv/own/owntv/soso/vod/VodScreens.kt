package tv.own.owntv.soso.vod

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONException
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesPart
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.soso.matches.longDay
import tv.own.owntv.soso.matches.shortDay
import tv.own.owntv.soso.player.languageName
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.sort.VodVersion
import tv.own.owntv.soso.sort.episodeTitle
import tv.own.owntv.soso.sort.titleKey
import tv.own.owntv.soso.sort.upTo
import tv.own.owntv.soso.subtitles.EpisodeSubtitles
import tv.own.owntv.soso.subtitles.SpokenEpisode
import tv.own.owntv.soso.subtitles.orderName
import tv.own.owntv.soso.ui.clockLength

/** Less than this and the film starts again from the beginning. */
private const val WORTH_RESUMING_MS = 10_000L

/** How long an episode is new for. */
private const val NEW_DAYS = 10L

private object Buttons {
    const val PLAY = 0
    const val RESTART = 1
    const val MINE = 3
    const val VERSION = 4
    const val SUBTITLES = 5
}

/** The lists of one side, with what they are made of. [toggle] adds a title to those kept, or takes it away. */
@OptIn(FlowPreview::class)
@Composable
private fun SideList(
    side: VodViewModel.Side, @StringRes title: Int, @DrawableRes face: Int, @StringRes waiting: Int, profileName: String, favorites: Set<Long>,
    play: (VodGroup) -> Unit, toggle: suspend (Long) -> Unit, onLeave: () -> Unit, modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val state by side.state.collectAsStateWithLifecycle()
    val resume by side.resume.collectAsStateWithLifecycle()
    val started by side.started.collectAsStateWithLifecycle()
    val without by side.choices.without.collectAsStateWithLifecycle()
    val byName by side.choices.byName.collectAsStateWithLifecycle()
    val joining by side.joining.collectAsStateWithLifecycle()
    val kept = rememberUpdatedState(favorites)
    val mine by remember(side) { side.titlesOf(snapshotFlow { kept.value.sortedDescending() }) }.collectAsStateWithLifecycle(emptyList())
    // A letter typed during the search starts it again.
    val found by remember(side) { side.search(side.place.search.query.debounce { if (it.isEmpty()) 0L else 200L }) }.collectAsStateWithLifecycle(null)
    VodList(
        profileName, VodLists(title, face, waiting, state, mine, started, resume, found, without, byName, joining?.group?.title), side.place,
        VodListActions(
            open = { group -> if (joining != null) side.endJoining(group) else side.open(group) }, play = play,
            isMine = { group -> group.all.any { it.id in favorites } },
            toggleMine = { group ->
                val marked = group.all.filter { it.id in favorites }.ifEmpty { listOf(group.versions.first()) }
                scope.launch { marked.forEach { toggle(it.id) } }
            },
            forget = side::forget, origin = side.choices::choose, leave = onLeave, stopJoining = { side.endJoining(null) },
        ),
        modifier,
    )
}

@Composable
fun FilmsScreen(
    profileName: String,
    onFullscreen: () -> Unit,
    onResume: (Long, Long) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    vm: VodViewModel = koinViewModel(),
    movieVm: MovieViewModel = koinViewModel(),
    onTitleClosed: (() -> Unit)? = null,
) {
    val side = vm.movies
    val opened by side.opened.collectAsStateWithLifecycle()
    val favorites by movieVm.favoriteIds.collectAsStateWithLifecycle()
    val watched by movieVm.movieProgress.collectAsStateWithLifecycle()
    val resume by side.resume.collectAsStateWithLifecycle()

    val page = opened
    if (page == null) {
        SideList(
            side, R.string.soso_home_movies, R.drawable.soso_face_films, R.string.soso_wait_films, profileName, favorites,
            play = { group -> resume.firstOrNull { w -> group.all.any { it.id == w.id } }?.let { onResume(it.id, it.positionMs) } },
            toggle = { id -> vm.movie(id)?.let(movieVm::toggleFavorite) },
            onLeave, modifier,
        )
        return
    }

    val quality by vm.quality.collectAsStateWithLifecycle()
    val group = remember(page, quality) { page.group.upTo(quality) }
    val versions by vm.versions.collectAsStateWithLifecycle()
    val picked = group.pick(versions, resume)
    var read by remember(picked.id) { mutableStateOf<MovieEntity?>(null) }
    LaunchedEffect(picked.id) {
        // The clean title is the one the player shows, and the one the details are looked for by.
        read = vm.movie(picked.id)?.let { it.copy(name = group.title, year = it.year ?: group.year) }
        read?.let(movieVm::onOpened)
    }
    val selected by movieVm.selectedMovie.collectAsStateWithLifecycle()
    // The provider's own details arrive in a second copy of the film.
    val film = selected?.takeIf { it.id == picked.id } ?: read
    val saved = watched[picked.id]
    val resumeAt = saved?.takeIf { it.positionMs >= WORTH_RESUMING_MS && !movieVm.isMovieCompleted(it) }?.positionMs ?: 0

    fun play(from: Long) {
        val it = film ?: return
        movieVm.play(it, from)
        onFullscreen()
    }

    val isMine = group.all.any { it.id in favorites }
    val buttons = buildList {
        if (resumeAt > 0) {
            add(PageButton(Buttons.PLAY, stringResource(R.string.soso_vod_resume, clockLength(resumeAt))) { play(resumeAt) })
            add(PageButton(Buttons.RESTART, stringResource(R.string.soso_vod_restart)) { play(0) })
        } else {
            add(PageButton(Buttons.PLAY, stringResource(R.string.soso_vod_play_film)) { play(0) })
        }
        add(
            PageButton(Buttons.MINE, stringResource(if (isMine) R.string.soso_vod_in_mine else R.string.soso_vod_add_mine)) {
                film?.let { f ->
                    if (isMine) group.all.filter { it.id in favorites }.forEach { movieVm.toggleFavorite(f.copy(id = it.id)) } else movieVm.toggleFavorite(f)
                }
            },
        )
        versionButton(group, picked, versions, resume, vm::chooseVersion)?.let(::add)
    }
    VodPage(
        PageContent(
            section = stringResource(R.string.soso_home_movies),
            title = group.title,
            facts = facts(group, null, film?.year, film?.durationSecs?.takeIf { it > 0 }?.let { clockLength(it * 1000L) }),
            summary = film?.plot?.ifBlank { null },
            backdrop = film?.backdropUrl?.ifBlank { null },
            poster = group.poster,
            scene = R.drawable.soso_scene_desert,
            buttons = buttons,
            episodes = null,
        ),
        profileName, side.place,
        onBack = { side.close(); onTitleClosed?.invoke() },
        modifier = modifier,
    )
}

@Composable
fun SeriesListScreen(
    profileName: String,
    onFullscreen: () -> Unit,
    onResume: (Long, Long, Long) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    vm: VodViewModel = koinViewModel(),
    seriesVm: SeriesViewModel = koinViewModel(),
    broadcasts: BroadcastDates = koinInject(),
    subtitles: EpisodeSubtitles = koinInject(),
    onTitleClosed: (() -> Unit)? = null,
) {
    val side = vm.series
    val opened by side.opened.collectAsStateWithLifecycle()
    val favorites by seriesVm.favoriteIds.collectAsStateWithLifecycle()
    val resume by side.resume.collectAsStateWithLifecycle()

    val page = opened
    if (page == null) {
        val scope = rememberCoroutineScope()
        SideList(
            side, R.string.soso_home_series, R.drawable.soso_face_series, R.string.soso_wait_series, profileName, favorites,
            play = { group ->
                resume.firstOrNull { w -> group.all.any { it.id == w.id } }?.let { begun -> scope.launch { vm.lastEpisode(begun.id)?.let { onResume(begun.id, it, begun.positionMs) } } }
            },
            toggle = { id -> vm.show(id)?.let(seriesVm::toggleFavorite) },
            onLeave, modifier,
        )
        return
    }

    val quality by vm.quality.collectAsStateWithLifecycle()
    val group = remember(page, quality) { page.group.upTo(quality) }
    val versions by vm.versions.collectAsStateWithLifecycle()
    val picked = group.pick(versions, resume)
    var show by remember(picked.id) { mutableStateOf<SeriesEntity?>(null) }
    LaunchedEffect(picked.id) {
        show = vm.show(picked.id)?.let { it.copy(name = group.title, year = it.year ?: group.year) }
        show?.let { s ->
            seriesVm.openSeries(s, picked.name.part, side.partsOf(page.group).mapNotNull { part -> vm.show(part.id)?.let { SeriesPart(it, part.name.part) } })
        }
    }
    val current by seriesVm.openedSeries.collectAsStateWithLifecycle()
    val allEpisodes by seriesVm.episodes.collectAsStateWithLifecycle()
    val loading by seriesVm.episodesLoading.collectAsStateWithLifecycle()
    val wantedSeason by seriesVm.selectedSeason.collectAsStateWithLifecycle()
    val seen by seriesVm.completedEpisodeIds.collectAsStateWithLifecycle()
    val episodeProgress by seriesVm.episodeProgress.collectAsStateWithLifecycle()
    val nextUp by seriesVm.nextUpEpisodeId.collectAsStateWithLifecycle()
    var others by remember(page) { mutableStateOf(emptyList<VodGroup>()) }
    var dates by remember(page) { mutableStateOf<Broadcast?>(null) }
    // Changed when a listing gathered by hand is let go.
    var gathered by remember(page) { mutableIntStateOf(0) }
    LaunchedEffect(page, gathered) {
        others = side.relatives(page.group)
        dates = broadcasts.of((listOf(page.group) + others).map { it.title }.distinctBy { it.titleKey() }, page.group.year, page.group.languages)
        dates?.let { others = (others + side.relatives(page.group, it.names)).distinctBy { o -> o.key } }
    }
    var choosing by remember(page) { mutableStateOf(false) }
    var choosingSubtitles by remember(page) { mutableStateOf(false) }

    // Until the series is open, the episodes at hand are those of the one before.
    val episodes = if (current?.id == picked.id) allEpisodes else emptyList()
    val outlook = remember(episodes, dates) { Outlook.of(episodes.map { it.seasonNumber to it.episodeNumber }, dates, Instant.now()) }
    val seasons = remember(episodes, outlook) { (episodes.map { it.seasonNumber } + outlook.missing.map { it.season }).distinct().sortedBy { if (it == 0) Int.MAX_VALUE else it } }
    val season = if (wantedSeason in seasons) wantedSeason else EpisodeOrder.openingSeason(seasons)
    val shownEpisodes = remember(episodes, season) { episodes.filter { it.seasonNumber == season }.sortedBy { it.episodeNumber } }
    // The season of what is to be watched next, until another one is chosen.
    LaunchedEffect(current?.id == picked.id && !loading, nextUp) {
        if (current?.id == picked.id && !loading) episodes.firstOrNull { it.id == nextUp }?.let { seriesVm.selectSeason(it.seasonNumber) }
    }

    val fresh = remember(episodes, dates, outlook.sameNumbers) {
        val lately = LocalDate.now().let { it.minusDays(NEW_DAYS)..it }
        val numbers = if (!outlook.sameNumbers) emptySet() else dates?.airings.orEmpty().filter { it.day != null && it.day in lately }.map { it.season to it.number }.toSet()
        episodes.filter { (it.seasonNumber to it.episodeNumber) in numbers }.map { it.id }.toSet()
    }
    val backdrop = show?.backdropUrl?.ifBlank { null }

    fun play(episode: EpisodeEntity) {
        val from = episodeProgress[episode.id]?.positionMs?.takeIf { it >= WORTH_RESUMING_MS && episode.id !in seen } ?: 0
        seriesVm.playEpisode(episode, from)
        onFullscreen()
    }

    val next = episodes.firstOrNull { it.id == nextUp } ?: shownEpisodes.firstOrNull()
    val isMine = group.all.any { it.id in favorites }
    // Every way to watch it: the versions of this title, then the same series under another name.
    val voices = (group.versions.map { Triple(voiceName(it), it, null as VodGroup?) } + others.map { Triple(voiceName(it.versions.first()), it.versions.first(), it) })
        .let { all -> val mine = voiceName(picked); all.filter { it.second.id == picked.id } + all.filter { it.first != mine } }.distinctBy { it.first }
    val order by subtitles.order.collectAsStateWithLifecycle(null)
    val chosenSubtitles by remember(picked.name.title) { subtitles.chosenFor(picked.name.title) }.collectAsStateWithLifecycle(null)
    val hasKey = vm.subtitleKey.collectAsStateWithLifecycle().value.isNotEmpty()
    var online by remember(picked.id) { mutableStateOf<OnlineState>(OnlineState.Unknown) }
    LaunchedEffect(picked.id, next?.id, order, chosenSubtitles, hasKey) {
        val first = next ?: return@LaunchedEffect
        if (order == null) return@LaunchedEffect
        val episode = SpokenEpisode(picked.name.title, first.seasonNumber, first.episodeNumber, picked.name.languages, picked.name.subtitled, picked.name.year ?: show?.year, picked.name.dubbed)
        val wanted = subtitles.wantedFor(episode)
        online = when {
            wanted.isEmpty() -> OnlineState.Needless
            episode.cutAnew -> OnlineState.CutAnew
            !hasKey -> OnlineState.NoKey
            else -> try { OnlineState.Answer(subtitles.look(episode, wanted).firstOrNull()?.language) } catch (_: IOException) { OnlineState.Unknown } catch (_: JSONException) { OnlineState.Unknown }
        }
        // Nothing in a language one reads: the same series with such subtitles in its picture opens in its place, unless this one was begun or asked for.
        val nothing = online == OnlineState.NoKey || (online as? OnlineState.Answer)?.language == null && online is OnlineState.Answer
        if (!nothing || chosenSubtitles != null || picked.name.languages.isEmpty() || page.group.key in vm.askedFor || episodeProgress.isNotEmpty()) return@LaunchedEffect
        snapshotFlow { others }.first { it.isNotEmpty() }
        val readable = order.orEmpty().firstNotNullOfOrNull { language -> others.firstOrNull { o -> o.versions.first().name.let { it.subtitled && language in it.languages } } } ?: return@LaunchedEffect
        vm.askedFor += readable.key
        side.open(readable)
    }
    val buttons = buildList {
        val resumes = next != null && (episodeProgress[next.id]?.positionMs ?: 0) >= WORTH_RESUMING_MS && next.id !in seen
        val playName = if (next == null) stringResource(R.string.soso_vod_play)
            else stringResource(if (resumes) R.string.soso_vod_resume_episode else R.string.soso_vod_play_episode, next.seasonNumber, next.episodeNumber)
        add(PageButton(Buttons.PLAY, playName) { next?.let { seriesVm.selectSeason(it.seasonNumber); play(it) } })
        add(
            PageButton(Buttons.MINE, stringResource(if (isMine) R.string.soso_vod_in_mine else R.string.soso_vod_add_mine)) {
                show?.let { s ->
                    if (isMine) group.all.filter { it.id in favorites }.forEach { seriesVm.toggleFavorite(s.copy(id = it.id)) } else seriesVm.toggleFavorite(s)
                }
            },
        )
        add(
            if (voices.size > 1) PageButton(Buttons.VERSION, stringResource(R.string.soso_vod_others, voices.size - 1)) { choosing = true }
            else PageButton(Buttons.VERSION, stringResource(R.string.soso_vod_join)) { side.startJoining(page) },
        )
        add(PageButton(Buttons.SUBTITLES, stringResource(R.string.soso_player_subtitles)) { choosingSubtitles = true })
    }
    val missing = outlook.missing.filter { it.season == season }
    VodPage(
        PageContent(
            section = stringResource(R.string.soso_home_series),
            title = group.title,
            facts = facts(group, latinName(group.title, dates), show?.year, seasons.count { it > 0 }.takeIf { it > 0 }?.let { seasonCount(it) }),
            summary = show?.plot?.ifBlank { null },
            backdrop = backdrop,
            poster = group.poster,
            scene = R.drawable.soso_scene_lanternes,
            buttons = buttons,
            episodes = shownEpisodes.map { e ->
                val title = episodeTitle(e.name)
                val number = stringResource(R.string.soso_vod_episode, e.episodeNumber)
                val p = episodeProgress[e.id]
                EpisodeCard(
                    id = e.id,
                    title = if (title == null) number else "${e.episodeNumber}. $title",
                    sub = when {
                        e.id in seen -> stringResource(R.string.soso_vod_seen)
                        e.id in fresh -> stringResource(R.string.soso_vod_card_new)
                        e.durationSecs != null && e.durationSecs!! > 0 -> clockLength(e.durationSecs!! * 1000L)
                        title == null -> seasonName(e.seasonNumber)
                        else -> number
                    },
                    picture = e.imageUrl?.ifBlank { null } ?: backdrop,
                    progress = p?.takeIf { it.durationMs > 0 }?.let { it.positionMs.toFloat() / it.durationMs },
                    seen = e.id in seen,
                    fresh = e.id in fresh && e.id !in seen,
                    play = { play(e) },
                )
            } + missing.map { a ->
                EpisodeCard(
                    id = -(a.season * 10_000L + a.number),
                    title = stringResource(R.string.soso_vod_episode, a.number),
                    sub = when {
                        outlook.isOut(a) -> stringResource(R.string.soso_vod_card_missing)
                        a.day != null -> stringResource(R.string.soso_vod_card_coming, shortDay(a.day))
                        else -> stringResource(R.string.soso_vod_card_soon)
                    },
                    picture = null, progress = null, seen = false, play = null,
                )
            },
            seasons = seasons.map { s ->
                val here = episodes.filter { it.seasonNumber == s }
                SeasonTab(
                    s, seasonName(s),
                    when {
                        here.isEmpty() -> outlook.missing.firstOrNull { it.season == s }?.takeIf { !outlook.isOut(it) }?.day?.let { stringResource(R.string.soso_vod_season_from, shortDay(it)) }
                        here.all { it.id in seen } -> stringResource(R.string.soso_vod_season_seen)
                        else -> pluralStringResource(R.plurals.soso_vod_episodes, here.size, here.size)
                    },
                ) { seriesVm.selectSeason(s) }
            },
            season = season,
            status = if (episodes.isEmpty()) emptyList() else statusOf(outlook, dates != null) + listOfNotNull(subtitleStatus(picked, chosenSubtitles, online)),
            credit = stringResource(R.string.soso_vod_dates_from).takeIf { dates != null },
            choice = if (choosingSubtitles) {
                val usual = stringResource(R.string.soso_subtitles_usual, orderName(order.orEmpty()))
                val offered = listOf<Pair<String, String?>>(usual to null) + EpisodeSubtitles.LANGUAGES.map { languageName(it).orEmpty() to it } + (stringResource(R.string.soso_player_subtitles_none) to EpisodeSubtitles.NONE)
                PageChoice(
                    stringResource(R.string.soso_subtitles_of_series),
                    offered.map { (name, choice) -> name to { subtitles.choose(picked.name.title, choice) } },
                    current = offered.indexOfFirst { it.second == chosenSubtitles }, close = { choosingSubtitles = false },
                )
            } else if (!choosing) null else PageChoice(
                stringResource(R.string.soso_vod_others_title),
                voices.map { (name, version, other) -> name to { vm.askedFor += (other ?: group).key; if (other != null) side.open(other) else vm.chooseVersion(group.key, version.id) } } +
                    (stringResource(R.string.soso_vod_join) to { side.startJoining(page) }) +
                    listOfNotNull((stringResource(R.string.soso_vod_separate) to { side.separate(page.group); gathered += 1 }).takeIf { side.isJoined(page.group) }),
                current = 0, close = { choosing = false },
            ),
            nextEpisode = next?.id,
            episodesMessage = stringResource(if (loading || current?.id != picked.id) R.string.soso_vod_episodes_loading else R.string.soso_vod_no_episode),
        ),
        profileName, side.place,
        onBack = { side.close(); seriesVm.closeSeries(); onTitleClosed?.invoke() },
        modifier = modifier,
    )
}

/** What is known of the subtitles online before the episode plays. */
private sealed interface OnlineState {
    data object Unknown : OnlineState

    /** The sound, or the picture, is already in a language that is wanted. */
    data object Needless : OnlineState
    data object NoKey : OnlineState

    /** A dubbed version, whose episodes are not those of the subtitles. */
    data object CutAnew : OnlineState
    data class Answer(val language: String?) : OnlineState
}

@Composable
private fun subtitleStatus(version: VodVersion, chosen: String?, online: OnlineState): StatusLine? {
    val inPicture = version.name.languages.firstOrNull()?.takeIf { version.name.subtitled }?.let { languageName(it) }
    val text = when {
        chosen == EpisodeSubtitles.NONE -> stringResource(R.string.soso_player_subtitles_none)
        online is OnlineState.Answer && online.language != null -> stringResource(R.string.soso_subtitles_status_online, languageName(online.language).orEmpty())
        inPicture != null -> stringResource(R.string.soso_subtitles_status_picture, inPicture)
        online is OnlineState.Answer -> stringResource(R.string.soso_subtitles_status_none)
        online == OnlineState.CutAnew -> stringResource(R.string.soso_subtitles_status_dubbed)
        online == OnlineState.NoKey -> stringResource(R.string.soso_subtitles_status_key)
        else -> return null
    }
    return StatusLine(stringResource(R.string.soso_player_subtitles), text)
}

/** What a series written in Arabic is called in Latin letters, when its dates were found. */
private fun latinName(title: String, dates: Broadcast?): String? = dates?.names?.firstOrNull()?.takeIf { title.any { c -> c in '\u0600'..'\u06FF' } }

@Composable
private fun facts(group: VodGroup, otherName: String?, year: Int?, length: String?): String =
    listOfNotNull(otherName, (group.year ?: year)?.toString(), length, languageOf(group)).joinToString("  ·  ")

/** Turns to the next version at each press. Null when there is nothing to choose. */
@Composable
private fun versionButton(group: VodGroup, picked: VodVersion, versions: Map<String, Long>, resume: List<Watched>, onChoose: (String, Long?) -> Unit): PageButton? {
    // The same version can sit in several categories: it is offered once.
    val several = group.versions.distinctBy { it.name.languages }.size > 1
    val offered = group.versions.map { versionName(it, several) to it }.distinctBy { it.first }
    if (offered.size < 2) return null
    val name = versionName(picked, several)
    val automatic = group.key !in versions
    val at = offered.indexOfFirst { it.first == name }.coerceAtLeast(0)
    return PageButton(
        Buttons.VERSION,
        stringResource(R.string.soso_vod_version, if (automatic) stringResource(R.string.soso_direct_auto_quality, name) else name),
    ) {
        // Left to the app when it would take that one by itself: the best version, or the one that was started.
        val next = offered[(at + 1) % offered.size].second
        onChoose(group.key, next.id.takeIf { group.pick(versions - group.key, resume).id != it })
    }
}

/** "Turc", "Arabe, doublé", "Arabe, sous-titré", with the picture when it is better than usual. */
@Composable
private fun voiceName(version: VodVersion): String {
    val name = version.name
    val code = name.languages.firstOrNull()
    val language = code?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.getDefault()).replaceFirstChar { c -> c.titlecase() } }
        ?: stringResource(R.string.soso_vod_quality_normal)
    val voice = when {
        name.dubbed -> stringResource(R.string.soso_vod_dubbed_in, language)
        name.subtitled -> stringResource(R.string.soso_vod_subtitled_in, language)
        else -> language
    }
    return if (name.uhd) voice + "  ·  " + stringResource(R.string.soso_quality_uhd) else voice
}

@Composable
private fun statusOf(o: Outlook, known: Boolean): List<StatusLine> = buildList {
    val last = o.last ?: return@buildList
    val number = stringResource(R.string.soso_vod_number, last.first, last.second)
    add(StatusLine(stringResource(R.string.soso_vod_on_source), stringResource(if (o.upToDate) R.string.soso_vod_on_source_all else R.string.soso_vod_on_source_up_to, number)))
    if (!known) return@buildList
    o.aired?.let { a ->
        val which = stringResource(R.string.soso_vod_number, a.season, a.number)
        add(StatusLine(stringResource(if (o.sameNumbers) R.string.soso_vod_aired else R.string.soso_vod_aired_original), a.day?.let { stringResource(R.string.soso_vod_aired_on, which, shortDay(it, year = it.year < LocalDate.now().year - 1)) } ?: which))
    }
    val next = o.next
    add(
        StatusLine(
            stringResource(R.string.soso_vod_next),
            when {
                next?.day != null -> stringResource(R.string.soso_vod_next_on, stringResource(R.string.soso_vod_number, next.season, next.number), longDay(next.day))
                o.ended -> stringResource(R.string.soso_vod_ended)
                else -> stringResource(R.string.soso_vod_next_unknown)
            },
            bright = next != null,
        ),
    )
}

@Composable
private fun versionName(version: VodVersion, tellLanguage: Boolean): String {
    val language = version.name.languages.firstOrNull()?.takeIf { tellLanguage }?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.getDefault()) }
    val picture = stringResource(if (version.name.uhd) R.string.soso_quality_uhd else R.string.soso_vod_quality_normal)
    val quality = if (language == null) picture else "$picture $language"
    return when {
        version.name.camera -> stringResource(R.string.soso_vod_camera)
        version.name.subtitled -> stringResource(R.string.soso_vod_quality_subtitled, quality)
        else -> quality
    }
}

@Composable
private fun seasonName(season: Int): String =
    if (season == 0) stringResource(R.string.soso_vod_specials) else stringResource(R.string.soso_vod_season, season)

@Composable
private fun seasonCount(count: Int): String =
    pluralStringResource(R.plurals.soso_vod_seasons, count, count)
