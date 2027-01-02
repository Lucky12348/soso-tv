package tv.own.owntv.soso.subtitles

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONException
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.subtitles.NoCurrentItemException
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.player.PlaybackEngine
import tv.own.owntv.player.TrackOption
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.sort.titleKey
import tv.own.owntv.soso.vod.BroadcastDates

/** An episode of the series called [title]. [languages] are those of its sound, or of the subtitles in its picture when [subtitled]. */
data class SpokenEpisode(val title: String, val season: Int, val episode: Int, val languages: Set<String>, val subtitled: Boolean, val year: Int? = null, val dubbed: Boolean = false) {
    /** Dubbed in Arabic, a series is cut in shorter episodes, and has five times as many: the subtitles of the original do not fit. */
    val cutAnew: Boolean get() = dubbed && "ar" in languages
}

/** How the search for subtitles went. */
sealed interface SubtitleSearch {
    data object Nothing : SubtitleSearch

    /** The picture has not begun. */
    data object Waiting : SubtitleSearch

    /** The sound is in a language that is wanted. */
    data object Heard : SubtitleSearch
    data object CutAnew : SubtitleSearch
    data object Looking : SubtitleSearch

    /** [at] of the [of] files there are in that language. */
    data class Found(val language: String, val at: Int, val of: Int) : SubtitleSearch
    data class NotFound(val languages: List<String>) : SubtitleSearch

    /** No key yet: nothing can be looked for. */
    data object NoKey : SubtitleSearch
    data object Refused : SubtitleSearch
    data object Unreachable : SubtitleSearch
}

