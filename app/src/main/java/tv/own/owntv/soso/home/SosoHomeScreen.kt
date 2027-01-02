package tv.own.owntv.soso.home

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.home.HeroItem
import tv.own.owntv.core.home.homeKey
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.soso.sort.ChannelSorter
import tv.own.owntv.soso.sort.VodSorter
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.LogoPanel
import tv.own.owntv.soso.ui.MenuLine
import tv.own.owntv.soso.ui.MenuOver
import tv.own.owntv.soso.ui.MenuPlace
import tv.own.owntv.soso.ui.ProgressLine
import tv.own.owntv.soso.ui.Scene
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.StartAt
import tv.own.owntv.soso.ui.chosenFrame
import tv.own.owntv.soso.ui.clockLength
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberNow
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.tap
import tv.own.owntv.soso.ui.u

/** What the home screen leads to. The settings are apart, beside the time. */
enum class HomeDoor(@StringRes val title: Int, @DrawableRes val face: Int, @DrawableRes val scene: Int) {
    SEARCH(R.string.soso_home_search, R.drawable.soso_face_search, R.drawable.soso_scene_espace),
    MATCHES(R.string.soso_home_matches, R.drawable.soso_face_matches, R.drawable.soso_scene_stade),
    DIRECT(R.string.soso_home_direct, R.drawable.soso_face_direct, R.drawable.soso_scene_medina),
    MOVIES(R.string.soso_home_movies, R.drawable.soso_face_films, R.drawable.soso_scene_desert),
    SERIES(R.string.soso_home_series, R.drawable.soso_face_series, R.drawable.soso_scene_lanternes),
    SETTINGS(R.string.soso_home_settings, R.drawable.soso_face_settings, R.drawable.soso_scene_ville),
    ;

    companion object { val Row = entries - SETTINGS }
}

/** A card of what can be taken up again. [logo] is for channels, [picture] for films and series. [at] is when it was watched. */
class ResumeCard(
    val key: String, val title: String, val kind: ResumeKind, val picture: String?, val logo: String?, val progress: Float?, val at: Long = 0,
    val forget: () -> Unit = {}, val mine: Mine? = null, val play: () -> Unit,
)

/** Whether a film or series is in the list its viewer keeps, and how to change that. */
class Mine(val on: Boolean, val toggle: () -> Unit)

sealed interface ResumeKind {
    /** [programme] is what is on now. */
    data class Live(val programme: String?) : ResumeKind
    data class Movie(val leftMs: Long?) : ResumeKind
    data class Episode(val season: Int, val number: Int) : ResumeKind
}

internal enum class HomeZone { SETTINGS, DOORS, CARDS }

/** Where the remote was, kept outside the screen: Back from a section lands on the button that opened it. */
class HomePlace {
    internal var zone by mutableStateOf(HomeZone.DOORS)
    var door by mutableStateOf(HomeDoor.DIRECT)
    internal var row by mutableIntStateOf(0)
    internal val columns = mutableStateMapOf<Int, Int>()

    fun reset() {
        zone = HomeZone.DOORS
        door = HomeDoor.DIRECT
        row = 0
        columns.clear()
    }
}

/** What the cards do. */
class HomeActions(
    val open: (HomeDoor) -> Unit,
    val movie: (Long, Long) -> Unit,
    val episode: (Long, Long, Long) -> Unit,
    val channel: (ChannelEntity) -> Unit,
    val exit: () -> Unit,
)

