package tv.own.owntv.soso.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.soso.player.MenuLine
import tv.own.owntv.soso.player.PlayerMenu
import tv.own.owntv.soso.sort.Bouquet
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.LineShadows
import tv.own.owntv.soso.ui.LogoPanel
import tv.own.owntv.soso.ui.RowArtView
import tv.own.owntv.soso.ui.SheetLine
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.WaitingCard
import tv.own.owntv.soso.ui.clockText
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberNow
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u

/** A programme as Direct shows it. */
data class Programme(val title: String, val startMs: Long, val stopMs: Long)

/** The channel on the right: the one focused, or the last one while a list of categories is up. */
data class Shown(val group: LiveGroup, val now: Programme?, val next: Programme?)

/** What the screen can ask for. */
class DirectActions(
    val open: (DirectPage, Int) -> Unit,
    val back: () -> Unit,
    val rememberLine: (DirectPage, Int) -> Unit,
    val focused: (LiveGroup) -> Unit,
    val watch: (LiveGroup) -> Unit,
    val toggleFavorite: (LiveGroup) -> Unit,
    val chooseVersion: (LiveGroup, LiveVersion?) -> Unit,
    val hide: (LiveGroup) -> Unit,
    val listed: (List<ChannelEntity>) -> Unit,
)

@Composable
fun DirectScreen(
    profileName: String,
    onWatch: (LiveGroup, List<LiveGroup>) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    vm: DirectViewModel = koinViewModel(),
    liveVm: LiveViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val stack by vm.stack.collectAsStateWithLifecycle()
    val versions by vm.versions.collectAsStateWithLifecycle()
    val favorites by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val playing by liveVm.nowPlaying.collectAsStateWithLifecycle()
    val nowNext by liveVm.nowNext.collectAsStateWithLifecycle()
    val channel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val armed by liveVm.previewArmed.collectAsStateWithLifecycle()
    val blocked by liveVm.previewBlockedSingleSession.collectAsStateWithLifecycle()

    var shownGroup by remember { mutableStateOf<LiveGroup?>(null) }
    val current = channel
    // Back from full screen after CH+: the channel now playing, not the one the player was opened on.
    val group = shownGroup?.takeIf { g -> current == null || g.versions.any { it.item.id == current.id } }
        ?: state.channels.firstOrNull { g -> g.versions.any { it.item.id == current?.id } }

    LaunchedEffect(current?.id, armed) {
        if (current == null || !armed) return@LaunchedEffect
        // Going down a list opens no stream for the channels passed.
        delay(700)
        liveVm.playPreview(current)
    }

    val latest by rememberUpdatedState(state)
    val latestVersions by rememberUpdatedState(versions)
    val latestFavorites by rememberUpdatedState(favorites)
    val actions = remember(vm, liveVm) {
        DirectActions(
            open = vm::open,
            back = { if (!vm.back()) onLeave() },
            rememberLine = vm::rememberLine,
            focused = { g -> shownGroup = g; liveVm.onChannelFocused(g.pick(latestVersions).item) },
            watch = { g -> onWatch(g, latest.channels) },
            toggleFavorite = { g ->
                val marked = g.versions.filter { it.item.id in latestFavorites }
                if (marked.isEmpty()) liveVm.toggleFavorite(g.pick(latestVersions).item) else marked.forEach { liveVm.toggleFavorite(it.item) }
            },
            chooseVersion = { g, version ->
                vm.chooseVersion(g, version)
                liveVm.onChannelFocused((version ?: g.versions.first()).item)
            },
            hide = { g -> g.versions.forEach { liveVm.hideChannel(it.item) } },
            listed = liveVm::ensureNowPlaying,
        )
    }

    DirectContent(
        state = state,
        path = stack,
        profileName = profileName,
        versions = versions,
        favorites = favorites,
        playing = playing,
        shown = group?.let { Shown(it, nowNext?.now?.programme(), nowNext?.next?.programme()) },
        lineOf = vm::lineOf,
        actions = actions,
        modifier = modifier,
    ) {
        val engineState by liveVm.previewEngine.state.collectAsStateWithLifecycle()
        if (engineState == LivePreviewEngine.State.LOADING || engineState == LivePreviewEngine.State.PLAYING) {
            ExoPreviewSurface(liveVm.previewEngine, Modifier.fillMaxSize())
        }
        val message = when {
            blocked -> R.string.soso_direct_single_stream
            engineState == LivePreviewEngine.State.ERROR -> R.string.soso_direct_unavailable
            else -> null
        }
        message?.let {
            Line(stringResource(it), 1.4, Modifier.align(Alignment.BottomCenter).padding(bottom = u(1.4)), color = SosoColors.Soft)
        }
    }
}

