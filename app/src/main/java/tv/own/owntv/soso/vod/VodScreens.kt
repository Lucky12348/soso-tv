package tv.own.owntv.soso.vod

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.sort.VodVersion
import tv.own.owntv.soso.sort.episodeTitle
import tv.own.owntv.soso.sort.upTo
import tv.own.owntv.soso.ui.clockLength

/** Less than this and the film starts again from the beginning. */
private const val WORTH_RESUMING_MS = 10_000L

private object Buttons {
    const val PLAY = 0
    const val RESTART = 1
    const val SEASON = 2
    const val MINE = 3
    const val VERSION = 4
}

@Composable
fun FilmsScreen(
    profileName: String,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onFocused: () -> Unit,
    onFullscreen: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    vm: VodViewModel = koinViewModel(),
    movieVm: MovieViewModel = koinViewModel(),
) {
    val side = vm.movies
    val opened by side.opened.collectAsStateWithLifecycle()
    val library by side.library.collectAsStateWithLifecycle()
    val favorites by movieVm.favoriteIds.collectAsStateWithLifecycle()
    val watched by movieVm.movieProgress.collectAsStateWithLifecycle()
    val onScreen = modifier.onFocusChanged { if (it.hasFocus) onFocused() }

    val page = opened
    if (page == null) {
        val progress = remember(watched) { watched.filterValues { it.durationMs > 0 }.mapValues { (_, p) -> p.positionMs.toFloat() / p.durationMs } }
        VodList(R.string.soso_home_movies, profileName, library, favorites, progress, side.place, side::open, onLeave, onScreen, restoreFocus, onRestored)
        return
    }

    val quality by vm.quality.collectAsStateWithLifecycle()
    val group = remember(page, quality) { page.group.upTo(quality) }
    val versions by vm.versions.collectAsStateWithLifecycle()
    val picked = group.pick(versions)
    var read by remember(picked.id) { mutableStateOf<MovieEntity?>(null) }
    LaunchedEffect(picked.id) {
        // The clean title is the one the player shows, and the one the details are looked for by.
        read = vm.movie(picked.id)?.let { it.copy(name = group.title, year = it.year ?: group.year) }
        read?.let(movieVm::onMovieFocused)
    }
    val selected by movieVm.selectedMovie.collectAsStateWithLifecycle()
    val details by movieVm.selectedMovieMeta.collectAsStateWithLifecycle()
    val externalPlayer by movieVm.externalPlayerOn.collectAsStateWithLifecycle()
    // The provider's own details arrive in a second copy of the film.
    val film = selected?.takeIf { it.id == picked.id } ?: read
    val meta = details?.takeIf { it.movieId == picked.id }?.cache
    val saved = watched[picked.id]
    val resumeAt = saved?.takeIf { it.positionMs >= WORTH_RESUMING_MS && !movieVm.isMovieCompleted(it) }?.positionMs ?: 0

    fun play(from: Long) {
        val it = film ?: return
        movieVm.play(it, from)
        if (!externalPlayer) onFullscreen()
    }

    val isMine = group.versions.any { it.id in favorites }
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
                    if (isMine) group.versions.filter { it.id in favorites }.forEach { movieVm.toggleFavorite(f.copy(id = it.id)) } else movieVm.toggleFavorite(f)
                }
            },
        )
        versionButton(group, picked, versions, vm::chooseVersion)?.let(::add)
    }
    VodPage(
        PageContent(
            section = stringResource(R.string.soso_home_movies),
            title = group.title,
            facts = facts(group, meta, film?.year, film?.durationSecs?.takeIf { it > 0 }?.let { clockLength(it * 1000L) }),
            summary = meta?.overview?.ifBlank { null } ?: film?.plot?.ifBlank { null },
            backdrop = MetadataImages.backdrop(meta?.backdropPath, "w1280") ?: film?.backdropUrl?.ifBlank { null },
            poster = group.poster,
            scene = R.drawable.soso_scene_desert,
            buttons = buttons,
            episodes = null,
        ),
        profileName, side.place,
        onBack = { side.close(); if (page.outside) onLeave() },
        modifier = onScreen, restoreFocus = restoreFocus, onRestored = onRestored,
    )
}

