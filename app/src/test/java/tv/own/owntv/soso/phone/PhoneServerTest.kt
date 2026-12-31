package tv.own.owntv.soso.phone

import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneServerTest {

    private val done = mutableListOf<Pair<String, Map<String, String>>>()
    private var locked = false
    private val server = PhoneServer(
        code = "482916",
        page = { "page".toByteArray() },
        state = { "{}" },
        act = { what, fields -> done += what to fields; what != "nonsense" },
        onLocked = { locked = true },
    )
    private val port = server.start(0)

    @After
    fun stop() = server.stop()

    private fun ask(path: String, code: String? = null, body: String? = null): Int {
        val connection = URL("http://127.0.0.1:$port$path").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        code?.let { connection.setRequestProperty("X-Code", it) }
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        return connection.responseCode.also { connection.disconnect() }
    }

    @Test
    fun `nothing but the page without the code`() {
        assertEquals(200, ask("/"))
        assertEquals(401, ask("/state"))
        assertEquals(401, ask("/state?code=482916"))
        assertEquals(401, ask("/do/source", "000000", "user=a"))
        assertEquals(404, ask("/other", "482916"))
        assertTrue(done.isEmpty())
    }

    @Test
    fun `does what a phone with the code asks`() {
        assertEquals(200, ask("/state", "482916"))
        assertEquals(200, ask("/do/source", "482916", "user=a%26b&password=%C3%A9+%2B&name="))
        assertEquals(listOf("source" to mapOf("user" to "a&b", "password" to "é +", "name" to "")), done)
        assertEquals(400, ask("/do/nonsense", "482916", "a=b"))
        assertEquals(413, ask("/do/source", "482916", "a=" + "b".repeat(9_000)))
    }

    @Test
    fun `stops after too many wrong codes in a row`() {
        repeat(PhoneServer.MAX_WRONG - 1) { assertEquals(401, ask("/state", "1")) }
        assertEquals(200, ask("/state", "482916"))
        repeat(PhoneServer.MAX_WRONG - 1) { assertEquals(401, ask("/state", "1")) }
        assertEquals(423, ask("/state", "1"))
        val deadline = System.currentTimeMillis() + 2_000
        while (!locked && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(locked)
        assertTrue(runCatching { ask("/state", "482916") }.isFailure)
    }

    @Test
    fun `reads an address however it is typed`() {
        assertEquals("http://tv.example.com:8080", PhoneServer.serverOf(" tv.example.com:8080/ "))
        assertEquals("https://tv.example.com", PhoneServer.serverOf("https://tv.example.com/get.php?username=a&password=b&type=m3u"))
        assertNull(PhoneServer.serverOf("ftp://tv.example.com"))
        assertNull(PhoneServer.serverOf("pas une adresse"))
    }
}
