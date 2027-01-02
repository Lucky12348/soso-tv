package tv.own.owntv.soso.source

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideKeeperTest {
    private val minute = 60_000L
    private val day = 24 * 60 * minute
    private val now = 100 * day

    @Test
    fun `a guide is read once a day`() {
        assertTrue(isGuideDue(now, null, 0, 0))
        assertFalse(isGuideDue(now, now - day + minute, 0, 0))
        assertTrue(isGuideDue(now, now - day, 0, 0))
    }

    @Test
    fun `a guide that fails is left alone longer each time`() {
        assertFalse(isGuideDue(now, null, now - 14 * minute, 1))
        assertTrue(isGuideDue(now, null, now - 15 * minute, 1))
        assertFalse(isGuideDue(now, null, now - 59 * minute, 2))
        assertFalse(isGuideDue(now, null, now - 23 * 60 * minute, 9))
        assertTrue(isGuideDue(now, null, now - day, 9))
    }

    @Test
    fun `a clock moved back does not stop it`() = assertTrue(isGuideDue(now, now + day, now + day, 3))
}