@Composable
fun SeriesListScreen(
    profileName: String,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onFocused: () -> Unit,
    onFullscreen: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    vm: VodViewModel = koinViewModel(),
    seriesVm: SeriesViewModel = koinViewModel(),
) {
    val side = vm.series
    val opened by side.opened.collectAsStateWithLifecycle()
    val library by side.library.collectAsStateWithLifecycle()
    val favorites by seriesVm.favoriteIds.collectAsStateWithLifecycle()
    val progress by seriesVm.seriesProgress.collectAsStateWithLifecycle()
    val onScreen = modifier.onFocusChanged { if (it.hasFocus) onFocused() }

    val page = opened
    if (page == null) {
        VodList(R.string.soso_home_series, profileName, library, favorites, progress, side.place, side::open, onLeave, onScreen, restoreFocus, onRestored)
        return
    }

    val quality by vm.quality.collectAsStateWithLifecycle()
    val group = remember(page, quality) { page.group.upTo(quality) }
    val versions by vm.versions.collectAsStateWithLifecycle()
    val picked = group.pick(versions)
    var show by remember(picked.id) { mutableStateOf<SeriesEntity?>(null) }
    LaunchedEffect(picked.id) {
        show = vm.show(picked.id)?.let { it.copy(name = group.title, year = it.year ?: group.year) }
        show?.let { s ->
            seriesVm.onSeriesFocused(s)
            seriesVm.openSeries(s)
        }
    }
    val current by seriesVm.openedSeries.collectAsStateWithLifecycle()
    val allEpisodes by seriesVm.episodes.collectAsStateWithLifecycle()
    val loading by seriesVm.episodesLoading.collectAsStateWithLifecycle()
    val wantedSeason by seriesVm.selectedSeason.collectAsStateWithLifecycle()
    val seen by seriesVm.completedEpisodeIds.collectAsStateWithLifecycle()
    val episodeProgress by seriesVm.episodeProgress.collectAsStateWithLifecycle()
    val nextUp by seriesVm.nextUpEpisodeId.collectAsStateWithLifecycle()
    val stills by seriesVm.seasonEpisodeMeta.collectAsStateWithLifecycle()
    val details by seriesVm.selectedSeriesMeta.collectAsStateWithLifecycle()
    val externalPlayer by seriesVm.externalPlayerOn.collectAsStateWithLifecycle()

    // Until the series is open, the episodes at hand are those of the one before.
    val episodes = if (current?.id == picked.id) allEpisodes.filter { it.seriesId == picked.id } else emptyList()
    val seasons = remember(episodes) { episodes.map { it.seasonNumber }.distinct().sortedBy { if (it == 0) Int.MAX_VALUE else it } }
    val season = if (wantedSeason in seasons) wantedSeason else EpisodeOrder.openingSeason(seasons)
    val shownEpisodes = remember(episodes, season) { episodes.filter { it.seasonNumber == season }.sortedBy { it.episodeNumber } }
    val meta = details?.takeIf { it.seriesId == picked.id }?.cache

    val backdrop = MetadataImages.backdrop(meta?.backdropPath, "w1280") ?: show?.backdropUrl?.ifBlank { null }

    fun play(episode: EpisodeEntity) {
        val from = episodeProgress[episode.id]?.positionMs?.takeIf { it >= WORTH_RESUMING_MS && episode.id !in seen } ?: 0
        seriesVm.playEpisode(episode, from)
        if (!externalPlayer) onFullscreen()
    }

    val next = episodes.firstOrNull { it.id == nextUp } ?: shownEpisodes.firstOrNull()
    val isMine = group.versions.any { it.id in favorites }
    val buttons = buildList {
        val resumes = next != null && (episodeProgress[next.id]?.positionMs ?: 0) >= WORTH_RESUMING_MS && next.id !in seen
        val playName = if (next == null) stringResource(R.string.soso_vod_play)
            else stringResource(if (resumes) R.string.soso_vod_resume_episode else R.string.soso_vod_play_episode, next.seasonNumber, next.episodeNumber)
        add(PageButton(Buttons.PLAY, playName) { next?.let { seriesVm.selectSeason(it.seasonNumber); play(it) } })
        if (seasons.size > 1 && season != null) {
            add(PageButton(Buttons.SEASON, seasonName(season)) { seriesVm.selectSeason(seasons[(seasons.indexOf(season) + 1) % seasons.size]) })
        }
        add(
            PageButton(Buttons.MINE, stringResource(if (isMine) R.string.soso_vod_in_mine else R.string.soso_vod_add_mine)) {
                show?.let { s ->
                    if (isMine) group.versions.filter { it.id in favorites }.forEach { seriesVm.toggleFavorite(s.copy(id = it.id)) } else seriesVm.toggleFavorite(s)
                }
            },
        )
        versionButton(group, picked, versions, vm::chooseVersion)?.let(::add)
    }
    VodPage(
        PageContent(
            section = stringResource(R.string.soso_home_series),
            title = group.title,
            facts = facts(group, meta, show?.year, seasons.count { it > 0 }.takeIf { it > 0 }?.let { seasonCount(it) }),
            summary = meta?.overview?.ifBlank { null } ?: show?.plot?.ifBlank { null },
            backdrop = backdrop,
            poster = group.poster,
            scene = R.drawable.soso_scene_lanternes,
            buttons = buttons,
            episodes = shownEpisodes.map { e ->
                val still = stills[e.id]
                val title = still?.title?.ifBlank { null } ?: episodeTitle(e.name)
                val number = stringResource(R.string.soso_vod_episode, e.episodeNumber)
                val p = episodeProgress[e.id]
                EpisodeCard(
                    id = e.id,
                    title = if (title == null) number else "${e.episodeNumber}. $title",
                    sub = when {
                        e.id in seen -> stringResource(R.string.soso_vod_seen)
                        e.durationSecs != null && e.durationSecs!! > 0 -> clockLength(e.durationSecs!! * 1000L)
                        title == null -> seasonName(e.seasonNumber)
                        else -> number
                    },
                    picture = MetadataImages.backdrop(still?.posterPath ?: still?.backdropPath) ?: e.imageUrl?.ifBlank { null } ?: backdrop,
                    progress = p?.takeIf { it.durationMs > 0 }?.let { it.positionMs.toFloat() / it.durationMs },
                    seen = e.id in seen,
                    play = { play(e) },
                )
            },
            nextEpisode = next?.id,
            episodesMessage = stringResource(if (loading || current?.id != picked.id) R.string.soso_vod_episodes_loading else R.string.soso_vod_no_episode),
        ),
        profileName, side.place,
        onBack = { side.close(); seriesVm.closeSeries(); if (page.outside) onLeave() },
        modifier = onScreen, restoreFocus = restoreFocus, onRestored = onRestored,
    )
}

