package tv.own.owntv.soso

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TogetherTest {
    private val turkish = Listing("Deniz Yolu", setOf("tr"))
    private val arabic = Listing("طريق البحر", setOf("ar"))
    private val french = Listing("La Route de la mer", setOf("fr"))

    @Test
    fun `listings gathered two by two are one series`() {
        val all = Together().joined(turkish, arabic).joined(arabic, french)
        assertEquals(1, all.sets.size)
        assertEquals(listOf(arabic, french), all.with(turkish))
        assertEquals(listOf("Deniz Yolu", "La Route de la mer"), all.titlesOf("طريق البحر"))
        assertEquals(all, all.joined(turkish, french))
        assertEquals(all, all.joined(turkish, turkish.copy(title = "DENIZ YOLU")))
    }

    @Test
    fun `a listing let go leaves the others together`() {
        val all = Together().joined(turkish, arabic).joined(arabic, french)
        assertEquals(listOf(french), all.without(arabic).with(turkish))
        assertTrue(Together().joined(turkish, arabic).without(arabic).sets.isEmpty())
    }

    @Test
    fun `what is kept is read again`() {
        val all = Together().joined(turkish, arabic)
        assertEquals(all, Together.read(all.write()))
        assertEquals(Together(), Together.read("{"))
        assertEquals(Together(), Together.read(null))
    }
}
