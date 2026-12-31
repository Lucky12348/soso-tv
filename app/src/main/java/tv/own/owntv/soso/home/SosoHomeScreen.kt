package tv.own.owntv.soso.home

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlin.math.abs
import tv.own.owntv.R
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.home.HeroItem
import tv.own.owntv.core.home.homeKey
import tv.own.owntv.features.home.HomeUiState
import tv.own.owntv.features.home.HomeViewModel
import tv.own.owntv.soso.sort.ChannelSorter
import tv.own.owntv.soso.sort.VodSorter
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.Scene
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.u
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.requestFocusRetrying

/** The round buttons of the home screen. */
enum class HomeDoor(@StringRes val title: Int, val icon: SosoIcon, @DrawableRes val scene: Int) {
    DIRECT(R.string.soso_home_direct, SosoIcon.TV, R.drawable.soso_scene_medina),
    MOVIES(R.string.soso_home_movies, SosoIcon.FILM, R.drawable.soso_scene_desert),
    SERIES(R.string.soso_home_series, SosoIcon.SERIES, R.drawable.soso_scene_lanternes),
    SEARCH(R.string.soso_home_search, SosoIcon.SEARCH, R.drawable.soso_scene_espace),
    PROFILES(R.string.soso_home_profiles, SosoIcon.PEOPLE, R.drawable.soso_scene_ballons),
    SETTINGS(R.string.soso_home_settings, SosoIcon.SETTINGS, R.drawable.soso_scene_ville),
}

/** A card of the "resume" row. [logo] is for channels, [picture] for films and series. */
class ResumeCard(val key: String, val title: String, val kind: ResumeKind, val picture: String?, val logo: String?, val progress: Float?, val play: () -> Unit)

sealed interface ResumeKind {
    data object Live : ResumeKind
    data object Movie : ResumeKind
    data class Episode(val season: Int, val number: Int) : ResumeKind
}

/** Where the focus was, kept outside the screen: Back from a section lands on the button that opened it. */
class HomePlace {
    var door by mutableIntStateOf(0)
    var inCards by mutableStateOf(false)
}

@Composable
fun SosoHomeScreen(
    vm: HomeViewModel,
    place: HomePlace,
    profileName: String,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onFocused: () -> Unit,
    onOpen: (HomeDoor) -> Unit,
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (Long, Long, Long) -> Unit,
    onPlayChannel: (Long) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val cards = remember(state) { resumeCards(state, onPlayMovie, onPlayEpisode, onPlayChannel) }
    HomeContent(place, profileName, cards, onOpen, onExit, modifier.onFocusChanged { if (it.hasFocus) onFocused() }, restoreFocus, onRestored)
}

/** What was watched last: films and series half seen first, then channels, at most four. */
private fun resumeCards(
    state: HomeUiState,
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (Long, Long, Long) -> Unit,
    onPlayChannel: (Long) -> Unit,
): List<ResumeCard> {
    fun part(item: HeroItem) = if (item.durationMs > 0) (item.positionMs.toFloat() / item.durationMs).coerceIn(0f, 1f) else null
    val videos = state.heroItems.mapNotNull { item ->
        val art = state.heroMetadata[item.homeKey]?.backdropUrl
        when (item) {
            is HeroItem.MovieHero -> ResumeCard(
                item.homeKey, VodSorter.parse(item.movie.name).title, ResumeKind.Movie, art ?: item.movie.posterUrl, null, part(item),
            ) { onPlayMovie(item.movie.id, item.seekToMs) }
            is HeroItem.SeriesHero -> ResumeCard(
                item.homeKey, VodSorter.parse(item.series.name).title,
                ResumeKind.Episode(item.episode.seasonNumber, item.episode.episodeNumber), art ?: item.series.posterUrl, null, part(item),
            ) { onPlayEpisode(item.series.id, item.episode.id, item.seekToMs) }
            is HeroItem.LiveHero -> null
        }
    }
    val channels = ChannelSorter.group(state.recentLive) { it.name }.map { group ->
        // The version watched last, not the best one.
        val watched = state.recentLive.first { c -> group.versions.any { it.item.id == c.id } }
        ResumeCard("live:" + group.id, group.title, ResumeKind.Live, null, watched.displayLogoUrl, null) { onPlayChannel(watched.id) }
    }
    val kept = videos.take(if (channels.isEmpty()) 4 else maxOf(2, 4 - channels.size))
    return kept + channels.take(4 - kept.size)
}

