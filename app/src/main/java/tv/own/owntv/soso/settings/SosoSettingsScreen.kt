package tv.own.owntv.soso.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import java.time.Instant
import java.time.ZoneId
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.AppLanguage
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.core.sports.model.Sport
import tv.own.owntv.soso.app.Freezes
import tv.own.owntv.soso.app.Notices
import tv.own.owntv.soso.live.DirectFigures
import tv.own.owntv.soso.live.DirectViewModel
import tv.own.owntv.soso.live.artOf
import tv.own.owntv.soso.live.nameOf
import tv.own.owntv.soso.live.titleOf
import tv.own.owntv.soso.matches.Competition
import tv.own.owntv.soso.matches.shortDay
import tv.own.owntv.soso.player.languageName
import tv.own.owntv.soso.player.shape
import tv.own.owntv.soso.sort.Bouquet
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.sort.Genre
import tv.own.owntv.soso.sort.Origin
import tv.own.owntv.soso.sort.Pin
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.source.endText
import tv.own.owntv.soso.source.leftText
import tv.own.owntv.soso.source.screensText
import tv.own.owntv.soso.subtitles.orderName
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.RowArt
import tv.own.owntv.soso.ui.RowArtView
import tv.own.owntv.soso.ui.SheetLine
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.SosoScreen
import tv.own.owntv.soso.ui.SwitchView
import tv.own.owntv.soso.ui.clockText
import tv.own.owntv.soso.ui.follow
import tv.own.owntv.soso.ui.grouped
import tv.own.owntv.soso.ui.pageKeys
import tv.own.owntv.soso.ui.rememberPageKeys
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u
import tv.own.owntv.soso.update.AutoUpdate
import tv.own.owntv.soso.vod.VodViewModel
import tv.own.owntv.soso.vod.flagOf
import tv.own.owntv.soso.vod.nameOf
import tv.own.owntv.soso.vod.sceneOf

/** What the page can ask for. */
class SettingsActions(
    val go: (SettingsPage) -> Unit,
    val sound: () -> Unit,
    val merge: () -> Unit,
    val shelf: (Shelf) -> Unit,
    val turn: (Pin) -> Unit,
    val pin: (Pin) -> Unit,
    val showHidden: () -> Unit,
    val quality: () -> Unit,
    val audio: () -> Unit,
    val subtitles: () -> Unit,
    val subtitleSize: () -> Unit,
    val zoom: () -> Unit,
    val rate: () -> Unit,
    val sharp: () -> Unit,
    val next: () -> Unit,
    val opens: () -> Unit,
    val keepsPlaying: () -> Unit,
    val competition: (Competition) -> Unit,
    val lead: () -> Unit,
    val warnsEnd: () -> Unit,
    val autoUpdate: () -> Unit,
    val language: () -> Unit,
    val leave: () -> Unit,
)

/** The films, or the series, as the settings see them. [genres] are those its country has. */
class VodSetting(
    val origin: Origin?, val origins: List<Pair<Origin, Int>>, val genres: List<Genre>, val without: Set<Genre>, val byName: Boolean,
    val choose: (Origin) -> Unit, val genre: (Genre) -> Unit, val order: () -> Unit,
)

/** One line of the list. [on] draws a switch, [tag] a word at the end. [header] is written above it. */
private class SettingLine(
    val name: String,
    val art: RowArt?,
    val title: String = "",
    val text: String = "",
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
    vodVm: VodViewModel = koinViewModel(),
) {
    val choices by vm.choices.collectAsStateWithLifecycle()
    val opens by vm.opens.collectAsStateWithLifecycle()
    val keepsPlaying = vm.keepsPlaying?.collectAsStateWithLifecycle()?.value
    val figures by directVm.figures.collectAsStateWithLifecycle()
    val vod = when (place.part) {
        SettingsPart.FILMS -> settingOf(vodVm.movies)
        SettingsPart.SERIES -> settingOf(vodVm.series)
        else -> null
    }
    val matches by vm.matches.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    var languageShown by remember { mutableStateOf(vm.language) }
    SettingsContent(
        profileName, choices, opens, keepsPlaying, figures, vod, matches, account, languageShown, place,
        SettingsActions(
            onPage, vm::toggleSound, vm::toggleMerge, vm::toggleShelf, vm::turn, vm::togglePin, vm::showHidden, vm::nextQuality, vm::nextAudio, vm::nextSubtitles,
            vm::nextSubtitleSize, vm::nextZoom, vm::toggleRate, vm::toggleSharp, vm::toggleNext, vm::toggleOpens, vm::toggleKeepsPlaying, vm::toggleCompetition, vm::nextLead, vm::toggleWarnsEnd, vm::toggleAutoUpdate, { languageShown = vm.nextLanguage() }, onLeave,
        ),
        modifier,
    )
}

