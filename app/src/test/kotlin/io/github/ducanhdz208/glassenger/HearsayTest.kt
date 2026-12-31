package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.call.Hearsay
import io.github.ducanhdz208.glassenger.call.Word
import io.github.ducanhdz208.glassenger.call.Word.What
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The end of one call must never be taken for that of the next. */
class HearsayTest {
    private val hearsay = Hearsay()

    private fun word(what: What, call: String = "", at: Long = 0, peer: String = "200", account: String = "") = Word(what, account, peer, call, at)
    private fun over(call: String = "", at: Long = 0, talks: Boolean = false, phone: Long = at, what: What = What.OVER) = hearsay.ends(word(what, call, at), talks, phone)

    @Test
    fun `the words of the engine are understood`() {
        assertEquals(Word(What.OVER, "a", "200", "p 1", 1_735_600_000_000), Word.of("a", "ring over", "200 1735600000000 p 1"))
        assertEquals(Word(What.RINGS_VIDEO, "", "200"), Word.of("", "ring video", "200"))
        assertNull(Word.of("", "messages", "200"))
    }

    @Test
    fun `a ring ends with its caller`() {
        hearsay.rings(word(What.RINGS, "1", 10_000), 10_500)
        assertFalse("somebody else's call", hearsay.ends(word(What.MISSED, "1", 12_000, peer = "300"), false, 12_000))
        assertFalse("the same person, another account", hearsay.ends(word(What.MISSED, "1", 12_000, account = "b"), false, 12_000))
        assertTrue(over("1", 12_000, what = What.MISSED))
    }

    @Test
    fun `a late end of the call before does not end the next ring`() {
        hearsay.rings(word(What.RINGS, "1", 10_000), 10_000)
        hearsay.leaves(12_000) // declined
        hearsay.rings(word(What.RINGS, "2", 14_000), 14_000)
        assertFalse(over("1", 14_500))
        assertTrue(over("2", 20_000))
    }

    @Test
    fun `where the names say nothing the time does`() {
        hearsay.rings(word(What.RINGS, "x", 100_000), 100_000)
        assertFalse("from before it began", over("y", 90_000, phone = 101_000))
        assertTrue("Facebook may name the end otherwise than the beginning", over("z", 105_000))
    }

    @Test
    fun `one's own call is ended by its own end, whatever the phone's clock says`() {
        val phone = 1_000_000L // an hour behind Facebook's
        val facebook = phone + 3_600_000
        hearsay.calls("", "200", phone)
        hearsay.mine(word(What.MINE, "7", facebook + 2_000))
        assertTrue(over("7", facebook + 9_000, phone = phone + 9_000, what = What.MISSED))
    }

    @Test
    fun `calling again at once is not ended by the end of the call before`() {
        hearsay.calls("", "200", 10_000)
        hearsay.mine(word(What.MINE, "1", 12_000))
        hearsay.leaves(15_000)
        hearsay.calls("", "200", 16_000)
        assertFalse("it was hung up later than the next one began", over("1", 17_000))
        hearsay.mine(word(What.MINE, "2", 18_000))
        assertTrue(over("2", 19_000))
    }

    @Test
    fun `an end that is still owed is not taken for that of the call after, even without names`() {
        hearsay.calls("", "200", 10_000)
        hearsay.leaves(15_000)
        hearsay.calls("", "200", 16_000)
        assertFalse("in doubt the page says it", over(at = 17_000))
        assertTrue("now nothing is owed any more", over(at = 25_000))
    }

    @Test
    fun `an end that was heard is not owed`() {
        hearsay.calls("", "200", 10_000)
        assertTrue(over(at = 14_000))
        hearsay.leaves(14_000)
        hearsay.calls("", "200", 15_000)
        assertTrue(over(at = 20_000))
        hearsay.leaves(20_000)
        hearsay.calls("", "200", 300_000)
        assertTrue(over(at = 310_000))
    }

    @Test
    fun `the beginning of the call before that comes late belongs to that`() {
        hearsay.calls("", "200", 10_000)
        hearsay.leaves(14_000)
        hearsay.calls("", "200", 20_000)
        hearsay.mine(word(What.MINE, "1", 11_000))
        assertFalse(over("1", 21_000))
        hearsay.mine(word(What.MINE, "2", 22_000))
        assertTrue(over("2", 23_000))
    }

    @Test
    fun `a call that another device makes is none of this one's`() {
        hearsay.mine(word(What.MINE, "9", 5_000))
        hearsay.calls("", "200", 10_000)
        assertFalse(over("9", 11_000))
        assertTrue(over("", 12_000))
    }

    @Test
    fun `nobody misses a call in which they talk`() {
        hearsay.rings(word(What.RINGS, "1", 10_000), 10_000)
        assertFalse(over("1", 20_000, talks = true, what = What.MISSED))
        assertTrue(over("1", 30_000, talks = true))
    }

    @Test
    fun `without a call there is nothing to end`() {
        assertFalse(over("1", 10_000))
        hearsay.calls("", "200", 11_000)
        assertFalse("it was over before", over("1", 12_000))
    }
}