/** The home screen without its data, so that it can be drawn with sample cards. */
@Composable
fun HomeContent(
    place: HomePlace,
    profileName: String,
    cards: List<ResumeCard>,
    onOpen: (HomeDoor) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
) {
    val doors = HomeDoor.entries
    val doorFocus = remember { FocusRequester() }
    val cardFocus = remember { FocusRequester() }

    LaunchedEffect(restoreFocus) {
        requestFocusRetrying(if (place.inCards && cards.isNotEmpty()) cardFocus else doorFocus)
        if (restoreFocus) onRestored()
    }
    BackHandler { if (place.inCards) doorFocus.requestFocus() else onExit() }

    SosoScreen(
        title = "",
        profile = profileName,
        hint = stringResource(if (place.inCards) R.string.soso_home_hint_resume else R.string.soso_home_hint_menu),
        modifier = modifier,
        behind = { Crossfade(doors[place.door].scene) { Scene(it) } },
    ) {
        Doors(
            place.door, doorFocus,
            onMove = { place.door = (place.door + it + doors.size) % doors.size },
            onOpen = { onOpen(doors[place.door]) },
            onFocused = { place.inCards = false },
            onDown = { if (cards.isNotEmpty()) cardFocus.requestFocus() },
        )
        if (cards.isNotEmpty()) {
            Line(stringResource(R.string.soso_home_resume), 1.6, Modifier.offset(x = u(4), y = u(36)), 600)
            Row(
                Modifier.offset(x = u(4), y = u(39)).width(u(92)).onFocusChanged { if (it.hasFocus) place.inCards = true },
                horizontalArrangement = Arrangement.spacedBy(u(1.6)),
            ) {
                cards.forEachIndexed { i, card ->
                    Card(
                        card,
                        Modifier.width(u(21.8))
                            .then(if (i == 0) Modifier.focusRequester(cardFocus) else Modifier)
                            .onPreviewKeyEvent { e ->
                                val stays = (i == 0 && e.key == Key.DirectionLeft) || (i == cards.lastIndex && e.key == Key.DirectionRight) || e.key == Key.DirectionDown
                                if (e.key == Key.DirectionUp && e.type == KeyEventType.KeyDown) doorFocus.requestFocus()
                                stays || e.key == Key.DirectionUp
                            },
                    )
                }
            }
        }
    }
}

/** The middle of each button by its distance from the chosen one, in hundredths of the width. */
private val places = listOf(50f, 71f, 84.5f, 94.6f)
private val scales = listOf(1.18f, 0.72f, 0.56f, 0.44f)

/** One focusable strip: left and right turn it, so the chosen button is always in the middle. */
@Composable
private fun Doors(at: Int, focus: FocusRequester, onMove: (Int) -> Unit, onOpen: () -> Unit, onFocused: () -> Unit, onDown: () -> Unit) {
    val doors = HomeDoor.entries
    var focused by remember { mutableStateOf(false) }
    val name = stringResource(doors[at].title)
    Box(
        Modifier.offset(y = u(9)).fillMaxWidth().height(u(27))
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { e ->
                val down = e.type == KeyEventType.KeyDown
                when (e.key) {
                    Key.DirectionLeft -> { if (down) onMove(-1); true }
                    Key.DirectionRight -> { if (down) onMove(1); true }
                    Key.DirectionDown -> { if (down) onDown(); true }
                    Key.DirectionUp -> true
                    else -> false
                }
            }
            .clickable(remember { MutableInteractionSource() }, null, onClick = onOpen)
            .semantics { contentDescription = name },
    ) {
        doors.forEachIndexed { i, door ->
            val half = doors.size / 2
            val away = ((i - at + half + doors.size) % doors.size) - half
            val chosen = away == 0
            val place by animateFloatAsState(if (away < 0) 100f - places[abs(away)] else places[abs(away)])
            val scale by animateFloatAsState(scales[abs(away)])
            val unit = u(1)
            val move by rememberUpdatedState { if (chosen) onOpen() else onMove(away) }
            Column(
                Modifier.width(u(15))
                    .graphicsLayer {
                        translationX = (place - 7.5f) * unit.toPx()
                        translationY = 3f * unit.toPx()
                        scaleX = scale; scaleY = scale
                        alpha = if (abs(away) == half) 0.55f else 1f
                    }
                    .pointerInput(Unit) { detectTapGestures { move() } },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(u(1)),
            ) {
                Box(
                    Modifier.size(u(15))
                        .background(if (chosen && focused) SosoColors.Gold else Color(0xF0141A24), CircleShape)
                        .border(u(0.45), if (chosen) SosoColors.Gold else Color(0xFF8D97A8), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { SosoIconView(door.icon, u(7), color = if (chosen && focused) SosoColors.Ground else Color.White) }
                Line(stringResource(door.title), 2.3, Modifier.fillMaxWidth(), 600, align = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Card(card: ResumeCard, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(u(0.8))
    Box(
        modifier.height(u(12))
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(u(0.35), SosoColors.Gold, RoundedCornerShape(u(1.2))) else Modifier)
            .padding(u(0.5))
            .clip(shape).background(SosoColors.Panel)
            .clickable(remember { MutableInteractionSource() }, null, onClick = card.play),
    ) {
        if (card.picture != null) AsyncImage(card.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (card.kind == ResumeKind.Live) {
            ChannelLogoTile(card.logo, Modifier.align(Alignment.TopCenter).padding(top = u(1)).width(u(9)).height(u(5)), fill = Color.Transparent) {
                SosoIconView(SosoIcon.TV, u(4), color = SosoColors.Soft)
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 0.88f to SosoColors.Ground.copy(alpha = 0.94f))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = u(1.1), vertical = u(1))) {
            Line(card.title, 1.55, weight = 600)
            val kind = when (val k = card.kind) {
                ResumeKind.Live -> stringResource(R.string.soso_home_live)
                ResumeKind.Movie -> stringResource(R.string.soso_home_movie)
                is ResumeKind.Episode -> stringResource(R.string.soso_home_episode, k.season, k.number)
            }
            Line(kind, 1.25, color = SosoColors.Soft)
        }
        card.progress?.let { Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(it).height(u(0.4)).background(SosoColors.Gold)) }
    }
}
