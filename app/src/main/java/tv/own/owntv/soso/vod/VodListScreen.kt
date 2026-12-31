package tv.own.owntv.soso.vod

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.sort.VodLibrary
import tv.own.owntv.soso.sort.VodRow
import tv.own.owntv.soso.sort.VodShelf
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.requestFocusRetrying
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u

private const val COLUMNS = 5
private const val ROWS = 2

/** Categories on the left, posters on the right. [library] is null while titles are being read. */
@Composable
fun VodList(
    @StringRes title: Int,
    profileName: String,
    library: VodLibrary?,
    mine: Set<Long>,
    progress: Map<Long, Float>,
    place: VodPlace,
    onOpen: (VodGroup) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
) {
    val rows = library?.rows.orEmpty()
    val at = place.row.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val list = remember(library, rows.getOrNull(at), mine) { rows.getOrNull(at)?.let { library?.list(it, mine) }.orEmpty() }
    val item = place.item.coerceIn(0, (list.size - 1).coerceAtLeast(0))
    val inGrid = place.inGrid && list.isNotEmpty()
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(restoreFocus) {
        requestFocusRetrying(focus)
        if (restoreFocus) onRestored()
    }
    BackHandler { if (inGrid) place.inGrid = false else onLeave() }

    fun goTo(row: Int) {
        if (row == at) return
        place.row = row
        place.item = 0
    }

    // The list on the left or the grid takes the keys; the focus itself never leaves this box, so it cannot get lost.
    fun move(key: Key) {
        if (!inGrid) {
            when (key) {
                Key.DirectionUp -> goTo((at - 1).coerceAtLeast(0))
                Key.DirectionDown -> goTo((at + 1).coerceAtMost((rows.size - 1).coerceAtLeast(0)))
                Key.DirectionRight -> if (list.isNotEmpty()) place.inGrid = true
            }
            return
        }
        when (key) {
            Key.DirectionLeft -> if (item % COLUMNS == 0) place.inGrid = false else place.item = item - 1
            Key.DirectionRight -> if (item % COLUMNS < COLUMNS - 1 && item < list.lastIndex) place.item = item + 1
            Key.DirectionUp -> if (item >= COLUMNS) place.item = item - COLUMNS
            Key.DirectionDown -> if (item / COLUMNS < list.lastIndex / COLUMNS) place.item = (item + COLUMNS).coerceAtMost(list.lastIndex)
        }
    }
    // OK acts when it is let go: held, it would press the first button of the page it opens.
    var pressed by remember { mutableStateOf(false) }
    fun onKey(e: KeyEvent): Boolean {
        val down = e.type == KeyEventType.KeyDown
        when (e.key) {
            Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> if (down) move(e.key)
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (!down && pressed) { if (inGrid) onOpen(list[item]) else if (list.isNotEmpty()) place.inGrid = true }
                pressed = down
            }
            else -> return false
        }
        return true
    }

    val said = if (inGrid) list[item].title else rows.getOrNull(at)?.let { nameOf(it) }.orEmpty()
    SosoScreen(
        title = stringResource(title),
        profile = profileName,
        hint = stringResource(if (inGrid) R.string.soso_vod_hint_grid else R.string.soso_vod_hint_categories),
        hintAtStart = true,
        modifier = modifier
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { onKey(it) }
            .focusable()
            .semantics { contentDescription = said },
    ) {
        if (library == null || library.groups.isEmpty()) {
            Text(
                stringResource(if (library == null) R.string.soso_vod_loading else R.string.soso_vod_no_source),
                Modifier.offset(x = u(4), y = u(9)).width(u(60)), color = SosoColors.Soft, style = sosoText(1.7, line = 1.5),
            )
        } else {
            Box(Modifier.offset(x = u(4), y = u(8.2)).width(u(25)).height(u(43.2))) {
                Categories(library, rows, at, mine, focused && !inGrid) { goTo(it); place.inGrid = false }
            }
            Box(Modifier.offset(x = u(31.6), y = u(7.8)).width(u(64.8)).height(u(44))) {
                if (list.isEmpty()) {
                    Text(stringResource(R.string.soso_vod_mine_empty), Modifier.padding(u(0.8)), color = SosoColors.Soft, style = sosoText(1.7, line = 1.5))
                } else {
                    Posters(rows[at], list, item, focused && inGrid, progress) { i -> place.item = i; place.inGrid = true; onOpen(list[i]) }
                }
            }
        }
    }
}

