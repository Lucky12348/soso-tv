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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.soso.live.flagOf
import tv.own.owntv.soso.live.nameOf
import tv.own.owntv.soso.sort.Country
import tv.own.owntv.soso.sort.Genre
import tv.own.owntv.soso.sort.Origin
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.sort.VodLibrary
import tv.own.owntv.soso.sort.VodVersion
import tv.own.owntv.soso.ui.Cap
import tv.own.owntv.soso.ui.Keyboard
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.MenuLine
import tv.own.owntv.soso.ui.MenuOver
import tv.own.owntv.soso.ui.MenuPlace
import tv.own.owntv.soso.ui.Notice
import tv.own.owntv.soso.ui.POSTER_WIDTH
import tv.own.owntv.soso.ui.PictureCard
import tv.own.owntv.soso.ui.PosterCard
import tv.own.owntv.soso.ui.PosterShadows
import tv.own.owntv.soso.ui.SheetLine
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.StartAt
import tv.own.owntv.soso.ui.WaitingCard
import tv.own.owntv.soso.ui.WideCard
import tv.own.owntv.soso.ui.capName
import tv.own.owntv.soso.ui.chosenFrame
import tv.own.owntv.soso.ui.grouped
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.tap
import tv.own.owntv.soso.ui.typed
import tv.own.owntv.soso.ui.u

/** Posters side by side on a page that is all posters. */
private const val COLUMNS = 7
private const val TILE_COLUMNS = 4
private const val COUNTRY_COLUMNS = 3
private const val FOUND_COLUMNS = 5

/** Titles of a row before "see all". */
private const val ROW_LENGTH = 20

/** One row of the page. [opens] is the whole list it is the beginning of. */
class VodLine(val key: String, val name: String, val groups: List<VodGroup>, val wide: Boolean = false, val opens: VodView? = null) {
    val size: Int get() = groups.size + if (opens == null) 0 else 1
}

/** What the page shows, besides its own place. */
class VodLists(
    @StringRes val title: Int,
    @DrawableRes val face: Int,
    @StringRes val waiting: Int,
    val state: VodState,
    val mine: List<VodGroup>,
    val started: List<VodGroup>,
    val resume: List<Watched>,
    /** Null while the first search goes on. */
    val found: List<VodGroup>?,
    val without: Set<Genre> = emptySet(),
    val byName: Boolean = false,
    /** The title that another one is being looked for to go with. */
    val joining: String? = null,
)

class VodListActions(
    val open: (VodGroup) -> Unit,
    val play: (VodGroup) -> Unit,
    val isMine: (VodGroup) -> Boolean,
    val toggleMine: (VodGroup) -> Unit,
    val forget: (VodGroup) -> Unit,
    val origin: (Origin) -> Unit,
    val leave: () -> Unit,
    val stopJoining: () -> Unit = {},
)

private object Bar {
    const val SEARCH = 0
    const val COUNTRY = 1
    const val GENRE = 2
    const val MINE = 3
}

/** A cell of the page that the remote can be on. */
private class Spot(val key: String, val count: Int, val columns: Int)

