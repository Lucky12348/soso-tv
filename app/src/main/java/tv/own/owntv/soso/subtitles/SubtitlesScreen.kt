package tv.own.owntv.soso.subtitles

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.player.languageName
import tv.own.owntv.soso.ui.FormLine
import tv.own.owntv.soso.ui.FormPlace
import tv.own.owntv.soso.ui.FormScreen
import tv.own.owntv.soso.ui.SosoColors
import tv.own.owntv.soso.ui.SosoIcon
import tv.own.owntv.soso.ui.sosoText
import tv.own.owntv.soso.ui.u

/** "Français puis Arabe". */
@Composable
fun orderName(order: List<String>): String {
    val names = order.mapNotNull { languageName(it) }
    return if (names.size < 2) names.firstOrNull().orEmpty() else stringResource(R.string.soso_subtitles_then, names[0], names[1].let { if (Locale.getDefault().language == "fr") it.lowercase() else it })
}

/** The key that SubDL gives for free. It is checked before it is kept. */
@Composable
fun SubtitlesScreen(profileName: String, onPhone: () -> Unit, onBack: () -> Unit, soso: SosoSettings = koinInject(), subtitles: EpisodeSubtitles = koinInject()) {
    val place = remember { FormPlace() }
    val scope = rememberCoroutineScope()
    val key by soso.subtitleKey.collectAsStateWithLifecycle()
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<Int?>(null) }

    fun check() {
        val asked = typed.trim().ifEmpty { key }
        if (busy || asked.isEmpty()) return
        busy = true
        said = R.string.soso_subtitles_checking
        scope.launch {
            said = try {
                if (subtitles.accepts(asked)) { soso.setSubtitleKey(asked); typed = ""; R.string.soso_subtitles_key_good } else R.string.soso_subtitles_key_bad
            } catch (_: IOException) {
                R.string.soso_subtitles_unreachable
            }
            busy = false
        }
    }
    FormScreen(
        stringResource(R.string.soso_home_settings) + "  ›  " + stringResource(R.string.soso_settings_online), profileName,
        lines = buildList {
            add(FormLine.Field(stringResource(R.string.soso_subtitles_key), { typed }, empty = stringResource(if (key.isEmpty()) R.string.soso_subtitles_key_example else R.string.soso_subtitles_key_kept)) { typed = it.trim() })
            add(FormLine.Action(stringResource(R.string.soso_subtitles_key_check), SosoIcon.UPDATE) { check() })
            add(FormLine.Action(stringResource(R.string.soso_phone_title), SosoIcon.PHONE, "›", onPhone))
            if (key.isNotEmpty()) add(FormLine.Action(stringResource(R.string.soso_subtitles_key_remove), SosoIcon.HIDDEN) { soso.setSubtitleKey(""); said = null })
        },
        place, onBack,
    ) {
        Text(stringResource(R.string.soso_settings_online_title), color = Color.White, style = sosoText(2.5, 600, 1.2))
        Text(stringResource(R.string.soso_subtitles_key_how), Modifier.padding(top = u(1)), color = SosoColors.Soft, style = sosoText(1.6, 300, 1.5))
        said?.let { Text(stringResource(it), Modifier.padding(top = u(2.2)), color = SosoColors.Gold, style = sosoText(1.8, 600, 1.4)) }
    }
}