private fun XtEpgEntry.programme() = Programme(title, startMs, stopMs)

/** The page without its data sources, so that it can be drawn with sample channels. */
@Composable
fun DirectContent(
    state: DirectState,
    path: List<DirectPage>,
    profileName: String,
    versions: Map<String, Long>,
    favorites: Set<Long>,
    playing: Map<Long, String>,
    shown: Shown?,
    lineOf: (DirectPage) -> Int,
    actions: DirectActions,
    modifier: Modifier = Modifier,
    video: @Composable BoxScope.() -> Unit = {},
) {
    val page = state.page
    val onChannels = page is DirectPage.Channels
    val size = if (onChannels) state.channels.size else state.choices.size
    val last = (size - 1).coerceAtLeast(0)
    var line by remember(page) { mutableIntStateOf(lineOf(page)) }
    var top by remember(page) { mutableIntStateOf(line - LINES / 2) }
    val at = line.coerceIn(0, last)
    // The list follows the remote at once, however fast it goes: the chosen line is never out of sight.
    val first = topFor(at, top, size)
    val group = if (onChannels) state.channels.getOrNull(at) else null
    var options by remember(page) { mutableStateOf<LiveGroup?>(null) }
    var option by remember { mutableIntStateOf(0) }
    // Once a channel is opened, the keys pressed before the player is there are not for this list.
    var left by remember { mutableStateOf(false) }

    LaunchedEffect(page, at, group?.id, size) {
        if (size == 0) return@LaunchedEffect
        actions.rememberLine(page, at)
        group?.let(actions.focused)
    }

    fun press(i: Int) {
        line = i
        actions.rememberLine(page, i)
        if (onChannels) state.channels.getOrNull(i)?.let { left = true; actions.watch(it) }
        else state.choices.getOrNull(i)?.let { actions.open(it.row.opens, i) }
    }
    val menu = options?.let { optionsOf(it, versions, favorites, actions) { options = null } }
    fun move(key: Key) {
        when {
            left -> Unit
            menu != null -> when (key) {
                Key.DirectionUp -> option = (option - 1).coerceAtLeast(0)
                Key.DirectionDown -> option = (option + 1).coerceAtMost(menu.lastIndex)
                Key.DirectionLeft -> options = null
            }
            key == Key.DirectionUp || key == Key.DirectionDown -> {
                line = (at + if (key == Key.DirectionUp) -1 else 1).coerceIn(0, last)
                top = topFor(line, first, size)
            }
            onChannels -> {
                val step = if (key == Key.DirectionLeft) -LINES else LINES
                line = (at + step).coerceIn(0, last)
                top = topFor(line, first + step, size)
            }
            key == Key.DirectionLeft -> if (page != DirectPage.First) actions.back()
            else -> press(at)
        }
    }

    BackHandler { if (options != null) options = null else actions.back() }

    val keys = rememberPageKeys()
    val said = menu?.getOrNull(option)?.name ?: group?.title ?: state.choices.getOrNull(at)?.let { titleOf(it.row, page) }.orEmpty()
    SosoScreen(
        title = path.map { titleOf(it) }.joinToString("  ›  "),
        profile = profileName,
        hint = stringResource(
            when {
                menu != null -> R.string.soso_direct_hint_actions
                onChannels -> R.string.soso_direct_hint_channels
                else -> R.string.soso_direct_hint_categories
            },
        ),
        modifier = modifier.pageKeys(
            keys, said, ::move,
            press = { if (menu != null) menu.getOrNull(option)?.run?.invoke() else if (!left && size > 0) press(at) },
            hold = { if (menu == null && !left && group != null) { option = 0; options = group } },
        ),
        hintAtStart = true,
    ) {
        Box(Modifier.offset(x = u(4), y = u(8.2)).width(u(36)).height(u(43.8))) {
            when {
                size > 0 -> DirectList(state, at, first, versions, favorites, playing, actions.listed, ::press)
                state.loading -> Box(Modifier.padding(u(0.8))) { LineShadows() }
                else -> {
                    val message = when {
                        page == DirectPage.First -> R.string.soso_direct_no_source
                        isFavorites(page) -> R.string.soso_direct_no_favorite
                        else -> R.string.soso_direct_no_channel
                    }
                    Text(stringResource(message), Modifier.padding(u(0.8)), color = SosoColors.Soft, style = sosoText(1.7, line = 1.5))
                }
            }
        }
        if (state.loading && shown == null) {
            WaitingCard(R.drawable.soso_face_direct, stringResource(R.string.soso_direct_loading), stringResource(R.string.soso_wait_source), null, Modifier.offset(x = u(50), y = u(16)))
        }
        if (shown != null) {
            Column(Modifier.offset(x = u(43), y = u(8.2)).width(u(53))) { Preview(shown, versions, onChannels, video) }
        }
        if (onChannels && size > LINES) {
            Line(stringResource(R.string.soso_direct_page, at / LINES + 1, (size + LINES - 1) / LINES), 1.3, Modifier.align(Alignment.BottomEnd).padding(end = u(4), bottom = u(1.6)), color = SosoColors.Faint)
        }
        if (menu != null) PlayerMenu(options?.title.orEmpty(), menu, option.coerceIn(0, menu.lastIndex))
    }
}

