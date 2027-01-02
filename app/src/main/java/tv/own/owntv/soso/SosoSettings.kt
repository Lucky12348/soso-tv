package tv.own.owntv.soso

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tv.own.owntv.BuildConfig
import tv.own.owntv.soso.sort.Country
import tv.own.owntv.soso.sort.Genre
import tv.own.owntv.soso.sort.Origin
import tv.own.owntv.soso.sort.Pin
import tv.own.owntv.soso.sort.Shelf
import tv.own.owntv.soso.sort.TopQuality

/** What soso tv adds to the settings of the core library. */
class SosoSettings(context: Context) {

    private val prefs = context.getSharedPreferences("soso_tv", Context.MODE_PRIVATE)

    private val _merge = MutableStateFlow(prefs.getBoolean("merge", true))

    /** One line for each channel, whatever its number of versions. */
    val merge: StateFlow<Boolean> = _merge.asStateFlow()

    private val _shelves = MutableStateFlow(
        prefs.getStringSet("shelves", null)?.let { saved -> Shelf.entries.filter { it.name in saved }.toSet() } ?: Shelf.Usual,
    )

    /** The categories on the first page of Direct. */
    val shelves: StateFlow<Set<Shelf>> = _shelves.asStateFlow()

    private val _pins = MutableStateFlow(
        prefs.getString("pins", null)?.let(Pin::read)
            // Countries that were on the fixed list until 0.2.0.
            ?: prefs.getStringSet("shelves", null).orEmpty().mapNotNull { name -> Country.entries.firstOrNull { it.name == name && Shelf.entries.none { s -> s.name == name } } }.sorted().map { Pin.Land(it) },
    )

    /** The countries and categories added by hand to the first page of Direct, in the order they were added. */
    val pins: StateFlow<List<Pin>> = _pins.asStateFlow()

    private fun keep(pins: List<Pin>) {
        prefs.edit { putString("pins", Pin.write(pins)) }
        _pins.value = pins
    }

    /** Shows or hides [pin], which stays within reach in the settings. */
    fun turn(pin: Pin) = keep(_pins.value.map { if (it.same(pin)) it.turned(!it.on) else it })

    /** Adds [pin], or takes it away for good. */
    fun togglePin(pin: Pin) = keep(if (_pins.value.any { it.same(pin) && it.on }) _pins.value.filterNot { it.same(pin) } else _pins.value.filterNot { it.same(pin) } + pin.turned(true))

    val films = VodChoices("films")
    val series = VodChoices("series")

    /** What is chosen for the films, or for the series. */
    inner class VodChoices internal constructor(private val side: String) {
        private val _origin = MutableStateFlow(Origin.of(prefs.getString("$side.origin", null)))

        /** Null until someone chooses. */
        val origin: StateFlow<Origin?> = _origin.asStateFlow()

        fun choose(origin: Origin) {
            prefs.edit { putString("$side.origin", origin.id) }
            _origin.value = origin
        }

        private val _without = MutableStateFlow(prefs.getStringSet("$side.without", null).orEmpty().mapNotNull { name -> Genre.entries.firstOrNull { it.name == name } }.toSet())

        /** The genres that have no row on the page. */
        val without: StateFlow<Set<Genre>> = _without.asStateFlow()

        fun toggle(genre: Genre) {
            val now = if (genre in _without.value) _without.value - genre else _without.value + genre
            prefs.edit { putStringSet("$side.without", now.map { it.name }.toSet()) }
            _without.value = now
        }

        private val _byName = MutableStateFlow(prefs.getBoolean("$side.by_name", false))

        /** Whole lists from A to Z, and not the newest first. */
        val byName: StateFlow<Boolean> = _byName.asStateFlow()

        fun toggleOrder() {
            val now = !_byName.value
            prefs.edit { putBoolean("$side.by_name", now) }
            _byName.value = now
        }
    }

    /** True the first time only: the sound of the preview is then turned on. */
    fun firstSound(): Boolean = !prefs.getBoolean("preview_sound", false).also { if (!it) prefs.edit { putBoolean("preview_sound", true) } }

    /** True the first time only for each profile: the usual competitions are then chosen for it. */
    fun firstMatches(profile: Long): Boolean = !prefs.getBoolean("matches.$profile", false).also { if (!it) prefs.edit { putBoolean("matches.$profile", true) } }

    private val _quality = MutableStateFlow(TopQuality.entries.firstOrNull { it.name == prefs.getString("quality", null) } ?: TopQuality.AUTO)

    /** The best quality chosen without being asked. */
    val quality: StateFlow<TopQuality> = _quality.asStateFlow()

    private val _sharp = MutableStateFlow(prefs.getBoolean("sharp", false))

    /** Makes the edges of the picture clearer. */
    val sharp: StateFlow<Boolean> = _sharp.asStateFlow()

    fun toggleSharp() {
        val now = !_sharp.value
        prefs.edit { putBoolean("sharp", now) }
        _sharp.value = now
    }

    private val _autoUpdate = MutableStateFlow(prefs.getBoolean("auto_update", true))

    /** Newer versions are put in place without asking. */
    val autoUpdate: StateFlow<Boolean> = _autoUpdate.asStateFlow()

    fun toggleAutoUpdate() {
        val now = !_autoUpdate.value
        prefs.edit { putBoolean("auto_update", now) }
        _autoUpdate.value = now
    }

    private val _warnsEnd = MutableStateFlow(prefs.getBoolean("warns_end", true))

    /** Says on the home page that the account of the source is about to end. */
    val warnsEnd: StateFlow<Boolean> = _warnsEnd.asStateFlow()

    fun toggleWarnsEnd() {
        val now = !_warnsEnd.value
        prefs.edit { putBoolean("warns_end", now) }
        _warnsEnd.value = now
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

    private val subtitlePrefs = context.getSharedPreferences("soso_tv_subtitles", Context.MODE_PRIVATE)
    private val _subtitles = MutableStateFlow(subtitlePrefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap())

    /** The languages wanted, by profile, and what was chosen by hand for a series. */
    val subtitles: StateFlow<Map<String, String>> = _subtitles.asStateFlow()

    /** [choice] null goes back to the usual one. */
    fun setSubtitles(name: String, choice: String?) {
        subtitlePrefs.edit { if (choice == null) remove(name) else putString(name, choice) }
        _subtitles.value = if (choice == null) _subtitles.value - name else _subtitles.value + (name to choice)
    }

    private val _together = MutableStateFlow(Together.read(prefs.getString("together", null)))

    /** The listings that were said by hand to be one series. */
    val together: StateFlow<Together> = _together.asStateFlow()

    fun setTogether(now: Together) {
        prefs.edit { putString("together", now.write()) }
        _together.value = now
    }

    private val _subtitleKey = MutableStateFlow(prefs.getString("subdl_key", null).orEmpty())

    /** What SubDL knows its user by. Empty until one is typed. */
    val subtitleKey: StateFlow<String> = _subtitleKey.asStateFlow()

    fun setSubtitleKey(key: String) {
        prefs.edit { putString("subdl_key", key) }
        _subtitleKey.value = key
    }

    /** A made-up SubDL, for the tests on a simulated television. */
    val subtitleHost: String? = if (BuildConfig.DEBUG) prefs.getString("subdl_host", null) else null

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
