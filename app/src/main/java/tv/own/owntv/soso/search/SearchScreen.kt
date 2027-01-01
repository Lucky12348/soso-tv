package tv.own.owntv.soso.search

import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.live.DirectViewModel
import tv.own.owntv.soso.live.LiveGroup
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.ui.Keyboard
import tv.own.owntv.soso.ui.KeyboardPlace
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.LogoPanel
import tv.own.owntv.soso.ui.Notice
import tv.own.owntv.soso.ui.PictureCard
import tv.own.owntv.soso.ui.PillButton
import tv.own.owntv.soso.ui.PosterCard
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.capName
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.searchBoard
import tv.own.owntv.soso.ui.tap
import tv.own.owntv.soso.ui.typed
import tv.own.owntv.soso.ui.u
import tv.own.owntv.soso.vod.VodViewModel
import tv.own.owntv.soso.vod.factsOf
import tv.own.owntv.soso.vod.languageTitle

internal enum class Zone { KEYBOARD, LANGUAGES, RESULTS }

/** What is being looked for, kept so that Back from a title or a channel lands on its line again. */
class SearchPlace {
    internal val keyboard = KeyboardPlace { searchBoard(it) }
    val query = MutableStateFlow("")
    val language = MutableStateFlow<String?>(null)
    internal var zone by mutableStateOf(Zone.KEYBOARD)
    internal var line by mutableIntStateOf(0)
    internal val columns = mutableStateMapOf<String, Int>()

    fun type(text: String) {
        if (text == query.value) return
        query.value = text.take(40)
        line = 0
        columns.clear()
    }

    fun speak(language: String?) {
        this.language.value = language
        line = 0
        columns.clear()
    }

    /** As when the app was opened. */
    fun clear() {
        type("")
        speak(null)
        zone = Zone.KEYBOARD
    }
}

/** One thing that was found. */
sealed interface Found {
    val key: String
    val title: String

    data class Channel(val group: LiveGroup) : Found {
        override val key get() = group.id
        override val title get() = group.title
    }

    data class Title(val group: VodGroup, val series: Boolean) : Found {
        override val key get() = group.key
        override val title get() = group.title
    }
}

data class Results(val channels: List<LiveGroup> = emptyList(), val films: List<VodGroup> = emptyList(), val series: List<VodGroup> = emptyList()) {
    val empty: Boolean get() = channels.isEmpty() && films.isEmpty() && series.isEmpty()
}

/** Enough to find a title in; more letters bring the others. */
private const val MOST = 40

@Composable
fun SearchScreen(
    profileName: String,
    place: SearchPlace,
    onChannel: (LiveGroup, List<LiveGroup>) -> Unit,
    onFilm: (VodGroup) -> Unit,
    onSeries: (VodGroup) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    directVm: DirectViewModel = koinViewModel(),
    vodVm: VodViewModel = koinViewModel(),
    settings: SosoSettings = koinInject(),
) {
    val query by place.query.collectAsStateWithLifecycle()
    val language by place.language.collectAsStateWithLifecycle()
    val spoken by settings.languages.collectAsStateWithLifecycle()
    val languages = remember(spoken) { if (spoken.size < 2) emptyList() else spoken.sortedByDescending { it == "fr" } }
    val found = remember(directVm, vodVm) {
        // A letter typed during the search starts it again.
        val text = place.query.debounce { if (it.isEmpty()) 0L else 150L }
        combine(directVm.find(text, place.language), vodVm.movies.search(text, place.language), vodVm.series.search(text, place.language)) { channels, films, series ->
            Results(channels.take(MOST), films.take(MOST), series.take(MOST))
        }
    }
    val results by found.collectAsStateWithLifecycle(null)
    val context = LocalContext.current
    val canListen = remember { VoiceSearch.isAvailable(context) }
    val prompt = stringResource(R.string.soso_search_speak)
    val listener = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        VoiceSearch.spokenQuery(answer.resultCode, answer.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS))?.let(place::type)
    }
    SearchContent(
        profileName, place, query, language, languages, results,
        onOpen = { thing ->
            when (thing) {
                is Found.Channel -> onChannel(thing.group, results?.channels.orEmpty())
                is Found.Title -> if (thing.series) onSeries(thing.group) else onFilm(thing.group)
            }
        },
        onListen = if (canListen) ({ runCatching { listener.launch(VoiceSearch.intent(context, prompt, language ?: "fr")) } }) else null,
        onLeave = onLeave, modifier = modifier,
    )
}

