package tv.own.owntv.soso.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.soso.sort.Bouquet
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.clockText
import tv.own.owntv.soso.ui.rememberNow
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.soso.ui.requestFocusRetrying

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
    previewEnabled: Boolean,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onFocused: () -> Unit,
    onWatch: (ChannelEntity, List<ChannelEntity>) -> Unit,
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
    val previewSetting by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val armed by liveVm.previewArmed.collectAsStateWithLifecycle()
    val blocked by liveVm.previewBlockedSingleSession.collectAsStateWithLifecycle()

    var shownGroup by remember { mutableStateOf<LiveGroup?>(null) }
    val current = channel
    // Back from full screen after CH+: the channel now playing, not the one the player was opened on.
    val group = shownGroup?.takeIf { g -> current == null || g.versions.any { it.item.id == current.id } }
        ?: state.channels.firstOrNull { g -> g.versions.any { it.item.id == current?.id } }

    val showVideo = previewEnabled && previewSetting
    LaunchedEffect(current?.id, showVideo, armed) {
        if (current == null || !showVideo || !armed) return@LaunchedEffect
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
            watch = { g -> onWatch(g.pick(latestVersions).item, latest.channels.map { it.pick(latestVersions).item }) },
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
        restoreFocus = restoreFocus,
        onRestored = onRestored,
        playingId = current?.id,
        modifier = modifier.onFocusChanged { if (it.hasFocus) onFocused() },
    ) {
        val engineState by liveVm.previewEngine.state.collectAsStateWithLifecycle()
        if (showVideo && (engineState == LivePreviewEngine.State.LOADING || engineState == LivePreviewEngine.State.PLAYING)) {
            ExoPreviewSurface(liveVm.previewEngine, Modifier.fillMaxSize())
        }
        val message = when {
            blocked -> R.string.soso_direct_single_stream
            showVideo && engineState == LivePreviewEngine.State.ERROR -> R.string.soso_direct_unavailable
            else -> null
        }
        message?.let {
            Line(stringResource(it), 1.4, Modifier.align(Alignment.BottomCenter).padding(bottom = u(1.4)), color = SosoColors.Soft)
        }
    }
}

private fun XtEpgEntry.programme() = Programme(title, startMs, stopMs)

/**
 * Whether focus arriving on a line means something. When lines are replaced, focus lands for a moment on whichever is
 * left, and that must not become the line to come back to.
 */
