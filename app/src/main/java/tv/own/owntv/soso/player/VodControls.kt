package tv.own.owntv.soso.player

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.SkipAction
import tv.own.owntv.player.SkipSegmentController
import tv.own.owntv.player.ZoomMode
import tv.own.owntv.soso.subtitles.EpisodeSubtitles
import tv.own.owntv.soso.subtitles.SpokenEpisode
import tv.own.owntv.soso.subtitles.SubtitleSearch
import tv.own.owntv.soso.subtitles.texts
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoUnits
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.u

private enum class Up { NOTHING, BAR, TRACKS }

private const val BAR_MS = 6_000L

/** This close to the end, a film that stands still is over. */
private const val OVER_MS = 2_000L

/** The next episode, or the next season, needs a moment to begin. */
private const val LEAVE_MS = 5_000L

/**
 * Everything drawn over a film or an episode, and every key pressed while it plays. Left and right move in
 * it, OK stops it and starts it again, down shows the buttons. Back hides the bar, then leaves.
 */
@Composable
fun VodControls(engine: PlaybackEngine, onExit: () -> Unit, modifier: Modifier = Modifier, skip: SkipSegmentController = koinInject(), subtitles: EpisodeSubtitles = koinInject()) {
    val meta by engine.currentMeta.collectAsStateWithLifecycle()
    val running by engine.isPlaying.collectAsStateWithLifecycle()
    val waiting by engine.buffering.collectAsStateWithLifecycle()
    val error by engine.error.collectAsStateWithLifecycle()
    val backOff by engine.providerBackOff.collectAsStateWithLifecycle()
    val position by engine.position.collectAsStateWithLifecycle()
    val duration by engine.duration.collectAsStateWithLifecycle()
    val nav by engine.nav.collectAsStateWithLifecycle()
    val nextTitle by engine.nextUpTitle.collectAsStateWithLifecycle()
    val stops by engine.stopsAtItemEnd.collectAsStateWithLifecycle()
    val step by engine.seekStepMs.collectAsStateWithLifecycle()
    val zoom by engine.zoomMode.collectAsStateWithLifecycle()
    val part by skip.active.collectAsStateWithLifecycle()
    val upNext by skip.upNext.collectAsStateWithLifecycle()

    var up by remember { mutableStateOf(Up.BAR) }
    var inPills by remember { mutableStateOf(false) }
    var at by remember { mutableIntStateOf(0) }
    var touched by remember { mutableIntStateOf(0) }
    var refused by remember(nextTitle) { mutableStateOf(false) }

    LaunchedEffect(up, touched, running) {
        // The bar stays while the film is stopped.
        if (up != Up.BAR || !running) return@LaunchedEffect
        delay(BAR_MS)
        up = Up.NOTHING
        inPills = false
    }

    fun close() { up = Up.NOTHING; inPills = false }
    val failed = error != null
    val toNext = upNext.advanceAtMs - position
    val offersNext = !failed && duration > 0 && nav.hasNext && nextTitle != null && !stops && !refused && position >= upNext.cardAtMs && toNext >= 0
    // Played to its end, and nothing follows: back to the page of the title, rather than a picture that stands still.
    // The engine does not always say that it stopped: the time that no longer moves does.
    val over = !failed && !waiting && duration > 0 && position >= duration - OVER_MS && up != Up.TRACKS
    LaunchedEffect(over, position) { if (over) { delay(LEAVE_MS); onExit() } }
    val offersSkip = part != null && !failed && !offersNext

    val ofSeries = meta.episodeNumber != null
    LaunchedEffect(engine) { subtitles.follow(engine) }
    val search by subtitles.search.collectAsStateWithLifecycle()
    val episode by subtitles.playing.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val tracks = if (up != Up.TRACKS) emptyList() else
        trackLines(engine, ::close) { none -> if (ofSeries) subtitles.refuse(none) } + subtitleLines(
            engine, search.takeIf { ofSeries }, episode.takeIf { ofSeries },
            seek = { language -> scope.launch { subtitles.seek(engine, language) } },
        ) { scope.launch { subtitles.another(engine) } }
    // A file that is added makes the menu longer: the remote stays on the same line.
    var lineName by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tracks.size) { tracks.indexOfFirst { it.name == lineName }.takeIf { it >= 0 }?.let { at = it } }
    LaunchedEffect(at, up) { lineName = tracks.getOrNull(at)?.name }
    val pills = buildList {
        add(if (running) BarPill(stringResource(R.string.soso_player_pause), SosoIcon.PAUSE) { engine.togglePlayPause() } else BarPill(stringResource(R.string.soso_player_play), SosoIcon.PLAY) { engine.togglePlayPause() })
        add(BarPill(stringResource(R.string.soso_vod_restart), SosoIcon.BACK) { engine.seekBy(-position) })
        if (nav.hasPrev) add(BarPill(stringResource(R.string.soso_player_previous_episode)) { engine.previous() })
        if (nav.hasNext) add(BarPill(stringResource(R.string.soso_player_next_episode), SosoIcon.SERIES) { engine.next() })
        add(BarPill(stringResource(R.string.soso_player_tracks), SosoIcon.SOUND) { at = 0; up = Up.TRACKS })
        add(BarPill(stringResource(zoom.shape()), SosoIcon.SCREEN) { engine.setZoomModeByUser(SHAPES[(SHAPES.indexOf(zoom) + 1) % SHAPES.size]) })
    }
    val corner = when {
        offersNext -> listOf(
            BarPill(stringResource(R.string.soso_player_watch_now), SosoIcon.PLAY) { engine.next() },
            BarPill(stringResource(R.string.soso_player_stay)) { refused = true; engine.cancelAutoNext() },
        )
        offersSkip -> listOf(BarPill(stringResource(part!!.action.label()), SosoIcon.PLAY) { skip.skip() })
        else -> emptyList()
    }
    val repairs = listOf(
        BarPill(stringResource(R.string.soso_player_retry), SosoIcon.UPDATE) { engine.retry() },
        BarPill(stringResource(R.string.soso_player_leave), SosoIcon.BACK, run = onExit),
    )
    LaunchedEffect(failed, offersNext) { at = 0 }

    val row = when {
        up == Up.TRACKS -> null
        failed -> repairs
        up == Up.BAR && inPills -> pills
        up == Up.NOTHING && corner.isNotEmpty() -> corner
        else -> null
    }
    val keys = rememberPageKeys()
    BackHandler { if (up == Up.NOTHING || failed) onExit() else close() }

    Box(
        modifier.fillMaxSize().pageKeys(
            keys, said = meta.title.orEmpty(),
            move = { key ->
                touched++
                val side = when (key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                when {
                    up == Up.TRACKS -> when (key) {
                        Key.DirectionUp -> at = (at - 1).coerceAtLeast(0)
                        Key.DirectionDown -> at = (at + 1).coerceAtMost((tracks.size - 1).coerceAtLeast(0))
                        Key.DirectionLeft -> tracks.getOrNull(at)?.side?.invoke(-1) ?: close()
                        Key.DirectionRight -> tracks.getOrNull(at)?.side?.invoke(1)
                        else -> Unit
                    }
                    failed -> at = (at + side).coerceIn(0, repairs.lastIndex)
                    row != null && side != 0 -> at = (at + side).coerceIn(0, row.lastIndex)
                    side != 0 -> { engine.seekBy(side * step); up = Up.BAR }
                    up == Up.BAR && key == Key.DirectionUp -> if (inPills) inPills = false else close()
                    up == Up.BAR -> if (inPills) close() else { at = 0; inPills = true }
                    else -> { up = Up.BAR; inPills = key == Key.DirectionDown; at = 0 }
                }
            },
            press = {
                touched++
                when {
                    up == Up.TRACKS -> tracks.getOrNull(at)?.run?.invoke()
                    row != null -> row.getOrNull(at)?.run?.invoke()
                    else -> { engine.togglePlayPause(); up = Up.BAR }
                }
            },
            other = { e ->
                val run: (() -> Unit)? = when (e.key) {
                    Key.MediaPlayPause, Key.Spacebar -> engine::togglePlayPause
                    Key.MediaPlay -> ({ if (!running) engine.togglePlayPause() })
                    Key.MediaPause -> ({ if (running) engine.togglePlayPause() })
                    Key.MediaRewind -> ({ engine.seekBy(-step) })
                    Key.MediaFastForward -> ({ engine.seekBy(step) })
                    Key.MediaNext -> ({ if (nav.hasNext) engine.next() })
                    Key.MediaPrevious -> ({ if (nav.hasPrev) engine.previous() })
                    else -> null
                }
                if (run != null && e.type == KeyEventType.KeyDown) { touched++; up = Up.BAR; run() }
                run != null
            },
        ),
    ) {
        if (lasting(waiting && !failed)) Turning(text = backOff?.let { stringResource(R.string.soso_player_source_waits, it.secondsLeft) })
        if (failed) PlayerNotice(stringResource(R.string.soso_player_title_failed), stringResource(R.string.soso_player_title_failed_text), repairs, at)
        if (up == Up.BAR && !failed) {
            val season = meta.seasonNumber
            val episode = meta.episodeNumber
            PlayerBar(
                BarText(
                    title = (if (episode != null) meta.subtitle ?: meta.title else meta.title).orEmpty(),
                    line = if (season != null && episode != null) listOfNotNull(stringResource(R.string.soso_home_episode, season, episode), meta.title).joinToString("  ·  ") else meta.year,
                    start = clockOf(position),
                    end = clockOf(duration),
                    part = if (duration > 0) position.toFloat() / duration else 0f,
                ),
                pills, at.takeIf { inPills }, onTimeline = !inPills,
            )
        }
        if (corner.isNotEmpty() && up == Up.NOTHING) {
            CornerCard(
                if (offersNext) stringResource(R.string.soso_player_next_in, (toNext / 1000).toInt()) else null,
                nextTitle.takeIf { offersNext }, corner, at,
            )
        }
        if (up != Up.TRACKS && !failed) SubtitleNews(search)
        if (up == Up.TRACKS) PlayerMenu(stringResource(R.string.soso_player_tracks), tracks, at)
    }
}

