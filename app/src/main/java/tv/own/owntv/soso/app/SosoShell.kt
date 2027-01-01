package tv.own.owntv.soso.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.EpgLogoStore
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.launcher.LauncherLaunch
import tv.own.owntv.core.live.WatchSession
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.pip.rememberShellPictureInPicture
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.player.MpvPlaybackEngine
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.PlaybackSession
import tv.own.owntv.player.SleepTimer
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.home.HomeActions
import tv.own.owntv.soso.home.HomeDoor
import tv.own.owntv.soso.home.SosoHomeScreen
import tv.own.owntv.soso.live.DirectScreen
import tv.own.owntv.soso.live.DirectViewModel
import tv.own.owntv.soso.live.LiveGroup
import tv.own.owntv.soso.live.LiveVersion
import tv.own.owntv.soso.live.pick
import tv.own.owntv.soso.matches.MatchesScreen
import tv.own.owntv.soso.matches.ReminderOver
import tv.own.owntv.soso.player.LiveControls
import tv.own.owntv.soso.player.PlayerPicture
import tv.own.owntv.soso.player.VodControls
import tv.own.owntv.soso.search.SearchScreen
import tv.own.owntv.soso.settings.SettingsPages
import tv.own.owntv.soso.settings.UpdateQuestion
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.source.EndQuestion
import tv.own.owntv.soso.source.Subscriptions
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.Question
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoUnits
import tv.own.owntv.soso.ui.u
import tv.own.owntv.soso.update.AutoUpdate
import tv.own.owntv.soso.vod.FilmsScreen
import tv.own.owntv.soso.vod.SeriesListScreen
import tv.own.owntv.soso.vod.VodViewModel