@Composable
fun SosoHomeScreen(
    place: HomePlace,
    profileName: String,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    vm: HomeViewModel = koinViewModel(),
    liveVm: LiveViewModel = koinViewModel(),
    movieVm: MovieViewModel = koinViewModel(),
    seriesVm: SeriesViewModel = koinViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val programmes by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val films by movieVm.favoriteIds.collectAsStateWithLifecycle()
    val series by seriesVm.favoriteIds.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    val now = rememberNow()
    LaunchedEffect(state.channels, now) { liveVm.ensureNowPlaying(state.channels.take(MOST_CARDS)) }
    val videos = remember(state, films, series) {
        state.videos.mapNotNull { item ->
            val part = if (item.durationMs > 0) (item.positionMs.toFloat() / item.durationMs).coerceIn(0f, 1f) else null
            when (item) {
                is HeroItem.MovieHero -> ResumeCard(
                    item.homeKey, VodSorter.parse(item.movie.name).title, ResumeKind.Movie((item.durationMs - item.positionMs).takeIf { item.durationMs > 0 }),
                    item.movie.backdropUrl?.ifBlank { null } ?: item.movie.posterUrl, null, part, item.lastEngagementAt, { vm.forget(item) }, Mine(item.movie.id in films) { movieVm.toggleFavorite(item.movie) },
                ) { actions.movie(item.movie.id, item.seekToMs) }
                is HeroItem.SeriesHero -> ResumeCard(
                    item.homeKey, VodSorter.parse(item.series.name).title, ResumeKind.Episode(item.episode.seasonNumber, item.episode.episodeNumber),
                    item.series.backdropUrl?.ifBlank { null } ?: item.series.posterUrl, null, part, item.lastEngagementAt, { vm.forget(item) }, Mine(item.series.id in series) { seriesVm.toggleFavorite(item.series) },
                ) { actions.episode(item.series.id, item.episode.id, item.seekToMs) }
                is HeroItem.LiveHero -> null
            }
        }
    }
    val channels = remember(state, programmes, now) { channelCards(state, programmes, now, vm::forget, actions.channel) }
    HomeContent(place, profileName, videos, channels, actions.open, actions.exit, modifier)
}

private const val MOST_CARDS = 10

/** As many as fit on the screen. */
private const val CARDS_ACROSS = 5

private fun channelCards(state: HomeState, programmes: Map<Long, XtEpgEntry>, now: Long, forget: (List<Long>) -> Unit, play: (ChannelEntity) -> Unit): List<ResumeCard> =
    ChannelSorter.group(state.channels) { it.name }.take(MOST_CARDS).map { group ->
        // The version watched last, not the best one.
        val watched = state.channels.first { c -> group.versions.any { it.item.id == c.id } }
        val on = programmes[watched.id]?.takeIf { now in it.startMs..it.stopMs && it.stopMs > it.startMs }
        ResumeCard(
            "live:" + group.id, group.title, ResumeKind.Live(on?.title), null, watched.displayLogoUrl,
            on?.let { (now - it.startMs).toFloat() / (it.stopMs - it.startMs) }, state.times[watched.id] ?: 0, { forget(group.versions.map { it.item.id }) },
        ) { play(watched) }
    }

private class CardRow(val name: String, val cards: List<ResumeCard>)

