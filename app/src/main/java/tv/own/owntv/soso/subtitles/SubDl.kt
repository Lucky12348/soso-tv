package tv.own.owntv.soso.subtitles

import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import tv.own.owntv.soso.SosoSettings
import tv.own.owntv.soso.sort.titleKey

/** A file of subtitles that can be had. [packed] when it comes with others in a zip. */
data class OnlineFile(val id: String, val language: String, val url: String, val packed: Boolean, val ending: String = "srt")

/** An episode, as it is asked for. [names] are those of its series, [imdb] its number there, [year] when it began. */
data class Wanted(val names: List<String>, val imdb: String?, val season: Int, val episode: Int, val languages: List<String>, val year: Int? = null)

/** The key is refused, or has been used too much today. */
class KeyRefused : IOException("key refused")

/** Free subtitles from SubDL, with the key of the one who watches. The series and the number of the episode are all that is sent. */
class SubDl(private val client: OkHttpClient, private val soso: SosoSettings) {

    /** What there is, the languages in the order they are wanted in. Empty when there is nothing. */
    suspend fun find(wanted: Wanted): List<OnlineFile> = withContext(Dispatchers.IO) {
        val byNumber = wanted.imdb?.let { SubDlAnswers.files(ask(wanted, "imdb_id" to it), wanted) }.orEmpty()
        byNumber.ifEmpty {
            val known = wanted.names.map { it.titleKey() }.toSet()
            wanted.names.take(2).firstNotNullOfOrNull { name ->
                val answer = ask(wanted, "film_name" to name)
                // The subtitles are those of the first title: another one may be the right one.
                val (first, id) = SubDlAnswers.title(answer, known, wanted.year) ?: return@firstNotNullOfOrNull null
                SubDlAnswers.files(if (first) answer else ask(wanted, "sd_id" to id), wanted).ifEmpty { null }
            }.orEmpty()
        }
    }

    /** The subtitles themselves, with the ending of their file. Null when the zip does not hold the episode. */
    suspend fun read(file: OnlineFile, season: Int, episode: Int): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
        val bytes = client.newCall(request((soso.subtitleHost ?: FILES).toHttpUrl().resolve(file.url) ?: throw IOException("no address"))).execute().use { answer ->
            if (!answer.isSuccessful) throw IOException("HTTP ${answer.code}")
            answer.body.byteStream().readLimited()
        }
        // Said to be a zip or not, its first letters tell.
        if (bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) unpack(bytes, season, episode)
        else file.ending to bytes
    }

    /** Whether [key] is accepted. Throws when SubDL cannot be reached. */
    suspend fun accepts(key: String): Boolean = withContext(Dispatchers.IO) {
        try { get(key, "imdb_id" to "tt0944947", "type" to "tv", "languages" to "FR", "subs_per_page" to "1"); true } catch (_: KeyRefused) { false }
    }

    private fun ask(wanted: Wanted, by: Pair<String, String>) = get(
        soso.subtitleKey.value, by, "type" to "tv", "season_number" to "${wanted.season}", "episode_number" to "${wanted.episode}",
        "languages" to wanted.languages.joinToString(",") { it.uppercase() }, "subs_per_page" to "30", "unpack" to "1",
    )

    private fun get(key: String, vararg asked: Pair<String, String>): JSONObject {
        val url = ((soso.subtitleHost ?: API) + "api/v1/subtitles").toHttpUrl().newBuilder().addQueryParameter("api_key", key).apply { asked.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        client.newCall(request(url)).execute().use { answer ->
            if (answer.code in listOf(401, 403, 429)) throw KeyRefused()
            val body = String(answer.body.byteStream().readLimited())
            val said = try { JSONObject(body) } catch (_: JSONException) { throw IOException("HTTP ${answer.code}") }
            if (SubDlAnswers.refused(said)) throw KeyRefused()
            return said
        }
    }

    private fun request(url: okhttp3.HttpUrl) = Request.Builder().url(url).header("User-Agent", "soso-tv").build()

    private companion object {
        const val API = "https://api.subdl.com/"
        const val FILES = "https://dl.subdl.com/"
    }
}

private const val MOST_BYTES = 8 * 1024 * 1024

private fun java.io.InputStream.readLimited(): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val part = ByteArray(16_384)
    while (true) {
        val n = read(part)
        if (n < 0) return out.toByteArray()
        out.write(part, 0, n)
        if (out.size() > MOST_BYTES) throw IOException("too large")
    }
}

private val ENDINGS = listOf("srt", "ass", "ssa", "vtt")

internal fun endingOf(name: String): String? = name.substringAfterLast('.', "").lowercase().takeIf { it in ENDINGS }

private val NUMBERS = listOf(Regex("""(?i)s(\d{1,2})[ ._-]*e(\d{1,4})"""), Regex("""(?i)\b(\d{1,2})x(\d{1,4})\b"""))
private val ALONE = Regex("""(?i)(?:\be|ep|episode|bölüm)[ ._-]*(\d{1,4})""")

