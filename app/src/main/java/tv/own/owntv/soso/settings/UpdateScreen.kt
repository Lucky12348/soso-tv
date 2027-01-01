package tv.own.owntv.soso.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.filter
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.ProgressLine
import tv.own.owntv.soso.ui.Question
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.u

/** Looks for a newer version at once, and says what it finds. */
@Composable
fun UpdateScreen(onBack: () -> Unit, modifier: Modifier = Modifier, updates: UpdateManager = koinInject()) {
    LaunchedEffect(Unit) { if (updates.state.value !is UpdateManager.State.Downloading) updates.check() }
    UpdatePage(onBack, modifier, updates)
}

/** The same, from the home page: a newer version was found as the app opened. */
@Composable
fun UpdateQuestion(onDone: () -> Unit, modifier: Modifier = Modifier, updates: UpdateManager = koinInject()) = UpdatePage(onDone, modifier, updates)

@Composable
private fun UpdatePage(onBack: () -> Unit, modifier: Modifier, updates: UpdateManager) {
    val state by updates.state.collectAsStateWithLifecycle()
    UpdateContent(state, updates.currentVersion, updates::downloadAndInstall, updates::retry, onBack, modifier)
}

@Composable
fun UpdateContent(state: UpdateManager.State, current: String, onInstall: () -> Unit, onRetry: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val close = BarPill(stringResource(R.string.soso_update_close), run = onBack)
    val about = stringResource(R.string.soso_about_origin)
    when (state) {
        UpdateManager.State.Idle, UpdateManager.State.Checking ->
            Question(stringResource(R.string.soso_update_looking), null, listOf(close), onBack, modifier)
        UpdateManager.State.UpToDate ->
            Question(stringResource(R.string.soso_update_none), stringResource(R.string.soso_update_none_text, current) + "\n\n" + about, listOf(close), onBack, modifier)
        is UpdateManager.State.Available ->
            Question(
                stringResource(R.string.soso_update_ready, state.info.version, current), state.info.notes.lines().filter { it.isNotBlank() }.take(6).joinToString("\n") { it.trim().trimStart('#', ' ') }.ifEmpty { null },
                listOf(BarPill(stringResource(R.string.soso_update_install), SosoIcon.UPDATE, run = onInstall), BarPill(stringResource(R.string.soso_update_later), run = onBack)),
                onBack, modifier,
            )
        is UpdateManager.State.Downloading ->
            Question(stringResource(R.string.soso_update_downloading), stringResource(R.string.soso_update_downloading_text), listOf(close), onBack, modifier) {
                ProgressLine(state.percent / 100f, Modifier.width(u(44)).clip(CircleShape), 0.9)
            }
        is UpdateManager.State.Failed ->
            Question(
                stringResource(R.string.soso_update_failed), stringResource(failureText(state.failure)),
                listOf(BarPill(stringResource(R.string.soso_player_retry), SosoIcon.UPDATE, run = onRetry), close), onBack, modifier,
            )
    }
}

@StringRes
private fun failureText(failure: UpdateManager.Failure): Int = when (failure) {
    UpdateManager.Failure.CheckNetwork, UpdateManager.Failure.DownloadNetwork -> R.string.soso_update_failed_network
    is UpdateManager.Failure.NotEnoughSpace -> R.string.soso_update_failed_space
    UpdateManager.Failure.Install, is UpdateManager.Failure.InstallRejected -> R.string.soso_update_failed_install
    else -> R.string.soso_update_failed_other
}
