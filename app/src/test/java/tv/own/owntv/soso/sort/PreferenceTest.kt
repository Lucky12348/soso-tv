package tv.own.owntv.soso.sort

import org.junit.Assert.assertEquals
import org.junit.Test

class PreferenceTest {

    private fun first(names: List<String>, top: TopQuality) = ChannelSorter.group(names) { it }.single().upTo(top).versions.first().item

    @Test
    fun `a channel starts at the best quality allowed`() {
        val names = listOf("FR - UNE SD", "FR - UNE HD", "FR - UNE FHD", "FR - UNE 4K")
        assertEquals("FR - UNE 4K", first(names, TopQuality.AUTO))
        assertEquals("FR - UNE FHD", first(names, TopQuality.FHD))
        assertEquals("FR - UNE HD", first(names, TopQuality.HD))
        assertEquals("FR - UNE FHD", first(listOf("FR - UNE 4K", "FR - UNE FHD"), TopQuality.HD))
    }

    @Test
    fun `a lighter film keeps its language`() {
        fun best(vararg names: String): Long {
            val versions = names.mapIndexed { i, name -> VodVersion(i.toLong(), VodSorter.parse(name)) }
            return VodGroup("k", "t", null, versions, emptySet(), 0, 0).upTo(TopQuality.FHD).versions.first().id
        }
        assertEquals(1L, best("FR - Le Port - 2025 [4K]", "FR - Le Port - 2025"))
        assertEquals(0L, best("FR - Le Port - 2025 [4K]", "AR - Le Port - 2025"))
        assertEquals(0L, best("FR - Le Port - 2025 [4K]", "FR - Le Port - 2025 [VOSTFR]"))
    }
}
