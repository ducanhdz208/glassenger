package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.call.Air
import io.github.ducanhdz208.glassenger.call.CallPage
import io.github.ducanhdz208.glassenger.call.Patience
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatienceTest {
    @Test
    fun `a call without a network is tried again for a minute, and then given up`() {
        val patience = Patience(10_000)
        var now = 10_000L
        val tries = generateSequence { patience.next(now)?.also { now += it } }.toList()
        assertEquals(listOf(1_500L, 3_000L, 5_000L, 5_000L), tries.take(4))
        assertTrue("$now", now in 70_000..75_000)
        assertNull(patience.next(now))
    }

    @Test
    fun `a page that hung for long is still opened again`() {
        // As on 1 January 2027: nothing came for 15 s, and the network was back 2 s after the call was given up.
        assertEquals(1_500L, Patience(0).next(15_000))
    }

    @Test
    fun `only a network that was not there before is news`() {
        val air = Air(7)
        assertFalse("the one there was", air.changes(7, good = true))
        assertTrue("another one", air.changes(8, good = true))
        assertFalse(air.changes(8, good = true))
        assertFalse("it leads nowhere", air.changes(8, good = false))
        assertTrue("and now it does again", air.changes(8, good = true))
        assertFalse("the old one goes late", air.changes(7, good = false))
        assertFalse(air.changes(8, good = true))
        assertTrue("there was none at all", Air(null).changes(7, good = true))
    }

    @Test
    fun `what Facebook never heard of is written down here`() {
        fun lost(why: String, incoming: Boolean = false, reached: Boolean = false, offline: Boolean = false) = CallPage.neverLeft(incoming, reached, why, offline)
        assertTrue(lost("No connection"))
        assertTrue(lost(CallPage.UNSTARTED))
        assertTrue("given up while it waited for a network", lost(CallPage.OVER, offline = true))
        assertFalse("called by mistake, and taken back", lost(CallPage.OVER))
        assertFalse("Facebook tells of it", lost(CallPage.FAILED, reached = true))
        assertFalse(lost("No connection", incoming = true))
        assertFalse("no call without the microphone", lost(CallPage.SHUT) || lost(CallPage.DEAF))
    }
}