/** All the pages of the app, and the player over them. Only one of the two is ever drawn. */
@Composable
fun SosoShell(
    app: AppViewModel,
    link: LauncherDeepLink?,
    onLinkOpened: () -> Unit,
    onSwitchProfile: () -> Unit,
    onExitApp: () -> Unit,
    liveVm: LiveViewModel = koinViewModel(),
    movieVm: MovieViewModel = koinViewModel(),
    seriesVm: SeriesViewModel = koinViewModel(),
    directVm: DirectViewModel = koinViewModel(),
    vodVm: VodViewModel = koinViewModel(),
    player: OwnTVPlayer = koinInject(),
    settings: SettingsRepository = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val profile by app.profile.collectAsStateWithLifecycle()
    val profileName = profile?.name.orEmpty()
    val onExo by liveVm.liveOnExo.collectAsStateWithLifecycle()
    val channel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val subtitles = koinInject<SubtitleController>()
    val mpv = remember(player) { MpvPlaybackEngine(player) }
    val shown = app.player
    val engine: PlaybackEngine = if (onExo) liveVm.previewEngine else mpv

    /** Everything that opens a stream goes through here. */
    fun show(what: OnPlayer) {
        if (what != OnPlayer.CHANNEL) liveVm.clearLiveOnExo() else subtitles.clear()
        player.exitAudioOnly()
        liveVm.previewEngine.exitAudioOnly()
        app.play(what)
    }

    /** Ends the stream. The place reached is stored first: once stopped, the player no longer knows it. */
    fun stop() {
        movieVm.saveProgressNow()
        seriesVm.saveEpisodeProgressNow()
        player.exitAudioOnly()
        liveVm.previewEngine.exitAudioOnly()
        liveVm.onFullscreenExited()
        player.stop()
        subtitles.clear()
        app.play(OnPlayer.NOTHING)
    }

    fun watch(group: LiveGroup, list: List<LiveGroup>, version: LiveVersion? = null) {
        val chosen = directVm.versions.value
        val wanted = (version ?: group.pick(chosen)).item
        app.channels = list
        liveVm.watch(wanted, list.map { if (it.id == group.id) wanted else it.pick(chosen).item })
        show(OnPlayer.CHANNEL)
    }

    /** A channel opened away from Direct: it plays at once, and the list around it comes when it is read. */
    fun watch(wanted: ChannelEntity, page: Screen = Screen.DIRECT) {
        app.channels = emptyList()
        liveVm.watch(wanted, emptyList())
        app.screen = page
        show(OnPlayer.CHANNEL)
        scope.launch {
            val around = directVm.reveal(wanted.id)
            if (around.isEmpty() || app.player != OnPlayer.CHANNEL || liveVm.previewChannel.value?.id != wanted.id) return@launch
            app.channels = around
            liveVm.zapWithin(around.map { g -> g.versions.firstOrNull { it.item.id == wanted.id }?.item ?: g.pick(directVm.versions.value).item })
        }
    }

    fun film(id: Long, from: Long) {
        scope.launch {
            vodVm.openMovie(id)
            app.titleFrom = null
            if (!movieVm.playByIdAsync(id, from) { show(OnPlayer.FILM) }) app.message = R.string.soso_player_title_failed
            app.screen = Screen.FILMS
        }
    }

    fun episode(series: Long, id: Long, from: Long) {
        scope.launch {
            vodVm.openSeries(series)
            vodVm.series.place.inEpisodes = true
            app.titleFrom = null
            if (!seriesVm.playFromHomeAsync(series, id, from) { show(OnPlayer.EPISODE) }) app.message = R.string.soso_player_title_failed
            app.screen = Screen.SERIES
        }
    }

    /** Back from the player lands on the list that holds what was playing. */
    fun leavePlayer() {
        if (app.player != OnPlayer.CHANNEL) {
            stop()
            return
        }
        scope.launch {
            val playing = liveVm.previewChannel.value
            // Read already, save for a channel opened a moment ago from the home page.
            if (app.screen != Screen.SEARCH && app.screen != Screen.MATCHES && playing != null) {
                withTimeoutOrNull(2_000) { directVm.reveal(playing.id) }
                app.screen = Screen.DIRECT
            }
            stop()
            if (app.screen != Screen.DIRECT) liveVm.stopPreview()
        }
    }

    Background(app, liveVm, movieVm, seriesVm, player, engine, settings, ::stop, ::leavePlayer)

    LaunchedEffect(link) {
        if (link == null) return@LaunchedEffect
        if (link == LauncherDeepLink.OpenLiveSection) {
            app.screen = Screen.DIRECT
        } else when (val launch = app.resolve(link)) {
            is LauncherLaunch.Movie -> film(launch.movie.id, launch.startPositionMs)
            is LauncherLaunch.Episode -> episode(launch.show.id, launch.episode.id, launch.startPositionMs)
            is LauncherLaunch.Live -> watch(launch.channel)
            is LauncherLaunch.Series -> {
                vodVm.openSeries(launch.show)
                app.titleFrom = null
                app.screen = Screen.SERIES
            }
            null -> Unit
        }
        onLinkOpened()
    }

    val (small, source) = rememberShellPictureInPicture(
        playerShown = shown != OnPlayer.NOTHING, engine = engine,
        videoAspect = if (onExo) liveVm.previewEngine.videoAspect else player.videoAspect,
    )

    ReminderOver(
        onWatch = { watch(it, Screen.MATCHES) },
        onMatches = {
            if (app.player != OnPlayer.NOTHING) stop()
            liveVm.stopPreview()
            app.matches.reset()
            app.screen = Screen.MATCHES
        },
    ) {
        Box(Modifier.fillMaxSize().background(SosoColors.Ground))
        if (shown != OnPlayer.NOTHING) {
            PlayerPicture(onExo, liveVm.previewEngine, player, small, source)
            if (!small) {
                if (shown == OnPlayer.CHANNEL) LiveControls(engine, app.channels, ::watch, ::leavePlayer) else VodControls(engine, ::leavePlayer)
            }
        } else {
            Pages(
                app, profileName,
                home = HomeActions(
                    open = { door ->
                        app.titleFrom = null
                        app.screen = when (door) {
                            HomeDoor.SETTINGS -> Screen.SETTINGS
                            HomeDoor.SEARCH -> Screen.SEARCH
                            HomeDoor.MATCHES -> Screen.MATCHES
                            HomeDoor.DIRECT -> Screen.DIRECT
                            HomeDoor.MOVIES -> Screen.FILMS
                            HomeDoor.SERIES -> Screen.SERIES
                        }
                    },
                    movie = ::film, episode = ::episode, channel = { watch(it) }, exit = onExitApp,
                ),
                onFilm = ::film, onEpisode = ::episode,
                onWatch = { group, list -> watch(group, list) },
                onMatch = { watch(it, Screen.MATCHES) },
                onPlayer = ::show,
                onLeaveDirect = { liveVm.stopPreview(); app.screen = Screen.HOME },
                onTitle = { group, film ->
                    if (film) vodVm.movies.open(group) else vodVm.series.open(group)
                    app.titleFrom = Screen.SEARCH
                    app.screen = if (film) Screen.FILMS else Screen.SERIES
                },
                onSwitchProfile = onSwitchProfile,
            )
        }
        if (!small) Messages(app, shown != OnPlayer.NOTHING)
    }
}

@Composable
private fun Pages(
    app: AppViewModel,
    profileName: String,
    home: HomeActions,
    onFilm: (Long, Long) -> Unit,
    onEpisode: (Long, Long, Long) -> Unit,
    onWatch: (LiveGroup, List<LiveGroup>) -> Unit,
    onMatch: (ChannelEntity) -> Unit,
    onPlayer: (OnPlayer) -> Unit,
    onLeaveDirect: () -> Unit,
    onTitle: (VodGroup, Boolean) -> Unit,
    onSwitchProfile: () -> Unit,
) {
    val goHome = { app.screen = Screen.HOME }
    val closeTitle: (() -> Unit)? = app.titleFrom?.let { from -> { app.titleFrom = null; app.screen = from } }
    when (app.screen) {
        Screen.HOME -> HomeWithQuestions(app, profileName, home)
        Screen.DIRECT -> DirectScreen(profileName, onWatch, onLeaveDirect)
        Screen.FILMS -> FilmsScreen(profileName, { onPlayer(OnPlayer.FILM) }, onFilm, goHome, onTitleClosed = closeTitle)
        Screen.SERIES -> SeriesListScreen(profileName, { onPlayer(OnPlayer.EPISODE) }, onEpisode, goHome, onTitleClosed = closeTitle)
        Screen.SEARCH -> SearchScreen(profileName, app.search, onWatch, { onTitle(it, true) }, { onTitle(it, false) }, onLeave = { app.search.clear(); goHome() })
        Screen.MATCHES -> MatchesScreen(profileName, app.matches, onMatch, goHome)
        Screen.SETTINGS -> SettingsPages(app.settingsPlace, profileName, onSwitchProfile, goHome)
    }
}

