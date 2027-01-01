package tv.own.owntv.soso.sort

import org.junit.Assert.assertEquals
import org.junit.Test

class FinderTest {

    private val finder = Finder(listOf("Canal+ Sport", "France 2", "Élite Cinéma", "beIN 1", "القناة الأولى", "TF1")) { it }

    @Test
    fun `accents, case and order do not matter`() {
        assertEquals(listOf("Élite Cinéma"), finder.find("cinema eli"))
        assertEquals(listOf("France 2"), finder.find("france2"))
        assertEquals(listOf("TF1"), finder.find("tf 1"))
        assertEquals(listOf("beIN 1"), finder.find("bein"))
    }

    @Test
    fun `arabic letters typed one for the other are the same`() {
        assertEquals(listOf("القناة الأولى"), finder.find("قناه الاولي"))
    }

    @Test
    fun `nothing asked, nothing found`() {
        assertEquals(emptyList<String>(), finder.find("  "))
        assertEquals(emptyList<String>(), finder.find("zzz"))
    }

    private fun globs(pattern: String, name: String) =
        Regex(pattern.replace("*", ".*")).matches(name.lowercase())

    @Test
    fun `what the database gives holds what is looked for`() {
        listOf("cinema eli" to "Élite Cinéma", "قناه الاولي" to "القناة الأولى", "ELEVE" to "Les Élèves").forEach { (query, name) ->
            assertEquals(query, true, Finder.patterns(query).all { globs(it, name) })
        }
        assertEquals(true, globs(Finder.joinedPattern("spiderman"), "spiderman"))
        assertEquals(emptyList<String>(), Finder.patterns("* ? ["))
    }
}
