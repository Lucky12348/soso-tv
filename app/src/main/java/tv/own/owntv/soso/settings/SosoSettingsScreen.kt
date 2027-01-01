package tv.own.owntv.soso.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import java.util.Locale
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.soso.live.DirectFigures
import tv.own.owntv.soso.live.DirectViewModel
import tv.own.owntv.soso.live.artOf
import tv.own.owntv.soso.live.nameOf
import tv.own.owntv.soso.player.languageName
import tv.own.owntv.soso.player.shape
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.RowArt
import tv.own.owntv.soso.ui.RowArtView
import tv.own.owntv.soso.ui.SheetLine
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.SwitchView
import tv.own.owntv.soso.ui.follow
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u

/** What the page can ask for. */
class SettingsActions(
    val go: (SettingsPage) -> Unit,
    val language: (String) -> Unit,
    val merge: () -> Unit,
    val shelf: (Shelf) -> Unit,
    val showHidden: () -> Unit,
    val quality: () -> Unit,
    val audio: () -> Unit,
    val subtitles: () -> Unit,
    val subtitleSize: () -> Unit,
    val zoom: () -> Unit,
    val rate: () -> Unit,
    val next: () -> Unit,
    val opens: () -> Unit,
    val keepsPlaying: () -> Unit,
    val leave: () -> Unit,
)

/** One line of the list. [on] draws a switch, [tag] a word at the end. [header] is written above it. */
private class SettingLine(
    val name: String,
    val art: RowArt,
    val title: String,
    val text: String,
    val on: Boolean? = null,
    val tag: String? = null,
    val header: String? = null,
    val press: () -> Unit,
)

@Composable
fun SosoSettingsScreen(
    profileName: String,
    place: SettingsPlace,
    onPage: (SettingsPage) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    vm: SosoSettingsViewModel = koinViewModel(),
    directVm: DirectViewModel = koinViewModel(),
) {
    val choices by vm.choices.collectAsStateWithLifecycle()
    val opens by vm.opens.collectAsStateWithLifecycle()
    val keepsPlaying = vm.keepsPlaying?.collectAsStateWithLifecycle()?.value
    val figures by directVm.figures.collectAsStateWithLifecycle()
    SettingsContent(
        profileName, choices, opens, keepsPlaying, figures, place,
        SettingsActions(
            onPage, vm::toggleLanguage, vm::toggleMerge, vm::toggleShelf, vm::showHidden, vm::nextQuality, vm::nextAudio, vm::nextSubtitles,
            vm::nextSubtitleSize, vm::nextZoom, vm::toggleRate, vm::toggleNext, vm::toggleOpens, vm::toggleKeepsPlaying, onLeave,
        ),
        modifier,
    )
}

/** The page without its data sources, so that it can be drawn with sample figures. */
@Composable
fun SettingsContent(profileName: String, choices: Choices, opens: Boolean, keepsPlaying: Boolean?, figures: DirectFigures?, place: SettingsPlace, actions: SettingsActions, modifier: Modifier = Modifier) {
    val shelves = figures?.shelves ?: Shelf.entries.filter { it in choices.shelves }
    val onShelves = place.onShelves && shelves.isNotEmpty()
    val lines = if (onShelves) shelfLines(shelves, choices, actions) else settingLines(choices, opens, keepsPlaying, shelves, actions) { place.shelf = 0; place.onShelves = true }
    val at = (if (onShelves) place.shelf else place.line).coerceIn(0, lines.lastIndex)
    fun goTo(line: Int) { if (onShelves) place.shelf = line else place.line = line }

    val keys = rememberPageKeys()
    BackHandler { if (onShelves) place.onShelves = false else actions.leave() }

    val line = lines[at]
    val said = listOfNotNull(line.name, line.tag, line.on?.let { stringResource(if (it) R.string.soso_settings_on else R.string.soso_settings_off) }).joinToString(", ")
    val title = stringResource(R.string.soso_home_settings)
    SosoScreen(
        title = if (onShelves) title + "  ›  " + stringResource(R.string.soso_settings_first_page) else title,
        profile = profileName,
        hint = stringResource(if (onShelves) R.string.soso_settings_hint_shelves else R.string.soso_settings_hint),
        hintAtStart = true,
        modifier = modifier.pageKeys(
            keys, said,
            move = { key ->
                when (key) {
                    Key.DirectionUp -> goTo((at - 1).coerceAtLeast(0))
                    Key.DirectionDown -> goTo((at + 1).coerceAtMost(lines.lastIndex))
                    Key.DirectionLeft -> if (onShelves) place.onShelves = false
                }
            },
            press = { lines[at].press() },
        ),
    ) {
        Box(Modifier.offset(x = u(4), y = u(8.2)).width(u(42)).height(u(43.2))) {
            Lines(lines, at, onShelves) { goTo(it); lines[it].press() }
        }
        Column(Modifier.offset(x = u(50), y = u(8.2)).width(u(46))) {
            if (onShelves) FirstPage(shelves.filter { it in choices.shelves }) else About(line, choices.merge, figures)
        }
    }
}

