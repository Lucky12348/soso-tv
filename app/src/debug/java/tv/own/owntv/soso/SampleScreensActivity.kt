package tv.own.owntv.soso

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.soso.home.HomeContent
import tv.own.owntv.soso.home.HomeDoor
import tv.own.owntv.soso.home.HomePlace
import tv.own.owntv.soso.home.ResumeCard
import tv.own.owntv.soso.home.ResumeKind
import tv.own.owntv.soso.live.DirectActions
import tv.own.owntv.soso.live.DirectChoice
import tv.own.owntv.soso.live.DirectContent
import tv.own.owntv.soso.live.DirectFigures
import tv.own.owntv.soso.live.DirectState
import tv.own.owntv.soso.live.LiveGroup
import tv.own.owntv.soso.live.Programme
import tv.own.owntv.soso.live.Shown
import tv.own.owntv.soso.phone.PhoneContent
import tv.own.owntv.soso.phone.PhoneLink
import tv.own.owntv.soso.settings.Choices
import tv.own.owntv.soso.settings.SettingsActions
import tv.own.owntv.soso.settings.SettingsContent
import tv.own.owntv.soso.settings.SettingsPlace
import tv.own.owntv.soso.sort.Bouquet
import tv.own.owntv.soso.sort.ChannelSorter
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.sort.DirectTree
import tv.own.owntv.soso.sort.LiveCategory
import tv.own.owntv.soso.sort.TopQuality
import tv.own.owntv.soso.sort.VodCategory
import tv.own.owntv.soso.sort.VodGroup
import tv.own.owntv.soso.sort.VodItem
import tv.own.owntv.soso.sort.VodPlan
import tv.own.owntv.soso.vod.EpisodeCard
import tv.own.owntv.soso.vod.PageButton
import tv.own.owntv.soso.vod.PageContent
import tv.own.owntv.soso.vod.VodList
import tv.own.owntv.soso.vod.VodPage
import tv.own.owntv.soso.vod.VodPlace

/** The home screen and Direct on made-up channels: no account, no network, real keys. */
class SampleScreensActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent { SampleScreens() }
    }
}

private val names = listOf(
    "EU | FR | GÉNÉRAL", "EU | FR | NEWS", "EU | FR | SPORTS", "EU | FR | CINÉMA", "EU | FR | DOCUMENTAIRE", "EU | FR | ENFANTS",
    "EU | BELGIUM", "EU | SWISS | GENERAL", "AR | MOROCCO", "AR | ALGERIA", "AR | TUNISIA", "AR | EGYPT", "AR | LEBANON",
    "AR | ARABIC NEWS", "AR | ARABIC KIDS", "AF | SENEGAL", "AM | CA | QUÉBEC", "EU | ES | GENERAL",
)

private val sampleChannels: Map<Long, List<ChannelEntity>> = names.indices.associate { c ->
    val versions = listOf(" 4K", " FHD ◉", " HEVC", " HD", " SD")
    (c + 1L) to (1..5 + c * 7 % 11).flatMap { n ->
        versions.take(1 + (n + c) % 5).mapIndexed { v, suffix ->
            ChannelEntity(id = c * 1000L + n * 10L + v, sourceId = 1, categoryId = c + 1L, name = "FR - ${if (n == 3) "القناة الأولى" else "Chaîne ${'A' + c}"} $n$suffix", streamUrl = "")
        }
    }
}