/** A bar above to search and to choose a country and a genre, and below it rows of titles or one whole list. */
@Composable
fun VodList(profileName: String, lists: VodLists, place: VodPlace, actions: VodListActions, modifier: Modifier = Modifier) {
    if (place.view == VodView.Search) {
        TitleSearchPage(profileName, lists, place, actions, modifier)
        return
    }
    val state = lists.state
    val library = state.library
    val empty = library != null && state.origins.isEmpty()
    val view = place.view
    val genre = (view as? VodView.Whole)?.genre
    val progress = remember(lists.resume) { lists.resume.associate { it.id to it.part } }
    val lines = if (view == VodView.Rows && library != null) linesOf(library, lists.started, lists.without, lists.byName) else emptyList()
    val genres = remember(library) { library?.genres.orEmpty() }
    val posters = remember(view, library, lists.mine, lists.byName) {
        when (view) {
            VodView.Mine -> lists.mine
            is VodView.Whole -> library?.list(view.genre, lists.byName).orEmpty()
            else -> emptyList()
        }
    }
    val spot = when (view) {
        VodView.Countries -> Spot("countries", state.origins.size, COUNTRY_COLUMNS)
        VodView.Genres -> Spot("genres", if (library == null) 0 else genres.size + 1, TILE_COLUMNS)
        else -> Spot("$view/${state.origin?.id}", posters.size, COLUMNS)
    }
    val filled = lines.isNotEmpty() || spot.count > 0
    val inside = place.inside && filled
    val line = place.line.coerceIn(0, lines.lastIndex.coerceAtLeast(0))
    val cell = (place.columns[spot.key] ?: 0).coerceIn(0, (spot.count - 1).coerceAtLeast(0))
    fun columnOf(l: VodLine) = (place.columns[l.key] ?: 0).coerceIn(0, l.size - 1)
    val menu = remember { MenuPlace() }

    fun show(next: VodView, into: Boolean) {
        if (next == VodView.Countries || next == VodView.Genres) { if (view != VodView.Countries && view != VodView.Genres) place.from = view }
        if (next == VodView.Countries) place.columns["countries"] = state.origins.indexOfFirst { it.first == state.origin }.coerceAtLeast(0)
        place.view = next
        place.line = 0
        place.inside = into
    }
    fun choose(origin: Origin) {
        place.columns.clear()
        actions.origin(origin)
        show(place.from.takeIf { it != VodView.Mine } ?: VodView.Rows, false)
    }
    fun choose(genre: Genre?) = show(if (genre == null) VodView.Rows else VodView.Whole(genre), true)
    fun press(button: Int) {
        place.button = button
        when (button) {
            Bar.SEARCH -> {
                // From the countries or the genres, Back leads where they would: they would otherwise lead to themselves.
                if (view != VodView.Countries && view != VodView.Genres) place.from = view
                place.view = VodView.Search
            }
            Bar.COUNTRY -> if (view == VodView.Countries) show(place.from, false) else if (state.origins.isNotEmpty()) show(VodView.Countries, true)
            Bar.GENRE -> if (view == VodView.Genres) show(place.from, false) else if (library != null) show(VodView.Genres, true)
            Bar.MINE -> if (view == VodView.Mine) show(VodView.Rows, false) else show(VodView.Mine, lists.mine.isNotEmpty())
        }
    }
    fun move(key: Key) {
        if (menu.open) return menu.move(key)
        if (!inside) {
            when (key) {
                Key.DirectionLeft -> place.button = (place.button - 1).coerceAtLeast(0)
                Key.DirectionRight -> place.button = (place.button + 1).coerceAtMost(Bar.MINE)
                Key.DirectionDown -> place.inside = filled
            }
        } else if (lines.isNotEmpty()) {
            val l = lines[line]
            when (key) {
                Key.DirectionUp -> if (line == 0) place.inside = false else place.line = line - 1
                Key.DirectionDown -> place.line = (line + 1).coerceAtMost(lines.lastIndex)
                Key.DirectionLeft -> place.columns[l.key] = (columnOf(l) - 1).coerceAtLeast(0)
                Key.DirectionRight -> place.columns[l.key] = (columnOf(l) + 1).coerceAtMost(l.size - 1)
            }
        } else {
            val next = stepInGrid(key, cell, spot.count, spot.columns)
            if (next == null) place.inside = false else place.columns[spot.key] = next
        }
    }
    fun pressCell(i: Int) {
        place.columns[spot.key] = i
        when (view) {
            VodView.Countries -> choose(state.origins[i].first)
            VodView.Genres -> choose(genres.getOrNull(i - 1))
            else -> { place.inside = true; actions.open(posters[i]) }
        }
    }
    fun press(l: Int, column: Int) {
        place.inside = true
        place.line = l
        place.columns[lines[l].key] = column
        val group = lines[l].groups.getOrNull(column)
        if (group != null) actions.open(group) else lines[l].opens?.let { show(it, true) }
    }
    fun press() {
        when {
            menu.open -> menu.press()
            !inside -> press(place.button)
            lines.isNotEmpty() -> press(line, columnOf(lines[line]))
            else -> pressCell(cell)
        }
    }
    val resumeName = stringResource(R.string.soso_home_resume)
    val openName = stringResource(R.string.soso_menu_open)
    val addName = stringResource(R.string.soso_vod_add_mine)
    val removeName = stringResource(R.string.soso_menu_remove_mine)
    val forgetName = stringResource(R.string.soso_menu_forget)
    fun hold() {
        if (menu.open || !inside) return
        val group = (if (lines.isNotEmpty()) lines[line].groups.getOrNull(columnOf(lines[line])) else posters.getOrNull(cell)) ?: return
        val begun = group.all.any { it.id in progress }
        menu.show(
            group.title,
            listOfNotNull(
                MenuLine(resumeName) { actions.play(group) }.takeIf { begun },
                MenuLine(openName) { actions.open(group) },
                MenuLine(if (actions.isMine(group)) removeName else addName) { actions.toggleMine(group) },
                MenuLine(forgetName) { actions.forget(group) }.takeIf { begun },
            ),
        )
    }
    BackHandler {
        when {
            view == VodView.Countries || view == VodView.Genres -> show(place.from, false)
            view != VodView.Rows -> show(VodView.Rows, false)
            inside && line > 0 -> { place.line = 0; place.inside = false }
            else -> actions.leave()
        }
    }

    val seeAll = stringResource(R.string.soso_vod_see_all)
    val names = listOf(
        stringResource(R.string.soso_vod_search),
        state.origin?.let { nameOf(it) } ?: stringResource(R.string.soso_vod_country),
        stringResource(genre?.let(::nameOf) ?: if (view is VodView.Whole) R.string.soso_shelf_new else R.string.soso_vod_all_genres),
        stringResource(R.string.soso_vod_mine),
    )
    val said = when {
        menu.open -> menu.said
        !inside -> names[place.button]
        lines.isNotEmpty() -> lines[line].let { it.groups.getOrNull(columnOf(it))?.title ?: seeAll }
        view == VodView.Countries -> nameOf(state.origins[cell].first)
        view == VodView.Genres -> genres.getOrNull(cell - 1)?.let { stringResource(nameOf(it)) } ?: names[Bar.GENRE]
        else -> posters[cell].title
    }
    val keys = rememberPageKeys()
    SosoScreen(
        stringResource(lists.title), profileName,
        stringResource(
            when {
                !inside -> R.string.soso_vod_hint_bar
                view == VodView.Countries || view == VodView.Genres -> R.string.soso_vod_hint_pick
                else -> R.string.soso_vod_hint_inside
            },
        ),
        modifier.pageKeys(keys, said, ::move, ::press, ::hold), hintAtStart = true,
    ) {
        Row(Modifier.offset(x = u(4), y = u(7.4)), horizontalArrangement = Arrangement.spacedBy(u(0.9))) {
            BarButton(names[0], place.button == 0 && !inside, icon = SosoIcon.SEARCH) { press(0) }
            BarButton(names[1], place.button == 1 && !inside, on = view == VodView.Countries, flag = state.origin?.let(::flagOf), opens = true) { press(1) }
            BarButton(names[2], place.button == 2 && !inside, on = view == VodView.Genres || view is VodView.Whole, opens = true) { press(2) }
            BarButton(names[3], place.button == 3 && !inside, on = view == VodView.Mine) { press(3) }
        }
        val frame = Modifier.offset(y = u(12.6)).fillMaxWidth().height(u(40.6))
        when {
            empty -> Notice(stringResource(R.string.soso_vod_no_source), Modifier.offset(x = u(4), y = u(14)).width(u(70)))
            view == VodView.Countries -> Cells(view, COUNTRY_COLUMNS, state.origins.size, cell, 0.8, frame, lines = 6) { i ->
                val (origin, count) = state.origins[i]
                SheetLine(inside && i == cell, Modifier.background(SosoColors.Panel, RoundedCornerShape(u(0.7))), onTap = { pressCell(i) }) {
                    Image(painterResource(flagOf(origin)), null, Modifier.size(u(3.2)).clip(CircleShape), contentScale = ContentScale.Crop)
                    Line(nameOf(origin), 1.7, Modifier.weight(1f), 500)
                    Line(grouped(count), 1.3, color = SosoColors.Soft)
                }
            }
            view == VodView.Mine && posters.isEmpty() -> Notice(stringResource(R.string.soso_vod_mine_empty), Modifier.offset(x = u(4), y = u(14)).width(u(70)))
            view == VodView.Mine -> Cells(spot.key, COLUMNS, posters.size, cell, 0.6, frame) { i -> Poster(posters[i], inside && i == cell, progress, true) { pressCell(i) } }
            library == null -> {
                PosterShadows(Modifier.offset(x = u(4.5), y = u(14.6)))
                WaitingCard(
                    lists.face, stringResource(lists.waiting),
                    if (state.total > 0) stringResource(R.string.soso_wait_sorted, grouped(state.done), grouped(state.total)) else stringResource(R.string.soso_wait_source),
                    if (state.total > 0) state.done.toFloat() / state.total else null,
                    Modifier.align(Alignment.TopCenter).offset(y = u(20)),
                )
            }
            view == VodView.Genres -> Cells(view, TILE_COLUMNS, genres.size + 1, cell, 1.1, frame, lines = 3) { i ->
                val of = genres.getOrNull(i - 1)
                Tile(stringResource(of?.let(::nameOf) ?: R.string.soso_vod_all_genres), of?.let(::sceneOf) ?: R.drawable.soso_scene_desert, library.list(of).size, inside && i == cell) { pressCell(i) }
            }
            lines.isNotEmpty() -> Lines(lines, line, inside, ::columnOf, progress, seeAll, frame.clipToBounds(), ::press)
            posters.isEmpty() -> Notice(stringResource(R.string.soso_vod_nothing), Modifier.offset(x = u(4), y = u(14)).width(u(70)))
            else -> Cells(spot.key, COLUMNS, posters.size, cell, 0.6, frame) { i -> Poster(posters[i], inside && i == cell, progress, false) { pressCell(i) } }
        }
        MenuOver(menu)
    }
}

