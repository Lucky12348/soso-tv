package tv.own.owntv.soso.source

import androidx.annotation.PluralsRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import java.util.Locale
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.FormLine
import tv.own.owntv.soso.ui.FormPlace
import tv.own.owntv.soso.ui.FormScreen
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.Question
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u

/** Three things to type, or the phone. An existing source shows what it has, save for its password. */
@Composable
fun SourceScreen(profileName: String, onPhone: () -> Unit, onHome: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier, vm: SourceViewModel = koinViewModel()) {
    val source by vm.source.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.open() }
    SourceContent(profileName, source, status, vm, SourceActions(vm::connect, vm::reload, vm::remove, onPhone, onHome), onBack, modifier)
}

class SourceActions(val connect: (ExistingSource?) -> Unit, val reload: () -> Unit, val remove: () -> Unit, val phone: () -> Unit, val home: () -> Unit)

/** What is being typed. */
@Stable
interface SourceFields {
    var server: String
    var user: String
    var password: String
}

@Composable
fun SourceContent(profileName: String, source: ExistingSource?, status: SourceStatus, fields: SourceFields, actions: SourceActions, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val place = remember { FormPlace() }
    var removing by remember { mutableStateOf(false) }
    if (removing) {
        Question(
            stringResource(R.string.soso_source_remove_ask), stringResource(R.string.soso_source_remove_text),
            listOf(BarPill(stringResource(R.string.soso_cancel)) { removing = false }, BarPill(stringResource(R.string.soso_delete)) { removing = false; actions.remove() }),
            onBack = { removing = false }, modifier,
        )
        return
    }
    val busy = status is SourceStatus.Running
    // The screen saver would stop the television in the middle of the lists.
    val view = LocalView.current
    DisposableEffect(view, busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }
    FormScreen(
        stringResource(R.string.soso_home_settings) + "  ›  " + stringResource(R.string.soso_settings_source), profileName,
        lines = buildList {
            add(FormLine.Field(stringResource(R.string.soso_source_server), { fields.server }, empty = source?.server ?: stringResource(R.string.soso_source_server_example)) { fields.server = it.trim() })
            add(FormLine.Field(stringResource(R.string.soso_source_user), { fields.user }, empty = source?.user ?: stringResource(R.string.soso_source_user_example)) { fields.user = it })
            add(FormLine.Field(stringResource(R.string.soso_source_password), { fields.password }, secret = true, empty = stringResource(if (source != null) R.string.soso_source_password_kept else R.string.soso_source_password_example)) { fields.password = it })
            if (status is SourceStatus.Done) {
                add(FormLine.Action(stringResource(R.string.soso_source_go), SosoIcon.PLAY, press = actions.home))
            } else {
                add(FormLine.Action(stringResource(if (source != null) R.string.soso_save else R.string.soso_source_connect), SosoIcon.UPDATE) { if (!busy) actions.connect(source) })
            }
            add(FormLine.Action(stringResource(R.string.soso_phone_title), SosoIcon.PHONE, "›", actions.phone))
            if (source != null) {
                add(FormLine.Action(stringResource(R.string.soso_source_reload), SosoIcon.STACK) { if (!busy) actions.reload() })
                add(FormLine.Action(stringResource(R.string.soso_source_remove), SosoIcon.HIDDEN) { if (!busy) removing = true })
            }
        },
        place, onBack, modifier,
    ) {
        Text(stringResource(R.string.soso_settings_source_title), color = Color.White, style = sosoText(2.5, 600, 1.2))
        Text(stringResource(if (source == null) R.string.soso_source_text_new else R.string.soso_source_text), Modifier.padding(top = u(1)), color = SosoColors.Soft, style = sosoText(1.6, 300, 1.5))
        when (status) {
            SourceStatus.Nothing -> Unit
            is SourceStatus.Running -> {
                Text(stringResource(R.string.soso_source_running), Modifier.padding(top = u(2.6)), color = SosoColors.Gold, style = sosoText(1.8, 600, 1.4))
                Counted(R.plurals.soso_source_channels, status.channels)
                Counted(R.plurals.soso_source_films, status.films)
                Counted(R.plurals.soso_source_series, status.series)
                Text(stringResource(R.string.soso_source_running_text), Modifier.padding(top = u(1)), color = SosoColors.Soft, style = sosoText(1.5, 300, 1.45))
            }
            SourceStatus.Done -> Text(stringResource(R.string.soso_source_done), Modifier.padding(top = u(2.6)), color = SosoColors.Gold, style = sosoText(1.8, 600, 1.4))
            SourceStatus.Saved -> Text(stringResource(R.string.soso_source_saved), Modifier.padding(top = u(2.6)), color = SosoColors.Gold, style = sosoText(1.8, 600, 1.4))
            is SourceStatus.Failed -> Text(status.why ?: stringResource(R.string.soso_phone_failed), Modifier.padding(top = u(2.6)), color = SosoColors.Gold, style = sosoText(1.8, 600, 1.4), maxLines = 5)
        }
    }
}

@Composable
private fun Counted(@PluralsRes words: Int, count: Int) {
    if (count > 0) Line(pluralStringResource(words, count, "%,d".format(Locale.FRENCH, count)), 1.7, Modifier.padding(top = u(0.5)), 500)
}