/** The shapes of picture worth a button. The others stay possible as a setting. */
private val SHAPES = listOf(ZoomMode.FIT, ZoomMode.FILL, ZoomMode.STRETCH)

@StringRes
fun ZoomMode.shape(): Int = when (this) {
    ZoomMode.FILL -> R.string.soso_player_zoom_fill
    ZoomMode.STRETCH -> R.string.soso_player_zoom_stretch
    else -> R.string.soso_player_zoom_fit
}

@StringRes
private fun SkipAction.label(): Int = when (this) {
    SkipAction.SKIP_INTRO -> R.string.soso_player_skip_intro
    SkipAction.SKIP_RECAP -> R.string.soso_player_skip_recap
    SkipAction.SKIP_CREDITS -> R.string.soso_player_skip_credits
    SkipAction.SKIP_PREVIEW -> R.string.soso_player_skip_preview
    SkipAction.NEXT_EPISODE -> R.string.soso_player_next_episode
}

/** How far one press moves the subtitles. */
private const val SHIFT_MS = 500

/** What can be done with the subtitles on screen, or why there are none. */
@Composable
private fun subtitleLines(engine: PlaybackEngine, search: SubtitleSearch?, episode: SpokenEpisode?, seek: (String) -> Unit, another: () -> Unit): List<MenuLine> {
    val late by engine.subDelayMs.collectAsStateWithLifecycle()
    val header = stringResource(R.string.soso_subtitles_adjust)
    return buildList {
        if (engine.subtitleTimingAvailable() && engine.texts().any { it.selected }) {
            add(
                MenuLine(stringResource(R.string.soso_subtitles_shift), null, header, "‹  " + stringResource(R.string.soso_seconds, String.format(Locale.getDefault(), "%+.1f", late / 1000f).takeIf { late != 0 } ?: "0") + "  ›", side = { engine.adjustSubtitleDelay(it * SHIFT_MS) }) { engine.resetSubtitleDelay() },
            )
        }
        if (search is SubtitleSearch.Found && search.of > 1) {
            add(MenuLine(stringResource(R.string.soso_subtitles_another), null, header.takeIf { isEmpty() }, stringResource(R.string.soso_subtitles_count, search.at, search.of), run = another))
        }
        if (search == null) return@buildList
        val online = stringResource(R.string.soso_subtitles_online_title)
        // Always said, so that an empty menu never leaves one wondering.
        val inPicture = episode?.takeIf { it.subtitled }?.languages?.firstOrNull()?.let { languageName(it) }
        inPicture?.let { add(MenuLine(stringResource(R.string.soso_subtitles_in_picture, it), null, stringResource(R.string.soso_player_subtitles)) {}) }
        var first = true
        if (search !is SubtitleSearch.Found) wordsOf(search)?.let { add(MenuLine(it, null, online, long = true) {}); first = false }
        val there = engine.texts().filter { EpisodeSubtitles.isOnline(it) }.mapNotNull { EpisodeSubtitles.languageOf(it) }
        if (search != SubtitleSearch.Looking) EpisodeSubtitles.LANGUAGES.filter { it !in there && it !in episode?.languages.orEmpty() }.forEach { language ->
            add(MenuLine(stringResource(R.string.soso_subtitles_seek, languageName(language).orEmpty()), null, online.takeIf { first }) { seek(language) })
            first = false
        }
    }
}