@Composable
private fun facts(group: VodGroup, meta: MetadataCacheEntity?, year: Int?, length: String?): String =
    listOfNotNull(genres(meta).ifEmpty { null }, (group.year ?: year ?: meta?.year)?.toString(), length, languageOf(group)).joinToString("  ·  ")

private fun genres(meta: MetadataCacheEntity?): String = runCatching {
    val list = org.json.JSONArray(meta?.genresJson.orEmpty())
    (0 until minOf(2, list.length())).map { list.getString(it) }.filter { it.isNotBlank() }.joinToString(", ")
}.getOrDefault("")

/** Turns to the next version at each press. Null when there is nothing to choose. */
@Composable
private fun versionButton(group: VodGroup, picked: VodVersion, versions: Map<String, Long>, onChoose: (String, Long?) -> Unit): PageButton? {
    // The same version can sit in several categories: it is offered once.
    val offered = group.versions.map { versionName(it) to it }.distinctBy { it.first }
    if (offered.size < 2) return null
    val name = versionName(picked)
    val automatic = group.key !in versions
    val at = offered.indexOfFirst { it.first == name }.coerceAtLeast(0)
    return PageButton(
        Buttons.VERSION,
        stringResource(R.string.soso_vod_version, if (automatic) stringResource(R.string.soso_direct_auto_quality, name) else name),
    ) { onChoose(group.key, offered[(at + 1) % offered.size].second.takeIf { it != group.versions.first() }?.id) }
}

@Composable
private fun versionName(version: VodVersion): String {
    val quality = stringResource(if (version.name.uhd) R.string.soso_quality_uhd else R.string.soso_vod_quality_normal)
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
