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
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.soso.home.HomeContent
import tv.own.owntv.soso.home.HomeDoor
import tv.own.owntv.soso.home.HomePlace
import tv.own.owntv.soso.home.ResumeCard
import tv.own.owntv.soso.home.ResumeKind
import tv.own.owntv.soso.live.DirectActions
import tv.own.owntv.soso.live.DirectChoice
import tv.own.owntv.soso.live.DirectContent
import tv.own.owntv.soso.live.DirectState
import tv.own.owntv.soso.live.LiveGroup
import tv.own.owntv.soso.live.Programme
import tv.own.owntv.soso.live.Shown
import tv.own.owntv.soso.sort.Bouquet
import tv.own.owntv.soso.sort.ChannelSorter
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.sort.DirectTree
import tv.own.owntv.soso.sort.LiveCategory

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
    "AR | ISLAMIC", "AR | ARABIC KIDS", "AF | SENEGAL", "AM | CA | QUÉBEC", "EU | ES | GENERAL",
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
    val place = remember { HomePlace() }
    val now = System.currentTimeMillis()

    if (!direct) {
        val cards = remember {
            listOf(
                ResumeCard("1", "La Route du Sel", ResumeKind.Movie, null, null, 0.3f) {},
                ResumeCard("2", "Bab El Qamar", ResumeKind.Episode(1, 3), null, null, 0.6f) {},
                ResumeCard("3", "Chaîne exemple 1", ResumeKind.Live, null, null, null) {},
                ResumeCard("4", "Chaîne exemple 2", ResumeKind.Live, null, null, null) {},
            )
        }
        HomeContent(place, "Poupou", cards, onOpen = { if (it == HomeDoor.DIRECT) direct = true }, onExit = {}, modifier = Modifier.fillMaxSize())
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
