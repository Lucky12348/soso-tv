package tv.own.owntv.soso.vod

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import tv.own.owntv.soso.sort.titleKey

/** An episode as it was, or will be, first shown. [at] is null while only the day is known, both while none is. */
data class Airing(val season: Int, val number: Int, val day: LocalDate?, val at: Long?)

/** The names a series is known by, its number on IMDb and the year it began. Empty when it is not found. */
data class KnownAs(val names: List<String> = emptyList(), val imdb: String? = null, val year: Int? = null)

/** When a series is on, wherever it comes from. [names] are all the names it is known by. */
data class Broadcast(val names: List<String>, val ended: Boolean, val airings: List<Airing>)

/**
 * The dates of the episodes, from the free calendar of TVmaze (CC BY-SA): a source only says what it has.
 * The name of the series is all that is sent.
 */
class BroadcastDates(context: Context, private val client: OkHttpClient) {
    private val folder = File(context.cacheDir, "broadcast")
    private val one = Mutex()

    /** [titles] are tried in their order. Null when the series is not found, or not for sure. */
    suspend fun of(titles: List<String>, year: Int?, languages: Set<String>): Broadcast? = withContext(Dispatchers.IO) {
        one.withLock {
            val file = File(folder, MessageDigest.getInstance("SHA-1").digest("$titles/$year".toByteArray()).joinToString("") { "%02x".format(it) })
            val kept = runCatching { file.readText() }.getOrNull()
            val age = System.currentTimeMillis() - file.lastModified()
            if (kept != null && age in 0 until (if (kept.isEmpty()) NOT_FOUND_MS else FRESH_MS)) return@withLock read(kept)
            try {
                val found = find(titles, year, languages)
                folder.mkdirs()
                file.writeText(found.orEmpty())
                folder.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MOST_KEPT)?.forEach { it.delete() }
                found?.let(::read)
            } catch (e: IOException) {
                Log.i(TAG, "no dates: ${e.message}")
                kept?.let(::read)
            } catch (e: JSONException) {
                Log.w(TAG, "no dates: not what was expected")
                kept?.let(::read)
            }
        }
    }

    private val asked = HashMap<String, KnownAs>()

    /** All the names of the series called [name], in any language, or none when none is called that. */
    suspend fun otherNames(name: String): List<String> = knownAs(name, begun = true).names

    /** [begun] when the end of [name] may not be typed yet. */
    suspend fun knownAs(name: String, begun: Boolean = false): KnownAs = withContext(Dispatchers.IO) {
        val title = name.titleKey()
        val key = if (begun) "$title*" else title
        one.withLock {
            asked[key] ?: try {
                val answers = JSONArray(get("search/shows", "q" to name) ?: "[]")
                TvMaze.named(answers).take(MOST_TITLES).firstNotNullOfOrNull { (id, called) ->
                    val all = (listOf(called) + akas(id)).distinctBy { it.titleKey() }
                    val same = all.any { known -> known.titleKey().let { if (begun) it.startsWith(title) else it == title } }
                    if (same) KnownAs(all, TvMaze.imdb(answers, id), TvMaze.year(answers, id)) else null
                }.let { it ?: KnownAs() }.also { asked[key] = it }
            } catch (e: IOException) {
                Log.i(TAG, "no other names: ${e.message}")
                KnownAs()
            } catch (e: JSONException) {
                Log.w(TAG, "no other names: not what was expected")
                KnownAs()
            }
        }
    }

    private fun read(kept: String): Broadcast? = if (kept.isEmpty()) null else runCatching { TvMaze.broadcast(JSONObject(kept)) }.getOrNull()

    /** The series with its episodes and names, as TVmaze tells them. */
    private fun find(titles: List<String>, year: Int?, languages: Set<String>): String? {
        for (title in titles.take(MOST_TITLES)) {
            val answers = JSONArray(get("search/shows", "q" to title) ?: continue)
            val id = TvMaze.pick(answers, title, year, languages)
                ?: TvMaze.nearest(answers, year)?.takeIf { near -> akas(near).any { it.titleKey() == title.titleKey() } }
                ?: continue
            val show = JSONObject(get("shows/$id", "embed" to "episodes") ?: continue)
            return show.put(TvMaze.NAMES, JSONArray(akas(id))).toString()
        }
        return null
    }

    private fun akas(id: Long): List<String> = get("shows/$id/akas")?.let { TvMaze.names(JSONArray(it)) }.orEmpty()

    /** Null for what TVmaze does not have. */
    private fun get(path: String, vararg asked: Pair<String, String>): String? {
        val url = "$BASE$path".toHttpUrl().newBuilder().apply { asked.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        client.newCall(Request.Builder().url(url).header("User-Agent", "soso-tv").build()).execute().use { answer ->
            if (answer.code == 404) return null
            if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
            return answer.body.string()
        }
    }

    private companion object {
        const val TAG = "SosoDates"
        const val BASE = "https://api.tvmaze.com/"
        const val FRESH_MS = 12 * 3_600_000L
        const val NOT_FOUND_MS = 3 * 24 * 3_600_000L
        const val MOST_KEPT = 200
        const val MOST_TITLES = 3
    }
}

/** Reads the answers of TVmaze. */
internal object TvMaze {
    /** Added to what is kept of a series. */
    const val NAMES = "soso_names"

    private fun shows(answers: JSONArray) = (0 until answers.length()).mapNotNull { answers.optJSONObject(it)?.optJSONObject("show") }

