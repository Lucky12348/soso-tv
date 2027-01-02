package tv.own.owntv

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import androidx.core.content.edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.core.i18n.AppLocale
import kotlin.system.exitProcess

/** The language of the pages: that of the television when they are written in it, English otherwise, or the one chosen in the settings. */
enum class AppLanguage(val tag: String?) {
    TELEVISION(null), FRENCH("fr"), ENGLISH("en-US");

    companion object {
        private const val KEY = "language"

        // Read before the app is up: nothing else is there yet.
        private fun prefs(context: Context) = context.getSharedPreferences("soso_tv", Context.MODE_PRIVATE)

        fun chosen(context: Context): AppLanguage = entries.firstOrNull { it.name == prefs(context).getString(KEY, null) } ?: TELEVISION

        fun tag(context: Context): String = chosen(context).tag ?: ofTelevision(Resources.getSystem().configuration.locales.get(0)?.language)

        internal fun ofTelevision(language: String?): String = if (language == "fr") "fr" else "en-US"

        /** Opens the app again in [language]: some words are kept from the start. */
        fun choose(context: Context, language: AppLanguage) {
            val before = tag(context)
            prefs(context).edit(commit = true) { putString(KEY, language.name) }
            if (tag(context) == before) return
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: context.packageManager.getLeanbackLaunchIntentForPackage(context.packageName) ?: return
            context.startActivity(Intent.makeRestartActivityTask(open.component))
            exitProcess(0)
        }
    }
}

/**
 * [content] in the language of the app, whatever that of the television: a page would otherwise follow the
 * television for its texts, and for its direction when that one is written from right to left.
 */
@Composable
fun InAppLanguage(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val inLanguage = remember(context, configuration) { AppLocale.wrapForCompose(context, AppLanguage.tag(context)) }
    CompositionLocalProvider(
        LocalContext provides inLanguage,
        LocalResources provides inLanguage.resources,
        LocalConfiguration provides inLanguage.resources.configuration,
        LocalLayoutDirection provides LayoutDirection.Ltr,
        content = content,
    )
}
