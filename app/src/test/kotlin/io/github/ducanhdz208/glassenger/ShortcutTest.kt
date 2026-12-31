package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.call.CallPage
import io.github.ducanhdz208.glassenger.call.CallPage.Phase
import io.github.ducanhdz208.glassenger.call.Room
import io.github.ducanhdz208.glassenger.call.Shortcut
import io.github.ducanhdz208.glassenger.call.Shortcut.Look
import io.github.ducanhdz208.glassenger.call.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Getting into a call by its room, and when that is given up. */
class ShortcutTest {
    private val servers = "GANhYmMoEGFiY2RlZmdoaWprbG1ub3AW+/=="
    private val room = Room("1234567890123456", servers)

    @Test
    fun `a ring names its room, or does not`() {
        val word = Word.of("a", "ring video", "200 1700000000123 77\n1234567890123456 $servers")!!
        assertEquals(room, word.room)
        assertEquals("200 1700000000123 77", "${word.peer} ${word.at} ${word.call}")
        val spaced = Word.of("a", "ring voice", "200 5 7 7\n12 $servers")!!
        assertEquals("7 7 in 12", "${spaced.call} in ${spaced.room?.number}")
        assertNull(Word.of("a", "ring voice", "200 1700000000123 77 12 $servers")!!.room)
        for (wrong in listOf("12 a'b(c)d&e=f", "1/2 $servers", "12", "12 $servers more")) assertNull(wrong, Word.of("a", "ring voice", "200 5 77\n$wrong")!!.room)
        assertFalse("never in a log", "$word".contains("1234567890123456") || "$word".contains(servers))
    }

    @Test
    fun `the room is opened without ringing anybody`() {
        val page = CallPage.joins("200", video = true, room, call = 5, nonce = "ab")
        assertTrue(page, "groupcall/ROOM:1234567890123456/?call_id=5&has_video=true" in page && "server_info_data=GANhYmMoEGFiY2RlZmdoaWprbG1ub3AW%2B%2F%3D%3D&" in page)
        assertTrue(page, "peer_id=200" in page && "is_e2ee_mandated=true" in page && "'ab':'true'" in page)
        assertFalse(page, "users_to_ring" in page)
        assertTrue("one's own call still rings", "ROOM:/?" in CallPage.begins("200", video = false) && "users_to_ring" in CallPage.begins("200", video = false))
    }

    @Test
    fun `the log compares the address of a call without telling it`() {
        val url = "https://www.facebook.com/groupcall/ROOM:1234567890123456/?call_id=99887766&peer_id=20012345&secret_word=Linh&server_info_data=GANhYmMoEGFiY2RlZmdoaWprbG1ub3AW%2B%2F%3D%3D"
        val said = CallPage.address(url, room)
        assertEquals("its address has call_id peer_id server_info_data and 1 others, the room is the one that was told: true, so are the servers: true", said)
        assertTrue("told: false, so are the servers: false" in CallPage.address("https://www.facebook.com/groupcall/ROOM:5/?call_id=1", room))
        assertTrue(CallPage.address("https://www.facebook.com/groupcall/ROOM:5/", null).endsWith("nothing known, no room was told"))
    }

    /** What becomes of a room that looks like [look] at each moment after somebody answered at 10 s: when it is left, or null. */
    private fun left(until: Long = 60_000, look: (Long) -> Look): Long? {
        val shortcut = Shortcut()
        return (10_000..until step 100).firstOrNull { shortcut.leaves(look(it), 10_000, it) != null }?.minus(10_000)
    }

    private val shut = Look(Phase.OPENING, 0, door = false, live = false, rings = false)

    @Test
    fun `a room that is a little late is waited for, and not longer`() {
        assertNull("nothing else is ready either", left { shut })
        assertNull("its button is there", left { shut.copy(door = true, rings = true) })
        assertNull("just in time", left { if (it < 10_900) shut.copy(rings = true) else shut.copy(door = true, rings = true) })
        assertEquals(1_100L, left { shut.copy(rings = true) })
        assertEquals("counted from when the other page could take the call", 4_100L, left { shut.copy(rings = it >= 13_000) })
    }

    @Test
    fun `whoever is in stays, unless it goes on ringing`() {
        val inside = Look(Phase.CALLING, pressed = 11_000, door = false, live = true, rings = false)
        assertNull(left { inside })
        assertNull("it stops ringing once somebody is in", left { inside.copy(rings = it < 13_000) })
        assertNull("they talk", left { inside.copy(phase = Phase.TALKING, rings = true) })
        assertEquals("a connection takes a while", 10_100L, left { inside.copy(rings = true) })
        assertEquals("nothing came of the press", 6_100L, left { inside.copy(phase = Phase.OPENING, live = false, rings = true) })
        assertEquals("it went in by itself, long before anybody answered", 5_100L, left { inside.copy(pressed = 0, live = false, rings = true) })
    }

    @Test
    fun `after three failures the room is not tried any more, and once it worked it is`() {
        var luck = 0
        repeat(2) { luck = Shortcut.next(luck, worked = false) }
        assertTrue(Shortcut.worth(luck))
        assertFalse(Shortcut.worth(Shortcut.next(luck, worked = false)))
        luck = Shortcut.next(luck, worked = true)
        repeat(3) { luck = Shortcut.next(luck, worked = false) }
        assertTrue("a success counts for one more", Shortcut.worth(luck))
        assertNotNull(luck)
    }
}
