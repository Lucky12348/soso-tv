package tv.own.owntv

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import androidx.core.content.edit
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
