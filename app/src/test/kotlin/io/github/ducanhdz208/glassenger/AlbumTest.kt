package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Line
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Reader
import io.github.ducanhdz208.glassenger.core.Talk
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumTest {
    private val start = 1_790_000_000_000L
    private val day = Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC).toLocalDate()

    private fun photo(id: String, after: Long = 0, from: String = "a", text: String = "") = Message(id, from = from, sender = from, ts = start + after, kind = Message.PHOTO, url = "https://example.com/$id", text = text)
    private fun lines(vararg all: Message) = Talk.lines(all.toList(), ZoneOffset.UTC, day).filterIsInstance<Line.Said>().map { line -> line.all.map { it.id } }

    @Test
    fun `pictures in one go stand together`() {
        assertEquals(listOf(listOf("1", "2", "3")), lines(photo("1"), photo("2", 10), photo("3", 900)))
    }

    @Test
    fun `other people, later pictures and pictures with words stand alone`() {
        assertEquals(listOf(listOf("1"), listOf("2")), lines(photo("1"), photo("2", 10, "b")))
        assertEquals(listOf(listOf("1"), listOf("2")), lines(photo("1"), photo("2", 61_000)))
    }

    @Test
    fun `the words of the first picture stand below those that follow it`() {
        assertEquals(listOf(listOf("1"), listOf("2", "3")), lines(photo("1"), photo("2", 10, text = "look"), photo("3", 20)))
        assertEquals(listOf(listOf("1", "2"), listOf("3")), lines(photo("1"), photo("2", 10), photo("3", 20, text = "and this")))
    }

    @Test
    fun `pictures and videos of one go stand together`() {
        val film = photo("2", 10).copy(kind = Message.VIDEO)
        assertEquals(listOf(listOf("1", "2", "3")), lines(photo("1"), film, photo("3", 20)))
        assertEquals("one without a still has nothing to show", listOf(listOf("1"), listOf("2"), listOf("3")), lines(photo("1"), film.copy(url = ""), photo("3", 20)))
    }

    @Test
    fun `an album ends after ten`() {
        assertEquals(listOf(10, 2), lines(*Array(12) { photo("$it", it * 10L) }).map { it.size })
    }

    @Test
    fun `every picture has its place in a row`() {
        for (count in 1..10) assertEquals(count, Talk.rows(count).sum())
        assertEquals(listOf(2, 2), Talk.rows(4))
        assertEquals(listOf(2, 3, 3), Talk.rows(8))
    }

    @Test
    fun `how far a message has come`() {
        val own = Message("1", mine = true, ts = 100, text = "hello")
        assertEquals("sent", Talk.mark(own, listOf(Reader("a", upTo = 50, got = 50))))
        assertEquals("delivered", Talk.mark(own, listOf(Reader("a", upTo = 50, got = 100))))
        assertEquals("seen", Talk.mark(own, listOf(Reader("a", upTo = 100, got = 100))))
        assertEquals("sending", Talk.mark(own.copy(state = Message.SENDING), emptyList()))
        assertEquals("", Talk.mark(own.copy(mine = false), emptyList()))
    }
}