@Composable
private fun settingLines(choices: Choices, opens: Boolean, keepsPlaying: Boolean?, shelves: List<Shelf>, actions: SettingsActions, openShelves: () -> Unit): List<SettingLine> {
    @Composable
    fun line(name: Int, icon: SosoIcon, title: Int, text: Int, on: Boolean? = null, tag: String? = null, header: Int? = null, press: () -> Unit) =
        SettingLine(stringResource(name), RowArt.Drawing(icon), stringResource(title), stringResource(text), on, tag, header?.let { stringResource(it) }, press)

    @Composable
    fun language(code: String, name: Int, art: RowArt, title: Int, text: Int, header: Int? = null) =
        SettingLine(stringResource(name), art, stringResource(title), stringResource(text), on = code in choices.languages, header = header?.let { stringResource(it) }) { actions.language(code) }

    val picture = choices.picture
    val more = "›"
    val left = stringResource(R.string.soso_settings_by_source)
    return listOfNotNull(
        line(R.string.soso_settings_source, SosoIcon.SERIES, R.string.soso_settings_source_title, R.string.soso_settings_source_text, tag = (choices.source ?: stringResource(R.string.soso_settings_source_add)) + "  " + more) { actions.go(SettingsPage.SOURCE) },
        line(R.string.soso_phone_title, SosoIcon.PHONE, R.string.soso_settings_phone_title, R.string.soso_settings_phone_text, tag = more) { actions.go(SettingsPage.PHONE) },
        line(R.string.soso_profiles, SosoIcon.PEOPLE, R.string.soso_profiles_title, R.string.soso_profiles_text, tag = more) { actions.go(SettingsPage.PROFILES) },

        language("fr", R.string.soso_settings_french, RowArt.Picture(R.drawable.soso_flag_fr), R.string.soso_settings_french_title, R.string.soso_settings_french_text, R.string.soso_settings_part_lists),
        language("ar", R.string.soso_settings_arabic, RowArt.Drawing(SosoIcon.GLOBE), R.string.soso_settings_arabic_title, R.string.soso_settings_arabic_text),
        language("en", R.string.soso_settings_english, RowArt.Picture(R.drawable.soso_flag_gb), R.string.soso_settings_english_title, R.string.soso_settings_language_text),
        language("es", R.string.soso_settings_spanish, RowArt.Picture(R.drawable.soso_flag_es), R.string.soso_settings_spanish_title, R.string.soso_settings_language_text),
        language("tr", R.string.soso_settings_turkish, RowArt.Picture(R.drawable.soso_flag_tr), R.string.soso_settings_turkish_title, R.string.soso_settings_language_text),
        line(R.string.soso_settings_first_page, SosoIcon.TV, R.string.soso_settings_first_page_title, R.string.soso_settings_first_page_text, tag = "${shelves.count { it in choices.shelves }}  " + more, press = openShelves),
        line(R.string.soso_settings_merge, SosoIcon.STACK, R.string.soso_settings_merge_title, R.string.soso_settings_merge_text, on = choices.merge, press = actions.merge),
        line(
            R.string.soso_settings_hidden, SosoIcon.HIDDEN, R.string.soso_settings_hidden_title, R.string.soso_settings_hidden_text,
            tag = if (choices.hidden == 0) stringResource(R.string.soso_settings_hidden_none) else stringResource(R.string.soso_settings_hidden_some, choices.hidden), press = actions.showHidden,
        ),

        line(
            R.string.soso_settings_quality, SosoIcon.STAR, R.string.soso_settings_quality_title, R.string.soso_settings_quality_text, header = R.string.soso_settings_part_picture,
            tag = stringResource(
                when (choices.quality) {
                    TopQuality.AUTO -> R.string.soso_direct_action_auto
                    TopQuality.FHD -> R.string.soso_quality_fhd
                    TopQuality.HD -> R.string.soso_quality_hd
                },
            ),
            press = actions.quality,
        ),
        line(R.string.soso_player_sound, SosoIcon.SOUND, R.string.soso_settings_audio_title, R.string.soso_settings_audio_text, tag = languageName(picture.audio) ?: left, press = actions.audio),
        line(R.string.soso_player_subtitles, SosoIcon.NEWS, R.string.soso_settings_subtitles_title, R.string.soso_settings_subtitles_text, tag = languageName(picture.subtitles) ?: left, press = actions.subtitles),
        line(
            R.string.soso_settings_size, SosoIcon.NEWS, R.string.soso_settings_size_title, R.string.soso_settings_size_text,
            tag = stringResource(
                when {
                    picture.subtitleSize < 0.9f -> R.string.soso_settings_size_small
                    picture.subtitleSize < 1.15f -> R.string.soso_settings_size_normal
                    picture.subtitleSize < 1.45f -> R.string.soso_settings_size_big
                    else -> R.string.soso_settings_size_bigger
                },
            ),
            press = actions.subtitleSize,
        ),
        line(R.string.soso_settings_zoom, SosoIcon.SCREEN, R.string.soso_settings_zoom_title, R.string.soso_settings_zoom_text, tag = stringResource(picture.zoom.shape()), press = actions.zoom),
        line(R.string.soso_settings_rate, SosoIcon.FILM, R.string.soso_settings_rate_title, R.string.soso_settings_rate_text, on = picture.rate, press = actions.rate),
        line(R.string.soso_settings_next, SosoIcon.PLAY, R.string.soso_settings_next_title, R.string.soso_settings_next_text, on = picture.next, press = actions.next),

        line(R.string.soso_settings_opens, SosoIcon.MOON, R.string.soso_settings_opens_title, R.string.soso_settings_opens_text, on = opens, header = R.string.soso_settings_part_app, press = actions.opens),
        keepsPlaying?.let { line(R.string.soso_settings_small, SosoIcon.SCREEN, R.string.soso_settings_small_title, R.string.soso_settings_small_text, on = it, press = actions.keepsPlaying) },
        line(R.string.soso_settings_update, SosoIcon.UPDATE, R.string.soso_settings_update_title, R.string.soso_settings_update_text, tag = BuildConfig.VERSION_NAME + "  " + more) { actions.go(SettingsPage.UPDATE) },
    )
}

