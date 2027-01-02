package tv.own.owntv.soso.player

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.soso.live.DirectViewModel
import tv.own.owntv.soso.live.LiveGroup
import tv.own.owntv.soso.live.LiveVersion
import tv.own.owntv.soso.live.versionName
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.LogoPanel
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.clockText
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberNow
import tv.own.owntv.soso.ui.rememberPageKeys

private enum class Shown { NOTHING, NAME, BAR, LIST, QUALITY, TRACKS }

private const val NAME_MS = 4_000L
/** How long the first keys are left alone once a channel is opened, and while its picture is still on its way. */
private const val HASTE_MS = 1_500L
private const val OPENING_MS = 4_000L

private const val BAR_MS = 8_000L

/**
 * Everything drawn over a live channel, and every key pressed while it plays. OK brings the bar, left the
 * channels of its bouquet, left again the bouquets. Back closes what is open, then the channel.
 * [onPlay] with no version takes the best one, or the one chosen before.
 */
@Composable
fun LiveControls(
    engine: PlaybackEngine,
    channels: List<LiveGroup>,
    onPlay: (LiveGroup, List<LiveGroup>, LiveVersion?) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    liveVm: LiveViewModel = koinViewModel(),
    directVm: DirectViewModel = koinViewModel(),
) {
    val channel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val versions by directVm.versions.collectAsStateWithLifecycle()
    val favorites by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val programmes by liveVm.nowPlaying.collectAsStateWithLifecycle()
    val listed by directVm.state.collectAsStateWithLifecycle()
    val atEdge by liveVm.nowNext.collectAsStateWithLifecycle()
    val inArchive by liveVm.archiveNowNext.collectAsStateWithLifecycle()
    val behind by liveVm.timeshiftOffsetSec.collectAsStateWithLifecycle()
    val watching by liveVm.watchingWallMs.collectAsStateWithLifecycle()
    val rewinds by liveVm.canRewindLive.collectAsStateWithLifecycle()
    val error by engine.error.collectAsStateWithLifecycle()
    val waiting by engine.buffering.collectAsStateWithLifecycle()
    val backOff by engine.providerBackOff.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val playing = channel
    val group = channels.firstOrNull { it.holds(playing?.id) }
    val since = remember { SystemClock.uptimeMillis() }
    var shown by remember { mutableStateOf(Shown.NAME) }
    var at by remember { mutableIntStateOf(0) }
    var touched by remember { mutableIntStateOf(0) }
    // Set again each time the list opens: the channel may have changed since.
    var opened by remember { mutableIntStateOf(0) }
    var line by remember(listed.page, opened) { mutableIntStateOf(directVm.lineOf(listed.page)) }

    LaunchedEffect(playing?.id) { if (shown == Shown.NOTHING) shown = Shown.NAME }
    LaunchedEffect(shown, touched, playing?.id) {
        delay(when (shown) { Shown.NAME -> NAME_MS; Shown.BAR -> BAR_MS; else -> return@LaunchedEffect })
        shown = Shown.NOTHING
    }
    val minute = rememberNow()
    LaunchedEffect(shown == Shown.LIST, listed.channels, line, minute) {
        if (shown != Shown.LIST) return@LaunchedEffect
        delay(150)
        liveVm.ensureNowPlaying(listed.channels.subList((line - 8).coerceIn(0, listed.channels.size), (line + 9).coerceAtMost(listed.channels.size)).map { it.versions.first().item })
    }

    fun show(what: Shown, line: Int = 0) { at = line; shown = what }
    fun close() { shown = Shown.NOTHING }
    /** Just opened: a key pressed in haste after OK does not change the channel, which a slow television would open for nothing. */
    fun opening() = SystemClock.uptimeMillis() - since < if (waiting) OPENING_MS else HASTE_MS
    fun zap(step: Int) {
        if (!opening()) liveVm.zap(step)
        show(Shown.NAME)
    }
    fun openList() {
        scope.launch {
            playing?.let { directVm.reveal(it.id) }
            opened++
            show(Shown.LIST)
        }
    }
    fun press(i: Int) {
        if (listed.page is DirectPage.Channels) {
            val wanted = listed.channels.getOrNull(i) ?: return
            directVm.rememberLine(listed.page, i)
            show(Shown.NAME)
            if (!wanted.holds(playing?.id)) onPlay(wanted, listed.channels, null)
        } else {
            listed.choices.getOrNull(i)?.let { directVm.open(it.row.opens, i) }
        }
    }

    val guide = if (behind != null) inArchive else atEdge
    val now = guide?.now
    val clock = watching ?: minute
    val current = group?.versions?.firstOrNull { it.item.id == playing?.id }

    // Several categories can hold the same version: it is offered once.
    val offered = group?.versions.orEmpty().map { versionName(it) to it }.distinctBy { it.first }
    val qualities = if (group == null) emptyList() else {
        listOf(MenuLine(stringResource(R.string.soso_direct_action_auto), group.id !in versions) { directVm.chooseVersion(group, null); close(); onPlay(group, channels, group.versions.first()) }) +
            offered.map { (name, version) ->
                MenuLine(name, versions[group.id] == version.item.id) { directVm.chooseVersion(group, version); close(); onPlay(group, channels, version) }
            }
    }
    val tracks = if (shown == Shown.TRACKS) trackLines(engine, ::close) else emptyList()

    val pills = buildList {
        add(BarPill(stringResource(R.string.soso_player_channels), SosoIcon.TV, run = ::openList))
        if (behind != null) {
            add(BarPill(stringResource(R.string.soso_player_live), SosoIcon.PLAY) { liveVm.goToLive() })
            add(BarPill(stringResource(R.string.soso_player_back_30), SosoIcon.BACK) { liveVm.rewindLive() })
            add(BarPill(stringResource(R.string.soso_player_forward_30)) { liveVm.forwardLive() })
        } else if (rewinds && now != null) {
            add(BarPill(stringResource(R.string.soso_player_restart), SosoIcon.BACK) {
                scope.launch { liveVm.currentProgrammeStart()?.let { liveVm.jumpBackTo(it.offsetSec(System.currentTimeMillis())) } }
            })
        }
        if (offered.size > 1) add(BarPill(stringResource(R.string.soso_player_quality), SosoIcon.SCREEN) { show(Shown.QUALITY, qualities.indexOfFirst { it.on == true }.coerceAtLeast(0)) })
        add(BarPill(stringResource(R.string.soso_player_tracks), SosoIcon.SOUND) { show(Shown.TRACKS) })
        val favorite = group?.versions.orEmpty().filter { it.item.id in favorites }
        add(BarPill(stringResource(R.string.soso_direct_action_favorite), SosoIcon.STAR, on = favorite.isNotEmpty()) {
            if (favorite.isEmpty()) playing?.let(liveVm::toggleFavorite) else favorite.forEach { liveVm.toggleFavorite(it.item) }
        })
    }
    val failed = error != null
    val repairs = buildList {
        add(BarPill(stringResource(R.string.soso_player_retry), SosoIcon.UPDATE) { engine.retry() })
        if (offered.size > 1) add(BarPill(stringResource(R.string.soso_player_quality), SosoIcon.SCREEN) { show(Shown.QUALITY) })
        add(BarPill(stringResource(R.string.soso_player_channels), SosoIcon.TV, run = ::openList))
    }
    LaunchedEffect(failed) { if (failed && shown != Shown.LIST) { at = 0; close() } }

    /** The buttons the keys act on, when it is not a list. */
    val row = if (shown == Shown.BAR) pills else if (failed && (shown == Shown.NOTHING || shown == Shown.NAME)) repairs else null
    val menu = when (shown) { Shown.QUALITY -> qualities; Shown.TRACKS -> tracks; else -> null }
    val keys = rememberPageKeys()

    BackHandler { if (shown == Shown.NOTHING || shown == Shown.NAME) onExit() else close() }

    Box(
        modifier.fillMaxSize().pageKeys(
            keys, said = playing?.name.orEmpty(),
            move = { key ->
                touched++
                when {
                    shown == Shown.LIST -> when (key) {
                        Key.DirectionUp, Key.DirectionDown -> {
                            val size = if (listed.page is DirectPage.Channels) listed.channels.size else listed.choices.size
                            line = (line + if (key == Key.DirectionUp) -1 else 1).coerceIn(0, (size - 1).coerceAtLeast(0))
                            directVm.rememberLine(listed.page, line)
                        }
                        Key.DirectionLeft -> directVm.back()
                        else -> if (listed.page is DirectPage.Channels) close() else press(line)
                    }
                    menu != null -> when (key) {
                        Key.DirectionUp -> at = (at - 1).coerceAtLeast(0)
                        Key.DirectionDown -> at = (at + 1).coerceAtMost((menu.size - 1).coerceAtLeast(0))
                        Key.DirectionLeft -> close()
                        else -> Unit
                    }
                    row != null && (key == Key.DirectionLeft || key == Key.DirectionRight) ->
                        at = (at + if (key == Key.DirectionLeft) -1 else 1).coerceIn(0, row.lastIndex)
                    shown == Shown.BAR -> if (key == Key.DirectionDown) close()
                    // The same way as in the list of channels. CH+ and CH- follow the numbers.
                    key == Key.DirectionUp -> zap(-1)
                    key == Key.DirectionDown -> zap(1)
                    key == Key.DirectionLeft -> openList()
                    else -> show(Shown.BAR)
                }
            },
            press = {
                touched++
                when {
                    shown == Shown.LIST -> press(line)
                    menu != null -> menu.getOrNull(at)?.run?.invoke()
                    row != null -> row.getOrNull(at)?.run?.invoke()
                    else -> show(Shown.BAR)
                }
            },
            other = { e ->
                val step = when (e.key) { Key.ChannelUp, Key.MediaNext -> 1; Key.ChannelDown, Key.MediaPrevious -> -1; else -> 0 }
                val acts = step != 0 || e.key == Key.MediaPlayPause || (behind != null && (e.key == Key.MediaRewind || e.key == Key.MediaFastForward))
                if (acts && e.type == KeyEventType.KeyDown) when {
                    step != 0 -> zap(step)
                    e.key == Key.MediaPlayPause -> engine.togglePlayPause()
                    e.key == Key.MediaRewind -> liveVm.rewindLive()
                    else -> liveVm.forwardLive()
                }
                acts
            },
        ),
    ) {
        if (lasting(waiting && !failed)) Turning(text = backOff?.let { stringResource(R.string.soso_player_source_waits, it.secondsLeft) })
        if (failed && (shown == Shown.NOTHING || shown == Shown.NAME)) {
            PlayerNotice(stringResource(R.string.soso_player_channel_failed, group?.title ?: playing?.name.orEmpty()), stringResource(R.string.soso_player_channel_failed_text), repairs, at)
        }
        if (shown == Shown.BAR || shown == Shown.NAME) {
            val title = group?.title ?: playing?.name.orEmpty()
            val ago = behind
            PlayerBar(
                BarText(
                    title = title,
                    badge = if (ago != null) stringResource(R.string.soso_player_behind, clockOf(ago * 1000L)) else current?.let { versionName(it) },
                    line = now?.title ?: stringResource(R.string.soso_direct_no_guide),
                    after = guide?.next?.takeIf { shown == Shown.BAR }?.let { stringResource(R.string.soso_direct_next, clockText(it.startMs), it.title) },
                    start = now?.let { clockText(it.startMs) },
                    end = now?.let { clockText(it.stopMs) },
                    part = now?.takeIf { it.stopMs > it.startMs }?.let { (clock - it.startMs).toFloat() / (it.stopMs - it.startMs) },
                ),
                if (shown == Shown.BAR) pills else emptyList(), at,
            ) { LogoPanel(title, playing?.displayLogoUrl, Modifier.fillMaxSize(), 4.4, textSize = 1.3) }
        }
        if (shown == Shown.LIST) ChannelSheet(listed, line, playing?.id, programmes, { line = it; press(it) })
        menu?.let { PlayerMenu(stringResource(if (shown == Shown.QUALITY) R.string.soso_player_quality else R.string.soso_player_tracks), it, at) }
    }
}