@Composable
private fun SampleScreens() {
    val tree = remember { DirectTree(names.mapIndexed { i, n -> LiveCategory(i + 1L, n) }, setOf("fr", "ar"), kids = false) }
    val stack = remember { mutableStateListOf<DirectPage>(DirectPage.First) }
    val lines = remember { mutableMapOf<DirectPage, Int>() }
    val favorites = remember { mutableStateMapOf(10L to true) }
    val versions = remember { mutableStateMapOf<String, Long>() }
    var focused by remember { mutableStateOf<LiveGroup?>(null) }
    var direct by remember { mutableStateOf(false) }
    var vod by remember { mutableStateOf<HomeDoor?>(null) }
    val place = remember { HomePlace() }
    var inSettings by remember { mutableStateOf(false) }
    if (inSettings) {
        SampleSettings(tree, onLeave = { inSettings = false })
        return
    }
    val now = System.currentTimeMillis()

    vod?.let { door ->
        SampleVod(door == HomeDoor.SERIES, onLeave = { vod = null })
        return
    }
    if (!direct) {
        val cards = remember {
            listOf(
                ResumeCard("1", "La Route du Sel", ResumeKind.Movie, null, null, 0.3f) {},
                ResumeCard("2", "Bab El Qamar", ResumeKind.Episode(1, 3), null, null, 0.6f) {},
                ResumeCard("3", "Chaîne exemple 1", ResumeKind.Live, null, null, null) {},
                ResumeCard("4", "Chaîne exemple 2", ResumeKind.Live, null, null, null) {},
            )
        }
        HomeContent(place, "Poupou", cards, onOpen = { if (it == HomeDoor.DIRECT) direct = true else if (it == HomeDoor.MOVIES || it == HomeDoor.SERIES) vod = it else if (it == HomeDoor.SETTINGS) inSettings = true }, onExit = {}, modifier = Modifier.fillMaxSize())
        return
    }

    fun groups(ids: List<Long>) = ChannelSorter.group(ids.flatMap { sampleChannels.getValue(it) }) { it.name }
    val page = stack.last()
    val state = remember(page, favorites.size) {
        if (page is DirectPage.Channels) {
            val list = if (page.from == Bouquet.Favorites) {
                ChannelSorter.group(sampleChannels.values.flatten().filter { it.id in favorites }) { it.name }
            } else groups(tree.categoriesOf(page.from))
            DirectState(page, false, channels = list)
        } else {
            DirectState(page, false, choices = tree.rows(page).map { DirectChoice(it, if (it.opens == DirectPage.Channels(Bouquet.Favorites)) favorites.size else groups(it.categories).size) })
        }
    }
    DirectContent(
        state = state,
        path = stack.toList(),
        profileName = "Poupou",
        versions = versions.toMap(),
        favorites = favorites.keys.toSet(),
        playing = sampleChannels.values.flatten().filter { it.id % 3 != 0L }.associate { it.id to "Le magazine du soir" },
        shown = focused?.let { Shown(it, Programme("Le magazine du soir", now - 1_800_000, now + 2_700_000), Programme("Le journal", now + 2_700_000, now + 4_500_000)) },
        lineOf = { lines[it] ?: 0 },
        actions = DirectActions(
            open = { to, line -> lines[page] = line; lines.remove(to); stack.add(to) },
            back = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else direct = false },
            rememberLine = { p, line -> lines[p] = line },
            focused = { focused = it },
            watch = {},
            toggleFavorite = { g -> val id = g.versions.first().item.id; if (favorites.remove(id) == null) favorites[id] = true },
            chooseVersion = { g, v -> if (v == null) versions.remove(g.id) else versions[g.id] = v.item.id },
            hide = {},
            listed = {},
        ),
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun SampleSettings(tree: DirectTree, onLeave: () -> Unit) {
    var choices by remember { mutableStateOf(Choices(setOf("fr", "ar"), source = "Exemple", hidden = 3)) }
    val figures = DirectFigures(28_830, 400, if (choices.merge) 3_400 else 7_900, 79, tree.shelves())
    var onPhone by remember { mutableStateOf(false) }
    val place = remember { SettingsPlace() }
    if (onPhone) {
        PhoneContent("Poupou", PhoneLink.On("http://192.168.1.24:8099/", "482916", linked = true), null, { onPhone = false }, Modifier.fillMaxSize())
        return
    }
    fun <T> Set<T>.toggle(item: T) = if (item in this) this - item else this + item
    SettingsContent(
        "Poupou", choices, figures, place,
        SettingsActions(
            language = { choices = choices.copy(languages = choices.languages.toggle(it)) },
            merge = { choices = choices.copy(merge = !choices.merge) },
            shelf = { choices = choices.copy(shelves = choices.shelves.toggle(it)) },
            quality = { choices = choices.copy(quality = TopQuality.entries[(choices.quality.ordinal + 1) % 3]) },
            showHidden = { choices = choices.copy(hidden = 0) },
            sources = {}, phone = { onPhone = true }, update = {}, others = {}, leave = onLeave,
        ),
        Modifier.fillMaxSize(),
    )
}

private val sampleCategories = listOf(
    "VOD | FR - LATEST MOVIES", "VOD | FR - ACTION & WAR", "VOD | FR - COMÉDIE", "VOD | FR - FAMILLE & ENFANTS", "VOD | FR - FILMS 4K",
    "VOD | FR - NETFLIX", "VOD | AR - أفلام مغربية", "VOD | AR - أفلام عربية", "VOD | AR - أفلام اجنبي دراما", "VOD | ARABIC [TR]", "VOD | EN - DRAMA",
)
private val sampleTitles = listOf(
    "FR - La Route du Sel - 2026", "FR - L'Orbite - 2025", "AR - ليلة في تونس - 2024", "FR - Dernier train de nuit - 2023", "FR - Le Grand Ballon - 2022",
    "AR - Bab El Qamar - 2026", "FR - Brigade du Port - 2025 [VOSTFR]", "EN - Not Shown - 2026", "FR - Un titre bien plus long que les autres pour voir - 2021",
)
private val sampleScenes = listOf(
    R.drawable.soso_scene_desert, R.drawable.soso_scene_espace, R.drawable.soso_scene_medina, R.drawable.soso_scene_foret, R.drawable.soso_scene_ballons,
    R.drawable.soso_scene_lanternes, R.drawable.soso_scene_mer, R.drawable.soso_scene_ville, R.drawable.soso_scene_montagne,
)

private fun scene(i: Int) = "android.resource://tv.soso.player/" + sampleScenes[i % sampleScenes.size]

@Composable
private fun SampleVod(series: Boolean, onLeave: () -> Unit) {
    val library = remember {
        val items = (0 until 120).map { n ->
            val title = sampleTitles[n % sampleTitles.size]
            val name = if (n < sampleTitles.size) title else title.replaceFirst(" - ", " - ${n / sampleTitles.size + 1}. ")
            VodItem(n.toLong(), name, if (n % 7 == 4) null else scene(n), n % sampleCategories.size + 1L, 1000L - n)
        } + VodItem(500, "FR - La Route du Sel - 2026 [4K]", null, 5, 900)
        VodPlan(sampleCategories.mapIndexed { i, n -> VodCategory(i + 1L, n) }, setOf("fr", "ar"), kids = false).sort(items)
    }
    val place = remember { VodPlace() }
    var opened by remember { mutableStateOf<VodGroup?>(null) }
    var season by remember { mutableStateOf(1) }
    val group = opened
    if (group == null) {
        VodList(if (series) R.string.soso_home_series else R.string.soso_home_movies, "Poupou", library, setOf(1L), mapOf(1L to 0.4f), place, { opened = it }, onLeave, Modifier.fillMaxSize())
        return
    }
    VodPage(
        PageContent(
            section = if (series) "Séries" else "Films",
            title = group.title,
            facts = "Aventure  ·  2026  ·  2 h 04  ·  Français",
            summary = "Une caravane, trois frères et une carte que personne ne devait retrouver. Au bout de la piste, une ville que le désert a gardée pour lui.",
            backdrop = group.poster.takeIf { series },
            poster = group.poster,
            scene = R.drawable.soso_scene_desert,
            buttons = listOfNotNull(
                PageButton(0, if (series) "Lire S$season É1" else "Lire le film") {},
                PageButton(2, "Saison $season") { season = season % 3 + 1 }.takeIf { series },
                PageButton(3, "Ajouter à ma liste") {},
                PageButton(4, "Version : Auto · 4K") {}.takeIf { !series },
            ),
            episodes = if (!series) null else (1..12).map { n ->
                EpisodeCard(season * 100L + n, "$n. " + listOf("Le retour", "La promesse", "Sans témoin", "La clé")[n % 4], "${40 + n} min", if (n % 5 == 0) null else scene(n), if (n == 3) 0.5f else null, n < 3) {}
            },
            nextEpisode = season * 100L + 3,
        ),
        "Poupou", place, onBack = { opened = null }, modifier = Modifier.fillMaxSize(),
    )
}
