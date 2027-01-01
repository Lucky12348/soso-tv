package tv.own.owntv.soso.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceConnectTest {

    @Test
    fun theAddressOfAListIsKeptWhole() {
        assertEquals("http://exemple.com/get.php?username=a&type=m3u", SourceConnect.fileOf(" exemple.com/get.php?username=a&type=m3u "))
        assertEquals("https://exemple.com/liste.m3u", SourceConnect.fileOf("https://exemple.com/liste.m3u"))
        assertNull(SourceConnect.fileOf("ma liste"))
        assertNull(SourceConnect.fileOf("ftp://exemple.com/liste.m3u"))
    }
}