/** The home page, or in its place the question to answer first. */
@Composable
private fun HomeWithQuestions(app: AppViewModel, profileName: String, home: HomeActions, updates: AutoUpdate = koinInject(), subscriptions: Subscriptions = koinInject(), soso: SosoSettings = koinInject()) {
    val version by updates.toAsk.collectAsStateWithLifecycle(null)
    val ending by subscriptions.warning.collectAsStateWithLifecycle()
    val profile by app.profile.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }
    // Kept while its answer is given: what is found by then is said the next time.
    var asking by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(version) { version?.takeIf { it != app.updateAsked }?.let { asking = it } }
    val warning = ending
    when {
        leaving -> Question(
            stringResource(R.string.soso_exit), null,
            listOf(BarPill(stringResource(R.string.soso_exit_yes), run = home.exit), BarPill(stringResource(R.string.soso_exit_no)) { leaving = false }),
            onBack = { leaving = false },
        )
        asking != null -> UpdateQuestion(onDone = { app.updateAsked = asking; asking = null })
        warning != null && profile?.isKids == false -> {
            val (subscription, step) = warning
            EndQuestion(subscription, onDone = { subscriptions.told(subscription, step) }, onNever = { subscriptions.told(subscription, step); soso.toggleWarnsEnd() })
        }
        else -> SosoHomeScreen(app.home, profileName, HomeActions(home.open, home.movie, home.episode, home.channel, exit = { leaving = true }))
    }
}

/** What has to go on whatever page is shown. */
@Composable
private fun Background(
    app: AppViewModel,
    liveVm: LiveViewModel,
    movieVm: MovieViewModel,
    seriesVm: SeriesViewModel,
    player: OwnTVPlayer,
    engine: PlaybackEngine,
    settings: SettingsRepository,
    stop: () -> Unit,
    leavePlayer: () -> Unit,
) {
    val shown = app.player
    val latestStop by rememberUpdatedState(stop)
    val latestLeave by rememberUpdatedState(leavePlayer)

    // The sound of other apps, and the keys of the system's own player.
    val session = koinInject<PlaybackSession>()
    LaunchedEffect(engine, shown) { session.attach(engine.takeIf { shown != OnPlayer.NOTHING }) }
    DisposableEffect(session, liveVm) {
        session.livePrevious = { liveVm.previousChannel() }
        onDispose { session.livePrevious = null }
    }
    LaunchedEffect(shown) { liveVm.onPlayerMode(mini = false, open = shown != OnPlayer.NOTHING) }

    val sleep = koinInject<SleepTimer>()
    DisposableEffect(app, sleep) {
        val end = {
            if (app.player != OnPlayer.NOTHING) latestStop()
            liveVm.stopPreview()
        }
        app.leavePlayback = end
        sleep.stopPlayback = end
        onDispose { app.leavePlayback = null; sleep.stopPlayback = null }
    }

    // While something plays, its source is not read again in the background.
    val watching = koinInject<WatchSession>()
    val channel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val movie by movieVm.playingMovie.collectAsStateWithLifecycle()
    val series by seriesVm.playingSeries.collectAsStateWithLifecycle()
    val source = when (shown) {
        OnPlayer.NOTHING -> null
        OnPlayer.CHANNEL -> channel?.sourceId
        OnPlayer.FILM -> movie?.sourceId
        OnPlayer.EPISODE -> series?.sourceId
    }
    DisposableEffect(source) {
        source?.let(watching::open)
        onDispose { source?.let(watching::close) }
    }

    val epgDao = koinInject<EpgDao>()
    val customize = koinInject<CustomizationStore>()
    LaunchedEffect(Unit) { EpgLogoStore.start(this, settings, epgDao, customize) }

    LaunchedEffect(movieVm, liveVm) {
        launch { movieVm.openFailed.collect { app.message = R.string.soso_player_title_failed; if (app.player == OnPlayer.FILM) latestLeave() } }
        launch { liveVm.catchupUnavailable.collect { app.message = R.string.soso_player_no_archive } }
    }
}

@Composable
private fun BoxScope.Messages(app: AppViewModel, playing: Boolean) {
    val online by app.online.collectAsStateWithLifecycle()
    val message = app.message
    LaunchedEffect(message) { if (message != null) { delay(4_500); app.message = null } }
    val said = message ?: R.string.soso_offline.takeIf { !online && !playing } ?: return
    SosoUnits {
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = u(2)).background(SosoColors.Wine, CircleShape).padding(horizontal = u(2), vertical = u(0.9)),
        ) { Line(stringResource(said), 1.5, weight = 500) }
    }
}