@Composable
private fun Categories(library: VodLibrary, rows: List<VodRow>, at: Int, mine: Set<Long>, active: Boolean, onPick: (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (at - 3).coerceAtLeast(0))
    var top by remember { mutableIntStateOf((at - 3).coerceAtLeast(0)) }
    LaunchedEffect(at) {
        if (at < top) top = at
        if (at > top + 7) top = at - 7
        state.scrollToItem(top)
    }
    val pick by rememberUpdatedState(onPick)
    LazyColumn(state = state, userScrollEnabled = false, verticalArrangement = Arrangement.spacedBy(u(0.3))) {
        itemsIndexed(rows, key = { _, row -> row.toString() }) { i, row ->
            val shape = RoundedCornerShape(u(0.7))
            val chosen = i == at
            Row(
                Modifier.fillMaxWidth().height(u(5.1)).clip(shape)
                    .background(if (chosen && active) SosoColors.Wine else if (chosen) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                    .then(if (chosen && active) Modifier.border(u(0.25), SosoColors.Gold, shape) else Modifier)
                    .pointerInput(i) { detectTapGestures { pick(i) } }
                    .padding(start = u(0.8), end = u(1.2)),
                horizontalArrangement = Arrangement.spacedBy(u(1.2)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (row == VodRow.InLanguage("fr")) {
                    Image(painterResource(R.drawable.soso_flag_fr), null, Modifier.size(u(3.7)).clip(CircleShape), contentScale = ContentScale.Crop)
                } else {
                    Box(Modifier.size(u(3.7)).background(SosoColors.Chip, CircleShape), contentAlignment = Alignment.Center) { SosoIconView(iconOf(row), u(2.1)) }
                }
                Line(nameOf(row), 1.6, Modifier.weight(1f), 500)
                val count = remember(library, row, mine) { library.list(row, mine).size }
                Line("%,d".format(java.util.Locale.FRENCH, count), 1.2, color = SosoColors.Soft)
            }
        }
    }
}

@Composable
private fun Posters(row: VodRow, list: List<VodGroup>, at: Int, active: Boolean, progress: Map<Long, Float>, onPick: (Int) -> Unit) {
    val line = at / COLUMNS
    var top by remember(row) { mutableIntStateOf((line - ROWS + 1).coerceAtLeast(0)) }
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = top * COLUMNS)
    LaunchedEffect(row, line) {
        if (line < top) top = line
        if (line > top + ROWS - 1) top = line - ROWS + 1
        state.scrollToItem(top * COLUMNS)
    }
    val pick by rememberUpdatedState(onPick)
    LazyVerticalGrid(
        GridCells.Fixed(COLUMNS), state = state, userScrollEnabled = false,
        horizontalArrangement = Arrangement.spacedBy(u(0.7)), verticalArrangement = Arrangement.spacedBy(u(0.4)),
    ) {
        itemsIndexed(list, key = { _, g -> g.key }) { i, group ->
            Poster(group, active && i == at, group.versions.firstNotNullOfOrNull { progress[it.id] }, Modifier.pointerInput(i) { detectTapGestures { pick(i) } })
        }
    }
}

@Composable
private fun Poster(group: VodGroup, focused: Boolean, progress: Float?, modifier: Modifier) {
    Box(
        modifier.fillMaxWidth().height(u(21.4))
            .then(if (focused) Modifier.border(u(0.35), SosoColors.Gold, RoundedCornerShape(u(1.2))) else Modifier)
            .padding(u(0.5)).clip(RoundedCornerShape(u(0.8))).background(SosoColors.Panel),
    ) {
        // Seen while the poster loads, or when there is none.
        SosoIconView(SosoIcon.FILM, u(4), Modifier.align(Alignment.Center).offset(y = u(-2)), SosoColors.Track)
        if (group.poster != null) AsyncImage(group.poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 0.9f to SosoColors.Ground.copy(alpha = 0.95f))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = u(0.9), vertical = u(1))) {
            Text(group.title, color = Color.White, style = sosoText(1.45, 600, 1.2), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Line(listOfNotNull(languageOf(group), group.year?.toString()).joinToString("  ·  "), 1.15, color = SosoColors.Soft)
        }
        progress?.let { Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(it.coerceIn(0f, 1f)).height(u(0.4)).background(SosoColors.Gold)) }
    }
}

