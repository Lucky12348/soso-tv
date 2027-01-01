package tv.own.owntv.soso.vod

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.koin.android.ext.android.get
import tv.own.owntv.R
import tv.own.owntv.soso.sort.Genre
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.sort.VodLibrary
import tv.own.owntv.soso.sort.VodVersion
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.Notice
import tv.own.owntv.soso.ui.POSTER_WIDTH
import tv.own.owntv.soso.ui.PictureCard
import tv.own.owntv.soso.ui.PillButton
import tv.own.owntv.soso.ui.PosterCard
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.WideCard
import tv.own.owntv.soso.ui.chosenFrame
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.tap
import tv.own.owntv.soso.ui.u

/** Posters side by side on a page that is all posters. */
private const val COLUMNS = 7
private const val TILE_COLUMNS = 4

/** Titles of a row before "see all". */
private const val ROW_LENGTH = 20

sealed interface VodTab {
    data object Everything : VodTab
    data class InLanguage(val code: String) : VodTab
    data object Mine : VodTab
    data object Genres : VodTab
}

/** One line of a tab. [opens] is the whole list it is the beginning of. */
class VodLine(val key: String, val name: String, val groups: List<VodGroup>, val wide: Boolean = false, val opens: VodGrid? = null) {
    val size: Int get() = groups.size + if (opens == null) 0 else 1
}

/** Tabs above, and below them rows of titles, a page of posters or the genres. [library] is null while titles are being read. */
@Composable
fun VodList(
    @StringRes title: Int,
    profileName: String,
    library: VodLibrary?,
    mine: Set<Long>,
    resume: List<Watched>,
    place: VodPlace,
    onOpen: (VodGroup) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = remember(resume) { resume.associate { it.id to it.part } }
    if (library == null || library.groups.isEmpty()) {
        val keys = rememberPageKeys()
        val text = stringResource(if (library == null) R.string.soso_vod_loading else R.string.soso_vod_no_source)
        BackHandler { onLeave() }
        SosoScreen(stringResource(title), profileName, "", modifier.pageKeys(keys, text, {}, {})) {
            Notice(text, Modifier.offset(x = u(4), y = u(9)).width(u(60)))
        }
        return
    }
    val grid = place.grid
    if (grid == null) Tabs(title, profileName, library, mine, resume, progress, place, onOpen, onLeave, modifier)
    else Whole(title, profileName, library, grid, progress, place, onOpen, modifier)
}