/** A button of the bar, with a flag or a drawing before its name. */
@Composable
private fun BarButton(name: String, chosen: Boolean, on: Boolean = false, icon: SosoIcon? = null, @DrawableRes flag: Int? = null, opens: Boolean = false, onTap: () -> Unit) {
    val ink = if (chosen) SosoColors.Ground else Color.White
    Row(
        Modifier.height(u(3.75)).clip(CircleShape)
            .background(if (chosen) SosoColors.Gold else if (on) Color.White.copy(alpha = 0.3f) else SosoColors.Chip)
            .tap(onTap).padding(start = u(if (flag != null) 0.8 else 1.7), end = u(1.7)),
        horizontalArrangement = Arrangement.spacedBy(u(0.8)), verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { SosoIconView(it, u(1.9), color = ink) }
        flag?.let { Image(painterResource(it), null, Modifier.size(u(2.4)).clip(CircleShape), contentScale = ContentScale.Crop) }
        Line(name, 1.5, weight = 600, color = ink)
        if (opens) SosoIconView(SosoIcon.DOWN, u(1.3), color = ink)
    }
}

/** What was started, what is new, then each genre. */
@Composable
private fun linesOf(library: VodLibrary, started: List<VodGroup>, without: Set<Genre>, byName: Boolean): List<VodLine> {
    val resume = stringResource(R.string.soso_home_resume)
    val new = stringResource(R.string.soso_shelf_new)
    val genres = remember(library, without) { library.genres.filter { it !in without } }
    val names = genres.map { stringResource(nameOf(it)) }
    return remember(library, started, genres, byName) {
        fun line(genre: Genre?, name: String): VodLine {
            val all = library.list(genre, byName && genre != null)
            return VodLine(genre?.name ?: "new", name, all.take(ROW_LENGTH), opens = VodView.Whole(genre).takeIf { all.size > ROW_LENGTH })
        }
        buildList {
            if (started.isNotEmpty()) add(VodLine("resume", resume, started.take(ROW_LENGTH), wide = true))
            add(line(null, new))
            genres.forEachIndexed { i, genre -> add(line(genre, names[i])) }
        }.filter { it.groups.isNotEmpty() }
    }
}

