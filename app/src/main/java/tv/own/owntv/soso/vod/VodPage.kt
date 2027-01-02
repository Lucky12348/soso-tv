package tv.own.owntv.soso.vod

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.requestFocusRetrying
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.tap
import tv.own.owntv.soso.ui.u

/** A button of the page. [id] stays the same when [name] changes, so that the focus stays too. */
class PageButton(val id: Int, val name: String, val press: () -> Unit)

/** [progress] is null when the episode was never started; [seen] when it was watched to the end. */
class EpisodeCard(
    val id: Long, val title: String, val sub: String, val picture: String?, val progress: Float?, val seen: Boolean,
    val fresh: Boolean = false,
    /** Null for an episode that the source does not have. */
    val play: (() -> Unit)?,
)

/** A season on its row. [note] says how much there is in it. */
class SeasonTab(val number: Int, val name: String, val note: String?, val pick: () -> Unit)

/** A line of what is known of a series: [name] first, then [text]. */
class StatusLine(val name: String, val text: String, val bright: Boolean = false)

/** What a button asks: one of [options], [current] being the one in use. */
class PageChoice(val title: String, val options: List<Pair<String, () -> Unit>>, val current: Int, val close: () -> Unit)

/** What the page of a film or series shows. [episodes] is null for a film. */
class PageContent(
    val section: String,
    val title: String,
    val facts: String,
    val summary: String?,
    val backdrop: String?,
    val poster: String?,
    @DrawableRes val scene: Int,
    val buttons: List<PageButton>,
    val episodes: List<EpisodeCard>?,
    /** The episode the row opens on. */
    val nextEpisode: Long? = null,
    /** Said in place of the episodes while there are none. */
    val episodesMessage: String? = null,
    val seasons: List<SeasonTab> = emptyList(),
    val season: Int? = null,
    val status: List<StatusLine> = emptyList(),
    val credit: String? = null,
    val choice: PageChoice? = null,
)

