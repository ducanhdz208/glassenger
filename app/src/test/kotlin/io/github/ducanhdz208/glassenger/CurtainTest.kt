package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Curtain
import io.github.ducanhdz208.glassenger.core.Curtain.About
import io.github.ducanhdz208.glassenger.core.Scrub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What may be seen of a chat while the app lock is shut, and what of an error may go into a log. */
class CurtainTest {

    @Test
    fun `a notification only says that something came`() {
        assertEquals("New message", Curtain.words(About.MESSAGE))
        assertEquals("3 new messages", Curtain.words(About.MESSAGE, 3))
        assertEquals("a number that Android never set", "New message", Curtain.words(About.MESSAGE, 0))
        assertEquals("New reaction", Curtain.words(About.REACTION, 4))
        assertEquals("A message was not sent", Curtain.words(About.UNSENT))
        assertEquals("Missed call", Curtain.words(About.CALL))
    }

    @Test
    fun `what is only there for its bubble, or was swiped away, goes`() {
        assertEquals("2 new messages", Curtain.over(About.MESSAGE, 2, kept = false, swiped = false))
        assertNull(Curtain.over(About.MESSAGE, 2, kept = true, swiped = false))
        assertNull(Curtain.over(About.MESSAGE, 2, kept = false, swiped = true))
    }

    @Test
    fun `a log keeps the words of an error and nothing that it names`() {
        assertEquals("Get \"<address>\": timeout", Scrub.words("Get \"https://scontent.xx.fbcdn.net/v/a.jpg?oh=abc&oe=1\": timeout"))
        assertEquals("open <path>: no such file", Scrub.words("open /data/user/0/app/no_backup/engine-2/media/100004/mid.jpg: no such file"))
        assertEquals("no chat <number>", Scrub.words("no chat 100004123456789"))
        assertEquals("unknown user <name>", Scrub.words("unknown user 100004.1@msgr"))
        assertEquals("HTTP 403", Scrub.words("HTTP 403"))
        assertEquals("", Scrub.words(null))
        assertEquals(200, Scrub.words("a ".repeat(500)).length)
    }

    @Test
    fun `of an address a log only has the site`() {
        assertEquals("scontent.xx.fbcdn.net", Scrub.site("https://scontent.xx.fbcdn.net/v/t1.30497-1/100004_n.jpg?oh=1&oe=2"))
        assertEquals("www.facebook.com", Scrub.site("https://www.facebook.com"))
        assertEquals("a file", Scrub.site("file:///data/user/0/app/no_backup/engine/face-1"))
    }
}