/** Letters on the left, the titles that answer on the right. */
@Composable
private fun TitleSearchPage(profileName: String, lists: VodLists, place: VodPlace, actions: VodListActions, modifier: Modifier) {
    val search = place.search
    val query by search.query.collectAsStateWithLifecycle()
    val found = lists.found.orEmpty()
    val inResults = search.inResults && found.isNotEmpty()
    val item = search.item.coerceIn(0, (found.size - 1).coerceAtLeast(0))
    fun close() { if (lists.joining != null) actions.stopJoining() else { search.inResults = false; place.view = place.from } }
    fun move(key: Key) {
        if (!inResults) {
            if (!search.keyboard.move(key) && key == Key.DirectionRight) search.inResults = found.isNotEmpty()
        } else if (key == Key.DirectionLeft && item % FOUND_COLUMNS == 0) {
            search.inResults = false
        } else {
            search.item = stepInGrid(key, item, found.size, FOUND_COLUMNS) ?: item
        }
    }
    fun press(cap: Cap) = search.type(search.keyboard.press(cap, search.query.value))
    BackHandler { if (inResults) search.inResults = false else close() }
    val keys = rememberPageKeys()
    val title = stringResource(R.string.soso_vod_search)
    SosoScreen(
        stringResource(lists.title) + "  ›  " + (lists.joining?.let { stringResource(R.string.soso_vod_join_title, it) } ?: title), profileName,
        stringResource(if (inResults) R.string.soso_search_hint_results else R.string.soso_search_hint_keyboard),
        modifier.pageKeys(keys, if (inResults) found[item].title else capName(search.keyboard.cap), ::move, { if (inResults) actions.open(found[item]) else press(search.keyboard.cap) }) { e ->
            typed(e, search.query.value)?.also(search::type) != null
        },
        hintAtStart = true,
    ) {
        Column(Modifier.offset(x = u(4), y = u(7.4)).width(u(29)), verticalArrangement = Arrangement.spacedBy(u(1.2))) {
            Row(
                Modifier.fillMaxWidth().height(u(5.2)).background(SosoColors.Panel, RoundedCornerShape(u(0.9))).padding(horizontal = u(1.4)),
                horizontalArrangement = Arrangement.spacedBy(u(1)), verticalAlignment = Alignment.CenterVertically,
            ) {
                SosoIconView(SosoIcon.SEARCH, u(2), color = SosoColors.Gold)
                Line(if (query.isEmpty()) title else "$query|", 1.8, Modifier.weight(1f), 500, if (query.isEmpty()) SosoColors.Faint else Color.White)
            }
            Keyboard(search.keyboard, !inResults) { search.inResults = false; press(it) }
        }
        val frame = Modifier.offset(x = u(33), y = u(7.4)).width(u(63)).height(u(45.8))
        if (found.isEmpty()) {
            val text = when {
                query.isBlank() -> if (lists.joining != null) R.string.soso_vod_join_start else R.string.soso_vod_search_start
                lists.found == null -> R.string.soso_search_looking
                else -> R.string.soso_search_nothing
            }
            Notice(stringResource(text), frame.padding(start = u(4), top = u(1)))
        } else {
            Cells(query, FOUND_COLUMNS, found.size, item, 0.6, frame) { i -> Poster(found[i], inResults && i == item, emptyMap(), true) { search.item = i; search.inResults = true; actions.open(found[i]) } }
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
    lines: List<VodLine>, at: Int, inside: Boolean, columnOf: (VodLine) -> Int, progress: Map<Long, Float>, seeAll: String,
    modifier: Modifier, onPick: (Int, Int) -> Unit,
) {
    val state = rememberLazyListState(at)
    state.StartAt(at, lines.map { it.key })
    LazyColumn(modifier, state, userScrollEnabled = false, contentPadding = PaddingValues(bottom = u(18)), verticalArrangement = Arrangement.spacedBy(u(1.1))) {
        itemsIndexed(lines, key = { _, l -> l.key }) { i, l ->
            val column = columnOf(l)
            Column {
                Line(l.name, 1.6, Modifier.padding(start = u(4.5), bottom = u(0.3)), 600, if (inside && i == at) SosoColors.Gold else SosoColors.Soft)
                val across = rememberLazyListState(column)
                across.StartAt((column - 1).coerceAtLeast(0), remember(l.groups) { l.groups.map { it.key } })
                LazyRow(state = across, userScrollEnabled = false, contentPadding = PaddingValues(horizontal = u(4)), horizontalArrangement = Arrangement.spacedBy(u(0.6))) {
                    itemsIndexed(l.groups, key = { _, g -> g.key }) { c, group ->
                        val chosen = inside && i == at && c == column
                        if (l.wide) {
                            val part = group.all.firstNotNullOfOrNull { progress[it.id] }
                            WideCard(group.title, factsOf(group, true), group.poster, chosen, progress = part) { onPick(i, c) }
                        } else {
                            Poster(group, chosen, progress, false) { onPick(i, c) }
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
    PosterCard(group.title, factsOf(group, tellLanguage), group.poster, chosen, progress = group.all.firstNotNullOfOrNull { progress[it.id] }, onTap = onTap)

/** The year, and where the title comes from when titles of several countries are mixed. */
@Composable
fun factsOf(group: VodGroup, tellOrigin: Boolean): String = listOfNotNull(
    group.year?.toString(), nameOf(group.origin).takeIf { tellOrigin && group.origin != Origin.Elsewhere }, languageOf(group).takeIf { group.versions.first().name.subtitled },
).joinToString("  ·  ")

@Composable
fun nameOf(origin: Origin): String = when (origin) {
    Origin.ArabWorld -> stringResource(R.string.soso_origin_arab)
    Origin.Elsewhere -> stringResource(R.string.soso_origin_other)
    // Sources say "EN", whether a film is American or British.
    is Origin.From -> if (origin.country == Country.UNITED_KINGDOM) stringResource(R.string.soso_origin_english) else nameOf(origin.country)
}

@DrawableRes
fun flagOf(origin: Origin): Int = when (origin) {
    Origin.ArabWorld -> R.drawable.soso_scene_desert
    Origin.Elsewhere -> R.drawable.soso_scene_espace
    is Origin.From -> flagOf(origin.country)
}

@Composable
private fun Tile(name: String, @DrawableRes scene: Int, count: Int, chosen: Boolean, onTap: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(u(11.6)).chosenFrame(chosen, RoundedCornerShape(u(1.2))).padding(u(0.5)).clip(RoundedCornerShape(u(0.8))).tap(onTap)) {
        Image(painterResource(scene), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.1f to SosoColors.Ground.copy(alpha = 0.1f), 1f to SosoColors.Ground.copy(alpha = 0.88f))))
        Column(Modifier.align(Alignment.BottomStart).padding(u(1.1))) {
            Line(name, 1.7, weight = 600)
            Line(pluralStringResource(R.plurals.soso_vod_titles, count, grouped(count)), 1.15, color = SosoColors.Soft)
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
    java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.getDefault()).replaceFirstChar { it.uppercase() }

@StringRes
fun nameOf(genre: Genre): Int = when (genre) {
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
fun sceneOf(genre: Genre): Int = when (genre) {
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