@Composable
fun VodPage(content: PageContent, profileName: String, place: VodPlace, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val buttonFocus = remember { FocusRequester() }
    val episodeFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val series = content.episodes != null
    val episodes = content.episodes.orEmpty()
    val start = episodes.indexOfFirst { it.id == content.nextEpisode }.coerceAtLeast(0)
    val row = rememberLazyListState()
    val seasonFocus = remember { FocusRequester() }
    val seasonRow = rememberLazyListState()
    val seasons = content.seasons.takeIf { it.size > 1 }.orEmpty()
    val season = seasons.indexOfFirst { it.number == content.season }.coerceAtLeast(0)
    var inSeasons by remember { mutableStateOf(false) }

    // Coming back to the episodes waits for them: they are read again after the player.
    var toEpisodes by remember { mutableStateOf(place.inEpisodes) }
    val asking = content.choice != null
    LaunchedEffect(episodes.isNotEmpty(), asking) {
        // The question takes the keys, and the focus waits behind it.
        if (asking) return@LaunchedEffect
        if (toEpisodes && episodes.isNotEmpty()) {
            toEpisodes = false
            row.scrollToItem(start)
            requestFocusRetrying(episodeFocus)
        } else if (!place.inEpisodes || toEpisodes) {
            requestFocusRetrying(buttonFocus)
        }
    }
    // A new season, or the next episode after one was watched, brings its card into view.
    LaunchedEffect(episodes.firstOrNull()?.id, start) { if (!place.inEpisodes) row.scrollToItem(start) }
    LaunchedEffect(season, seasons.size) { if (!inSeasons && seasons.isNotEmpty()) seasonRow.scrollToItem(season) }
    suspend fun toSeasons() {
        if (seasonRow.layoutInfo.visibleItemsInfo.none { it.index == season }) seasonRow.scrollToItem(season)
        requestFocusRetrying(seasonFocus)
    }
    suspend fun intoEpisodes() {
        if (row.layoutInfo.visibleItemsInfo.none { it.index == start }) row.scrollToItem(start)
        requestFocusRetrying(episodeFocus)
    }
    val choosing = remember { ChoiceKeys() }
    val choice = content.choice
    LaunchedEffect(asking) { if (choice != null) choosing.start(choice) }
    BackHandler { if (place.inEpisodes || inSeasons) buttonFocus.requestFocus() else onBack() }

    SosoScreen(
        title = content.section,
        profile = profileName,
        hint = stringResource(if (place.inEpisodes) R.string.soso_vod_hint_episodes else if (inSeasons) R.string.soso_vod_hint_seasons else if (series) R.string.soso_vod_hint_series else R.string.soso_vod_hint_film),
        modifier = modifier.onPreviewKeyEvent { e -> choice != null && choosing.take(e, choice) },
        hintAtStart = true,
        behind = { Behind(content) },
    ) {
        Column(Modifier.offset(x = u(4), y = u(if (series) 6.8 else 14.0)).width(u(50))) {
            Text(content.title, color = Color.White, style = sosoText(if (content.title.length > 24) 3.4 else 4.4, 700, 1.1), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Line(content.facts, 1.6, Modifier.padding(top = u(if (series) 0.7 else 1.1)), color = SosoColors.Soft)
            content.summary?.let {
                Text(it, Modifier.padding(top = u(if (series) 0.7 else 1.1)), color = Color.White, style = sosoText(1.55, 300, 1.45), maxLines = if (!series) 6 else if (content.title.length > 24 || content.status.size > 3) 1 else 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (content.status.isNotEmpty()) Status(content.status, content.credit, Modifier.offset(x = u(4), y = u(STATUS_END - statusHeight(content.status.size))))
        Row(
            Modifier.offset(x = u(4), y = u(if (series) 29.6 else 41.0)).onFocusChanged { if (it.hasFocus) place.inEpisodes = false }
                .onPreviewKeyEvent { e ->
                    if (e.key == Key.DirectionDown && e.type == KeyEventType.KeyDown && episodes.isNotEmpty()) {
                        scope.launch { if (seasons.isNotEmpty()) toSeasons() else intoEpisodes() }
                    }
                    e.key == Key.DirectionDown || e.key == Key.DirectionUp
                },
            horizontalArrangement = Arrangement.spacedBy(u(1)),
        ) {
            content.buttons.forEachIndexed { i, button ->
                key(button.id) {
                    Pill(
                        button.name, button.press,
                        Modifier.then(if (i == 0) Modifier.focusRequester(buttonFocus) else Modifier)
                            .onPreviewKeyEvent { e -> (i == 0 && e.key == Key.DirectionLeft) || (i == content.buttons.lastIndex && e.key == Key.DirectionRight) },
                    )
                }
            }
        }
        if (seasons.isNotEmpty()) {
            LazyRow(
                Modifier.offset(y = u(35.4)).fillMaxWidth().onFocusChanged { inSeasons = it.hasFocus; if (it.hasFocus) place.inEpisodes = false }
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) buttonFocus.requestFocus()
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown && episodes.isNotEmpty()) scope.launch { intoEpisodes() }
                        e.key == Key.DirectionUp || e.key == Key.DirectionDown
                    },
                state = seasonRow,
                contentPadding = PaddingValues(horizontal = u(4)),
                horizontalArrangement = Arrangement.spacedBy(u(0.9)),
            ) {
                itemsIndexed(seasons, key = { _, s -> s.number }) { i, tab ->
                    Season(
                        tab, i == season,
                        Modifier.then(if (i == season) Modifier.focusRequester(seasonFocus) else Modifier)
                            .onPreviewKeyEvent { e -> (i == 0 && e.key == Key.DirectionLeft) || (i == seasons.lastIndex && e.key == Key.DirectionRight) },
                        press = { if (episodes.isNotEmpty()) scope.launch { intoEpisodes() } },
                    )
                }
            }
        }
        if (episodes.isNotEmpty()) {
            LazyRow(
                Modifier.offset(y = u(if (seasons.isEmpty()) 38.6 else 40.0)).fillMaxWidth()
                    .onFocusChanged { if (it.hasFocus) place.inEpisodes = true }
                    .onPreviewKeyEvent { e ->
                        if (e.key == Key.DirectionUp && e.type == KeyEventType.KeyDown) { if (seasons.isNotEmpty()) scope.launch { toSeasons() } else buttonFocus.requestFocus() }
                        e.key == Key.DirectionUp || e.key == Key.DirectionDown
                    },
                state = row,
                contentPadding = PaddingValues(horizontal = u(4)),
                horizontalArrangement = Arrangement.spacedBy(u(0.8)),
            ) {
                itemsIndexed(episodes, key = { _, e -> e.id }) { i, episode ->
                    Episode(
                        episode,
                        Modifier.then(if (i == start) Modifier.focusRequester(episodeFocus) else Modifier)
                            .onPreviewKeyEvent { e -> (i == 0 && e.key == Key.DirectionLeft) || (i == episodes.lastIndex && e.key == Key.DirectionRight) },
                    )
                }
            }
        } else if (content.episodesMessage != null) {
            Line(content.episodesMessage, 1.6, Modifier.offset(x = u(4), y = u(40)), color = SosoColors.Soft)
        }
        content.choice?.let { Choice(it, choosing.at) { i -> choosing.pick(it, i) } }
    }
}

/** The buttons come just below what is known, however many lines there are of it. */
private const val STATUS_END = 28.9
private const val STATUS_LINE = 1.85
private const val STATUS_EDGE = 0.6

private fun statusHeight(lines: Int) = lines * STATUS_LINE + 2 * STATUS_EDGE

/** What is on the source, what was shown, and what comes next. */
@Composable
private fun Status(lines: List<StatusLine>, credit: String?, modifier: Modifier) {
    Column(modifier.width(u(50)).clip(RoundedCornerShape(u(0.9))).background(SosoColors.Panel.copy(alpha = 0.85f)).padding(horizontal = u(1.4), vertical = u(STATUS_EDGE))) {
        lines.forEachIndexed { i, line ->
            Row(Modifier.fillMaxWidth().height(u(STATUS_LINE)), verticalAlignment = Alignment.CenterVertically) {
                Line(line.name, 1.35, weight = 600, color = if (line.bright) SosoColors.Gold else Color.White)
                Line(" : " + line.text, 1.35, Modifier.weight(1f), color = SosoColors.Soft)
                if (i == lines.lastIndex && credit != null) Line(credit, 1.0, color = SosoColors.Faint)
            }
        }
    }
}

@Composable
private fun Season(tab: SeasonTab, chosen: Boolean, modifier: Modifier, press: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier.height(u(3.4)).onFocusChanged { focused = it.isFocused; if (it.isFocused && !chosen) tab.pick() }
            .then(if (focused) Modifier.border(u(0.25), SosoColors.Gold, CircleShape) else Modifier)
            .clip(CircleShape).background(if (chosen) SosoColors.Wine else SosoColors.Chip.copy(alpha = 0.92f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = press)
            .padding(horizontal = u(1.6)),
        horizontalArrangement = Arrangement.spacedBy(u(0.7)), verticalAlignment = Alignment.CenterVertically,
    ) {
        Line(tab.name, 1.5, weight = 600)
        tab.note?.let { Line(it, 1.15, color = SosoColors.Soft) }
    }
}

/**
 * Where the remote is in a question. The keys are taken on their way to the page below: with the focus moved
 * into the question, an episode list read meanwhile took it back, and the page moved behind.
 */
private class ChoiceKeys {
    var at by mutableIntStateOf(0)
        private set
    private var pressed = false

    fun start(choice: PageChoice) { at = choice.current.coerceIn(0, choice.options.lastIndex.coerceAtLeast(0)); pressed = false }

    fun pick(choice: PageChoice, i: Int) { choice.options.getOrNull(i)?.second?.invoke(); choice.close() }

    fun take(e: KeyEvent, choice: PageChoice): Boolean {
        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
        if (!ok && e.key !in ARROWS) return false
        if (e.type == KeyEventType.KeyDown) {
            when {
                ok -> pressed = true
                e.key == Key.DirectionUp -> at = (at - 1).coerceAtLeast(0)
                e.key == Key.DirectionDown -> at = (at + 1).coerceAtMost(choice.options.lastIndex)
            }
        } else if (ok && pressed) {
            // The release of the press that opened the question is not an answer.
            pressed = false
            pick(choice, at)
        }
        return true
    }

    private companion object { val ARROWS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight) }
}

