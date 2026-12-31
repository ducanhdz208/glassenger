package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Steady
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SteadyTest {
    private val hour = 3_600_000L

    /** How often a watchdog that looks every 20 seconds would begin anew. */
    private fun begun(steady: Steady, state: String, from: Long = 0, long: Long = hour) = (from..from + long step 20_000).count { steady.due(state, it) }

    @Test
    fun `what Facebook refused is never asked again`() {
        for (state in listOf(Link.LOGIN, Link.CHECK, Link.ERROR, Link.CONNECTING)) assertEquals(state, 0, begun(Steady(), state))
    }

    @Test
    fun `a short break is left to the engine`() {
        val steady = Steady()
        assertFalse(steady.due(Link.OFFLINE, 0))
        assertFalse(steady.due(Link.OFFLINE, 40_000))
        assertFalse(steady.due(Link.ONLINE, 50_000))
        assertFalse(steady.due(Link.OFFLINE, 70_000))
        assertTrue(steady.due(Link.OFFLINE, 130_000))
    }

    @Test
    fun `a long one is tried less and less often`() {
        val tries = begun(Steady(), Link.OFFLINE)
        assertTrue("$tries", tries in 4..8)
    }

    @Test
    fun `one that was never begun starts at once, but only once`() {
        val steady = Steady()
        assertTrue(steady.due(Link.OFF, 0))
        assertFalse(steady.due(Link.OFF, 20_000))
    }
}