private class Settled(var on: Boolean = false)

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
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    playingId: Long? = null,
    video: @Composable BoxScope.() -> Unit = {},
) {
    val listFocus = remember { FocusRequester() }
    val settled = remember { Settled() }
    val actionFocus = remember { FocusRequester() }
    var inActions by remember { mutableStateOf(false) }
    val onChannels = state.page is DirectPage.Channels
    val titles = path.map { titleOf(it) }

    BackHandler { if (inActions) listFocus.requestFocus() else actions.back() }

    SosoScreen(
        title = titles.joinToString("  ›  "),
        profile = profileName,
        hint = stringResource(
            when {
                inActions -> R.string.soso_direct_hint_actions
                onChannels -> R.string.soso_direct_hint_channels
                else -> R.string.soso_direct_hint_categories
            },
        ),
        modifier = modifier,
        hintAtStart = true,
    ) {
        Box(Modifier.offset(x = u(4), y = u(8.2)).width(u(36)).height(u(43.8))) {
            DirectList(state, versions, favorites, playing, lineOf, actions, listFocus, settled, actionFocus, playingId, restoreFocus, onRestored)
        }
        if (shown != null) {
            Column(Modifier.offset(x = u(43), y = u(8.2)).width(u(53))) {
                Preview(shown, versions, onChannels, video)
                if (onChannels) {
                    Actions(
                        shown.group, versions, favorites, actions, actionFocus,
                        onLeave = { listFocus.requestFocus() },
                        onHide = {
                            listFocus.requestFocus()
                            settled.on = false
                            actions.hide(shown.group)
                        },
                        modifier = Modifier.padding(top = u(1.3)).onFocusChanged { inActions = it.hasFocus },
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectList(
    state: DirectState,
    versions: Map<String, Long>,
    favorites: Set<Long>,
    playing: Map<Long, String>,
    lineOf: (DirectPage) -> Int,
    actions: DirectActions,
    listFocus: FocusRequester,
    settled: Settled,
    actionFocus: FocusRequester,
    playingId: Long?,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
) {
    val page = state.page
    val size = if (page is DirectPage.Channels) state.channels.size else state.choices.size
    val listState = rememberLazyListState()
    // The line that takes focus when focus comes back to the list.
    var line by remember(page) {
        settled.on = false
        mutableIntStateOf(lineOf(page))
    }
    // The focus may already be there, in which case the line itself says nothing.
    fun landed() {
        settled.on = true
        actions.rememberLine(page, line)
        if (page is DirectPage.Channels) state.channels.getOrNull(line)?.let(actions.focused)
    }

    if (size == 0) {
        // Keeps the focus while there is nothing to put it on, so that Back still works.
        val message = when {
            state.loading -> R.string.soso_direct_loading
            page == DirectPage.First -> R.string.soso_direct_no_source
            isFavorites(page) -> R.string.soso_direct_no_favorite
            else -> R.string.soso_direct_no_channel
        }
        Box(
            Modifier.fillMaxSize().focusRequester(listFocus)
                .onPreviewKeyEvent { e -> (e.key == Key.DirectionLeft).also { if (it && e.type == KeyEventType.KeyDown && page != DirectPage.First) actions.back() } }
                .clickable(remember { MutableInteractionSource() }, null) {}
                .padding(u(0.8)),
        ) { Text(stringResource(message), color = SosoColors.Soft, style = sosoText(1.7, line = 1.5)) }
        LaunchedEffect(page, state.loading) { requestFocusRetrying(listFocus) }
        return
    }

    // Only a new page moves the focus: a list that is read again in place leaves it where it is.
    LaunchedEffect(page, restoreFocus) {
        val zapped = if (restoreFocus && page is DirectPage.Channels) state.channels.indexOfFirst { g -> g.versions.any { it.item.id == playingId } } else -1
        line = (if (zapped >= 0) zapped else line).coerceIn(0, size - 1)
        listState.scrollToItem((line - 3).coerceAtLeast(0))
        requestFocusRetrying(listFocus)
        landed()
        if (restoreFocus) onRestored()
    }
    // A hidden channel takes its line with it.
    LaunchedEffect(size) {
        if (line >= size || !settled.on) {
            line = line.coerceAtMost(size - 1)
            requestFocusRetrying(listFocus)
            landed()
        }
    }

    if (page is DirectPage.Channels) {
        val latest by rememberUpdatedState(state.channels)
        LaunchedEffect(page) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.index } }.collectLatest { visible ->
                delay(150)
                actions.listed(visible.mapNotNull { latest.getOrNull(it)?.versions?.first()?.item })
            }
        }
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(u(0.3)),
        modifier = Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            if (e.key == Key.DirectionUp || e.key == Key.DirectionDown) settled.on = true
            when (e.key) {
                Key.DirectionLeft -> {
                    if (e.type == KeyEventType.KeyDown && page != DirectPage.First) actions.back()
                    true
                }
                Key.DirectionRight -> {
                    if (e.type == KeyEventType.KeyDown) {
                        if (page is DirectPage.Channels) runCatching { actionFocus.requestFocus() }
                        else state.choices.getOrNull(line)?.let { actions.open(it.row.opens, line) }
                    }
                    true
                }
                else -> false
            }
        },
    ) {
        if (page is DirectPage.Channels) {
            itemsIndexed(state.channels, key = { _, g -> g.id }) { i, group ->
                DirectLine(
                    selected = i == line,
                    focus = listFocus,
                    onFocused = { if (settled.on) { line = i; actions.rememberLine(page, i); actions.focused(group) } },
                    onClick = { actions.watch(group) },
                ) {
                    ChannelLogoTile(
                        group.versions.first().item.displayLogoUrl,
                        Modifier.width(u(5)).height(u(3.4)).clip(RoundedCornerShape(u(0.5))),
                        fill = SosoColors.Chip,
                    ) { Line(monogram(group.title), 1.2, weight = 700) }
                    val best = group.pick(versions).item
                    Names("${i + 1}. ${group.title}", playing[best.id] ?: group.versions.firstNotNullOfOrNull { playing[it.item.id] })
                    if (group.versions.any { it.item.id in favorites }) SosoIconView(SosoIcon.STAR, u(1.7), color = SosoColors.Gold, filled = true)
                }
            }
        } else {
            itemsIndexed(state.choices, key = { _, c -> c.row.opens.toString() }) { i, choice ->
                DirectLine(
                    selected = i == line,
                    focus = listFocus,
                    onFocused = { if (settled.on) { line = i; actions.rememberLine(page, i) } },
                    onClick = { actions.open(choice.row.opens, i) },
                ) {
                    Art(artOf(choice.row))
                    Names(titleOf(choice.row, page), subtitleOf(choice.row))
                    val more = choice.row.opens !is DirectPage.Channels
                    Line("${choice.count}" + if (more) "  ›" else "", 1.3, weight = 500, color = SosoColors.Soft)
                }
            }
        }
    }
}

private fun isFavorites(page: DirectPage) = page == DirectPage.Channels(Bouquet.Favorites)

@Composable
private fun DirectLine(selected: Boolean, focus: FocusRequester, onFocused: () -> Unit, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(u(0.7))
    Row(
        Modifier.fillMaxWidth().height(u(5.1))
            .then(if (selected) Modifier.focusRequester(focus) else Modifier)
            .onFocusChanged { if (it.isFocused && !focused) onFocused(); focused = it.isFocused }
            .clip(shape)
            .background(if (focused) SosoColors.Wine else if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .then(if (focused) Modifier.border(u(0.25), SosoColors.Gold, shape) else Modifier)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
            .padding(start = u(0.8), end = u(1.2)),
        horizontalArrangement = Arrangement.spacedBy(u(1.2)),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun RowScope.Names(title: String, sub: String?) {
    Column(Modifier.weight(1f)) {
        Line(title, 1.7, weight = 500)
        if (!sub.isNullOrBlank()) Line(sub, 1.25, color = SosoColors.Soft)
    }
}

@Composable
private fun Art(art: DirectArt) {
    when (art) {
        is DirectArt.Picture -> Image(painterResource(art.id), null, Modifier.size(u(3.7)).clip(CircleShape), contentScale = ContentScale.Crop)
        is DirectArt.Drawing -> Box(Modifier.size(u(3.7)).background(SosoColors.Chip, CircleShape), contentAlignment = Alignment.Center) { SosoIconView(art.icon, u(2.1)) }
    }
}

/** What stands for a missing logo: a short name whole, else its initials and numbers. */
private fun monogram(name: String): String {
    if (name.any { it in '\u0600'..'\u06FF' }) return name.substringBefore(' ').removePrefix("\u0627\u0644").take(3)
    if (name.length < 6) return name
    val words = name.split(' ').filter { it.isNotEmpty() }
    if (words.size == 1) return name.take(3)
    return words.joinToString("") { word -> if (word.all(Char::isDigit)) word else word.take(1) }.take(4)
}

@Composable
private fun Preview(shown: Shown, versions: Map<String, Long>, onChannels: Boolean, video: @Composable BoxScope.() -> Unit) {
    val picked = shown.group.pick(versions)
    Box(Modifier.width(u(53)).height(u(29.8)).background(SosoColors.Panel), contentAlignment = Alignment.Center) {
        ChannelLogoTile(picked.item.displayLogoUrl, Modifier.width(u(16)).height(u(10)), fill = Color.Transparent) {
            Line(shown.group.title, 2.6, Modifier.requiredWidthIn(max = u(46)), weight = 700, color = SosoColors.Soft)
        }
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
private fun versionName(version: LiveVersion): String {
    var name = stringResource(nameOf(version.name.quality))
    if (version.name.hevc) name = stringResource(R.string.soso_quality_light, name)
    return if (version.name.backup) stringResource(R.string.soso_quality_backup, name) else name
}

@Composable
private fun Actions(
    group: LiveGroup,
    versions: Map<String, Long>,
    favorites: Set<Long>,
    actions: DirectActions,
    focus: FocusRequester,
    onLeave: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Several categories can hold the same version: it is offered once.
    val offered = group.versions.map { versionName(it) to it }.distinctBy { it.first }
    var at by remember { mutableIntStateOf(0) }
    val chosen = versions[group.id]
    LazyRow(
        modifier.fillMaxWidth().onPreviewKeyEvent { e ->
            val leaves = e.key == Key.DirectionUp || (e.key == Key.DirectionLeft && at == 0)
            if (leaves && e.type == KeyEventType.KeyDown) onLeave()
            leaves || e.key == Key.DirectionDown
        },
        horizontalArrangement = Arrangement.spacedBy(u(0.7)),
    ) {
        item {
            val on = group.versions.any { it.item.id in favorites }
            Chip(stringResource(R.string.soso_direct_action_favorite), on, { at = 0 }, Modifier.focusRequester(focus)) { actions.toggleFavorite(group) }
        }
        if (offered.size > 1) {
            item { Chip(stringResource(R.string.soso_direct_action_auto), chosen == null, { at = 1 }) { actions.chooseVersion(group, null) } }
            itemsIndexed(offered) { i, (name, version) ->
                Chip(name, chosen == version.item.id, { at = i + 2 }) { actions.chooseVersion(group, version) }
            }
        }
        item { Chip(stringResource(R.string.soso_direct_action_hide), false, { at = offered.size + 2 }) { onHide() } }
    }
}

@Composable
private fun Chip(name: String, on: Boolean, onFocused: () -> Unit, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.height(u(3.5))
            .onFocusChanged { if (it.isFocused) onFocused(); focused = it.isFocused }
            .clip(CircleShape)
            .background(if (focused) SosoColors.Wine else if (on) Color(0xFFE9EDF3) else SosoColors.Chip)
            .then(if (focused) Modifier.border(u(0.25), SosoColors.Gold, CircleShape) else Modifier)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
            .padding(horizontal = u(1.1)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (on && !focused) SosoColors.Ground else Color.White
        if (on && focused) {
            Box(Modifier.size(u(0.8)).background(SosoColors.Gold, CircleShape).clearAndSetSemantics {})
            Spacer(Modifier.width(u(0.6)))
        }
        Line(name, 1.4, weight = 500, color = ink)
    }
}
