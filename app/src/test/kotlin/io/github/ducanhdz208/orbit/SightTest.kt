package io.github.ducanhdz208.orbit

import io.github.ducanhdz208.orbit.core.Sight
import io.github.ducanhdz208.orbit.core.Tells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MAI = "/1"
private const val DAD = "/2"
private const val DAD_OF_THE_OTHER_ACCOUNT = "-2/2"

/** Who hears of a message how, with pages and bubbles. */
class SightTest {

    @Test
    fun `an expanded bubble silences its own chat and nothing else`() {
        val bubble = Sight(bubbles = setOf(DAD))
        assertTrue("somebody is there", bubble.there)
        assertEquals(Tells.NOTHING, bubble.tells(DAD))
        assertEquals("there is no page for a banner", Tells.NOTIFICATION, bubble.tells(MAI))
        assertEquals("the same chat of another account is another chat", Tells.NOTIFICATION, bubble.tells(DAD_OF_THE_OTHER_ACCOUNT))
        // Orbit may lie beneath with a chat of its own. A banner there would be hidden by the bubble.
        val both = Sight(pages = true, page = MAI, bubbles = setOf(DAD))
        assertEquals(Tells.NOTHING, both.tells(MAI))
        assertEquals(Tells.NOTHING, both.tells(DAD))
        assertEquals(Tells.NOTIFICATION, both.tells(DAD_OF_THE_OTHER_ACCOUNT))
    }

    @Test
    fun `without a bubble the pages have their banner`() {
        val pages = Sight(pages = true, page = MAI)
        assertEquals(Tells.NOTHING, pages.tells(MAI))
        assertEquals(Tells.BANNER, pages.tells(DAD))
        // The chat that was open stays open in an app that was left, and nobody reads it there.
        val away = Sight(pages = false, page = MAI)
        assertFalse(away.there)
        assertEquals(Tells.NOTIFICATION, away.tells(MAI))
    }
}