/** The home screen without its data, so that it can be drawn with sample cards. */
@Composable
fun HomeContent(
    place: HomePlace,
    profileName: String,
    videos: List<ResumeCard>,
    channels: List<ResumeCard>,
    onOpen: (HomeDoor) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val recentName = stringResource(R.string.soso_home_recent)
    val videosName = stringResource(R.string.soso_home_videos)
    val channelsName = stringResource(R.string.soso_home_direct)
    val rows = remember(videos, channels) {
        // With only one kind of cards, three rows would say the same thing twice.
        if (videos.isEmpty() || channels.isEmpty()) listOf(CardRow(if (channels.isEmpty()) videosName else channelsName, videos + channels)).filter { it.cards.isNotEmpty() }
        else listOf(CardRow(recentName, (videos + channels).sortedByDescending { it.at }.take(CARDS_ACROSS)), CardRow(videosName, videos), CardRow(channelsName, channels))
    }
    val zone = if (place.zone == HomeZone.CARDS && rows.isEmpty()) HomeZone.DOORS else place.zone
    val row = place.row.coerceIn(0, rows.lastIndex.coerceAtLeast(0))
    fun columnOf(r: Int) = (place.columns[r] ?: 0).coerceIn(0, rows[r].cards.lastIndex)
    val menu = remember { MenuPlace() }

    fun close() { place.zone = HomeZone.DOORS; place.row = 0 }
    fun move(key: Key) {
        if (menu.open) return menu.move(key)
        when (zone) {
            HomeZone.SETTINGS -> if (key == Key.DirectionDown || key == Key.DirectionLeft) place.zone = HomeZone.DOORS
            HomeZone.DOORS -> {
                val at = HomeDoor.Row.indexOf(place.door)
                when (key) {
                    Key.DirectionLeft -> place.door = HomeDoor.Row[(at - 1).coerceAtLeast(0)]
                    Key.DirectionRight -> place.door = HomeDoor.Row[(at + 1).coerceAtMost(HomeDoor.Row.lastIndex)]
                    Key.DirectionUp -> place.zone = HomeZone.SETTINGS
                    Key.DirectionDown -> if (rows.isNotEmpty()) { place.row = 0; place.zone = HomeZone.CARDS }
                }
            }
            HomeZone.CARDS -> when (key) {
                Key.DirectionUp -> if (row == 0) close() else place.row = row - 1
                Key.DirectionDown -> place.row = (row + 1).coerceAtMost(rows.lastIndex)
                Key.DirectionLeft -> place.columns[row] = (columnOf(row) - 1).coerceAtLeast(0)
                Key.DirectionRight -> place.columns[row] = (columnOf(row) + 1).coerceAtMost(rows[row].cards.lastIndex)
            }
        }
    }
    fun press() {
        when {
            menu.open -> menu.press()
            zone == HomeZone.SETTINGS -> onOpen(HomeDoor.SETTINGS)
            zone == HomeZone.DOORS -> onOpen(place.door)
            else -> rows[row].cards[columnOf(row)].play()
        }
    }
    val resumeName = stringResource(R.string.soso_home_resume)
    val watchName = stringResource(R.string.soso_menu_watch)
    val addName = stringResource(R.string.soso_vod_add_mine)
    val removeName = stringResource(R.string.soso_menu_remove_mine)
    val forgetName = stringResource(R.string.soso_menu_forget)
    fun hold() {
        if (menu.open || zone != HomeZone.CARDS) return
        val card = rows[row].cards[columnOf(row)]
        menu.show(
            card.title,
            listOfNotNull(
                MenuLine(if (card.kind is ResumeKind.Live) watchName else resumeName, card.play),
                card.mine?.let { MenuLine(if (it.on) removeName else addName, it.toggle) },
                MenuLine(forgetName, card.forget),
            ),
        )
    }
    BackHandler { if (zone == HomeZone.DOORS) onExit() else close() }

    val opened by animateFloatAsState(if (zone == HomeZone.CARDS) 1f else 0f, tween(260))
    val keys = rememberPageKeys()
    val settingsName = stringResource(HomeDoor.SETTINGS.title)
    SosoScreen(
        title = "", profile = profileName,
        hint = if (zone == HomeZone.CARDS) stringResource(R.string.soso_home_hint_resume) else if (rows.isEmpty()) stringResource(R.string.soso_home_hint_alone) else "",
        modifier = modifier.pageKeys(
            keys,
            when {
                menu.open -> menu.said
                zone == HomeZone.SETTINGS -> settingsName
                zone == HomeZone.DOORS -> stringResource(place.door.title)
                else -> rows[row].cards[columnOf(row)].title
            },
            ::move, ::press, ::hold,
        ),
        hintAtStart = true,
        corner = {
            val chosen = zone == HomeZone.SETTINGS
            Row(
                Modifier.height(u(3.4)).background(if (chosen) SosoColors.Gold else Color.Transparent, CircleShape).tap { onOpen(HomeDoor.SETTINGS) }.padding(horizontal = u(1.2)),
                horizontalArrangement = Arrangement.spacedBy(u(0.7)), verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(painterResource(HomeDoor.SETTINGS.face), null, Modifier.size(u(2.5)))
                Line(settingsName, 1.45, weight = if (chosen) 600 else 400, color = if (chosen) SosoColors.Ground else SosoColors.Soft)
            }
        },
        behind = {
            Crossfade(place.door.scene) {
                // The lamps of the stadium would stand behind the name of the app: they go out at the top.
                Box(if (it == HomeDoor.MATCHES.scene) Modifier.fillMaxSize().graphicsLayer { scaleX = 1.14f; scaleY = 1.14f; transformOrigin = TransformOrigin(0.5f, 1f) } else Modifier) { Scene(it) }
            }
        },
    ) {
        val unit = u(1)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - opened; translationY = -opened * 14 * unit.toPx() }) {
            HomeDoor.Row.forEachIndexed { i, door ->
                Door(door, i, door == place.door && zone != HomeZone.SETTINGS) { if (door == place.door) onOpen(door) else { place.door = door; place.zone = HomeZone.DOORS } }
            }
        }
        // Closed, only the top of the first row shows at the bottom of the screen.
        Column(Modifier.fillMaxWidth().graphicsLayer { translationY = (PEEK + (OPEN - PEEK) * opened) * unit.toPx() }.height(u(60))) {
            rows.forEachIndexed { r, line ->
                val active = zone == HomeZone.CARDS && r == row
                Row(Modifier.padding(start = u(4.5)).height(u(2.6)), horizontalArrangement = Arrangement.spacedBy(u(0.7)), verticalAlignment = Alignment.CenterVertically) {
                    Line(if (r == 0 && opened < 0.5f) resumeName else line.name, 1.6, weight = 600, color = if (active) SosoColors.Gold else Color.White)
                    if (r == 0 && opened < 0.5f) SosoIconView(SosoIcon.DOWN, u(1.3), color = SosoColors.Soft)
                }
                val at = columnOf(r)
                val across = rememberLazyListState()
                across.StartAt((at - CARDS_ACROSS + 2).coerceAtLeast(0), remember(line.cards) { line.cards.map { it.key } })
                LazyRow(Modifier.height(u(12)), across, userScrollEnabled = false, contentPadding = PaddingValues(horizontal = u(4)), horizontalArrangement = Arrangement.spacedBy(u(0.5))) {
                    itemsIndexed(line.cards, key = { _, c -> c.key }) { c, card -> Card(card, active && c == at) }
                }
            }
        }
        MenuOver(menu)
    }
}