@Composable
private fun settingOf(side: VodViewModel.Side): VodSetting {
    val state by side.state.collectAsStateWithLifecycle()
    val without by side.choices.without.collectAsStateWithLifecycle()
    val byName by side.choices.byName.collectAsStateWithLifecycle()
    return VodSetting(state.origin, state.origins, state.library?.genres ?: Genre.entries, without, byName, side.choices::choose, side.choices::toggle, side.choices::toggleOrder)
}

/** The page without its data sources, so that it can be drawn with sample figures. */
@Composable
fun SettingsContent(
    profileName: String, choices: Choices, opens: Boolean, keepsPlaying: Boolean?, figures: DirectFigures?, vod: VodSetting?, matches: MatchChoices?, account: AccountChoices, language: AppLanguage, place: SettingsPlace, actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    val part = place.part
    val adding = place.adding.lastOrNull()
    val lines = when {
        adding != null && figures != null -> addLines(figures, adding, choices, place, actions)
        place.country && vod != null -> countryLines(vod, place)
        part == SettingsPart.DIRECT -> directLines(choices, figures, place, actions)
        part == SettingsPart.FILMS || part == SettingsPart.SERIES -> vod?.let { vodLines(it, place) }.orEmpty()
        part == SettingsPart.MATCHES -> matches?.let { matchLines(it, actions) }.orEmpty()
        part == SettingsPart.PICTURE -> pictureLines(choices, actions)
        part == SettingsPart.SOURCE -> sourceLines(choices, account, actions)
        part == SettingsPart.APP -> appLines(opens, keepsPlaying, account.autoUpdate, language, actions)
        else -> partLines(place, actions)
    }
    val at = (place.lines[place.list] ?: 0).coerceIn(0, lines.lastIndex.coerceAtLeast(0))
    fun goTo(line: Int) { place.lines[place.list] = line }

    val keys = rememberPageKeys()
    BackHandler { if (!place.back()) actions.leave() }

    val line = lines.getOrNull(at)
    val said = line?.let { listOfNotNull(it.name, it.tag, it.on?.let { on -> stringResource(if (on) R.string.soso_settings_on else R.string.soso_settings_off) }).joinToString(", ") }.orEmpty()
    val path = listOfNotNull(
        stringResource(R.string.soso_home_settings),
        part?.let { stringResource(nameOf(it)) },
        if (adding != null) stringResource(R.string.soso_settings_add) else if (place.country) stringResource(R.string.soso_settings_country) else null,
        adding?.takeIf { it != DirectPage.Everything }?.let { titleOf(it) },
    )
    SosoScreen(
        title = path.joinToString("  ›  "),
        profile = profileName,
        hint = stringResource(
            when {
                part == null || (adding != null && line?.on == null) -> R.string.soso_settings_hint_open
                line?.on != null -> R.string.soso_settings_hint_switch
                else -> R.string.soso_settings_hint
            },
        ),
        hintAtStart = true,
        modifier = modifier.pageKeys(
            keys, said,
            move = { key ->
                when (key) {
                    Key.DirectionUp -> goTo((at - 1).coerceAtLeast(0))
                    Key.DirectionDown -> goTo((at + 1).coerceAtMost(lines.lastIndex.coerceAtLeast(0)))
                    Key.DirectionLeft -> if (part != null) place.back()
                }
            },
            press = { goTo(at); lines.getOrNull(at)?.press?.invoke() },
        ),
    ) {
        Box(Modifier.offset(x = u(4), y = u(8.2)).width(u(if (part == null) 56 else 42)).height(u(43.2))) {
            Lines(lines, at, place.list) { goTo(it); lines[it].press() }
        }
        Column(Modifier.offset(x = u(50), y = u(8.2)).width(u(46))) {
            when {
                part == null || place.country -> Unit
                // What was chosen shows beside the switches, until a line has something to explain.
                part == SettingsPart.DIRECT && line?.title.isNullOrEmpty() -> FirstPage(choices, figures)
                line != null && line.title.isNotEmpty() -> About(line)
            }
        }
    }
}

