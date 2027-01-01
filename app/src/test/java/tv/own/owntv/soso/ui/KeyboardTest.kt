package tv.own.owntv.soso.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardTest {
    private val place = KeyboardPlace(::searchBoard)

    @Test
    fun `moving on a line is seen by the screen`() {
        val shown by derivedStateOf { place.cap }
        assertEquals(Cap.Letter('a'), shown)
        assertTrue(place.move(Key.DirectionRight))
        assertEquals(Cap.Letter('b'), shown)
        assertTrue(place.move(Key.DirectionLeft))
        assertEquals(Cap.Letter('a'), shown)
    }

    @Test
    fun `the keyboard ends at its sides`() {
        assertFalse(place.move(Key.DirectionLeft))
        repeat(5) { assertTrue(place.move(Key.DirectionRight)) }
        assertFalse(place.move(Key.DirectionRight))
    }

    @Test
    fun `down keeps to what is below`() {
        repeat(4) { place.move(Key.DirectionRight) }
        repeat(6) { place.move(Key.DirectionDown) }
        assertEquals(Cap.Erase(2), place.cap)
    }
}
