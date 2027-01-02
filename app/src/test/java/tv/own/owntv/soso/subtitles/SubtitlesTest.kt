package tv.own.owntv.soso.subtitles

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.soso.sort.titleKey

class SubtitlesTest {
    private val wanted = Wanted(listOf("La Route du Sel"), null, 1, 3, listOf("fr", "ar"))

    @Test
    fun `french comes first, then arabic, and only the episode asked for`() {
        val answer = JSONObject(
            """{"status":true,"subtitles":[
            {"language":"AR","url":"/subtitle/a.zip","season":1,"episode":3,"unpack_files":[{"url":"/subtitle/1/2","name":"x.srt","season":1,"episode":3},{"url":"/subtitle/1/3","name":"y.srt","season":1,"episode":4}]},
            {"language":"EN","url":"/subtitle/e.zip","season":1,"episode":3},
            {"lang":"french","url":"/subtitle/deaf.zip","season":1,"episode":3,"hi":true},
            {"lang":"french","url":"/subtitle/f.zip","season":1,"episode":3},
            {"language":"FR","url":"/subtitle/other.zip","season":2,"episode":3},
            {"language":"FR","url":"/subtitle/all.zip","season":1,"episode":0,"full_season":true}]}""",
        )
        assertEquals(listOf("/subtitle/f.zip", "/subtitle/all.zip", "/subtitle/deaf.zip", "/subtitle/1/2"), SubDlAnswers.files(answer, wanted).map { it.url })
        assertEquals(listOf(true, true, true, false), SubDlAnswers.files(answer, wanted).map { it.packed })
    }

    @Test
    fun `a title that is not the one asked for is left alone`() {
        val answer = JSONObject("""{"status":true,"results":[{"sd_id":"sd1","name":"Autre chose"},{"sd_id":"sd2","name":"La route du sel"}]}""")
        assertEquals(false to "sd2", SubDlAnswers.title(answer, setOf("La Route du Sel".titleKey()), null))
        assertNull(SubDlAnswers.title(answer, setOf("l'orbite"), null))
    }

    @Test
    fun `the english name of the same year is the one asked for`() {
        val answer = JSONObject("""{"status":true,"results":[{"sd_id":12678921,"name":"Far Away","year":2024}]}""")
        val names = setOf("Uzak Şehir".titleKey())
        assertEquals(true to "12678921", SubDlAnswers.title(answer, names, 2024))
        assertEquals(true to "12678921", SubDlAnswers.title(answer, names, null))
        assertNull(SubDlAnswers.title(answer, names, 2011))
    }

    @Test
    fun `a real answer is read`() {
        val answer = JSONObject(
            """{"status":true,"subtitles":[{"lang":"Arabic","url":"/subtitle/3826487-8752339.zip?api_key=k","season":1,"episode":1,"language":"AR","hi":false,"episode_from":1,"episode_end":28,"full_season":false,
            "unpack_files":[{"file_n_id":"HX","name":"Uzak.ehir.-.1.BLM.ar.srt","season":1,"episode":1,"language":"AR","hi":false,"format":"srt","url":"/subtitle/b3/HX?api_key=k"}]}]}""",
        )
        assertEquals(listOf("/subtitle/b3/HX?api_key=k"), SubDlAnswers.files(answer, wanted.copy(episode = 1)).map { it.url })
        assertEquals(emptyList<OnlineFile>(), SubDlAnswers.files(answer, wanted.copy(episode = 2)))
    }

    @Test
    fun `a refused key is not an empty answer`() {
        assertTrue(SubDlAnswers.refused(JSONObject("""{"status":false,"error":"invalid api_key"}""")))
        assertFalse(SubDlAnswers.refused(JSONObject("""{"status":false,"error":"can't find movie or tv"}""")))
    }

    @Test
    fun `the episode is found in a zip by its name, or when it is alone`() {
        fun zip(vararg names: String) = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { z -> names.forEach { z.putNextEntry(ZipEntry(it)); z.write(it.toByteArray()) } } }.toByteArray()
        assertEquals("b/Show.S01E03.srt", unpack(zip("b/Show.S01E13.srt", "b/Show.S01E03.srt", "note.txt"), 1, 3)?.let { String(it.second) })
        assertEquals("ass", unpack(zip("Show 1x03.ass"), 1, 3)?.first)
        assertEquals("quelconque.srt", unpack(zip("quelconque.srt"), 1, 3)?.let { String(it.second) })
        assertNull(unpack(zip("a.srt", "b.srt"), 1, 3))
        assertNull(unpack(zip("Show.S02E03.srt"), 1, 3))
    }

    @Test
    fun `nothing is looked for below a language that is already there`() {
        val order = listOf("fr", "ar")
        assertEquals(order, wantedOf(order, null, setOf("tr")))
        assertEquals(listOf("fr"), wantedOf(order, null, setOf("ar")))
        assertEquals(emptyList<String>(), wantedOf(order, null, setOf("fr")))
        assertEquals(listOf("ar"), wantedOf(order, "ar", setOf("fr")))
        assertEquals(emptyList<String>(), wantedOf(order, EpisodeSubtitles.NONE, setOf("tr")))
    }

    @Test
    fun `french then arabic until someone chooses`() {
        assertEquals(listOf("fr", "ar"), orderOf(null, "", "fr"))
        assertEquals(listOf("en"), orderOf(null, "", "en"))
        assertEquals(listOf("ar"), orderOf(null, "ar", "fr"))
        assertEquals(emptyList<String>(), orderOf("", "ar", "fr"))
    }
}