private fun nameOf(part: SettingsPart): Int = when (part) {
    SettingsPart.DIRECT -> R.string.soso_home_direct
    SettingsPart.FILMS -> R.string.soso_home_movies
    SettingsPart.SERIES -> R.string.soso_home_series
    SettingsPart.MATCHES -> R.string.soso_home_matches
    SettingsPart.PICTURE -> R.string.soso_settings_part_picture
    SettingsPart.SOURCE -> R.string.soso_settings_part_source
    SettingsPart.APP -> R.string.soso_settings_part_app
}

@Composable
private fun partLines(place: SettingsPlace, actions: SettingsActions): List<SettingLine> {
    @Composable
    fun part(part: SettingsPart, art: RowArt, text: Int) = SettingLine(stringResource(nameOf(part)), art, tag = stringResource(text)) { place.lines.remove(part); place.part = part }
    val vod = R.string.soso_settings_part_vod_text
    return listOf(
        part(SettingsPart.DIRECT, RowArt.Face(R.drawable.soso_face_direct), R.string.soso_settings_part_direct_text),
        part(SettingsPart.FILMS, RowArt.Face(R.drawable.soso_face_films), vod),
        part(SettingsPart.SERIES, RowArt.Face(R.drawable.soso_face_series), vod),
        part(SettingsPart.MATCHES, RowArt.Face(R.drawable.soso_face_matches), R.string.soso_settings_part_matches_text),
        part(SettingsPart.PICTURE, RowArt.Drawing(SosoIcon.SOUND), R.string.soso_settings_part_picture_text),
        SettingLine(stringResource(R.string.soso_profiles), RowArt.Drawing(SosoIcon.PEOPLE), tag = stringResource(R.string.soso_settings_part_profiles_text)) { actions.go(SettingsPage.PROFILES) },
        part(SettingsPart.SOURCE, RowArt.Drawing(SosoIcon.STACK), R.string.soso_settings_part_source_text),
        part(SettingsPart.APP, RowArt.Drawing(SosoIcon.UPDATE), R.string.soso_settings_part_app_text),
    )
}

@Composable
private fun line(name: Int, icon: SosoIcon, title: Int, text: Int, on: Boolean? = null, tag: String? = null, header: Int? = null, press: () -> Unit) =
    SettingLine(stringResource(name), RowArt.Drawing(icon), stringResource(title), stringResource(text), on, tag, header?.let { stringResource(it) }, press)

private const val MORE = "›"

@Composable
private fun directLines(choices: Choices, figures: DirectFigures?, place: SettingsPlace, actions: SettingsActions): List<SettingLine> {
    val shelves = figures?.shelves ?: Shelf.entries.filter { it in choices.shelves }
    // A child's profile has one page, with nothing to choose.
    val own = if (figures != null && figures.tree.countries.isEmpty() && shelves.isEmpty()) emptyList() else {
        shelves.map { shelf -> SettingLine(nameOf(shelf), artOf(shelf), on = shelf in choices.shelves) { actions.shelf(shelf) } } +
            choices.pins.mapNotNull { pin ->
                val row = figures?.tree?.row(pin) ?: return@mapNotNull null
                SettingLine(titleOf(row.opens), artOf(row), on = pin.on) { actions.turn(pin) }
            } + SettingLine(stringResource(R.string.soso_settings_add), RowArt.Drawing(SosoIcon.PLUS), tag = MORE) { if (figures != null) place.adding = listOf(DirectPage.Everything) }
    }
    val header = stringResource(R.string.soso_settings_first_page)
    return own.mapIndexed { i, l -> if (i > 0) l else SettingLine(l.name, l.art, on = l.on, tag = l.tag, header = header, press = l.press) } + listOf(
        line(R.string.soso_settings_sound, SosoIcon.SOUND, R.string.soso_settings_sound_title, R.string.soso_settings_sound_text, on = choices.sound, header = R.string.soso_settings_preview, press = actions.sound),
        line(R.string.soso_settings_merge, SosoIcon.STACK, R.string.soso_settings_merge_title, R.string.soso_settings_merge_text, on = choices.merge, press = actions.merge),
        line(
            R.string.soso_settings_hidden, SosoIcon.HIDDEN, R.string.soso_settings_hidden_title, R.string.soso_settings_hidden_text,
            tag = if (choices.hidden == 0) stringResource(R.string.soso_settings_hidden_none) else stringResource(R.string.soso_settings_hidden_some, choices.hidden), press = actions.showHidden,
        ),
    )
}