@Composable
private fun wordsOf(search: SubtitleSearch): String? = when (search) {
    SubtitleSearch.Nothing -> null
    SubtitleSearch.Waiting -> stringResource(R.string.soso_subtitles_waiting)
    SubtitleSearch.Heard -> stringResource(R.string.soso_subtitles_heard)
    SubtitleSearch.CutAnew -> stringResource(R.string.soso_subtitles_dubbed)
    SubtitleSearch.Looking -> stringResource(R.string.soso_subtitles_looking)
    is SubtitleSearch.Found -> stringResource(R.string.soso_subtitles_found, languageName(search.language).orEmpty())
    is SubtitleSearch.NotFound -> stringResource(R.string.soso_subtitles_not_found, search.languages.mapNotNull { languageName(it) }.joinToString(", "))
    SubtitleSearch.NoKey -> stringResource(R.string.soso_subtitles_no_key)
    SubtitleSearch.Refused -> stringResource(R.string.soso_subtitles_refused)
    SubtitleSearch.Unreachable -> stringResource(R.string.soso_subtitles_unreachable)
}

private const val NEWS_MS = 5_000L

/** Says for a moment how the search ended. */
@Composable
private fun SubtitleNews(search: SubtitleSearch) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(search) {
        // Without a key nothing was asked for: the menu says it, and not each episode.
        shown = search is SubtitleSearch.Found || search is SubtitleSearch.NotFound || search == SubtitleSearch.Refused
        if (shown) { delay(NEWS_MS); shown = false }
    }
    if (!shown) return
    SosoUnits {
        Box(Modifier.offset(x = u(4), y = u(4)).clip(RoundedCornerShape(u(0.9))).background(SosoColors.Panel.copy(alpha = 0.92f)).padding(horizontal = u(1.6), vertical = u(1))) {
            Line(wordsOf(search).orEmpty(), 1.5, weight = 500)
        }
    }
}