/** Whether the file called [name] is of that episode. Null when its name does not say. */
internal fun tells(name: String, season: Int, episode: Int): Boolean? {
    NUMBERS.firstNotNullOfOrNull { it.find(name) }?.let { return it.groupValues[1].toInt() == season && it.groupValues[2].toInt() == episode }
    return ALONE.find(name)?.let { it.groupValues[1].toInt() == episode }
}

/** The file of the episode, or the only one there is when its name says nothing. */
internal fun unpack(zip: ByteArray, season: Int, episode: Int): Pair<String, ByteArray>? {
    val unsaid = ArrayList<Pair<String, ByteArray>>()
    ZipInputStream(ByteArrayInputStream(zip)).use { files ->
        while (true) {
            val entry = files.nextEntry ?: break
            val name = entry.name.substringAfterLast('/')
            val ending = endingOf(name) ?: continue
            when (tells(name, season, episode)) {
                true -> return ending to files.readLimited()
                null -> if (unsaid.size < 2) unsaid += ending to files.readLimited()
                false -> Unit
            }
        }
    }
    return unsaid.singleOrNull()
}

/** Reads the answers of SubDL. */
internal object SubDlAnswers {
    fun refused(answer: JSONObject): Boolean = !answer.optBoolean("status") && answer.optString("error").let { "key" in it.lowercase() || "limit" in it.lowercase() }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    /**
     * The title called by one of the [names], and whether it is the first. SubDL finds a series by any of its names
     * but answers with the English one, "Far Away" for Uzak Şehir: the year then says whether it is the right one.
     */
    fun title(answer: JSONObject, names: Set<String>, year: Int?): Pair<Boolean, String>? {
        val all = answer.optJSONArray("results").objects()
        val called = all.indexOfFirst { it.optString("name").titleKey() in names || it.optString("original_name").titleKey() in names }
        val at = if (called >= 0) called else all.indexOfFirst { one ->
            val began = one.optInt("year").takeIf { it > 0 }
            if (year == null || began == null) all.size == 1 else year - began in -1..1
        }
        return all.getOrNull(at)?.let { (at == 0) to it.optString("sd_id") }?.takeIf { it.first || it.second.isNotEmpty() }
    }

    fun files(answer: JSONObject, wanted: Wanted): List<OnlineFile> {
        class Found(val file: OnlineFile, val deaf: Boolean)
        val all = answer.optJSONArray("subtitles").objects().flatMap { one ->
            val language = languageOf(one) ?: return@flatMap emptyList()
            val deaf = one.optBoolean("hi")
            val loose = one.optJSONArray("unpack_files").objects().filter { file ->
                val season = file.optInt("season")
                (season == 0 || season == wanted.season) && file.optInt("episode") == wanted.episode && (file.optString("format").lowercase() in ENDINGS || endingOf(file.optString("name")) != null)
            }.mapNotNull { file -> address(file)?.let { Found(OnlineFile(idOf(it), languageOf(file) ?: language, it, packed = false, ending = file.optString("format").lowercase().takeIf { f -> f in ENDINGS } ?: endingOf(file.optString("name")) ?: "srt"), deaf || file.optBoolean("hi")) } }
            loose.ifEmpty {
                val season = one.optInt("season")
                val first = one.optInt("episode_from").takeIf { it > 0 } ?: one.optInt("episode")
                val last = one.optInt("episode_end").takeIf { it > 0 } ?: first
                val fits = (season == 0 || season == wanted.season) && (first == 0 && one.optBoolean("full_season") || wanted.episode in first..last)
                // Its files are known, and none of them is the episode.
                if (!fits || one.optJSONArray("unpack_files").objects().isNotEmpty()) emptyList()
                else listOfNotNull(address(one)?.let { Found(OnlineFile(idOf(it), language, it, packed = true), deaf) })
            }
        }
        return all.filter { it.file.language in wanted.languages }.distinctBy { it.file.url }
            .sortedWith(compareBy({ wanted.languages.indexOf(it.file.language) }, { it.deaf }, { it.file.packed })).map { it.file }
    }

    private fun address(from: JSONObject): String? = if (from.isNull("url")) null else from.optString("url").ifBlank { null }

    private fun idOf(url: String) = Integer.toHexString(url.hashCode())

    private fun languageOf(from: JSONObject): String? = listOf("language", "lang").firstNotNullOfOrNull { twoLetters(if (from.isNull(it)) null else from.optString(it)) }
}

/** "fr" for "fre", "fra", "FR", "fr-FR" or "French". Null for what is not known. */
fun twoLetters(code: String?): String? {
    val said = code?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_')?.ifEmpty { null } ?: return null
    return when (said) {
        "fre", "fra", "french" -> "fr"
        "ara", "arabic" -> "ar"
        "eng", "english" -> "en"
        "tur", "turkish" -> "tr"
        else -> said.takeIf { it.length == 2 }
    }
}
