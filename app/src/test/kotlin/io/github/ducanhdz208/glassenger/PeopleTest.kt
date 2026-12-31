package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Found
import io.github.ducanhdz208.glassenger.core.Friend
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.People
import io.github.ducanhdz208.glassenger.core.Rights
import io.github.ducanhdz208.glassenger.core.search
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleTest {
    private val chats = listOf(
        Chat("1", "Mai Phạm", close = 2.0), Chat("2", "Trip", group = true, close = 9.0), Chat("3", "Captain", close = 5.0), Chat("4", "Gone", blocked = true), Chat("me", "Notes to myself"),
    )
    private val friends = listOf(Friend("me", "Me", me = true), Friend("3", "Tuấn Lê"), Friend("7", "Long"), Friend("8"))
    private val known = People.known(chats, friends, "me")

    @Test
    fun `those one talks to most come first, and nobody twice`() = assertEquals(listOf("Captain", "Mai Phạm", "Long"), known.map { it.title })

    @Test
    fun `whom the phone shows already is not shown again`() {
        val found = listOf(Found("1", "Mai Phạm"), Found("50", "Mai Anh", "picture", "Hanoi"), Found("50", "Mai Anh"))
        val besides = People.besides(search(known, "mai"), known, found, "mai", answered = true)
        assertEquals(listOf("50"), besides.map { it.chat.id })
        assertEquals("picture" to "Hanoi", besides[0].run { chat.picture to about })
    }

    @Test
    fun `somebody with a nickname is found by the real name as well`() {
        val here = search(known, "tuan")
        assertTrue(here.isEmpty())
        val one = People.besides(here, known, listOf(Found("3", "Tuấn Lê", about = "Hue")), "tuan", answered = true).single()
        assertEquals("Captain" to "Tuấn Lê", one.chat.title to one.about)
    }

    @Test
    fun `until there is an answer only those stay who still fit`() {
        val found = listOf(Found("50", "Lan Phương"), Found("51", "Linh Lan"), Found("52", "Alan"))
        assertEquals(listOf("50"), People.besides(emptyList(), known, found, "lan ph", answered = false).map { it.chat.id })
        assertEquals("what Facebook means by it is its own thing", 3, People.besides(emptyList(), known, found, "lan ph", answered = true).size)
    }

    @Test
    fun `a group without a name is called after its people`() =
        assertEquals("Mai, Tuấn, Kiên, An", People.nameOf(listOf("Mai Phạm", "Tuấn Lê", "Kiên Đỗ", "An", "Long").map { Chat(it, it) }))

    private val normal = Chat("2", "Trip", group = true)
    private val self = Member("me", me = true)
    private val other = Member("1")

    @Test
    fun `only an admin manages a group`() {
        val mine = Rights.of(normal, listOf(self.copy(admin = true), other))
        assertTrue(mine.admins && mine.mayRemove(other) && mine.change && mine.picture)
        assertFalse("nobody removes themself, they leave", mine.mayRemove(self))
        val theirs = Rights.of(normal, listOf(self, other.copy(admin = true)))
        assertTrue("everybody may add people and name it", theirs.change)
        assertFalse(theirs.admins || theirs.mayRemove(other))
    }

    @Test
    fun `a normal group without an admin belongs to all, an encrypted one has not told yet`() {
        val people = listOf(self, other)
        assertTrue(Rights.of(normal, people).mayRemove(other))
        assertFalse(Rights.of(normal, people).admins)
        assertFalse(Rights.of(normal.copy(encrypted = true), people).mayRemove(other))
        assertFalse("not before it is known who is in it", Rights.of(normal, emptyList()).mayRemove(other))
    }

    @Test
    fun `an encrypted group has no picture to change`() = assertFalse(Rights.of(normal.copy(encrypted = true), listOf(self.copy(admin = true))).picture)

    @Test
    fun `who has left can change nothing, and a chat of two is no group`() {
        for (chat in listOf(normal.copy(left = true), Chat("1", "Mai"))) {
            val rights = Rights.of(chat, listOf(self.copy(admin = true), other))
            assertFalse(rights.change || rights.picture || rights.admins || rights.mayRemove(other))
        }
    }

    @Test
    fun groupsAreOnlyThereForWhoAsks() {
        val found = listOf(Found("1", "Hikers", group = true), Found("2", "Hikaru"))
        assertEquals(listOf("2"), People.besides(emptyList(), emptyList(), found, "hik", answered = true).map { it.chat.id })
        val all = People.besides(emptyList(), emptyList(), found, "hik", answered = true, groups = true)
        assertEquals(listOf("1" to true, "2" to false), all.map { it.chat.id to it.chat.group })
    }
}