/** The page without its data sources. [results] is null while the first search goes on. */
@Composable
fun SearchContent(
    profileName: String,
    place: SearchPlace,
    query: String,
    language: String?,
    languages: List<String>,
    results: Results?,
    onOpen: (Found) -> Unit,
    onListen: (() -> Unit)?,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val channelsName = stringResource(R.string.soso_search_channels)
    val filmsName = stringResource(R.string.soso_home_movies)
    val seriesName = stringResource(R.string.soso_home_series)
    val lines = remember(results) {
        listOf(
            channelsName to results?.channels.orEmpty().map { Found.Channel(it) },
            filmsName to results?.films.orEmpty().map { Found.Title(it, series = false) },
            seriesName to results?.series.orEmpty().map { Found.Title(it, series = true) },
        ).filter { it.second.isNotEmpty() }
    }
    val choices = if (languages.isEmpty()) emptyList() else listOf<String?>(null) + languages
    val zone = when {
        place.zone == Zone.RESULTS && lines.isEmpty() -> Zone.KEYBOARD
        place.zone == Zone.LANGUAGES && choices.isEmpty() -> Zone.KEYBOARD
        else -> place.zone
    }
    val line = place.line.coerceIn(0, lines.lastIndex.coerceAtLeast(0))
    fun columnOf(l: Pair<String, List<Found>>) = (place.columns[l.first] ?: 0).coerceIn(0, l.second.lastIndex)
    val at = choices.indexOf(language).coerceAtLeast(0)
    // Above the letters: the microphone, where there is one.
    var onMicrophone by remember { mutableStateOf(false) }

    fun move(key: Key) {
        when (zone) {
            Zone.KEYBOARD -> when {
                onMicrophone -> {
                    if (key == Key.DirectionDown) onMicrophone = false
                    if (key == Key.DirectionRight) { place.zone = if (choices.isNotEmpty()) Zone.LANGUAGES else Zone.RESULTS }
                }
                place.keyboard.move(key) -> Unit
                key == Key.DirectionUp -> onMicrophone = onListen != null
                key == Key.DirectionRight -> place.zone = if (lines.isNotEmpty()) Zone.RESULTS else Zone.LANGUAGES
            }
            Zone.LANGUAGES -> when (key) {
                Key.DirectionLeft -> if (at == 0) place.zone = Zone.KEYBOARD else place.speak(choices[at - 1])
                Key.DirectionRight -> if (at < choices.lastIndex) place.speak(choices[at + 1])
                Key.DirectionDown -> if (lines.isNotEmpty()) place.zone = Zone.RESULTS
            }
            Zone.RESULTS -> {
                val l = lines[line]
                when (key) {
                    Key.DirectionUp -> if (line > 0) place.line = line - 1 else if (choices.isNotEmpty()) place.zone = Zone.LANGUAGES
                    Key.DirectionDown -> place.line = (line + 1).coerceAtMost(lines.lastIndex)
                    Key.DirectionLeft -> if (columnOf(l) == 0) place.zone = Zone.KEYBOARD else place.columns[l.first] = columnOf(l) - 1
                    Key.DirectionRight -> place.columns[l.first] = (columnOf(l) + 1).coerceAtMost(l.second.lastIndex)
                }
            }
        }
    }
    fun press() {
        when (zone) {
            Zone.KEYBOARD -> if (onMicrophone) onListen?.invoke() else place.type(place.keyboard.press(place.keyboard.cap, query))
            Zone.LANGUAGES -> if (lines.isNotEmpty()) place.zone = Zone.RESULTS
            Zone.RESULTS -> onOpen(lines[line].let { it.second[columnOf(it)] })
        }
    }
    BackHandler { if (zone == Zone.KEYBOARD) onLeave() else place.zone = Zone.KEYBOARD }

    val said = when (zone) {
        Zone.KEYBOARD -> if (onMicrophone) stringResource(R.string.soso_search_speak) else capName(place.keyboard.cap)
        Zone.LANGUAGES -> languageTitle(choices[at])
        Zone.RESULTS -> lines[line].let { it.second[columnOf(it)].title }
    }
    val keys = rememberPageKeys()
    SosoScreen(
        stringResource(R.string.soso_home_search), profileName,
        stringResource(if (zone == Zone.KEYBOARD) R.string.soso_search_hint_keyboard else R.string.soso_search_hint_results),
        modifier.pageKeys(keys, said, ::move, ::press) { e -> typed(e, query)?.also(place::type) != null }, hintAtStart = true,
    ) {
        Column(Modifier.offset(x = u(4), y = u(7.4)).width(u(29)), verticalArrangement = Arrangement.spacedBy(u(1.2))) {
            Row(
                Modifier.fillMaxWidth().height(u(5.2)).background(SosoColors.Panel, RoundedCornerShape(u(0.9))).padding(horizontal = u(1.4)),
                horizontalArrangement = Arrangement.spacedBy(u(1)), verticalAlignment = Alignment.CenterVertically,
            ) {
                SosoIconView(SosoIcon.SEARCH, u(2), color = SosoColors.Gold)
                Line(if (query.isEmpty()) stringResource(R.string.soso_search_field) else "$query|", 1.8, Modifier.weight(1f), 500, if (query.isEmpty()) SosoColors.Faint else Color.White)
                if (onListen != null) {
                    val chosen = zone == Zone.KEYBOARD && onMicrophone
                    Box(Modifier.size(u(3.6)).background(if (chosen) SosoColors.Gold else SosoColors.Chip, CircleShape).tap(onListen), contentAlignment = Alignment.Center) {
                        SosoIconView(SosoIcon.MICROPHONE, u(2.1), color = if (chosen) SosoColors.Ground else Color.White)
                    }
                }
            }
            Keyboard(place.keyboard, zone == Zone.KEYBOARD && !onMicrophone) { place.zone = Zone.KEYBOARD; place.type(place.keyboard.press(it, query)) }
        }
        Row(Modifier.offset(x = u(36.5), y = u(7.4)), horizontalArrangement = Arrangement.spacedBy(u(0.9))) {
            choices.forEachIndexed { i, code -> PillButton(languageTitle(code), zone == Zone.LANGUAGES && i == at, on = i == at) { place.speak(code) } }
        }
        val frame = Modifier.offset(x = u(36), y = u(12.6)).width(u(64)).height(u(40.6))
        if (lines.isEmpty()) {
            val text = when {
                query.isBlank() -> R.string.soso_search_start
                results == null -> R.string.soso_search_looking
                else -> R.string.soso_search_nothing
            }
            Notice(stringResource(text), frame.padding(start = u(0.5), top = u(2), end = u(8)))
        } else {
            FoundLines(lines, line, zone == Zone.RESULTS, ::columnOf, language == null && choices.isNotEmpty(), frame.clipToBounds()) { l, c ->
                place.zone = Zone.RESULTS
                place.line = l
                place.columns[lines[l].first] = c
                onOpen(lines[l].second[c])
            }
        }
    }
}

