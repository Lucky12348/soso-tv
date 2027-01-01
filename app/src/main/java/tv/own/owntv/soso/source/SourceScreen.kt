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
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.soso.ui.BarPill
import tv.own.owntv.soso.ui.FormLine
import tv.own.owntv.soso.ui.FormPlace
import tv.own.owntv.soso.ui.FormScreen
import tv.own.owntv.soso.ui.Line
import tv.own.owntv.soso.ui.Question
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.grouped
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u

/** Three things to type, or the phone. An existing source shows what it has, save for its password. */
@Composable
fun SourceScreen(profileName: String, onPhone: () -> Unit, onHome: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier, vm: SourceViewModel = koinViewModel(), subscriptions: Subscriptions = koinInject()) {
    val source by vm.source.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val subscription by subscriptions.current.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.open() }
    SourceContent(profileName, source, subscription.takeIf { it?.source == source?.id }, status, vm, SourceActions(vm::connect, vm::reload, vm::remove, onPhone, onHome), onBack, modifier)
}

class SourceActions(val connect: (ExistingSource?) -> Unit, val reload: () -> Unit, val remove: () -> Unit, val phone: () -> Unit, val home: () -> Unit)

/** What is being typed. */
@Stable
interface SourceFields {
    var type: SourceType
    var server: String
    var user: String
    var password: String
    var mac: String
    var guide: String
}

@Composable
fun SourceContent(profileName: String, source: ExistingSource?, subscription: Subscription?, status: SourceStatus, fields: SourceFields, actions: SourceActions, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val place = remember { FormPlace() }
    // The line of the type goes away once the source is there: the remote stays where it was.
    var typed by remember { mutableStateOf(source == null) }
    LaunchedEffect(source == null) {
        if (source != null && typed) place.line = (place.line - 1).coerceAtLeast(0)
        typed = source == null
    }
    var removing by remember { mutableStateOf(false) }
    if (removing) {
        Question(
            stringResource(R.string.soso_source_remove_ask), stringResource(R.string.soso_source_remove_text),
            listOf(BarPill(stringResource(R.string.soso_cancel)) { removing = false }, BarPill(stringResource(R.string.soso_delete)) { removing = false; place.line = 0; actions.remove() }),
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
            val type = source?.type ?: fields.type
            if (source == null) {
                add(FormLine.Action(stringResource(R.string.soso_source_type), SosoIcon.STACK, nameOf(type)) { if (!busy) fields.type = SourceConnect.TYPES.let { it[(it.indexOf(type) + 1) % it.size] } })
            }
            val address = when (type) {
                SourceType.M3U -> R.string.soso_source_list to R.string.soso_source_list_example
                SourceType.STALKER -> R.string.soso_source_portal to R.string.soso_source_portal_example
                SourceType.JELLYFIN -> R.string.soso_source_server to R.string.soso_source_jellyfin_example
                else -> R.string.soso_source_server to R.string.soso_source_server_example
            }
            add(FormLine.Field(stringResource(address.first), { fields.server }, empty = source?.server ?: stringResource(address.second)) { fields.server = it.trim() })
            when (type) {
                SourceType.M3U -> add(FormLine.Field(stringResource(R.string.soso_source_guide), { fields.guide }, empty = source?.guide.orEmpty().ifEmpty { stringResource(if (source == null) R.string.soso_source_guide_example else R.string.soso_source_guide_none) }) { fields.guide = it.trim() })
                SourceType.STALKER -> add(FormLine.Field(stringResource(R.string.soso_source_mac), { fields.mac }, empty = source?.mac.orEmpty().ifEmpty { stringResource(R.string.soso_source_mac_example) }) { fields.mac = it.trim() })
                else -> {
                    add(FormLine.Field(stringResource(R.string.soso_source_user), { fields.user }, empty = source?.user.orEmpty().ifEmpty { stringResource(R.string.soso_source_user_example) }) { fields.user = it })
                    add(FormLine.Field(stringResource(R.string.soso_source_password), { fields.password }, secret = true, empty = stringResource(if (source != null) R.string.soso_source_password_kept else R.string.soso_source_password_example)) { fields.password = it })
                }
            }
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
        Text(stringResource(if (source != null) R.string.soso_source_text else aboutOf(fields.type)), Modifier.padding(top = u(1)), color = SosoColors.Soft, style = sosoText(1.6, 300, 1.5))
        if (subscription != null && status !is SourceStatus.Running) {
            Text(endText(subscription), Modifier.padding(top = u(2.2)), color = Color.White, style = sosoText(1.8, 600, 1.4))
            Text(listOfNotNull(leftText(subscription), screensText(subscription)).joinToString(" "), Modifier.padding(top = u(0.3)), color = SosoColors.Soft, style = sosoText(1.6, 300, 1.5))
        }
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
    if (count > 0) Line(pluralStringResource(words, count, grouped(count)), 1.7, Modifier.padding(top = u(0.5)), 500)
}

@Composable
private fun nameOf(type: SourceType): String = stringResource(
    when (type) {
        SourceType.M3U -> R.string.soso_source_type_m3u
        SourceType.STALKER -> R.string.soso_source_type_stalker
        SourceType.JELLYFIN -> R.string.soso_source_type_jellyfin
        else -> R.string.soso_source_type_xtream
    },
)

private fun aboutOf(type: SourceType): Int = when (type) {
    SourceType.M3U -> R.string.soso_source_text_m3u
    SourceType.STALKER -> R.string.soso_source_text_stalker
    SourceType.JELLYFIN -> R.string.soso_source_text_jellyfin
    else -> R.string.soso_source_text_new
}
