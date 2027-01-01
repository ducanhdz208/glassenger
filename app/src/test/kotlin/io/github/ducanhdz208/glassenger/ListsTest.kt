package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.CallBook
import io.github.ducanhdz208.glassenger.core.Called
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Choices
import io.github.ducanhdz208.glassenger.core.Finds
import io.github.ducanhdz208.glassenger.core.Invites
import io.github.ducanhdz208.glassenger.core.Licences
import io.github.ducanhdz208.glassenger.core.OwnSettings
import io.github.ducanhdz208.glassenger.core.Signs
import io.github.ducanhdz208.glassenger.core.Swipe
import io.github.ducanhdz208.glassenger.core.choosing
import io.github.ducanhdz208.glassenger.core.of
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListsTest {
    private val width = 1000f
    private val button = 200f
    private fun rest(offset: Float, speed: Float = 0f) = Swipe.rest(offset, speed, width, button, fling = 1500f)

    @Test
    fun aFingerThatGoesUpOrDownIsTheLists() {
        assertEquals(Swipe.Claim.WAIT, Swipe.claim(5f, 5f, 16f))
        assertEquals(Swipe.Claim.LEAVE, Swipe.claim(10f, 20f, 16f))
        assertEquals(Swipe.Claim.LEAVE, Swipe.claim(-20f, 21f, 16f))
        assertEquals(Swipe.Claim.TAKE, Swipe.claim(-20f, 6f, 16f))
        // Neither one nor the other yet.
        assertEquals(Swipe.Claim.WAIT, Swipe.claim(17f, 15f, 16f))
    }

    @Test
    fun theEdgesBelongToTheStepBack() {
        assertTrue(Swipe.atEdge(10f, width, 60f, 60f))
        assertTrue(Swipe.atEdge(960f, width, 60f, 60f))
        assertFalse(Swipe.atEdge(500f, width, 60f, 60f))
        // With buttons to get around there are no such edges.
        assertFalse(Swipe.atEdge(1f, width, 0f, 0f))
    }

    @Test
    fun aChatIsOnlyPutAwayFromFarEnough() {
        assertEquals(Swipe.Rest.CLOSED, rest(-90f))
        assertEquals(Swipe.Rest.PUT, rest(-150f))
        assertEquals(Swipe.Rest.PUT, rest(-499f, speed = -5000f)) // a flick alone never does it
        assertEquals(Swipe.Rest.ARCHIVE, rest(-500f))
        assertEquals(Swipe.Rest.CLOSED, rest(-700f, speed = 2000f)) // flicked back
        assertTrue(Swipe.armed(-500f, width))
        assertFalse(Swipe.armed(500f, width))
    }

    @Test
    fun theOtherSideShowsItsButtons() {
        assertEquals(Swipe.Rest.CLOSED, rest(150f))
        assertEquals(Swipe.Rest.MARKS, rest(210f))
        assertEquals(Swipe.Rest.MARKS, rest(60f, speed = 2000f))
        assertEquals(Swipe.Rest.CLOSED, rest(390f, speed = -2000f))
        assertEquals(Swipe.Rest.CLOSED, rest(0f))
        assertEquals(300f, Swipe.follow(300f, width, button))
        assertEquals(420f, Swipe.follow(500f, width, button), 0.01f) // gives way less
        assertEquals(-width, Swipe.follow(-1200f, width, button))
    }

    @Test
    fun mutedChatsAskForNoNumber() {
        val chats = listOf(Chat("1", unread = true), Chat("2", unread = true, muted = true), Chat("3"))
        assertEquals(1, Signs.unread(chats))
        assertEquals("7", Signs.badge(7))
        assertEquals("99+", Signs.badge(140))
    }

    private fun at(day: Int, hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test
    fun itSaysUntilWhenAChatIsMuted() {
        val now = at(10, 12)
        assertEquals("Muted until you turn it back on", Signs.muted(-1, now, ZoneOffset.UTC))
        assertEquals("Muted", Signs.muted(0, now, ZoneOffset.UTC))
        assertEquals("Muted until 14:30", Signs.muted(at(10, 14, 30), now, ZoneOffset.UTC))
        assertEquals("Muted until tomorrow, 09:00", Signs.muted(at(11, 9), now, ZoneOffset.UTC))
        assertEquals("Muted until 14 Dec, 09:00", Signs.muted(at(14, 9), now, ZoneOffset.UTC))
    }

    private fun marked(text: String, words: String) = Finds.marks(text, words).map { text.substring(it) }

    @Test
    fun foundWordsAreMarkedWhateverTheirAccents() {
        assertEquals(listOf("Đức"), marked("Anh Đức ơi", "duc"))
        assertEquals(listOf("bài", "BÀI"), marked("bài tập và BÀI thi", "bai"))
        // An accent that is written as a sign of its own stays with its letter.
        assertEquals(listOf("cafe\u0301"), marked("a cafe\u0301 here", "cafe"))
        assertEquals(listOf("notes", "from"), marked("the notes from Friday", "from notes"))
        assertEquals(listOf("abcab"), marked("abcab", "abc cab"))
        assertEquals(listOf("lab"), marked("😂 lab 😂", "LAB"))
        assertEquals(emptyList<String>(), marked("nothing", " "))
    }

    @Test
    fun theLineBeginsShortlyBeforeTheFind() {
        assertEquals("short words", Finds.around("short words", "words"))
        val long = "one two three four five six seven eight nine ten eleven needle and more"
        val line = Finds.around(long, "needle", before = 12)
        assertEquals("…ten eleven needle and more", line)
        assertEquals("no such word here", Finds.around("no such\nword here", "xyz"))
    }

    @Test
    fun aSearchLeavesOutWhatIsOlder() {
        val now = 100L * 86_400_000
        assertEquals(0L, Finds.sieve("", "", Finds.Since.ALL, now).since)
        assertEquals(93L * 86_400_000, Finds.sieve("7", "Photo", Finds.Since.WEEK, now).since)
        assertEquals("7", Finds.sieve("7", "Photo", Finds.Since.WEEK, now).from)
    }

    @Test
    fun callsStandDayByDayTheLatestFirst() {
        val calls = listOf(Called("a", "1", at(9, 23)), Called("b", "1", at(10, 1)), Called("c", "2", at(10, 8), missed = true))
        val days = CallBook.days(calls, ZoneOffset.UTC)
        assertEquals(listOf(listOf("c", "b"), listOf("a")), days.map { day -> day.calls.map { it.id } })
        assertEquals("Missed voice call", CallBook.what(calls[2]))
        assertEquals("Video call, no answer", CallBook.what(Called("d", "1", video = true, mine = true, missed = true)))
        assertFalse(CallBook.lost(Called("d", "1", mine = true, missed = true)))
        assertEquals("Voice call, not connected", CallBook.what(Called("e", "1", mine = true, failed = true)))
        assertEquals("Incoming video call", CallBook.what(Called("e", "1", video = true)))
    }

    @Test
    fun onlyLinksIntoAGroupAreAskedAbout() {
        assertTrue(Invites.isGroupLink("https://m.me/j/AbC_d-1/"))
        assertTrue(Invites.isGroupLink("https://www.messenger.com/j/AbC123?x=1"))
        assertFalse(Invites.isGroupLink("https://m.me/somebody"))
        assertFalse(Invites.isGroupLink("https://example.com/j/AbC"))
        assertFalse(Invites.isGroupLink("https://m.me.example.com/j/AbC"))
        assertFalse(Invites.isGroupLink("https://m.me/j/"))
    }

    @Test
    fun linesOfALicenceRunOn() {
        assertEquals(listOf("GNU LICENSE", "one two three"), Licences.paragraphs("  GNU LICENSE\r\n\r\n one\ntwo\nthree\n\n\n"))
    }

    @Test
    fun anAccountFollowsTheOthersUnlessItWasToldOtherwise() {
        val all = Settings(active = true, receipts = false, notify = true)
        assertEquals(Choices(true, false, true), all.of("-2"))
        val one = all.choosing("-2", Choices(active = false, receipts = false, notify = true))
        assertEquals(OwnSettings(active = false), one.own["-2"])
        assertEquals(Choices(false, false, true), one.of("-2"))
        assertEquals(Choices(true, false, true), one.of(""))
        // What is as for all goes on following them, and an account without a word of its own is forgotten.
        assertTrue(one.choosing("-2", Choices(true, false, true)).own.isEmpty())
        assertFalse(one.copy(receipts = true).of("-2").active)
        assertTrue(one.copy(receipts = true).of("-2").receipts)
    }

    @Test
    fun settingsWithoutAWordOfTheAccountsStillOpen() {
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(Settings.serializer(), """{"active":false}""")
        assertTrue(old.own.isEmpty())
        assertFalse(old.of("-2").active)
    }
}
