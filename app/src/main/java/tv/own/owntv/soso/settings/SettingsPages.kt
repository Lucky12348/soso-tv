package tv.own.owntv.soso.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.util.Pin
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.soso.account.PinScreen
import tv.own.owntv.soso.account.ProfilesScreen
import tv.own.owntv.soso.phone.PhoneScreen
import tv.own.owntv.soso.sort.DirectPage
import tv.own.owntv.soso.source.SourceScreen
import tv.own.owntv.soso.subtitles.SubtitlesScreen

/** The lists of settings, one for each part of the app. */
internal enum class SettingsPart { DIRECT, FILMS, SERIES, MATCHES, PICTURE, SOURCE, APP }

enum class SettingsPage { MAIN, PHONE, SOURCE, PROFILES, UPDATE, SUBTITLES }

/** Where the settings were left, kept outside them. */
class SettingsPlace {
    var page by mutableStateOf(SettingsPage.MAIN)

    /** The list on screen: a part of the settings, or null for the list of parts. */
    internal var part by mutableStateOf<SettingsPart?>(null)

    /** Where one is among what can be added to the first page of Direct. Empty when not adding. */
    internal var adding by mutableStateOf<List<DirectPage>>(emptyList())

    /** Choosing the country of the films or of the series. */
    internal var country by mutableStateOf(false)
    internal val lines = mutableStateMapOf<Any, Int>()

    /** What the line is remembered by. */
    internal val list: Any get() = adding.lastOrNull() ?: if (country) "country$part" else part ?: "parts"

    /** Goes back by one list. False when this is the first. */
    internal fun back(): Boolean {
        when {
            adding.isNotEmpty() -> adding = adding.dropLast(1)
            country -> country = false
            part != null -> part = null
            else -> return false
        }
        return true
    }

    fun reset() {
        page = SettingsPage.MAIN
        part = null
        adding = emptyList()
        country = false
        lines.clear()
    }
}

@Composable
fun SettingsPages(place: SettingsPlace, profileName: String, onSwitchProfile: () -> Unit, onHome: () -> Unit, profilesVm: ProfilesViewModel = koinViewModel()) {
    val profiles by profilesVm.profiles.collectAsStateWithLifecycle()
    val active by profilesVm.activeProfileId.collectAsStateWithLifecycle()
    var asked by remember { mutableStateOf<SettingsPage?>(null) }
    val toMain = { place.page = SettingsPage.MAIN }

    /** A child does not get to the source or the profiles without the code of a grown-up, when one has a code. */
    val guards = if (profiles.firstOrNull { it.id == active }?.isKids == true) profiles.filter { !it.isKids && it.pinHash != null } else emptyList()
    fun go(page: SettingsPage) {
        if (guards.isNotEmpty() && page != SettingsPage.UPDATE && page != SettingsPage.SUBTITLES) asked = page else place.page = page
    }

    asked?.let { page ->
        PinScreen(
            stringResource(R.string.soso_pin_parent), stringResource(R.string.soso_pin_parent_text),
            onEntered = { pin -> guards.any { Pin.verify(pin, it.pinHash) }.also { if (it) { asked = null; place.page = page } } },
            onBack = { asked = null },
        )
        return
    }
    when (place.page) {
        SettingsPage.MAIN -> SosoSettingsScreen(profileName, place, ::go, onHome)
        SettingsPage.PHONE -> PhoneScreen(profileName, toMain, { toMain(); onHome() })
        SettingsPage.SOURCE -> SourceScreen(profileName, onPhone = { place.page = SettingsPage.PHONE }, onHome = { toMain(); onHome() }, onBack = toMain)
        SettingsPage.PROFILES -> ProfilesScreen(profileName, onSwitchProfile, toMain)
        SettingsPage.UPDATE -> UpdateScreen(toMain)
        SettingsPage.SUBTITLES -> SubtitlesScreen(profileName, { place.page = SettingsPage.PHONE }, toMain)
    }
}
