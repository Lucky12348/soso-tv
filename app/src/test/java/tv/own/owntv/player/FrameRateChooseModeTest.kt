package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.player.FrameRateController.ModeSpec

class FrameRateChooseModeTest {

    private val uhd60 = ModeSpec(1, 3840, 2160, 60f)
    private val uhd50 = ModeSpec(2, 3840, 2160, 50f)
    private val uhd24 = ModeSpec(3, 3840, 2160, 24f)
    private val fhd24 = ModeSpec(5, 1920, 1080, 24f)
    private val all = listOf(uhd60, uhd50, uhd24, fhd24)

    private fun choose(fps: Float, modes: List<ModeSpec> = all, current: ModeSpec = uhd60, seamlessRates: List<Float> = emptyList(), seamlessOnly: Boolean = false) =
        FrameRateController.chooseMode(modes, current, seamlessRates, seamlessOnly, fps)

    @Test
    fun `25 and 30 are shown twice, films once`() {
        val uhd25 = ModeSpec(7, 3840, 2160, 25f)
        val uhd5994 = ModeSpec(9, 3840, 2160, 59.94f)
        val uhd23976 = ModeSpec(10, 3840, 2160, 23.976f)
        val modes = all + listOf(uhd25, ModeSpec(8, 3840, 2160, 30f), uhd5994, uhd23976)
        assertEquals(uhd50, choose(25f, modes))
        assertEquals(uhd60, choose(30f, modes))
        assertEquals(uhd5994, choose(29.97f, modes))
        assertEquals(uhd24, choose(24f, modes))
        assertEquals(uhd23976, choose(23.976f, modes))
        assertEquals(uhd50, choose(50f, modes))
        assertEquals(uhd25, choose(25f, listOf(uhd60, uhd25, uhd24)))
    }

    @Test
    fun `a change that does not blank the screen comes first`() {
        val uhd25 = ModeSpec(7, 3840, 2160, 25f)
        assertEquals(uhd25, choose(25f, all + uhd25, seamlessRates = listOf(25f)))
    }

    @Test
    fun `the size of the picture never changes`() {
        assertEquals(fhd24, choose(24f, current = ModeSpec(4, 1920, 1080, 60f)))
        assertNull(choose(24f, listOf(uhd60, fhd24)))
    }

    @Test
    fun `a television that only allows smooth changes gets no other`() {
        assertEquals(uhd24, choose(24f, seamlessRates = listOf(24f), seamlessOnly = true))
        assertNull(choose(25f, seamlessRates = listOf(24f), seamlessOnly = true))
        // The mode it is in already is not listed among the others.
        val uhd30 = ModeSpec(7, 3840, 2160, 30f)
        assertEquals(uhd30, choose(30f, listOf(uhd50, uhd30), current = uhd30, seamlessRates = listOf(50f), seamlessOnly = true))
    }

    @Test
    fun `the window is only asked for what changes`() {
        assertEquals(0, FrameRateController.nextModeId(chosen = null, requested = 7))
        assertEquals(7, FrameRateController.nextModeId(chosen = 7, requested = 0))
        assertNull(FrameRateController.nextModeId(chosen = null, requested = 0))
        assertNull(FrameRateController.nextModeId(chosen = 7, requested = 7))
    }
}
