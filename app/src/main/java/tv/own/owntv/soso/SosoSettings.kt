package tv.own.owntv.soso

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality

/** What soso tv adds to the settings of the core library. */
class SosoSettings(context: Context) {

    private val prefs = context.getSharedPreferences("soso_tv", Context.MODE_PRIVATE)

    private val _languages = MutableStateFlow(prefs.getStringSet("languages", null)?.toSet() ?: setOf("fr", "ar"))

    /** ISO 639-1 codes: channels in any other language stay out of sight. */
    val languages: StateFlow<Set<String>> = _languages.asStateFlow()

    private val _merge = MutableStateFlow(prefs.getBoolean("merge", true))

    /** One line for each channel, whatever its number of versions. */
    val merge: StateFlow<Boolean> = _merge.asStateFlow()

    private val _shelves = MutableStateFlow(
        prefs.getStringSet("shelves", null)?.let { saved -> Shelf.entries.filter { it.name in saved }.toSet() } ?: Shelf.Usual,
    )

    /** The categories on the first page of Direct. */
    val shelves: StateFlow<Set<Shelf>> = _shelves.asStateFlow()

    private val _quality = MutableStateFlow(TopQuality.entries.firstOrNull { it.name == prefs.getString("quality", null) } ?: TopQuality.AUTO)

    /** The best quality chosen without being asked. */
    val quality: StateFlow<TopQuality> = _quality.asStateFlow()

    /** The last language stays: with none, nothing would be left to watch. */
    fun toggleLanguage(code: String) {
        val now = if (code in _languages.value) _languages.value - code else _languages.value + code
        if (now.isEmpty()) return
        prefs.edit { putStringSet("languages", now) }
        _languages.value = now
    }

    fun toggleMerge() {
        val now = !_merge.value
        prefs.edit { putBoolean("merge", now) }
        _merge.value = now
    }

    fun toggleShelf(shelf: Shelf) {
        val now = if (shelf in _shelves.value) _shelves.value - shelf else _shelves.value + shelf
        prefs.edit { putStringSet("shelves", now.map { it.name }.toSet()) }
        _shelves.value = now
    }

    fun nextQuality() = setQuality(TopQuality.entries[(_quality.value.ordinal + 1) % TopQuality.entries.size])

    fun setQuality(now: TopQuality) {
        prefs.edit { putString("quality", now.name) }
        _quality.value = now
    }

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
