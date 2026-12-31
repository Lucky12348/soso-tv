package tv.own.owntv.soso.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import java.util.Locale
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.features.update.UpdateDialog
import tv.own.owntv.soso.live.DirectArt
import tv.own.owntv.soso.live.DirectFigures
import tv.own.owntv.soso.live.DirectViewModel
import tv.own.owntv.soso.live.artOf
import tv.own.owntv.soso.live.nameOf
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoIconView
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.requestFocusRetrying
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u

private const val VISIBLE = 8

/** Where the settings page was left, so that coming back from the sources or the other settings lands there. */
class SettingsPlace {
    var line by mutableIntStateOf(0)
    var shelf by mutableIntStateOf(0)
    var onShelves by mutableStateOf(false)
}

/** What the page can ask for. */
class SettingsActions(
    val language: (String) -> Unit,
    val merge: () -> Unit,
    val shelf: (Shelf) -> Unit,
    val quality: () -> Unit,
    val showHidden: () -> Unit,
    val sources: () -> Unit,
    val phone: () -> Unit,
    val update: () -> Unit,
    val others: () -> Unit,
    val leave: () -> Unit,
)

/** One line of the list. [on] draws a switch, [tag] a word at the end. */
private class SettingLine(
    val name: String,
    val art: DirectArt,
    val title: String,
    val text: String,
    val on: Boolean? = null,
    val tag: String? = null,
    val press: () -> Unit,
)

@Composable
fun SosoSettingsScreen(
    profileName: String,
    place: SettingsPlace,
    onSources: () -> Unit,
    onPhone: () -> Unit,
    onOthers: () -> Unit,
    onLeave: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    vm: SosoSettingsViewModel = koinViewModel(),
    directVm: DirectViewModel = koinViewModel(),
) {
    val choices by vm.choices.collectAsStateWithLifecycle()
    val figures by directVm.figures.collectAsStateWithLifecycle()
    var updating by remember { mutableStateOf(false) }
    SettingsContent(
        profileName, choices, figures, place,
        SettingsActions(vm::toggleLanguage, vm::toggleMerge, vm::toggleShelf, vm::nextQuality, vm::showHidden, onSources, onPhone, { updating = true }, onOthers, onLeave),
        modifier.onFocusChanged { if (it.hasFocus) onFocused() },
    )
    if (updating) UpdateDialog(onDismiss = { updating = false }, checkOnOpen = true)
}

/** The page without its data sources, so that it can be drawn with sample figures. */
@Composable
fun SettingsContent(profileName: String, choices: Choices, figures: DirectFigures?, place: SettingsPlace, actions: SettingsActions, modifier: Modifier = Modifier) {
    val shelves = figures?.shelves ?: Shelf.entries.filter { it in choices.shelves }
    val onShelves = place.onShelves && shelves.isNotEmpty()
    val lines = if (onShelves) shelfLines(shelves, choices, actions) else settingLines(choices, shelves, actions) { place.shelf = 0; place.onShelves = true }
    val at = (if (onShelves) place.shelf else place.line).coerceIn(0, lines.lastIndex)
    fun goTo(line: Int) { if (onShelves) place.shelf = line else place.line = line }

    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { requestFocusRetrying(focus) }
    BackHandler { if (onShelves) place.onShelves = false else actions.leave() }

    // As in the films list, the focus never leaves this box. OK acts when it is let go.
    var pressed by remember { mutableStateOf(false) }
    fun onKey(e: KeyEvent): Boolean {
        val down = e.type == KeyEventType.KeyDown
        when (e.key) {
            Key.DirectionUp -> if (down) goTo((at - 1).coerceAtLeast(0))
            Key.DirectionDown -> if (down) goTo((at + 1).coerceAtMost(lines.lastIndex))
            Key.DirectionLeft -> if (down && onShelves) place.onShelves = false
            Key.DirectionRight -> Unit
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (!down && pressed) lines[at].press()
                pressed = down
            }
            else -> return false
        }
        return true
    }

    val line = lines[at]
    val said = listOfNotNull(line.name, line.tag, line.on?.let { stringResource(if (it) R.string.soso_settings_on else R.string.soso_settings_off) }).joinToString(", ")
    val title = stringResource(R.string.soso_home_settings)
    SosoScreen(
        title = if (onShelves) title + "  ›  " + stringResource(R.string.soso_settings_first_page) else title,
        profile = profileName,
        hint = stringResource(if (onShelves) R.string.soso_settings_hint_shelves else R.string.soso_settings_hint),
        hintAtStart = true,
        modifier = modifier
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { onKey(it) }
            .focusable()
            .semantics { contentDescription = said },
    ) {
        Box(Modifier.offset(x = u(4), y = u(8.2)).width(u(42)).height(u(43.2))) {
            Lines(lines, at, focused, onShelves) { goTo(it); lines[it].press() }
        }
        Column(Modifier.offset(x = u(50), y = u(8.2)).width(u(46))) {
            if (onShelves) FirstPage(shelves.filter { it in choices.shelves }) else About(line, choices.merge, figures)
        }
    }
}

