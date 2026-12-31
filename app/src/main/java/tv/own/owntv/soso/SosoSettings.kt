package tv.own.owntv.soso

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What soso tv adds to the settings of the core library. */
class SosoSettings(context: Context) {

    private val prefs = context.getSharedPreferences("soso_tv", Context.MODE_PRIVATE)

    private val _languages = MutableStateFlow(prefs.getStringSet("languages", null)?.toSet() ?: setOf("fr", "ar"))

    /** ISO 639-1 codes: channels in any other language stay out of sight. */
    val languages: StateFlow<Set<String>> = _languages.asStateFlow()

    private val _merge = MutableStateFlow(prefs.getBoolean("merge", true))

    /** One line for each channel, whatever its number of versions. */
    val merge: StateFlow<Boolean> = _merge.asStateFlow()

    private val versionPrefs = context.getSharedPreferences("soso_tv_versions", Context.MODE_PRIVATE)
    private val _versions = MutableStateFlow(versionPrefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap())

    /** The version chosen by hand for a channel: group id to channel id. */
    val versions: StateFlow<Map<String, Long>> = _versions.asStateFlow()

    /** [channelId] null goes back to the automatic choice. */
    fun chooseVersion(groupId: String, channelId: Long?) {
        versionPrefs.edit { if (channelId == null) remove(groupId) else putLong(groupId, channelId) }
        _versions.value = if (channelId == null) _versions.value - groupId else _versions.value + (groupId to channelId)
    }
}
