package tv.own.owntv.soso.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PaceTest {

    /** 25 pictures a second for [seconds], of which one in [every] comes late. */
    private fun stops(seconds: Int, every: Int): Int? {
        val pace = Pace()
        for (i in 1..seconds * 25) if (pace.tooSlow(1_000L + i * 40, if (i % every == 0) 1 else 0)) return i / 25
        return null
    }

    @Test
    fun aFewLostPicturesAreNotEnough() = assertEquals(null, stops(60, 20))

    @Test
    fun manyForSixSecondsAre() = assertEquals(6, stops(60, 4))

    @Test
    fun aSlowStartIsForgiven() {
        val pace = Pace()
        for (i in 1..60) assertFalse(pace.tooSlow(i * 40L, 3))
        for (i in 61..500) assertFalse(pace.tooSlow(i * 40L, 0))
    }
}
