package tv.own.owntv.soso.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectListTest {
    @Test
    fun `the chosen line is always in sight`() {
        var top = 0
        for (line in (0..49) + (49 downTo 0)) {
            top = topFor(line, top, 50)
            assertTrue("$line from $top", line in top until top + LINES)
        }
        assertEquals(0, top)
    }

    @Test
    fun `a page further shows the next lines`() {
        assertEquals(8, topFor(10, 0 + LINES, 50))
        assertEquals(42, topFor(49, 47, 50))
        assertEquals(0, topFor(3, 0, 5))
    }
}
