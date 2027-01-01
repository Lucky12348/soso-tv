package tv.own.owntv.soso.source

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubscriptionTest {

    private val now = at(1, 15)

    private fun at(day: Int, hour: Int) = LocalDateTime.of(2027, 1, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun tell(end: Long, told: Told? = null, now: Long = this.now) = toTell(Subscription(1, end, 1), told, now, ZoneOffset.UTC)

    @Test
    fun warnsThirtySevenAndOneDayBefore() {
        assertNull(stepOf(31))
        assertEquals(listOf(30, 30, 7, 7, 1, 1, 0), listOf(30, 8, 7, 2, 1, 0, -1).map(::stepOf))
        // The hour does not matter: the 31st is 30 days after the 1st.
        assertEquals(30, tell(at(31, 12)))
    }

    @Test
    fun theSameWarningIsGivenOnce() {
        val end = at(31, 12)
        assertNull(tell(end, Told(end, 30)))
        assertEquals(7, tell(end, Told(end, 30), at(24, 9)))
        assertNull(tell(end, Told(end, 7), at(26, 9)))
        assertEquals(1, tell(end, Told(end, 7), at(30, 9)))
        assertEquals(0, tell(end, Told(end, 1), at(31, 13)))
    }

    @Test
    fun aFewMinutesMoreAreNotARenewal() = assertNull(tell(at(21, 12) + 300_000, Told(at(21, 12), 30)))

    @Test
    fun aNewEndStartsAgain() = assertEquals(7, tell(at(6, 12), Told(at(1, 12), 0)))
}