@Composable
private fun shelfLines(shelves: List<Shelf>, choices: Choices, actions: SettingsActions): List<SettingLine> =
    shelves.map { shelf -> SettingLine(nameOf(shelf), artOf(shelf), "", "", on = shelf in choices.shelves) { actions.shelf(shelf) } }

@Composable
private fun Lines(lines: List<SettingLine>, at: Int, onShelves: Boolean, onPick: (Int) -> Unit) {
    val state = remember(onShelves) { LazyListState((at - 3).coerceAtLeast(0)) }
    LaunchedEffect(at, state) { state.follow(at) }
    LazyColumn(state = state, userScrollEnabled = false, verticalArrangement = Arrangement.spacedBy(u(0.3))) {
        itemsIndexed(lines) { i, line ->
            Column {
                line.header?.let { Line(it, 1.35, Modifier.padding(start = u(0.8), top = u(1.4), bottom = u(0.6)), 600, SosoColors.Gold) }
                SheetLine(i == at, onTap = { onPick(i) }) {
                    RowArtView(line.art, size = 3.7)
                    Line(line.name, 1.7, Modifier.weight(1f), 500)
                    line.tag?.let { Line(it, 1.3, Modifier.padding(start = u(1)).widthIn(max = u(15)), 500, SosoColors.Soft) }
                    line.on?.let { SwitchView(it) }
                }
            }
        }
    }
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