/** Regions, then countries, then what each country has: a switch on all that can be added. */
@Composable
private fun addLines(figures: DirectFigures, page: DirectPage, choices: Choices, place: SettingsPlace, actions: SettingsActions): List<SettingLine> =
    figures.tree.rows(page).mapNotNull { row ->
        val from = (row.opens as? DirectPage.Channels)?.from
        val pin = when (from) {
            null -> null
            is Bouquet.Whole -> Pin.Land(from.country)
            is Bouquet.Category -> Pin.Category(figures.tree.categories.first { it.id == from.id }.name)
            else -> return@mapNotNull null
        }
        if (pin != null) {
            SettingLine(titleOf(row, page), artOf(row), on = choices.pins.any { it.on && it.same(pin) }) { actions.pin(pin) }
        } else {
            val countries = row.countries.size
            val bouquets = row.categories.size
            val tag = if (countries > 0) pluralStringResource(R.plurals.soso_countries, countries, countries) else pluralStringResource(R.plurals.soso_bouquets, bouquets, bouquets)
            SettingLine(titleOf(row.opens), artOf(row), tag = "$tag  $MORE") { place.lines.remove(row.opens); place.adding += row.opens }
        }
    }

@Composable
private fun vodLines(vod: VodSetting, place: SettingsPlace): List<SettingLine> {
    val genres = stringResource(R.string.soso_settings_genres)
    return listOf(
        line(
            R.string.soso_settings_country, SosoIcon.GLOBE, R.string.soso_settings_country_title, R.string.soso_settings_country_text,
            tag = (vod.origin?.let { nameOf(it) } ?: "") + "  " + MORE,
        ) { place.lines["country${place.part}"] = vod.origins.indexOfFirst { it.first == vod.origin }.coerceAtLeast(0); place.country = true },
        line(R.string.soso_settings_order, SosoIcon.STACK, R.string.soso_settings_order_title, R.string.soso_settings_order_text, on = vod.byName, press = vod.order),
    ) + vod.genres.mapIndexed { i, genre ->
        SettingLine(
            stringResource(nameOf(genre)), RowArt.Picture(sceneOf(genre)), stringResource(R.string.soso_settings_genres_title), stringResource(R.string.soso_settings_genres_text),
            on = genre !in vod.without, header = genres.takeIf { i == 0 },
        ) { vod.genre(genre) }
    }
}

@Composable
private fun countryLines(vod: VodSetting, place: SettingsPlace): List<SettingLine> = vod.origins.map { (origin, count) ->
    SettingLine(nameOf(origin), RowArt.Picture(flagOf(origin)), tag = grouped(count) + if (origin == vod.origin) "  ✓" else "") { vod.choose(origin); place.country = false }
}

@Composable
private fun matchLines(matches: MatchChoices, actions: SettingsActions): List<SettingLine> = listOf(
    line(
        R.string.soso_settings_lead, SosoIcon.BELL, R.string.soso_settings_lead_title, R.string.soso_settings_lead_text,
        tag = stringResource(R.string.soso_minutes, matches.lead), press = actions.lead,
    ),
) + Competition.entries.mapIndexed { i, cup ->
    val first = i == 0 || Competition.entries[i - 1].sport != cup.sport
    SettingLine(
        stringResource(cup.title), cup.flag?.let { RowArt.Picture(it) } ?: RowArt.Drawing(SosoIcon.CUP), stringResource(R.string.soso_settings_cups_title), stringResource(R.string.soso_settings_cups_text),
        on = cup in matches.followed, header = if (first) stringResource(nameOf(cup.sport)) else null,
    ) { actions.competition(cup) }
}

private fun nameOf(sport: Sport): Int = when (sport) {
    Sport.BASKETBALL -> R.string.soso_sport_basketball
    Sport.RACING -> R.string.soso_sport_racing
    Sport.RUGBY -> R.string.soso_sport_rugby
    Sport.TENNIS -> R.string.soso_sport_tennis
    Sport.MMA -> R.string.soso_sport_mma
    else -> R.string.soso_sport_football
}