/** Lines of the list on screen, which is also how far left and right go. */
internal const val LINES = 8

/** The first line to show for [line] to be in sight, with one more on each side of it, moving [top] as little as possible. */
internal fun topFor(line: Int, top: Int, size: Int): Int = when {
    line < top + 1 -> line - 1
    line > top + LINES - 2 -> line - LINES + 2
    else -> top
}.coerceIn(0, (size - LINES).coerceAtLeast(0))

/** What a long press on a channel offers: its qualities, then what can be done with it. */
@Composable
private fun optionsOf(group: LiveGroup, versions: Map<String, Long>, favorites: Set<Long>, actions: DirectActions, done: () -> Unit): List<MenuLine> {
    // Several categories can hold the same version: it is offered once.
    val offered = group.versions.map { versionName(it) to it }.distinctBy { it.first }
    val chosen = versions[group.id]
    val quality = stringResource(R.string.soso_player_quality)
    val automatic = stringResource(R.string.soso_direct_auto_quality, offered.first().first)
    val own = stringResource(R.string.soso_direct_options)
    val favorite = stringResource(if (group.versions.any { it.item.id in favorites }) R.string.soso_direct_unfavorite else R.string.soso_direct_to_favorites)
    val hide = stringResource(R.string.soso_direct_action_hide)
    return buildList {
        if (offered.size > 1) {
            add(MenuLine(automatic, chosen == null, quality) { done(); actions.chooseVersion(group, null) })
            offered.forEach { (name, version) -> add(MenuLine(name, chosen == version.item.id) { done(); actions.chooseVersion(group, version) }) }
        }
        add(MenuLine(favorite, null, own) { done(); actions.toggleFavorite(group) })
        add(MenuLine(hide, null) { done(); actions.hide(group) })
    }
}