@Composable
private fun Tabs(
    @StringRes title: Int,
    profileName: String,
    library: VodLibrary,
    mine: Set<Long>,
    resume: List<Watched>,
    progress: Map<Long, Float>,
    place: VodPlace,
    onOpen: (VodGroup) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier,
) {
    val tabs = remember(library) { listOf(VodTab.Everything) + library.languages.map { VodTab.InLanguage(it) } + VodTab.Mine + VodTab.Genres }
    val at = place.tab.coerceIn(0, tabs.lastIndex)
    val tab = tabs[at]
    val language = (tab as? VodTab.InLanguage)?.code
    val lines = if (tab == VodTab.Everything || language != null) linesOf(library, language, resume) else emptyList()
    val favorites = remember(library, mine, tab) { if (tab == VodTab.Mine) library.of(mine) else emptyList() }
    val genres = remember(library, tab) { if (tab == VodTab.Genres) library.genres(null) else emptyList() }
    val columns = if (tab == VodTab.Genres) TILE_COLUMNS else COLUMNS
    val cells = if (tab == VodTab.Genres) genres.size else favorites.size
    val filled = lines.isNotEmpty() || cells > 0
    val inside = place.inside && filled
    val line = place.line.coerceIn(0, lines.lastIndex.coerceAtLeast(0))
    fun placeOf(key: String) = "$at/$key"
    fun columnOf(l: VodLine) = (place.columns[placeOf(l.key)] ?: 0).coerceIn(0, l.size - 1)
    val cell = (place.columns[placeOf("")] ?: 0).coerceIn(0, (cells - 1).coerceAtLeast(0))

    fun goTo(tab: Int) {
        if (tab == at || tab !in tabs.indices) return
        place.tab = tab
        place.line = 0
    }
    fun open(grid: VodGrid) {
        place.item = 0
        place.onPills = false
        place.grid = grid
    }
    fun move(key: Key) {
        if (!inside) {
            when (key) {
                Key.DirectionLeft -> goTo(at - 1)
                Key.DirectionRight -> goTo(at + 1)
                Key.DirectionDown -> place.inside = filled
            }
        } else if (lines.isNotEmpty()) {
            val l = lines[line]
            when (key) {
                Key.DirectionUp -> if (line == 0) place.inside = false else place.line = line - 1
                Key.DirectionDown -> place.line = (line + 1).coerceAtMost(lines.lastIndex)
                Key.DirectionLeft -> place.columns[placeOf(l.key)] = (columnOf(l) - 1).coerceAtLeast(0)
                Key.DirectionRight -> place.columns[placeOf(l.key)] = (columnOf(l) + 1).coerceAtMost(l.size - 1)
            }
        } else {
            val next = stepInGrid(key, cell, cells, columns)
            if (next == null) place.inside = false else place.columns[placeOf("")] = next
        }
    }
    fun press(l: VodLine, column: Int) {
        val group = l.groups.getOrNull(column)
        if (group != null) onOpen(group) else l.opens?.let(::open)
    }
    fun press() {
        when {
            !inside -> place.inside = filled
            lines.isNotEmpty() -> press(lines[line], columnOf(lines[line]))
            tab == VodTab.Genres -> open(VodGrid(genres[cell], null))
            else -> onOpen(favorites[cell])
        }
    }
    // Back goes up to the tabs first only when the page was scrolled: otherwise they are in sight already.
    BackHandler { if (inside && (line > 0 || cell >= columns)) { place.line = 0; place.columns.remove(placeOf("")); place.inside = false } else onLeave() }

    val seeAll = stringResource(R.string.soso_vod_see_all)
    val said = when {
        !inside -> nameOf(tab)
        lines.isNotEmpty() -> lines[line].let { it.groups.getOrNull(columnOf(it))?.title ?: seeAll }
        tab == VodTab.Genres -> stringResource(nameOf(genres[cell]))
        else -> favorites[cell].title
    }
    val keys = rememberPageKeys()
    SosoScreen(
        stringResource(title), profileName,
        stringResource(if (inside) R.string.soso_vod_hint_inside else R.string.soso_vod_hint_tabs),
        modifier.pageKeys(keys, said, ::move, ::press), hintAtStart = true,
    ) {
        Row(Modifier.offset(x = u(4), y = u(7.4)), horizontalArrangement = Arrangement.spacedBy(u(0.9))) {
            tabs.forEachIndexed { i, t ->
                PillButton(nameOf(t) + if (t == VodTab.Genres) "  ›" else "", i == at && !inside, on = i == at) { goTo(i); place.inside = false }
            }
        }
        val frame = Modifier.offset(y = u(12.6)).fillMaxWidth().height(u(40.6))
        when {
            lines.isNotEmpty() -> Lines(lines, line, inside, ::columnOf, progress, language == null && library.languages.isNotEmpty(), seeAll, frame.clipToBounds()) { l, c ->
                place.inside = true
                place.line = l
                place.columns[placeOf(lines[l].key)] = c
                press(lines[l], c)
            }
            tab == VodTab.Genres -> Cells(tab, TILE_COLUMNS, cells, cell, 1.1, frame) { i ->
                Tile(stringResource(nameOf(genres[i])), sceneOf(genres[i]), library.list(genres[i], null).size, inside && i == cell) { open(VodGrid(genres[i], null)) }
            }
            favorites.isEmpty() -> Notice(stringResource(R.string.soso_vod_mine_empty), Modifier.offset(x = u(4), y = u(14)).width(u(70)))
            else -> Cells(tab, COLUMNS, cells, cell, 0.6, frame) { i -> Poster(favorites[i], inside && i == cell, progress, library.languages.isNotEmpty()) { onOpen(favorites[i]) } }
        }
    }
}

