package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Front
import io.github.ducanhdz208.glassenger.core.Sight
import io.github.ducanhdz208.glassenger.core.Tells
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
        // Glassenger may lie beneath with a chat of its own. A banner there would be hidden by the bubble.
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

    @Test
    fun `what comes while the app is on its way out is announced`() {
        val there = Front().came()
        assertEquals(Tells.BANNER, there.sight(MAI).tells(DAD))
        assertEquals(Tells.NOTHING, there.sight(MAI).tells(MAI))
        // Android says at once that the page is left, and that it is out of sight only a second later. A banner there is seen by nobody.
        val left = there.left()
        assertEquals(Tells.NOTIFICATION, left.sight(MAI).tells(DAD))
        assertEquals("nobody reads the chat that was open", Tells.NOTIFICATION, left.sight(MAI).tells(MAI))
        // From one page of Glassenger to another the second may come before the first has gone, or after it.
        assertTrue(there.came().left().sight(null).there)
        assertTrue(there.left().came().sight(null).there)
        assertFalse("never less than none", Front().left().left().came().left().sight(null).there)
    }

    @Test
    fun `a bubble is read while it is in front, and nothing is read below the app lock`() {
        val open = Front().came(DAD)
        assertEquals(Tells.NOTHING, open.sight(null).tells(DAD))
        assertEquals(Tells.NOTIFICATION, open.left(DAD).sight(null).tells(DAD))
        val locked = Front().came().came(DAD).sight(MAI, covered = true)
        assertEquals(Tells.NOTIFICATION, locked.tells(MAI))
        assertEquals(Tells.NOTIFICATION, locked.tells(DAD))
    }
}