/** A short list over the page. */
@Composable
private fun Choice(choice: PageChoice, at: Int, onTap: (Int) -> Unit) {
    BackHandler { choice.close() }
    Box(Modifier.fillMaxSize().background(SosoColors.Ground.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(u(40)).clip(RoundedCornerShape(u(1.4))).background(SosoColors.Panel).padding(u(2)),
            verticalArrangement = Arrangement.spacedBy(u(0.9)),
        ) {
            Line(choice.title, 2.0, Modifier.padding(bottom = u(0.6)), weight = 600)
            choice.options.forEachIndexed { i, (name, _) ->
                PillLook(if (i == choice.current) "✓  $name" else name, i == at, Modifier.fillMaxWidth(), Modifier.tap { onTap(i) })
            }
        }
    }
}

/** The wide picture of the title, or its poster on the right over a drawing. */
@Composable
private fun Behind(content: PageContent) {
    if (content.backdrop == null) {
        Image(painterResource(content.scene), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    } else {
        AsyncImage(content.backdrop, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
    val ground = SosoColors.Ground
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0.2f to ground.copy(alpha = 0.96f), 0.5f to ground.copy(alpha = 0.72f), 0.85f to ground.copy(alpha = 0.2f))))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to ground.copy(alpha = 0.6f), 0.2f to Color.Transparent, 0.55f to Color.Transparent, 1f to ground.copy(alpha = 0.9f))))
    if (content.backdrop == null && content.poster != null) {
        AsyncImage(
            content.poster, null,
            Modifier.offset(x = u(75), y = u(8.6)).width(u(19)).height(u(28.5)).clip(RoundedCornerShape(u(1))).background(SosoColors.Panel),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
private fun Pill(name: String, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    PillLook(name, focused, modifier.onFocusChanged { focused = it.isFocused }, Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = onClick))
}

@Composable
private fun PillLook(name: String, chosen: Boolean, modifier: Modifier, press: Modifier) {
    Box(
        modifier.height(u(4.4)).clip(CircleShape).background(if (chosen) SosoColors.Gold else SosoColors.Chip.copy(alpha = 0.92f)).then(press).padding(horizontal = u(1.9)),
        contentAlignment = Alignment.Center,
    ) { Line(name, 1.6, weight = 600, color = if (chosen) SosoColors.Ground else Color.White) }
}

@Composable
private fun Episode(episode: EpisodeCard, modifier: Modifier) {
    val here = episode.play != null
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.width(u(22.4)).height(u(12.4)).onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(u(0.35), SosoColors.Gold, RoundedCornerShape(u(1.2))) else Modifier)
            .padding(u(0.5)).clip(RoundedCornerShape(u(0.8))).background(SosoColors.Panel.copy(alpha = if (here) 1f else 0.55f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = { episode.play?.invoke() }),
    ) {
        SosoIconView(SosoIcon.SERIES, u(3), Modifier.align(Alignment.TopCenter).offset(y = u(1.6)), SosoColors.Track)
        if (episode.picture != null) AsyncImage(episode.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.2f to Color.Transparent, 0.88f to SosoColors.Ground.copy(alpha = 0.95f))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = u(1.1), vertical = u(1))) {
            Line(episode.title, 1.5, weight = 600, color = if (here) Color.White else SosoColors.Faint)
            Line(episode.sub, 1.2, color = if (episode.fresh) SosoColors.Gold else if (here) SosoColors.Soft else SosoColors.Faint)
        }
        val part = if (episode.seen) 1f else episode.progress
        part?.let { Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(it.coerceIn(0f, 1f)).height(u(0.4)).background(SosoColors.Gold)) }
    }
}
