package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Seek
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SeekTest {
    /** A chat of which [stored] messages are here and each page brings [page] more, the one looked for lying [at] from the latest. */
    private class Chat(var stored: Int, val page: Int, val at: Int = 1_000_000, val answer: (asked: Int) -> String? = { null }) {
        var asked = 0
        suspend fun seek() = Seek.older(
            stored, depth = { if (stored >= at) at else 0 },
            older = { answer(++asked).also { said -> if (said == null || said == Link.BEGINNING) stored += page } },
            count = { minOf(it, stored) },
        )
    }

    @Test
    fun `pages are fetched until it is there`() = runTest {
        val chat = Chat(60, 40, at = 170)
        assertEquals(Seek.Result.Found(170), chat.seek())
        assertEquals(3, chat.asked)
    }

    @Test
    fun `it stops after so many pages`() = runTest {
        val chat = Chat(60, 40)
        assertEquals(Seek.Result.Stopped("That message is too far back to go to"), chat.seek())
        assertEquals(Seek.PAGES, chat.asked)
    }

    @Test
    fun `it stops where nothing comes any more, also without a word of it`() = runTest {
        val chat = Chat(60, 0)
        assertEquals(Seek.Result.Stopped("That message isn't in this chat any more"), chat.seek())
        assertEquals(2, chat.asked)
    }

    @Test
    fun `a refusal is not asked again`() = runTest {
        val chat = Chat(60, 40) { "Messenger refused" }
        assertEquals(Seek.Result.Stopped("Messenger refused"), chat.seek())
        assertEquals(1, chat.asked)
        val locked = Chat(60, 40) { Link.LOCKED }
        assertEquals(Seek.Result.Stopped("Older messages are locked with your Messenger PIN"), locked.seek())
        assertEquals(1, locked.asked)
    }

    @Test
    fun `what comes with the last page is still found`() = runTest {
        assertEquals(Seek.Result.Found(90), Chat(60, 40, at = 90) { Link.BEGINNING }.seek())
    }
}