    private fun yearOf(show: JSONObject) = text(show, "premiered")?.take(4)?.toIntOrNull()

    /** A dubbed series can come a year late. */
    private fun fits(show: JSONObject, year: Int?): Boolean = yearOf(show).let { it == null || year == null || year - it in -1..2 }

    /** The series called [title], of [year] when it is known. Of several, the one in the language of the title. */
    fun pick(answers: JSONArray, title: String, year: Int?, languages: Set<String>): Long? {
        val same = shows(answers).filter { text(it, "name").orEmpty().titleKey() == title.titleKey() && fits(it, year) }
        val spoken = same.filter { show -> LANGUAGES.any { (code, name) -> code in languages && name == text(show, "language") } }
        return (spoken.firstOrNull() ?: same.firstOrNull())?.optLong("id")?.takeIf { it > 0 }
    }

    /** The first answer: its other names then say whether it is the one. */
    fun nearest(answers: JSONArray, year: Int?): Long? = shows(answers).firstOrNull { fits(it, year) }?.optLong("id")?.takeIf { it > 0 }

    /** The series found, the closest first. */
    fun named(answers: JSONArray): List<Pair<Long, String>> = shows(answers).mapNotNull { show -> text(show, "name")?.let { show.optLong("id") to it } }

    fun year(answers: JSONArray, id: Long): Int? = shows(answers).firstOrNull { it.optLong("id") == id }?.let(::yearOf)

    fun imdb(answers: JSONArray, id: Long): String? = shows(answers).firstOrNull { it.optLong("id") == id }?.optJSONObject("externals")?.let { text(it, "imdb") }?.takeIf { it.startsWith("tt") }

    fun names(akas: JSONArray): List<String> = (0 until akas.length()).mapNotNull { i -> akas.optJSONObject(i)?.let { text(it, "name") } }.distinct()

    fun broadcast(show: JSONObject): Broadcast {
        val episodes = show.optJSONObject("_embedded")?.optJSONArray("episodes") ?: JSONArray()
        val others = show.optJSONArray(NAMES) ?: JSONArray()
        return Broadcast(
            names = (listOfNotNull(text(show, "name")) + (0 until others.length()).map { others.optString(it) }).distinct(),
            ended = text(show, "status") == "Ended",
            // Specials have no number.
            airings = (0 until episodes.length()).mapNotNull { episodes.optJSONObject(it) }.filter { it.optInt("season") > 0 && it.optInt("number") > 0 }.map { e ->
                Airing(
                    e.optInt("season"), e.optInt("number"),
                    text(e, "airdate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    text(e, "airstamp")?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() },
                )
            }.sortedWith(compareBy({ it.season }, { it.number })),
        )
    }

    private fun text(from: JSONObject, name: String): String? = if (from.isNull(name)) null else from.optString(name).ifBlank { null }

    private val LANGUAGES = mapOf(
        "tr" to "Turkish", "ar" to "Arabic", "fr" to "French", "en" to "English", "es" to "Spanish", "de" to "German", "it" to "Italian",
        "ko" to "Korean", "ja" to "Japanese", "zh" to "Chinese", "hi" to "Hindi", "pt" to "Portuguese", "ru" to "Russian", "pl" to "Polish", "sv" to "Swedish",
    )
}

/** What a source has of a series, beside what was shown and what is to come. */
data class Outlook(
    /** The last episode on the source. */
    val last: Pair<Int, Int>?,
    val aired: Airing?,
    val next: Airing?,
    val ended: Boolean,
    /** The source cuts the series in the same episodes: a dubbed version often has three for one. */
    val sameNumbers: Boolean,
    /** What the source does not have yet: what was shown, then the next few. Empty without [sameNumbers]. */
    val missing: List<Airing>,
    private val out: Set<Airing> = emptySet(),
) {
    fun isOut(airing: Airing) = airing in out

    val upToDate: Boolean get() = sameNumbers && last != null && aired != null && compare(last, aired) >= 0

    companion object {
        private const val SOON = 4

        private fun compare(a: Pair<Int, Int>, b: Airing) = compareValuesBy(a, b.season to b.number, { it.first }, { it.second })

        /** [onSource] are the seasons and numbers of the source's episodes. */
        fun of(onSource: Collection<Pair<Int, Int>>, dates: Broadcast?, now: Instant): Outlook {
            val lasts = onSource.filter { it.first > 0 }.groupBy({ it.first }, { it.second }).mapValues { it.value.max() }
            val last = lasts.maxByOrNull { it.key }?.toPair()
            val airings = dates?.airings.orEmpty()
            val known = airings.groupBy { it.season }.mapValues { (_, e) -> e.maxOf { it.number } }
            val same = last != null && known.isNotEmpty() && lasts.all { (season, number) -> number <= (known[season] ?: 0) }
            // Without an hour, a day has to be over.
            fun isOut(a: Airing) = a.at?.let { it <= now.toEpochMilli() } ?: a.day?.let { it < now.atZone(java.time.ZoneOffset.UTC).toLocalDate() } ?: false
            val (out, toCome) = airings.partition(::isOut)
            val missing = if (!same) emptyList() else airings.filter { compare(last!!, it) < 0 }
            return Outlook(
                last, out.lastOrNull(), toCome.firstOrNull { it.day != null }, dates?.ended == true, same,
                missing.filter(::isOut) + missing.filterNot(::isOut).take(SOON), out.toSet(),
            )
        }
    }
}
