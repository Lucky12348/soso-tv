package tv.own.owntv.soso.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.features.settings.ManageSourcesScreen

/** The page of soso tv, the sources, and everything else that OwnTV can set. */
enum class SettingsPage { SOSO, SOURCES, OTHERS }

@Composable
fun SettingsPages(
    page: SettingsPage,
    place: SettingsPlace,
    profileName: String,
    onPage: (SettingsPage) -> Unit,
    onFocused: () -> Unit,
    onLeave: () -> Unit,
    vm: SosoSettingsViewModel = koinViewModel(),
    others: @Composable () -> Unit,
) {
    val choices by vm.choices.collectAsStateWithLifecycle()
    when (page) {
        SettingsPage.SOSO -> SosoSettingsScreen(profileName, place, { onPage(SettingsPage.SOURCES) }, { onPage(SettingsPage.OTHERS) }, onLeave, onFocused, Modifier.fillMaxSize(), vm)
        SettingsPage.SOURCES -> ManageSourcesScreen(onBack = { onPage(SettingsPage.SOSO) }, modifier = Modifier.fillMaxSize(), startOnAdd = choices.source == null)
        SettingsPage.OTHERS -> others()
    }
}