@Composable
private fun sourceLines(choices: Choices, account: AccountChoices, actions: SettingsActions): List<SettingLine> = listOfNotNull(
    line(R.string.soso_settings_source, SosoIcon.SERIES, R.string.soso_settings_source_title, R.string.soso_settings_source_text, tag = (choices.source ?: stringResource(R.string.soso_settings_source_add)) + "  " + MORE) { actions.go(SettingsPage.SOURCE) },
    line(R.string.soso_phone_title, SosoIcon.PHONE, R.string.soso_settings_phone_title, R.string.soso_settings_phone_text, tag = MORE) { actions.go(SettingsPage.PHONE) },
    account.subscription?.let {
        SettingLine(
            stringResource(R.string.soso_settings_end), RowArt.Drawing(SosoIcon.BELL), endText(it), listOfNotNull(leftText(it), screensText(it)).joinToString(" ") + "\n\n" + stringResource(R.string.soso_settings_end_text),
            on = account.warnsEnd, press = actions.warnsEnd,
        )
    },
)

@Composable
private fun pictureLines(choices: Choices, actions: SettingsActions): List<SettingLine> {
    val picture = choices.picture
    val left = stringResource(R.string.soso_settings_by_source)
    return listOf(
        line(
            R.string.soso_settings_quality, SosoIcon.STAR, R.string.soso_settings_quality_title, R.string.soso_settings_quality_text,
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
        line(R.string.soso_player_subtitles, SosoIcon.NEWS, R.string.soso_settings_subtitles_title, R.string.soso_settings_subtitles_text, tag = if (picture.subtitles.isEmpty()) left else orderName(picture.subtitles), press = actions.subtitles),
        line(R.string.soso_settings_online, SosoIcon.GLOBE, R.string.soso_settings_online_title, R.string.soso_settings_online_text, tag = stringResource(if (picture.subtitleKey) R.string.soso_settings_on else R.string.soso_settings_online_add) + "  " + MORE) { actions.go(SettingsPage.SUBTITLES) },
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
        line(R.string.soso_settings_sharp, SosoIcon.STAR, R.string.soso_settings_sharp_title, R.string.soso_settings_sharp_text, on = picture.sharp, press = actions.sharp),
        line(R.string.soso_settings_rate, SosoIcon.FILM, R.string.soso_settings_rate_title, R.string.soso_settings_rate_text, on = picture.rate, press = actions.rate),
        line(R.string.soso_settings_next, SosoIcon.PLAY, R.string.soso_settings_next_title, R.string.soso_settings_next_text, on = picture.next, press = actions.next),
    )
}

@Composable
private fun appLines(opens: Boolean, keepsPlaying: Boolean?, autoUpdate: Boolean, language: AppLanguage, actions: SettingsActions): List<SettingLine> = listOfNotNull(
    line(R.string.soso_settings_update, SosoIcon.UPDATE, R.string.soso_settings_update_title, R.string.soso_settings_update_text, tag = BuildConfig.VERSION_NAME + "  " + MORE) { actions.go(SettingsPage.UPDATE) },
    if (AutoUpdate.SUPPORTED) line(R.string.soso_settings_auto, SosoIcon.UPDATE, R.string.soso_settings_auto_title, R.string.soso_settings_auto_text, on = autoUpdate, press = actions.autoUpdate) else null,
    line(R.string.soso_settings_opens, SosoIcon.MOON, R.string.soso_settings_opens_title, R.string.soso_settings_opens_text, on = opens, press = actions.opens),
    keepsPlaying?.let { line(R.string.soso_settings_small, SosoIcon.SCREEN, R.string.soso_settings_small_title, R.string.soso_settings_small_text, on = it, press = actions.keepsPlaying) },
    line(
        R.string.soso_settings_language, SosoIcon.GLOBE, R.string.soso_settings_language_title, R.string.soso_settings_language_text,
        tag = stringResource(
            when (language) {
                AppLanguage.TELEVISION -> R.string.soso_settings_language_tv
                AppLanguage.FRENCH -> R.string.soso_settings_language_fr
                AppLanguage.ENGLISH -> R.string.soso_settings_language_en
            },
        ),
        press = actions.language,
    ),
    freezeLine(),
    noticeLine(),
)

/** The last time the screen stopped answering, with what it was doing. */
@Composable
private fun freezeLine(): SettingLine {
    val context = LocalContext.current
    val last = remember { Freezes.last(context) }
    val text = if (last == null) stringResource(R.string.soso_settings_freeze_none) else listOf(
        stringResource(if (last.ended) R.string.soso_settings_freeze_lasted else R.string.soso_settings_freeze_closed, last.seconds.toInt()),
        last.cause.joinToString("\n"),
        stringResource(R.string.soso_settings_freeze_text),
    ).joinToString("\n\n")
    val day = last?.let { shortDay(Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).toLocalDate()) + ", " + clockText(it.at) }
    return SettingLine(stringResource(R.string.soso_settings_freeze), RowArt.Drawing(SosoIcon.NEWS), stringResource(R.string.soso_settings_freeze_title), text, tag = day ?: stringResource(R.string.soso_player_subtitles_none)) {}
}