@Composable
private fun settingLines(choices: Choices, shelves: List<Shelf>, actions: SettingsActions, openShelves: () -> Unit): List<SettingLine> {
    @Composable
    fun language(code: String, name: Int, art: DirectArt, title: Int, text: Int) =
        SettingLine(stringResource(name), art, stringResource(title), stringResource(text), on = code in choices.languages) { actions.language(code) }

    val shown = shelves.count { it in choices.shelves }
    return listOf(
        language("fr", R.string.soso_settings_french, DirectArt.Picture(R.drawable.soso_flag_fr), R.string.soso_settings_french_title, R.string.soso_settings_french_text),
        language("ar", R.string.soso_settings_arabic, DirectArt.Drawing(SosoIcon.GLOBE), R.string.soso_settings_arabic_title, R.string.soso_settings_arabic_text),
        SettingLine(
            stringResource(R.string.soso_settings_merge), DirectArt.Drawing(SosoIcon.STACK),
            stringResource(R.string.soso_settings_merge_title), stringResource(R.string.soso_settings_merge_text), on = choices.merge, press = actions.merge,
        ),
        SettingLine(
            stringResource(R.string.soso_settings_first_page), DirectArt.Drawing(SosoIcon.TV),
            stringResource(R.string.soso_settings_first_page_title), stringResource(R.string.soso_settings_first_page_text),
            tag = "$shown  ›", press = openShelves,
        ),
        SettingLine(
            stringResource(R.string.soso_settings_quality), DirectArt.Drawing(SosoIcon.STAR),
            stringResource(R.string.soso_settings_quality_title), stringResource(R.string.soso_settings_quality_text),
            tag = stringResource(
                when (choices.quality) {
                    TopQuality.AUTO -> R.string.soso_direct_action_auto
                    TopQuality.FHD -> R.string.soso_quality_fhd
                    TopQuality.HD -> R.string.soso_quality_hd
                },
            ),
            press = actions.quality,
        ),
        SettingLine(
            stringResource(R.string.soso_phone_title), DirectArt.Drawing(SosoIcon.PHONE),
            stringResource(R.string.soso_settings_phone_title), stringResource(R.string.soso_settings_phone_text), tag = "›", press = actions.phone,
        ),
        SettingLine(
            stringResource(R.string.soso_settings_source), DirectArt.Drawing(SosoIcon.SERIES),
            stringResource(R.string.soso_settings_source_title), stringResource(R.string.soso_settings_source_text),
            tag = (choices.source ?: stringResource(R.string.soso_settings_source_add)) + "  ›", press = actions.sources,
        ),
        SettingLine(
            stringResource(R.string.soso_settings_hidden), DirectArt.Drawing(SosoIcon.HIDDEN),
            stringResource(R.string.soso_settings_hidden_title), stringResource(R.string.soso_settings_hidden_text),
            tag = if (choices.hidden == 0) stringResource(R.string.soso_settings_hidden_none) else stringResource(R.string.soso_settings_hidden_some, choices.hidden),
            press = actions.showHidden,
        ),
        language("en", R.string.soso_settings_english, DirectArt.Picture(R.drawable.soso_flag_gb), R.string.soso_settings_english_title, R.string.soso_settings_language_text),
        language("es", R.string.soso_settings_spanish, DirectArt.Picture(R.drawable.soso_flag_es), R.string.soso_settings_spanish_title, R.string.soso_settings_language_text),
        language("tr", R.string.soso_settings_turkish, DirectArt.Picture(R.drawable.soso_flag_tr), R.string.soso_settings_turkish_title, R.string.soso_settings_language_text),
        SettingLine(
            stringResource(R.string.soso_settings_update), DirectArt.Drawing(SosoIcon.UPDATE),
            stringResource(R.string.soso_settings_update_title), stringResource(R.string.soso_settings_update_text),
            tag = BuildConfig.VERSION_NAME + "  ›", press = actions.update,
        ),
        SettingLine(
            stringResource(R.string.soso_settings_others), DirectArt.Drawing(SosoIcon.SETTINGS),
            stringResource(R.string.soso_settings_others_title), stringResource(R.string.soso_settings_others_text), tag = "›", press = actions.others,
        ),
    )
}

@Composable
private fun shelfLines(shelves: List<Shelf>, choices: Choices, actions: SettingsActions): List<SettingLine> =
    shelves.map { shelf -> SettingLine(nameOf(shelf), artOf(shelf), "", "", on = shelf in choices.shelves) { actions.shelf(shelf) } }