/** What was started, what is new, then each genre. */
@Composable
private fun linesOf(library: VodLibrary, language: String?, resume: List<Watched>): List<VodLine> {
    val started = stringResource(R.string.soso_home_resume)
    val new = stringResource(R.string.soso_shelf_new)
    val genres = remember(library, language) { library.genres(language) }
    val names = genres.map { stringResource(nameOf(it)) }
    return remember(library, language, resume) {
        fun line(genre: Genre?, name: String): VodLine {
            val all = library.list(genre, language)
            return VodLine(genre?.name ?: "new", name, all.take(ROW_LENGTH), opens = VodGrid(genre, language).takeIf { all.size > ROW_LENGTH })
        }
        buildList {
            val begun = library.of(resume.map { it.id }, language).take(ROW_LENGTH)
            if (begun.isNotEmpty()) add(VodLine("resume", started, begun, wide = true))
            add(line(null, new))
            genres.forEachIndexed { i, genre -> add(line(genre, names[i])) }
        }.filter { it.groups.isNotEmpty() }
    }
}

/** A whole list of posters, with the languages above it. */
@Composable
private fun Whole(@StringRes title: Int, profileName: String, library: VodLibrary, grid: VodGrid, progress: Map<Long, Float>, place: VodPlace, onOpen: (VodGroup) -> Unit, modifier: Modifier) {
    val choices = if (library.languages.isEmpty()) emptyList() else listOf<String?>(null) + library.languages
    val list = remember(library, grid) { library.list(grid.genre, grid.language) }
    val item = place.item.coerceIn(0, (list.size - 1).coerceAtLeast(0))
    val onPills = choices.isNotEmpty() && (place.onPills || list.isEmpty())
    val at = choices.indexOf(grid.language).coerceAtLeast(0)
    fun speak(i: Int) {
        if (i !in choices.indices || i == at) return
        place.item = 0
        place.grid = grid.copy(language = choices[i])
    }
    fun move(key: Key) {
        if (onPills) {
            when (key) {
                Key.DirectionLeft -> speak(at - 1)
                Key.DirectionRight -> speak(at + 1)
                Key.DirectionDown -> place.onPills = false
            }
        } else {
            val next = stepInGrid(key, item, list.size, COLUMNS)
            if (next == null) place.onPills = choices.isNotEmpty() else place.item = next
        }
    }
    BackHandler { place.grid = null }
    val name = stringResource(grid.genre?.let(::nameOf) ?: R.string.soso_shelf_new)
    val keys = rememberPageKeys()
    SosoScreen(
        stringResource(title) + "  ›  " + name, profileName,
        stringResource(if (onPills) R.string.soso_vod_hint_languages else R.string.soso_vod_hint_grid),
        modifier.pageKeys(keys, if (onPills) languageTitle(choices[at]) else list.getOrNull(item)?.title ?: name, ::move, { if (onPills) place.onPills = false else list.getOrNull(item)?.let(onOpen) }),
        hintAtStart = true,
    ) {
        if (choices.isNotEmpty()) {
            Row(Modifier.offset(x = u(4), y = u(7.4)), horizontalArrangement = Arrangement.spacedBy(u(0.9))) {
                choices.forEachIndexed { i, code -> PillButton(languageTitle(code), i == at && onPills, on = i == at) { speak(i) } }
            }
        }
        if (list.isEmpty()) Notice(stringResource(R.string.soso_vod_nothing), Modifier.offset(x = u(4), y = u(14)).width(u(70)))
        else Cells(grid, COLUMNS, list.size, item, 0.6, Modifier.offset(y = u(12.6)).fillMaxWidth().height(u(40.6))) { i ->
            Poster(list[i], !onPills && i == item, progress, grid.language == null && library.languages.isNotEmpty()) { place.item = i; place.onPills = false; onOpen(list[i]) }
        }
    }
}