/** The last notification of the app, with what it said. */
@Composable
private fun noticeLine(): SettingLine {
    val context = LocalContext.current
    val last = remember { Notices.last(context) }
    val text = if (last == null) stringResource(R.string.soso_settings_notice_none) else
        listOf(last.title, last.text, last.channel).filter { it.isNotBlank() }.joinToString("\n") + "\n\n" + stringResource(R.string.soso_settings_notice_text)
    val day = last?.let { shortDay(Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).toLocalDate()) + ", " + clockText(it.at) }
    return SettingLine(stringResource(R.string.soso_settings_notice), RowArt.Drawing(SosoIcon.NEWS), stringResource(R.string.soso_settings_notice_title), text, tag = day ?: stringResource(R.string.soso_settings_notice_zero)) {}
}

@Composable
private fun Lines(lines: List<SettingLine>, at: Int, list: Any, onPick: (Int) -> Unit) {
    val state = remember(list) { LazyListState((at - 3).coerceAtLeast(0)) }
    LaunchedEffect(at, state) { state.follow(at) }
    LazyColumn(state = state, userScrollEnabled = false, verticalArrangement = Arrangement.spacedBy(u(0.3))) {
        itemsIndexed(lines) { i, line ->
            Column {
                line.header?.let { Line(it, 1.35, Modifier.padding(start = u(0.8), top = u(1.4), bottom = u(0.6)), 600, SosoColors.Gold) }
                SheetLine(i == at, onTap = { onPick(i) }) {
                    line.art?.let { RowArtView(it, size = 3.7) }
                    Line(line.name, 1.7, Modifier.weight(1f), 500)
                    line.tag?.let { Line(it, 1.3, Modifier.padding(start = u(1)).widthIn(max = u(if (line.title.isEmpty()) 24 else 15)), 500, SosoColors.Soft) }
                    line.on?.let { SwitchView(it) }
                }
            }
        }
    }
}

/** What the line does. */
@Composable
private fun About(line: SettingLine) {
    Text(line.title, color = Color.White, style = sosoText(2.5, 600, 1.2))
    Text(line.text, Modifier.padding(top = u(1)), color = SosoColors.Soft, style = sosoText(1.6, 300, 1.5))
}

/** The first page of Direct as it will be. */
@Composable
private fun FirstPage(choices: Choices, figures: DirectFigures?) {
    val rows = figures?.tree?.rows(DirectPage.First, choices.shelves, choices.pins) ?: return
    val chosen = rows.drop(1).filter { it.opens != DirectPage.Everything }
    Column(
        Modifier.fillMaxWidth().background(SosoColors.Panel, RoundedCornerShape(u(1.4))).padding(horizontal = u(2), vertical = u(1.6)),
        verticalArrangement = Arrangement.spacedBy(u(0.9)),
    ) {
        Line(stringResource(R.string.soso_settings_shelves_title), 1.5, color = SosoColors.Soft)
        PageLine(artOf(rows.first()), titleOf(rows.first().opens))
        // Nine lines fill the panel.
        chosen.take(if (chosen.size > MOST_SHOWN) MOST_SHOWN - 1 else MOST_SHOWN).forEach { PageLine(artOf(it), titleOf(it.opens)) }
        if (chosen.size > MOST_SHOWN) Line((chosen.size - MOST_SHOWN + 1).let { pluralStringResource(R.plurals.soso_settings_shelves_more, it, it) }, 1.5, Modifier.padding(start = u(4.2)), color = SosoColors.Soft)
        rows.lastOrNull { it.opens == DirectPage.Everything }?.let { PageLine(artOf(it), stringResource(R.string.soso_settings_shelves_everything)) }
    }
}

private const val MOST_SHOWN = 7

@Composable
private fun PageLine(art: RowArt, name: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(u(1.2)), verticalAlignment = Alignment.CenterVertically) {
        RowArtView(art, size = 3.0)
        Line(name, 1.6, weight = 500)
    }
}