/** The language of the sound, or that of the subtitles. */
@Composable
fun languageOf(group: VodGroup): String? {
    val code = group.languages.firstOrNull() ?: return null
    return when {
        !group.versions.first().name.subtitled -> languageName(code)
        code == "fr" -> stringResource(R.string.soso_vod_subtitled_french)
        else -> stringResource(R.string.soso_vod_subtitled)
    }
}

private fun languageName(code: String): String =
    java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.FRENCH).replaceFirstChar { it.uppercase() }

@Composable
private fun nameOf(row: VodRow): String = when (row) {
    VodRow.Everything -> stringResource(R.string.soso_vod_everything)
    VodRow.Mine -> stringResource(R.string.soso_vod_mine)
    is VodRow.InLanguage -> when (row.code) {
        "fr" -> stringResource(R.string.soso_vod_in_french)
        "ar" -> stringResource(R.string.soso_vod_in_arabic)
        else -> languageName(row.code)
    }
    is VodRow.OnShelf -> stringResource(nameOf(row.shelf))
}

@StringRes
private fun nameOf(shelf: VodShelf): Int = when (shelf) {
    VodShelf.NEW -> R.string.soso_shelf_new
    VodShelf.RAMADAN -> R.string.soso_shelf_ramadan
    VodShelf.UHD -> R.string.soso_shelf_uhd
    VodShelf.ACTION -> R.string.soso_shelf_action
    VodShelf.ADVENTURE -> R.string.soso_shelf_adventure
    VodShelf.COMEDY -> R.string.soso_shelf_comedy
    VodShelf.DRAMA -> R.string.soso_shelf_drama
    VodShelf.THRILLER -> R.string.soso_shelf_thriller
    VodShelf.SCIENCE_FICTION -> R.string.soso_shelf_science_fiction
    VodShelf.FAMILY -> R.string.soso_shelf_family
    VodShelf.ANIME -> R.string.soso_shelf_anime
    VodShelf.HEROES -> R.string.soso_shelf_heroes
    VodShelf.DOCUMENTARY -> R.string.soso_shelf_documentary
    VodShelf.ARAB -> R.string.soso_shelf_arab
    VodShelf.MAGHREB -> R.string.soso_shelf_maghreb
    VodShelf.TURKISH -> R.string.soso_shelf_turkish
    VodShelf.ASIAN -> R.string.soso_shelf_asian
    VodShelf.DUBBED -> R.string.soso_shelf_dubbed
    VodShelf.QUEBEC -> R.string.soso_country_quebec
    VodShelf.NETFLIX -> R.string.soso_shelf_netflix
    VodShelf.PLATFORMS -> R.string.soso_shelf_platforms
    VodShelf.TELEVISION -> R.string.soso_shelf_television
    VodShelf.WESTERN -> R.string.soso_shelf_western
    VodShelf.CHRISTMAS -> R.string.soso_shelf_christmas
    VodShelf.CLASSICS -> R.string.soso_shelf_classics
    VodShelf.STAGE -> R.string.soso_shelf_stage
    VodShelf.MUSIC -> R.string.soso_shelf_music
    VodShelf.SPORT -> R.string.soso_shelf_sport
    VodShelf.RELIGION -> R.string.soso_shelf_religion
    VodShelf.OTHER -> R.string.soso_shelf_other
}

private fun iconOf(row: VodRow): SosoIcon = when (row) {
    VodRow.Everything -> SosoIcon.STACK
    VodRow.Mine -> SosoIcon.STAR
    is VodRow.InLanguage -> SosoIcon.GLOBE
    is VodRow.OnShelf -> when (row.shelf) {
        VodShelf.RAMADAN, VodShelf.RELIGION -> SosoIcon.MOON
        VodShelf.FAMILY, VodShelf.ANIME, VodShelf.CHRISTMAS -> SosoIcon.BALLOON
        VodShelf.ADVENTURE, VodShelf.DOCUMENTARY, VodShelf.ARAB, VodShelf.MAGHREB, VodShelf.TURKISH, VodShelf.ASIAN, VodShelf.QUEBEC, VodShelf.WESTERN -> SosoIcon.GLOBE
        VodShelf.COMEDY, VodShelf.DRAMA, VodShelf.STAGE -> SosoIcon.PEOPLE
        VodShelf.MUSIC -> SosoIcon.NOTE
        VodShelf.SPORT -> SosoIcon.BALL
        VodShelf.NETFLIX, VodShelf.PLATFORMS, VodShelf.TELEVISION -> SosoIcon.TV
        VodShelf.HEROES, VodShelf.UHD -> SosoIcon.STAR
        else -> SosoIcon.FILM
    }
}