private const val PEEK = 49f
private const val OPEN = 7.6f

/** One round button. The chosen one grows where it is: the others stay in their place. */
@Composable
private fun Door(door: HomeDoor, index: Int, chosen: Boolean, onTap: () -> Unit) {
    val scale by animateFloatAsState(if (chosen) 1f else 0.6f)
    val middle = 50f + (index - (HomeDoor.Row.size - 1) / 2f) * 18.6f
    Box(Modifier.offset(x = u(middle - 10.0), y = u(11)).width(u(20)).height(u(24))) {
        Box(
            Modifier.align(Alignment.TopCenter).size(u(16.6)).graphicsLayer { scaleX = scale; scaleY = scale }
                .background(if (chosen) Color(0xFF1B2030) else Color(0xCC10141C), CircleShape)
                .border(u(if (chosen) 0.42 else 0.25), if (chosen) SosoColors.Gold else Color.White.copy(alpha = 0.18f), CircleShape).tap(onTap),
            contentAlignment = Alignment.Center,
        ) { Image(painterResource(door.face), null, Modifier.size(u(11))) }
        Line(stringResource(door.title), if (chosen) 2.6 else 1.7, Modifier.align(Alignment.TopCenter).offset(y = u(if (chosen) 17.6 else 14.2)).fillMaxWidth(), 600, align = TextAlign.Center)
    }
}

@Composable
private fun Card(card: ResumeCard, chosen: Boolean) {
    Box(
        Modifier.width(u(18.1)).height(u(9.9)).chosenFrame(chosen, RoundedCornerShape(u(1.2))).padding(u(0.5))
            .clip(RoundedCornerShape(u(0.8))).background(SosoColors.Panel).tap(card.play),
    ) {
        if (card.picture != null) AsyncImage(card.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (card.kind is ResumeKind.Live) LogoPanel(card.title, card.logo, Modifier.fillMaxSize(), 3.8, textSize = 1.9, below = 3.6)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 0.88f to SosoColors.Ground.copy(alpha = 0.94f))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = u(1), vertical = u(0.8))) {
            Line(card.title, 1.45, weight = 700)
            val kind = when (val k = card.kind) {
                is ResumeKind.Live -> k.programme ?: stringResource(R.string.soso_home_live)
                is ResumeKind.Movie -> k.leftMs?.let { stringResource(R.string.soso_home_left, clockLength(it)) } ?: stringResource(R.string.soso_home_movie)
                is ResumeKind.Episode -> stringResource(R.string.soso_home_episode, k.season, k.number)
            }
            Line(kind, 1.15, color = SosoColors.Soft)
        }
        card.progress?.let { ProgressLine(it, Modifier.align(Alignment.BottomStart)) }
    }
}
