package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Fresh
import io.github.ducanhdz208.glassenger.core.Line
import io.github.ducanhdz208.glassenger.core.Me
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Reaction
import io.github.ducanhdz208.glassenger.core.Reader
import io.github.ducanhdz208.glassenger.core.Shut
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.core.Typist
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ChatPageTest {
    @Test
    fun `a chat that was left, blocked or not accepted takes no words`() {
        assertEquals(null, Talk.shut(Chat("1")))
        assertEquals(null, Talk.shut(Chat("1", folder = "archived")))
        assertEquals(Shut.LEFT, Talk.shut(Chat("1", left = true, group = true)))
        assertEquals(Shut.BLOCKED, Talk.shut(Chat("1", blocked = true, folder = "requests")))
        assertEquals(Shut.REQUEST, Talk.shut(Chat("1", folder = "requests")))
        assertEquals(Shut.SPAM, Talk.shut(Chat("1", folder = "spam")))
    }

    private fun said(id: String, ts: Long, mine: Boolean = false, kind: String = Message.TEXT, sender: String = "Mai") = Message(id, sender, sender, mine = mine, ts = ts, kind = kind, text = id)

    private val chat = listOf(said("a", 10), said("b", 20), said("mine", 30, mine = true), said("info", 31, kind = Message.INFO), said("c", 40), said("late", 90))

    @Test
    fun `the line stands above the first that was not read`() {
        assertEquals("c", Talk.firstUnread(chat, Fresh(20, 40), cut = false))
        assertEquals("b", Talk.firstUnread(chat, Fresh(10, 40), cut = false))
        assertEquals(null, Talk.firstUnread(chat, Fresh(40, 40), cut = false))
        assertEquals("what came while it was open is not unread", null, Talk.firstUnread(chat, Fresh(40, 50), cut = false))
        assertEquals(null, Talk.firstUnread(chat, null, cut = false))
    }

    @Test
    fun `where not all of the chat is there the first may lie further up`() {
        assertEquals(null, Talk.firstUnread(chat, Fresh(5, 40), cut = true))
        assertEquals("a", Talk.firstUnread(chat, Fresh(5, 40), cut = false))
        assertEquals("c", Talk.firstUnread(chat, Fresh(20, 40), cut = true))
    }

    @Test
    fun `the line has a place of its own and a new start below it`() {
        val lines = Talk.lines(listOf(said("a", 1_000), said("b", 2_000)), ZoneOffset.UTC, LocalDate.of(1970, 1, 1), unread = "b")
        assertEquals(listOf("day a", "a", "unread", "b"), lines.map { it.key })
        assertEquals(listOf(true, true), lines.filterIsInstance<Line.Said>().map { it.first })
        assertEquals(listOf(true, true), lines.filterIsInstance<Line.Said>().map { it.last })
    }

    @Test
    fun `only what others say is counted as new`() {
        assertEquals(2, Talk.arrived(chat, 30))
        assertEquals(0, Talk.arrived(chat, 90))
    }

    @Test
    fun `who writes or speaks is said in one sentence`() {
        val linh = Typist("1", "Linh Trần")
        val mai = Typist("2", "Mai Phạm")
        val kien = Typist("3", "Kiên Đỗ")
        assertEquals(null, Talk.typing(emptyList(), group = false))
        assertEquals("typing…", Talk.typing(listOf(linh), group = false))
        assertEquals("recording a voice message…", Talk.typing(listOf(linh.copy(recording = true)), group = false))
        assertEquals("Linh is typing…", Talk.typing(listOf(linh), group = true))
        assertEquals("Linh is recording a voice message…", Talk.typing(listOf(linh.copy(recording = true)), group = true))
        assertEquals("Linh and Mai are typing…", Talk.typing(listOf(linh, mai.copy(recording = true)), group = true))
        assertEquals("Linh and 2 others are typing…", Talk.typing(listOf(linh, mai, kien), group = true))
        assertEquals("typing…", Talk.typing(listOf(Typist()), group = true))
        assertEquals("Big Boss is typing…", Talk.typing(listOf(Typist("4", "Big Boss", called = "Big Boss")), group = true))
    }

    @Test
    fun `only what Messenger can pin is offered`() {
        fun message(id: String, state: Int = Message.SENT, kind: String = Message.TEXT) = Message(id, state = state, kind = kind)
        assertEquals(true, Talk.pinnable(message("mid.1"), encrypted = false))
        assertEquals(true, Talk.pinnable(message("7301"), encrypted = true))
        assertEquals(false, Talk.pinnable(message("mid.1"), encrypted = true))
        assertEquals(false, Talk.pinnable(message("1", state = Message.FAILED), encrypted = false))
        assertEquals(false, Talk.pinnable(message("call:1", kind = Message.CALL), encrypted = true))
        assertEquals(false, Talk.pinnable(message("1", kind = Message.UNSENT), encrypted = false))
        assertEquals(listOf(true, true, false, false, false), listOf(message("mid.1"), message("7301", kind = Message.CALL), message("call:1", kind = Message.CALL), message("call:failed/1", kind = Message.CALL), message("1", state = Message.SENDING)).map(Talk::answerable))
    }

    @Test
    fun `who has seen a message and whose phone has it`() {
        val readers = listOf(Reader("a", upTo = 100, got = 100), Reader("b", upTo = 50, got = 100), Reader("c", upTo = 50, got = 50))
        val own = Message("1", ts = 100, mine = true)
        assertEquals(listOf("a"), Talk.readBy(own, readers).map { it.id })
        assertEquals(listOf("b"), Talk.reached(own, readers).map { it.id })
        val theirs = Message("2", ts = 100, from = "a")
        assertEquals(emptyList<String>(), Talk.readBy(theirs, readers).map { it.id })
        assertEquals(emptyList<String>(), Talk.reached(theirs, readers).map { it.id })
    }

    @Test
    fun `the clock is that of the phone`() {
        val five = 17 * 60 * 60_000L + 5 * 60_000L
        assertEquals("17:05", Talk.clock(five, ZoneOffset.UTC))
        Talk.hours12 = true
        try {
            assertEquals("5:05 PM", Talk.clock(five, ZoneOffset.UTC))
        } finally {
            Talk.hours12 = false
        }
    }

    @Test
    fun `who reacted can be told from the message alone`() {
        val all = Talk.reactors(listOf(Reaction("x", 3, mine = true, who = "Linh"), Reaction("y", who = "Mai")), Me("7", "Myself"))
        assertEquals(listOf("Myself x", "Linh x", "Somebody x", "Mai y"), all.map { "${it.name} ${it.emoji}" })
        assertEquals(listOf(true, false, false, false), all.map { it.me })
    }

    @Test
    fun `the field counts only near the most that Messenger takes`() {
        assertEquals(null, Talk.room(10))
        assertEquals(null, Talk.room(Talk.LONGEST - 1_001))
        assertEquals(1_000, Talk.room(Talk.LONGEST - 1_000))
        assertEquals(0, Talk.room(Talk.LONGEST))
        assertEquals(-5, Talk.room(Talk.LONGEST + 5))
    }

    @Test
    fun `copying a card takes where it leads`() {
        fun message(kind: String, link: String = "") = Message("1", kind = kind, text = "Title\nbelow", link = link)
        assertEquals("https://example.com", Talk.copied(message(Message.LINK, "https://example.com")))
        assertEquals("+15550100199", Talk.copied(message(Message.CONTACT, "tel:+15550100199")))
        assertEquals("Title\nbelow", Talk.copied(message(Message.LINK)))
        assertEquals("Title\nbelow", Talk.copied(message(Message.TEXT, "https://example.com")))
        assertEquals("", Talk.copied(message(Message.CALL)))
    }
}