@Composable
private fun Lines(lines: List<SettingLine>, at: Int, active: Boolean, onShelves: Boolean, onPick: (Int) -> Unit) {
    var top by remember(onShelves) { mutableIntStateOf((at - VISIBLE + 1).coerceAtLeast(0)) }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = top)
    LaunchedEffect(at, onShelves) {
        if (at < top) top = at
        if (at > top + VISIBLE - 1) top = at - VISIBLE + 1
        state.scrollToItem(top)
    }
    val pick by rememberUpdatedState(onPick)
    LazyColumn(state = state, userScrollEnabled = false, verticalArrangement = Arrangement.spacedBy(u(0.3))) {
        itemsIndexed(lines) { i, line ->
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
                when (val art = line.art) {
                    is DirectArt.Picture -> Round(art.id)
                    is DirectArt.Drawing -> Box(Modifier.size(u(3.7)).background(SosoColors.Chip, CircleShape), contentAlignment = Alignment.Center) { SosoIconView(art.icon, u(2.1)) }
                }
                Line(line.name, 1.7, Modifier.weight(1f), 500)
                line.tag?.let { Line(it, 1.3, Modifier.padding(start = u(1)), 500, SosoColors.Soft) }
                line.on?.let { Switch(it) }
            }
        }
    }
}

@Composable
private fun Round(@DrawableRes picture: Int) {
    Image(painterResource(picture), null, Modifier.size(u(3.7)).clip(CircleShape), contentScale = ContentScale.Crop)
}

@Composable
private fun Switch(on: Boolean) {
    Box(
        Modifier.width(u(4.2)).height(u(2.4)).background(if (on) SosoColors.Gold else SosoColors.Track, CircleShape).padding(u(0.3)),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(u(1.8)).background(Color.White, CircleShape)) }
}

/** What the line does, and what the source comes down to with the choices made so far. */
@Composable
private fun About(line: SettingLine, merge: Boolean, figures: DirectFigures?) {
    Text(line.title, color = Color.White, style = sosoText(2.5, 600, 1.2))
    Text(line.text, Modifier.padding(top = u(1)).heightIn(min = u(7.4)), color = SosoColors.Soft, style = sosoText(1.6, 300, 1.5))
    if (figures == null || figures.sent == 0) return
    Amount(stringResource(R.string.soso_settings_sent), stringResource(R.string.soso_settings_channels, number(figures.sent)), 1f, SosoColors.Track, 2.0)
    Amount(
        stringResource(R.string.soso_settings_kept), stringResource(R.string.soso_settings_categories, number(figures.keptCategories), number(figures.sentCategories)),
        figures.kept.toFloat() / figures.sent, SosoColors.Gold, 1.8,
    )
    Row(Modifier.padding(top = u(1.4)), horizontalArrangement = Arrangement.spacedBy(u(1.2)), verticalAlignment = Alignment.Bottom) {
        Line(number(figures.kept), 5.0, weight = 700)
        Line(stringResource(if (merge) R.string.soso_settings_merged else R.string.soso_settings_unmerged), 1.8, Modifier.padding(bottom = u(0.9)))
    }
}

@Composable
private fun Amount(name: String, amount: String, part: Float, color: Color, above: Double) {
    Row(Modifier.padding(top = u(above)).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Line(name, 1.5, color = SosoColors.Soft)
        Line(amount, 1.5, color = SosoColors.Soft)
    }
    val shape = RoundedCornerShape(u(0.5))
    Box(Modifier.padding(top = u(0.6)).fillMaxWidth().height(u(2.4)).clip(shape).background(SosoColors.Chip)) {
        Box(Modifier.fillMaxWidth(part.coerceIn(0.01f, 1f)).fillMaxHeight().background(color, shape))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirstPage(shown: List<Shelf>) {
    Text(stringResource(R.string.soso_settings_shelves_title), color = Color.White, style = sosoText(2.5, 600, 1.2))
    val names = listOf(stringResource(R.string.soso_direct_favorites)) + shown.map { nameOf(it) } + stringResource(R.string.soso_direct_everything)
    FlowRow(Modifier.padding(top = u(2)), horizontalArrangement = Arrangement.spacedBy(u(1)), verticalArrangement = Arrangement.spacedBy(u(1))) {
        names.forEach { name ->
            Box(Modifier.height(u(3.6)).background(SosoColors.Chip, CircleShape).padding(horizontal = u(1.4)), contentAlignment = Alignment.Center) { Line(name, 1.5, weight = 500) }
        }
    }
    Text(stringResource(R.string.soso_settings_shelves_text), Modifier.padding(top = u(2.4)), color = SosoColors.Soft, style = sosoText(1.6, 300, 1.5))
}

private fun number(n: Int): String = "%,d".format(Locale.FRENCH, n)
