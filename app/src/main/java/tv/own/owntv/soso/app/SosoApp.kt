package tv.own.owntv.soso.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.features.profiles.ProfileGateSessionViewModel
import tv.own.owntv.features.profiles.ProfileLoadState
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.features.profiles.profileGateRequired
import tv.own.owntv.features.profiles.shellMayCompose
import tv.own.owntv.player.PlaybackEngines
import tv.own.owntv.soso.account.WhoScreen
import tv.own.owntv.soso.settings.SettingsPage
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.Question
import tv.own.owntv.soso.ui.SosoIcon

/**
 * Decides what is shown: the welcome, "Who is watching?", or the app. Nothing of a profile is drawn before
 * it is known whether it has a code: the id of the profile and the list of profiles are read apart, and
 * neither is enough alone.
 */
@Composable
fun SosoApp(
    app: AppViewModel,
    engines: PlaybackEngines,
    link: LauncherDeepLink?,
    onLinkOpened: () -> Unit,
    onReady: () -> Unit,
    onExit: () -> Unit,
    profilesVm: ProfilesViewModel = koinViewModel(),
    session: ProfileGateSessionViewModel = koinViewModel(),
) {
    val active by app.activeProfile.collectAsStateWithLifecycle()
    val state by profilesVm.profileState.collectAsStateWithLifecycle()
    val profiles = (state as? ProfileLoadState.Loaded)?.profiles
    val id = active
    LaunchedEffect(id) { session.invalidateIfNotProfile(id) }
    val ready = id != null && profiles != null
    LaunchedEffect(ready) { if (ready) onReady() }
    if (id == null || profiles == null) return
    LaunchedEffect(id) { if (id >= 0) app.refreshLists(atStart = true) }

    val asked = profileGateRequired(profiles) || session.switchProfileRequested
    when {
        // No profile yet, or one that is gone.
        profiles.isEmpty() -> Welcome(onExit) { page ->
            app.restart()
            app.screen = Screen.SETTINGS
            app.settingsPlace.page = page
        }
        profiles.none { it.id == id } || (asked && session.authenticatedProfileId != id) -> WhoScreen(
            profiles, id,
            onEnter = { chosen ->
                if (chosen.id != id) app.restart()
                // The session holds for the profile in force only: the change comes first.
                profilesVm.switchTo(chosen) { session.authenticateProfile(chosen.id) }
            },
            onBack = { if (session.switchProfileRequested && profiles.any { it.id == id }) session.cancelSwitchProfileRequest(id) else onExit() },
        )
        shellMayCompose(state, id, session.authenticatedProfileId, asked) -> SosoShell(
            app, link, onLinkOpened,
            onSwitchProfile = {
                stopForGate(app, engines)
                session.requestSwitchProfile()
            },
            onExitApp = onExit,
        )
    }
}

/** Nothing of the profile before may play on, or come back, behind "Who is watching?". */
internal fun stopForGate(app: AppViewModel, engines: PlaybackEngines) {
    app.leavePlayback?.invoke()
    engines.onAppBackgrounded()
    engines.discardBackgroundRestore()
}

/** The first thing ever shown: how to give the source. */
@Composable
private fun Welcome(onExit: () -> Unit, vm: ProfilesViewModel = koinViewModel(), onChosen: (SettingsPage) -> Unit) {
    val me = stringResource(R.string.soso_profiles_first)
    var pressed by remember { mutableStateOf(false) }
    fun begin(page: SettingsPage) {
        if (pressed) return
        pressed = true
        vm.createFirst(me) { onChosen(page) }
    }
    WelcomeContent({ begin(SettingsPage.PHONE) }, { begin(SettingsPage.SOURCE) }, onExit)
}

@Composable
fun WelcomeContent(onPhone: () -> Unit, onRemote: () -> Unit, onExit: () -> Unit, modifier: Modifier = Modifier) = Question(
    stringResource(R.string.soso_setup_welcome), stringResource(R.string.soso_setup_disclaimer),
    listOf(
        BarPill(stringResource(R.string.soso_setup_phone), SosoIcon.PHONE, run = onPhone),
        BarPill(stringResource(R.string.soso_setup_remote), SosoIcon.TV, run = onRemote),
    ),
    onExit, modifier, R.drawable.soso_scene_medina,
)