/** The subtitles of the series, chosen without being asked: those of the episode, or else those found online. */
class EpisodeSubtitles(
    private val context: Context,
    private val soso: SosoSettings,
    private val settings: SettingsRepository,
    private val controller: SubtitleController,
    private val online: SubDl,
    private val broadcasts: BroadcastDates,
) {
    private val _playing = MutableStateFlow<SpokenEpisode?>(null)

    /** The episode that plays. Null for a film. */
    val playing: StateFlow<SpokenEpisode?> = _playing.asStateFlow()

    private val _search = MutableStateFlow<SubtitleSearch>(SubtitleSearch.Nothing)
    val search: StateFlow<SubtitleSearch> = _search.asStateFlow()

    private var files: List<OnlineFile> = emptyList()
    private val answers = HashMap<Wanted, List<OnlineFile>>()

    fun plays(episode: SpokenEpisode?) { _playing.value = episode }

    /** The languages wanted, the first one first. Empty to leave it to the source. */
    val order: Flow<List<String>> = combine(soso.subtitles, settings.activeProfileId, settings.preferredSubLang) { all, profile, core -> orderOf(all["profile.$profile"], core, Locale.getDefault().language) }

    /** The languages to look for in an episode, once what its series was given by hand is known. */
    suspend fun wantedFor(episode: SpokenEpisode): List<String> = wantedOf(order.first(), soso.subtitles.value[keyOf(episode.title)], episode.languages)

    /** What is online for [episode], without anything being played. Throws as the network does. */
    suspend fun look(episode: SpokenEpisode, languages: List<String>): List<OnlineFile> {
        // The listings gathered by hand give their names too, and one of them may be known where this one is not.
        val titles = listOf(episode.title) + soso.together.value.titlesOf(episode.title)
        val known = titles.map { broadcasts.knownAs(it) }
        val facts = known.firstOrNull { it.imdb != null } ?: known.first()
        val wanted = Wanted((facts.names + titles).distinctBy { it.titleKey() }, facts.imdb, episode.season, episode.episode, languages, facts.year ?: episode.year)
        answers[wanted]?.let { return it }
        return online.find(wanted).also { answers[wanted] = it }
    }

    /** Chooses for each episode as it starts, as long as the player is on screen. */
    suspend fun follow(engine: PlaybackEngine) {
        _search.value = SubtitleSearch.Waiting
        combine(_playing, controller.current, engine.position.map { it > 0 }.distinctUntilChanged()) { episode, item, started ->
            // The two are told one after the other when an episode follows another.
            episode?.takeIf { started && isOn(it, item) }
            // Adding a file can send the time back to zero for a moment: it is still the same episode.
        }.filterNotNull().distinctUntilChanged().collectLatest { episode ->
            _search.value = SubtitleSearch.Nothing
            files = emptyList()
            // Those found the last time are put back by the player meanwhile.
            delay(SETTLE_MS)
            choose(engine, episode)
        }
    }

    private fun isOn(episode: SpokenEpisode, item: SubtitleController.Context?) = item != null && item.season == episode.season && item.episode == episode.episode

    private suspend fun choose(engine: PlaybackEngine, episode: SpokenEpisode) {
        val none = soso.subtitles.value[keyOf(episode.title)] == NONE
        if (none) { engine.disableSubtitles(); return }
        val wanted = wantedFor(episode)
        if (wanted.isEmpty()) { if (!episode.subtitled) _search.value = SubtitleSearch.Heard; return }
        val tracks = engine.texts()
        val inside = wanted.firstOrNull { language -> tracks.any { languageOf(it) == language } }
        // What is already there in the first language needs no search.
        if (inside == wanted.first()) { select(engine, inside); return }
        if (episode.cutAnew && inside == null) { _search.value = SubtitleSearch.CutAnew; return }
        if (soso.subtitleKey.value.isEmpty()) {
            if (inside != null) select(engine, inside) else _search.value = SubtitleSearch.NoKey
            return
        }
        _search.value = SubtitleSearch.Looking
        val found = asked { look(episode, if (inside == null) wanted else wanted.takeWhile { it != inside }) }
        val language = found?.firstOrNull()?.language
        when {
            language != null -> { files = found.filter { it.language == language }; take(engine, episode, 0) }
            inside != null -> { select(engine, inside); _search.value = SubtitleSearch.Nothing }
            found != null -> _search.value = SubtitleSearch.NotFound(wanted)
        }
    }

    /** Looks for [language] because it was asked for in the player. */
    suspend fun seek(engine: PlaybackEngine, language: String) {
        val episode = _playing.value ?: return
        if (soso.subtitleKey.value.isEmpty()) { _search.value = SubtitleSearch.NoKey; return }
        _search.value = SubtitleSearch.Looking
        val found = asked { look(episode, listOf(language)) } ?: return
        if (found.isEmpty()) { _search.value = SubtitleSearch.NotFound(listOf(language)); return }
        files = found
        take(engine, episode, 0)
    }

    /** The next file in the same language, when the first is out of step or wrong. */
    suspend fun another(engine: PlaybackEngine) {
        val now = _search.value as? SubtitleSearch.Found ?: return
        take(engine, _playing.value ?: return, now.at % files.size)
    }

    private suspend fun take(engine: PlaybackEngine, episode: SpokenEpisode, from: Int) {
        _search.value = SubtitleSearch.Looking
        for (i in from until files.size) {
            val file = files[i]
            val put = asked {
                val (ending, bytes) = online.read(file, episode.season, episode.episode) ?: return@asked false
                val copy = withContext(Dispatchers.IO) { File(context.cacheDir, "$MARK${file.language}-${file.id}.$ending").apply { writeBytes(bytes) } }
                if (!isOn(episode, controller.current.value)) throw NoCurrentItemException()
                try { controller.applyLocal(copy) } finally { copy.delete() }
                true
            } ?: return
            if (put) { _search.value = SubtitleSearch.Found(file.language, i + 1, files.size); return }
        }
        _search.value = SubtitleSearch.NotFound(files.map { it.language }.distinct())
    }

    private suspend fun <T> asked(ask: suspend () -> T): T? = try {
        ask()
    } catch (_: KeyRefused) {
        _search.value = SubtitleSearch.Refused; null
    } catch (e: IOException) {
        Log.i(TAG, "no subtitles: ${e.javaClass.simpleName}")
        _search.value = SubtitleSearch.Unreachable; null
    } catch (_: JSONException) {
        _search.value = SubtitleSearch.Unreachable; null
    } catch (_: NoCurrentItemException) {
        // The episode was left while its subtitles were on their way.
        _search.value = SubtitleSearch.Nothing; null
    }

    private fun select(engine: PlaybackEngine, language: String) {
        val track = engine.texts().filter { languageOf(it) == language }.let { all -> all.firstOrNull { it.selected } ?: all.firstOrNull { !it.image } ?: all.first() }
        if (!track.selected) engine.selectSubtitle(track.mpvId)
    }

    /** Said by hand in the player: no subtitles for this series any more, or the usual ones again. */
    fun refuse(none: Boolean) { _playing.value?.let { choose(it.title, NONE.takeIf { none }) } }

    /** [choice] is a language, [NONE], or null for the usual order. */
    fun choose(title: String, choice: String?) = soso.setSubtitles(keyOf(title), choice)

    fun chosenFor(title: String): Flow<String?> = soso.subtitles.map { it[keyOf(title)] }.distinctUntilChanged()

    suspend fun accepts(key: String): Boolean = online.accepts(key)

    companion object {
        const val NONE = "none"

        /** Those that can be asked for by hand. */
        val LANGUAGES = listOf("fr", "ar", "en")
        private const val TAG = "SosoSubtitles"
        private const val SETTLE_MS = 1_200L

        /** How the files found here are recognised among the others. */
        private const val MARK = "soso-"
        private val FOUND = Regex("""${MARK}([a-z]{2})-[0-9a-f]+""")

        fun keyOf(title: String) = "series." + title.titleKey()

        /** True for subtitles that were found online, and not in the episode. */
        fun isOnline(track: TrackOption) = FOUND.containsMatchIn(track.label)

        fun languageOf(track: TrackOption): String? = FOUND.find(track.label)?.groupValues?.get(1) ?: twoLetters(track.lang)
    }
}

/** The subtitles there really are: the engine adds a track for captions hidden in the picture, whether there are any or not. */
fun PlaybackEngine.texts(): List<TrackOption> = textTracks().filterNot { it.codec.orEmpty().contains("608") }

/** [chosen] is what the settings keep, [core] what an older version of the app kept. In French, French then Arabic until someone chooses. */
internal fun orderOf(chosen: String?, core: String, appLanguage: String): List<String> =
    (chosen ?: core.ifEmpty { if (appLanguage == "fr") "fr,ar" else "en" }).split(',').filter { it.isNotBlank() }

/** Nothing below a language that is already heard, or written in the picture. */
internal fun wantedOf(order: List<String>, chosen: String?, languages: Set<String>): List<String> = when (chosen) {
    EpisodeSubtitles.NONE -> emptyList()
    null -> order.takeWhile { it !in languages }
    else -> listOf(chosen)
}