/** The cell reached from [at], or null when going up from the first line. */
fun stepInGrid(key: Key, at: Int, count: Int, columns: Int): Int? = when (key) {
    Key.DirectionLeft -> if (at % columns == 0) at else at - 1
    Key.DirectionRight -> if (at % columns == columns - 1 || at >= count - 1) at else at + 1
    Key.DirectionUp -> if (at < columns) null else at - columns
    Key.DirectionDown -> if (at / columns < (count - 1) / columns) (at + columns).coerceAtMost(count - 1) else at
    else -> at
}

/** A grid that shows [at], scrolled no more than it takes. [of] is what it lists: another one starts afresh. */
@Composable
fun Cells(of: Any, columns: Int, count: Int, at: Int, gap: Double, modifier: Modifier, lines: Int = 2, content: @Composable (Int) -> Unit) {
    val line = at / columns
    var top by remember(of) { mutableIntStateOf((line - lines + 1).coerceAtLeast(0)) }
    val state = remember(of) { LazyGridState(top * columns) }
    LaunchedEffect(of, line) {
        if (line < top) top = line
        if (line > top + lines - 1) top = line - lines + 1
        state.scrollToItem(top * columns)
    }
    LazyVerticalGrid(
        GridCells.Fixed(columns), modifier, state, userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = u(4)),
        horizontalArrangement = Arrangement.spacedBy(u(gap)), verticalArrangement = Arrangement.spacedBy(u(gap)),
    ) { items(count) { content(it) } }
}

