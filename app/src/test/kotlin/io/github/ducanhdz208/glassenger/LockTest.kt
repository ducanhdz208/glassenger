package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Lock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTest {
    private val minute = 60_000L
    private val start = 5_000_000L

    private fun open() = Lock().apply { opened() }

    /** Away from [start] for [millis], then back. */
    private fun Lock.away(millis: Long, after: Int): Boolean {
        left(start)
        back(start + millis, after)
        return shut
    }

    @Test
    fun `is shut at a fresh start, and coming into sight opens nothing`() {
        val lock = Lock()
        assertTrue(lock.shut)
        lock.back(start, 60)
        assertTrue(lock.shut)
        // Leaving while it is shut does not count as a short absence later.
        assertTrue(lock.away(1, 60))
    }

    @Test
    fun `a short absence leaves it open, a long one does not`() {
        assertFalse(open().away(59_999, 1))
        assertTrue(open().away(minute, 1))
        assertFalse(open().away(14 * minute, 15))
        assertTrue(open().away(61 * minute, 60))
        // With "Immediately", every absence is long enough.
        assertTrue(open().away(0, 0))
    }

    @Test
    fun `what Glassenger opened itself does not lock it, but not for more than ten minutes`() {
        assertFalse(open().apply { errand() }.away(9 * minute, 0))
        assertTrue(open().apply { errand() }.away(10 * minute, 0))
        // Somebody who chose an hour does not get less for having taken a picture.
        assertFalse(open().apply { errand() }.away(30 * minute, 60))
    }

    @Test
    fun `once the errand is done, the usual rule counts again`() {
        val lock = open().apply { errand(); done() }
        assertTrue(lock.away(1_000, 0))
    }

    @Test
    fun `each absence is counted by itself`() {
        val lock = open()
        lock.left(start)
        lock.back(start + 30_000, 1)
        lock.left(start + 5 * minute)
        lock.back(start + 5 * minute + 30_000, 1)
        assertFalse(lock.shut)
        // Coming into sight again without having left changes nothing.
        lock.back(start + 90 * minute, 0)
        assertFalse(lock.shut)
    }

    @Test
    fun `a clock that ran backwards shuts it`() {
        val lock = open()
        lock.left(start)
        lock.back(start - 1_000, 60)
        assertTrue(lock.shut)
    }

    @Test
    fun `it is known to be shut before anybody comes back`() {
        val lock = open()
        assertNull("in sight nothing runs out", lock.due(start, 1))
        lock.left(start)
        assertEquals(minute, lock.due(start, 1))
        assertEquals(1_000L, lock.due(start + 59_000, 1))
        assertEquals(0L, lock.due(start + minute, 1))
        assertEquals(0L, lock.due(start + 9 * minute, 1))
        // Asking changes nothing: coming back still decides.
        assertFalse(lock.shut)
        assertEquals(0L, lock.due(start, 0))
    }

    @Test
    fun `a fresh start counts as locked, an errand does not`() {
        assertEquals(0L, Lock().due(start, 60))
        val lock = open().apply { errand(); left(start) }
        assertEquals(10 * minute, lock.due(start, 0))
        assertEquals(30 * minute, lock.due(start, 30))
    }

    @Test
    fun `when in doubt it is shut`() {
        assertEquals(0L, open().apply { left(start) }.due(start - 1, 60))
    }
}
