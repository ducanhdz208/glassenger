package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.call.Word
import io.github.ducanhdz208.glassenger.core.Ring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which call rings, and which one is only told. */
class RingTest {

    @Test
    fun `a call rings unless something stands in its way`() {
        assertEquals(Ring.Does.RINGS, Ring.of(muted = false, callsMuted = false, atHand = false, busy = false))
        assertEquals(Ring.Does.NOTHING, Ring.of(muted = true, callsMuted = false, atHand = false, busy = false))
        assertEquals("muted calls leave a trace", Ring.Does.MISSED, Ring.of(muted = false, callsMuted = true, atHand = false, busy = false))
        assertEquals(Ring.Does.MISSED, Ring.of(muted = false, callsMuted = true, atHand = false, busy = true))
        assertEquals("somebody else calls meanwhile", Ring.Does.WAITS, Ring.of(muted = false, callsMuted = false, atHand = false, busy = true))
        assertEquals("the same ring once more", Ring.Does.NOTHING, Ring.of(muted = false, callsMuted = false, atHand = true, busy = true))
    }

    @Test
    fun `a word that is not known is left alone`() {
        assertNull(Word.of("", "ring something", "200 1000 abc"))
    }
}