@Composable
private fun DirectList(
    state: DirectState,
    at: Int,
    first: Int,
    versions: Map<String, Long>,
    favorites: Set<Long>,
    playing: Map<Long, String>,
    onListed: (List<ChannelEntity>) -> Unit,
    onTap: (Int) -> Unit,
) {
    val page = state.page
    val list = remember(page) { LazyListState(first) }
    LaunchedEffect(list, first) { list.scrollToItem(first) }

    if (page is DirectPage.Channels) {
        // Each minute too: what was on ends while the list stays open.
        val minute = rememberNow()
        LaunchedEffect(page, minute, first, state.channels) {
            delay(150)
            onListed(state.channels.drop(first).take(LINES + 1).map { it.versions.first().item })
        }
    }

    LazyColumn(Modifier.fillMaxSize(), list, verticalArrangement = Arrangement.spacedBy(u(0.3)), userScrollEnabled = false) {
        if (page is DirectPage.Channels) {
            itemsIndexed(state.channels, key = { _, g -> g.id }) { i, group ->
                SheetLine(i == at, onTap = { onTap(i) }) {
                    LogoPanel(group.title, group.versions.first().item.displayLogoUrl, Modifier.width(u(6)).height(u(3.9)).clip(RoundedCornerShape(u(0.5))), 3.0, textSize = 1.0)
                    val best = group.pick(versions).item
                    Names("${i + 1}. ${group.title}", playing[best.id] ?: group.versions.firstNotNullOfOrNull { playing[it.item.id] })
                    if (group.versions.any { it.item.id in favorites }) SosoIconView(SosoIcon.STAR, u(1.7), color = SosoColors.Gold, filled = true)
                }
            }
        } else {
            itemsIndexed(state.choices, key = { _, c -> c.row.opens.toString() }) { i, choice ->
                SheetLine(i == at, onTap = { onTap(i) }) {
                    RowArtView(artOf(choice.row))
                    Names(titleOf(choice.row, page), subtitleOf(choice.row))
                    Line(amountOf(choice), 1.3, weight = 500, color = SosoColors.Soft)
                }
            }
        }
    }
}

private fun isFavorites(page: DirectPage) = page == DirectPage.Channels(Bouquet.Favorites)

@Composable
private fun RowScope.Names(title: String, sub: String?) {
    Column(Modifier.weight(1f)) {
        Line(title, 1.7, weight = 500)
        if (!sub.isNullOrBlank()) Line(sub, 1.25, color = SosoColors.Soft)
    }
}

@Composable
private fun Preview(shown: Shown, versions: Map<String, Long>, onChannels: Boolean, video: @Composable BoxScope.() -> Unit) {
    val picked = shown.group.pick(versions)
    Box(Modifier.width(u(53)).height(u(29.8)).background(SosoColors.Panel), contentAlignment = Alignment.Center) {
        LogoPanel(shown.group.title, picked.item.displayLogoUrl, Modifier.fillMaxSize(), 11.0, textSize = 2.8)
        video()
    }
    Row(Modifier.padding(top = u(1.2)).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u(1.2)), verticalAlignment = Alignment.CenterVertically) {
        Line(shown.group.title, 2.2, Modifier.weight(1f, fill = false), 600)
        if (onChannels) {
            val name = versionName(picked)
            val automatic = shown.group.id !in versions
            Line(if (automatic) stringResource(R.string.soso_direct_auto_quality, name) else name, 1.5, color = SosoColors.Gold)
        }
    }
    val now = shown.now
    Line(now?.title ?: stringResource(R.string.soso_direct_no_guide), 1.6, Modifier.padding(top = u(0.4)), color = SosoColors.Soft)
    if (now != null && now.stopMs > now.startMs) {
        val done = ((rememberNow() - now.startMs).toFloat() / (now.stopMs - now.startMs)).coerceIn(0f, 1f)
        Row(Modifier.padding(top = u(0.6)).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u(1.2)), verticalAlignment = Alignment.CenterVertically) {
            Line(clockText(now.startMs), 1.35, color = SosoColors.Soft)
            Box(Modifier.weight(1f).height(u(0.5)).background(SosoColors.Track, CircleShape)) {
                Box(Modifier.fillMaxWidth(done).fillMaxHeight().background(SosoColors.Gold, CircleShape))
            }
            Line(clockText(now.stopMs), 1.35, color = SosoColors.Soft)
        }
    }
    shown.next?.let { Line(stringResource(R.string.soso_direct_next, clockText(it.startMs), it.title), 1.4, Modifier.padding(top = u(0.5)), color = SosoColors.Faint) }
}

@Composable
fun versionName(version: LiveVersion): String {
    var name = stringResource(nameOf(version.name.quality))
    if (version.name.hevc) name = stringResource(R.string.soso_quality_light, name)
    return if (version.name.backup) stringResource(R.string.soso_quality_backup, name) else name
}