@Composable
private fun Lines(
    lines: List<VodLine>, at: Int, inside: Boolean, columnOf: (VodLine) -> Int, progress: Map<Long, Float>, tellLanguage: Boolean, seeAll: String,
    modifier: Modifier, onPick: (Int, Int) -> Unit,
) {
    val state = rememberLazyListState(at)
    LaunchedEffect(at) { state.animateScrollToItem(at) }
    LazyColumn(modifier, state, userScrollEnabled = false, contentPadding = PaddingValues(bottom = u(18)), verticalArrangement = Arrangement.spacedBy(u(1.1))) {
        itemsIndexed(lines, key = { _, l -> l.key }) { i, l ->
            val column = columnOf(l)
            Column {
                Line(l.name, 1.6, Modifier.padding(start = u(4.5), bottom = u(0.3)), 600, if (inside && i == at) SosoColors.Gold else SosoColors.Soft)
                val across = rememberLazyListState(column)
                LaunchedEffect(column) { across.animateScrollToItem((column - 1).coerceAtLeast(0)) }
                LazyRow(state = across, userScrollEnabled = false, contentPadding = PaddingValues(horizontal = u(4)), horizontalArrangement = Arrangement.spacedBy(u(0.6))) {
                    itemsIndexed(l.groups, key = { _, g -> g.key }) { c, group ->
                        val chosen = inside && i == at && c == column
                        if (l.wide) {
                            val part = group.versions.firstNotNullOfOrNull { progress[it.id] }
                            WideCard(group.title, factsOf(group, tellLanguage), group.poster, chosen, progress = part) { onPick(i, c) }
                        } else {
                            Poster(group, chosen, progress, tellLanguage) { onPick(i, c) }
                        }
                    }
                    if (l.opens != null) item(key = "all") {
                        PictureCard(null, inside && i == at && column == l.groups.size, Modifier.width(u(POSTER_WIDTH)).height(u(16.2)).tap { onPick(i, l.groups.size) }, icon = SosoIcon.STACK) {
                            Line(seeAll, 1.5, Modifier.align(Alignment.BottomCenter).padding(bottom = u(3)), 600)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Poster(group: VodGroup, chosen: Boolean, progress: Map<Long, Float>, tellLanguage: Boolean, onTap: () -> Unit) =
    PosterCard(group.title, factsOf(group, tellLanguage), group.poster, chosen, progress = group.versions.firstNotNullOfOrNull { progress[it.id] }, onTap = onTap)

/** The year, and the language where titles of several are mixed. */
@Composable
fun factsOf(group: VodGroup, tellLanguage: Boolean): String =
    listOfNotNull(group.year?.toString(), languageOf(group)?.takeIf { tellLanguage || group.versions.first().name.subtitled }).joinToString("  ·  ")

@Composable
private fun Tile(name: String, @DrawableRes scene: Int, count: Int, chosen: Boolean, onTap: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(u(11.6)).chosenFrame(chosen, RoundedCornerShape(u(1.2))).padding(u(0.5)).clip(RoundedCornerShape(u(0.8))).tap(onTap)) {
        Image(painterResource(scene), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.1f to SosoColors.Ground.copy(alpha = 0.1f), 1f to SosoColors.Ground.copy(alpha = 0.88f))))
        Column(Modifier.align(Alignment.BottomStart).padding(u(1.1))) {
            Line(name, 1.7, weight = 600)
            Line(pluralStringResource(R.plurals.soso_vod_titles, count, count), 1.15, color = SosoColors.Soft)
        }
    }
}

/** The language of the sound, or that of the subtitles. */
@Composable
fun languageOf(group: VodGroup): String? = languageOf(group.versions.first())

@Composable
fun languageOf(version: VodVersion): String? {
    val code = version.name.languages.firstOrNull() ?: return null
    return when {
        !version.name.subtitled -> languageName(code)
        code == "fr" -> stringResource(R.string.soso_vod_subtitled_french)
        else -> stringResource(R.string.soso_vod_subtitled)
    }
}

private fun languageName(code: String): String =
    java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.FRENCH).replaceFirstChar { it.uppercase() }

@Composable
private fun nameOf(tab: VodTab): String = when (tab) {
    VodTab.Everything -> stringResource(R.string.soso_vod_tab_everything)
    VodTab.Mine -> stringResource(R.string.soso_vod_mine)
    VodTab.Genres -> stringResource(R.string.soso_vod_tab_genres)
    is VodTab.InLanguage -> languageTitle(tab.code)
}

/** What titles in [language] are listed under; null is every language. */
@Composable
fun languageTitle(language: String?): String = when (language) {
    null -> stringResource(R.string.soso_vod_every_language)
    "fr" -> stringResource(R.string.soso_vod_in_french)
    "ar" -> stringResource(R.string.soso_vod_in_arabic)
    else -> languageName(language)
}

@StringRes
private fun nameOf(genre: Genre): Int = when (genre) {
    Genre.ACTION -> R.string.soso_shelf_action
    Genre.COMEDY -> R.string.soso_shelf_comedy
    Genre.DRAMA -> R.string.soso_shelf_drama
    Genre.THRILLER -> R.string.soso_shelf_thriller
    Genre.FAMILY -> R.string.soso_shelf_family
    Genre.ANIME -> R.string.soso_shelf_anime
    Genre.DOCUMENTARY -> R.string.soso_shelf_documentary
    Genre.ARAB -> R.string.soso_shelf_arab
    Genre.MAGHREB -> R.string.soso_shelf_maghreb
    Genre.ELSEWHERE -> R.string.soso_shelf_elsewhere
    Genre.PLATFORMS -> R.string.soso_shelf_platforms
    Genre.MUSIC -> R.string.soso_shelf_music
    Genre.SPORT -> R.string.soso_shelf_sport
}

@DrawableRes
private fun sceneOf(genre: Genre): Int = when (genre) {
    Genre.ACTION -> R.drawable.soso_scene_espace
    Genre.COMEDY -> R.drawable.soso_scene_ballons
    Genre.DRAMA -> R.drawable.soso_scene_mer
    Genre.THRILLER -> R.drawable.soso_scene_foret
    Genre.FAMILY -> R.drawable.soso_scene_ballons
    Genre.ANIME -> R.drawable.soso_scene_lanternes
    Genre.DOCUMENTARY -> R.drawable.soso_scene_montagne
    Genre.ARAB -> R.drawable.soso_scene_desert
    Genre.MAGHREB -> R.drawable.soso_scene_medina
    Genre.ELSEWHERE -> R.drawable.soso_scene_ville
    Genre.PLATFORMS -> R.drawable.soso_scene_studio
    Genre.MUSIC -> R.drawable.soso_scene_concert
    Genre.SPORT -> R.drawable.soso_scene_stade
}