@Composable
private fun FoundLines(lines: List<Pair<String, List<Found>>>, at: Int, active: Boolean, columnOf: (Pair<String, List<Found>>) -> Int, tellLanguage: Boolean, modifier: Modifier, onPick: (Int, Int) -> Unit) {
    val state = rememberLazyListState(at)
    LaunchedEffect(at) { state.animateScrollToItem(at) }
    LazyColumn(modifier, state, userScrollEnabled = false, contentPadding = PaddingValues(bottom = u(18)), verticalArrangement = Arrangement.spacedBy(u(1.1))) {
        itemsIndexed(lines, key = { _, l -> l.first }) { i, l ->
            val column = columnOf(l)
            Column {
                Line(l.first, 1.6, Modifier.padding(start = u(1), bottom = u(0.3)), 600, if (active && i == at) SosoColors.Gold else SosoColors.Soft)
                val across = rememberLazyListState(column)
                LaunchedEffect(column) { across.animateScrollToItem((column - 1).coerceAtLeast(0)) }
                LazyRow(state = across, userScrollEnabled = false, contentPadding = PaddingValues(start = u(0.5), end = u(4)), horizontalArrangement = Arrangement.spacedBy(u(0.6))) {
                    itemsIndexed(l.second, key = { _, f -> f.key }) { c, thing ->
                        val chosen = active && i == at && c == column
                        when (thing) {
                            is Found.Channel -> ChannelCard(thing.group, chosen) { onPick(i, c) }
                            is Found.Title -> PosterCard(thing.title, factsOf(thing.group, tellLanguage), thing.group.poster, chosen) { onPick(i, c) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelCard(group: LiveGroup, chosen: Boolean, onTap: () -> Unit) {
    Column(Modifier.width(u(14)).tap(onTap)) {
        PictureCard(null, chosen, Modifier.fillMaxWidth().height(u(8.4)), icon = SosoIcon.TV) {
            LogoPanel(group.title, group.versions.first().item.displayLogoUrl, Modifier.fillMaxSize(), 5.0)
        }
        Line(group.title, 1.3, Modifier.padding(start = u(0.5), top = u(0.5)), 600)
    }
}
