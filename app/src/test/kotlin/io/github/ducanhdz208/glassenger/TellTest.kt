package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Ear
import io.github.ducanhdz208.glassenger.core.Maker
import io.github.ducanhdz208.glassenger.core.Mark
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.News
import io.github.ducanhdz208.glassenger.core.Noise
import io.github.ducanhdz208.glassenger.core.Phone
import io.github.ducanhdz208.glassenger.core.Quiet
import io.github.ducanhdz208.glassenger.core.Reacted
import io.github.ducanhdz208.glassenger.core.Setup
import io.github.ducanhdz208.glassenger.core.Sound
import io.github.ducanhdz208.glassenger.core.Standstill
import io.github.ducanhdz208.glassenger.core.Step
import io.github.ducanhdz208.glassenger.core.Tell
import io.github.ducanhdz208.glassenger.core.Told
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

/** What is late and still news, and what is old. */
class EarTest {
    private val start = 1_000 * HOUR

    @Test
    fun `what comes out of the backup is no news`() {
        var ear = Ear().hears(start)
        for (minute in 1..30) ear = ear.hears(start + minute * MINUTE)
        val now = start + 30 * MINUTE
        assertTrue("said just now", now - 2_000 >= ear.floor(now))
        assertTrue("a few minutes late", now - 8 * MINUTE >= ear.floor(now))
        assertFalse("yesterday", now - 24 * HOUR >= ear.floor(now))
        assertFalse("before Glassenger began to listen", start - 11 * MINUTE >= Ear().hears(start).floor(start))
    }

    @Test
    fun `what was missed is caught up with`() {
        val evening = Ear().hears(start).hears(start + MINUTE)
        val morning = start + 9 * HOUR
        var ear = evening.hears(morning)
        val night = start + 4 * HOUR
        assertTrue(night >= ear.floor(morning))
        ear = ear.hears(morning + 20_000).hears(morning + 3 * MINUTE)
        assertTrue("the messages come a little after the connection", night >= ear.floor(morning + 3 * MINUTE))
        assertFalse("from before the night", start - HOUR >= ear.floor(morning + 3 * MINUTE))
        ear = ear.hears(morning + 7 * MINUTE).hears(morning + 11 * MINUTE)
        assertFalse("much later only a backup still brings them", night >= ear.floor(morning + 11 * MINUTE))
    }

    @Test
    fun `two breaks in a row belong together`() {
        val first = Ear().hears(start).hears(start + 3 * HOUR)
        val second = first.hears(start + 3 * HOUR + 6 * MINUTE)
        assertTrue(start + HOUR >= second.floor(start + 3 * HOUR + 6 * MINUTE))
    }

    @Test
    fun `a quiet hour does not swallow the message that ends it`() {
        val now = start + HOUR
        assertTrue(now - 1_000 >= Ear().hears(start).hears(now).floor(now))
    }

    @Test
    fun `a clock that is set back does no harm`() = assertEquals(start, Ear().hears(start).hears(start - HOUR).at)
}

class LoudTest {
    private val told = Told(since = 100)
    private val group = Chat("1", unread = true, activity = 900, group = true)
    private fun say(at: Long, kind: String = Message.TEXT, text: String = "$at", named: Boolean = false, mine: Boolean = false) = Message("$at", ts = at, kind = kind, text = text, named = named, mine = mine)

    @Test
    fun `a muted group is only heard when somebody calls`() {
        val muted = group.copy(muted = true)
        assertTrue(News.mayRing(muted, told, "/1"))
        assertFalse("a muted person is not", News.mayRing(muted.copy(group = false), told, "/1"))
        val news = listOf(say(200), say(300, named = true), say(400))
        assertEquals(listOf("300"), News.loud(muted, news, Tell()).map { it.id })
        assertTrue(News.loud(muted, news, Tell(mentions = false)).isEmpty())
        assertTrue("names are muted in this one", News.loud(muted.copy(namesMuted = true), news, Tell()).isEmpty())
        assertFalse(News.silenced(muted, Tell()))
        assertTrue("nothing to look for", News.silenced(muted, Tell(mentions = false)))
        assertTrue(News.silenced(muted.copy(namesMuted = true), Tell()))
        assertTrue(News.silenced(muted.copy(group = false), Tell()))
        assertFalse("namesMuted means nothing where the chat is not muted", News.silenced(group.copy(namesMuted = true), Tell()))
        assertEquals(news, News.loud(group, news, Tell()))
    }

    @Test
    fun `old chats that turn unread again stay quiet`() {
        assertFalse(News.mayRing(group, told, "/1", floor = 901))
        assertEquals(listOf("300"), News.of(listOf(say(200), say(300)), told, "/1", floor = 250).map { it.id })
    }

    @Test
    fun `calls that were taken are no news`() {
        val calls = listOf(say(200, Message.CALL, "Voice call\n3:20"), say(300, Message.CALL, "Missed voice call"), say(400, Message.CALL, "Bạn đã bỏ lỡ cuộc gọi"), say(500, Message.CALL, "Video call"))
        assertEquals(listOf("300", "400"), News.of(calls, told, "/1").map { it.id })
    }

    @Test
    fun `what is up follows the chat`() {
        val all = listOf(say(200), say(300), say(400))
        assertEquals("one that was read before is not dug up", listOf("300", "400"), News.shown(all, 300).map { it.id })
        assertEquals("unsent", listOf("400"), News.shown(all.map { if (it.ts == 300L) it.copy(kind = Message.UNSENT, text = "") else it }, 300).map { it.id })
        assertTrue("answered on another device", News.shown(all + say(500, mine = true), 300).isEmpty())
    }

    @Test
    fun `a message that is not here yet is waited for`() {
        assertFalse(News.isHere(group, listOf(say(800))))
        assertTrue(News.isHere(group, listOf(say(900))))
        assertFalse(News.isHere(group, emptyList()))
        assertTrue(News.isLate(listOf(say(900)), 900 + 2 * MINUTE))
        assertFalse(News.isLate(listOf(say(900)), 900 + 2_000))
    }

    @Test
    fun `words of a reaction are cut and hidden ones are counted`() {
        assertEquals("Reacted ❤️ to “yo”", News.words(Reacted("1", "a", emoji = "❤️", text = "yo")))
        assertTrue(News.words(Reacted("1", "a", emoji = "❤️", text = "long ".repeat(50))).length < 90)
        assertEquals(listOf("New message", "3 new messages"), listOf(News.hidden(1), News.hidden(3)))
    }

    @Test
    fun `nothing stays of an account that is gone`() {
        val left = Told(1, mapOf("/5" to 2, "-2/5" to 3, "-2/hearts" to 4), mapOf("" to Ear(1), "-2" to Ear(2))).without { it == "-2" }
        assertEquals(setOf("/5"), left.told.keys)
        assertEquals(setOf(""), left.ears.keys)
    }
}

class SetupTest {
    private val good = Phone(on = true, allowed = true, stays = true)

    @Test
    fun `makers are known by any of their names`() {
        assertEquals(Maker.VIVO, Maker.of("vivo", "vivo"))
        assertEquals(Maker.VIVO, Maker.of("vivo", "iQOO"))
        assertEquals(Maker.XIAOMI, Maker.of("Xiaomi", "POCO"))
        assertEquals(Maker.OPPO, Maker.of("OnePlus", "OnePlus"))
        assertEquals(Maker.HUAWEI, Maker.of("HONOR", "HONOR"))
        assertEquals(Maker.SAMSUNG, Maker.of("samsung", "samsung"))
        assertEquals(Maker.OTHER, Maker.of("Google", "google"))
    }

    @Test
    fun `where everything can be read nothing is left open`() {
        assertEquals(listOf(Step.ALLOWED, Step.STAYING, Step.SEEN, Step.CALLS), Setup.of(good).map { it.first })
        assertEquals(null, Setup.next(Setup.of(good)))
        assertEquals("All set", Setup.sum(Setup.of(good)))
    }

    @Test
    fun `it never says that something is on which it can't know`() {
        val vivo = good.copy(maker = Maker.VIVO)
        val steps = Setup.of(vivo).toMap()
        assertEquals(Mark.UNSURE, steps[Step.SEEN])
        assertEquals(Mark.UNSURE, steps[Step.AUTOSTART])
        assertEquals(Mark.UNSURE, steps[Step.POPUPS])
        assertEquals("Check", Setup.sum(Setup.of(vivo)))
        assertEquals(Mark.UNSURE, steps[Step.POWER])
        val looked = Setup.of(vivo, setOf(Step.POWER, Step.SEEN, Step.AUTOSTART, Step.POPUPS))
        assertEquals(Mark.LOOKED, looked.toMap()[Step.SEEN])
        assertEquals(Mark.LOOKED, looked.toMap()[Step.POPUPS])
        assertEquals(null, Setup.next(looked))
    }

    @Test
    fun `what is missing is asked for in order`() {
        val fresh = Phone(Maker.VIVO, rings = false)
        assertEquals(Step.ALLOWED, Setup.next(Setup.of(fresh)))
        assertEquals("3 missing", Setup.sum(Setup.of(fresh)))
        assertEquals(Step.STAYING, Setup.next(Setup.of(fresh.copy(on = true, allowed = true))))
        assertEquals(Step.POWER, Setup.next(Setup.of(fresh.copy(on = true, allowed = true, stays = true))))
        assertEquals(Step.SEEN, Setup.next(Setup.of(fresh.copy(on = true, allowed = true, stays = true), setOf(Step.POWER))))
        assertEquals(Mark.UNSURE, Setup.of(fresh).toMap()[Step.POPUPS])
        assertEquals(Mark.LOOKED, Setup.of(fresh, setOf(Step.POPUPS)).toMap()[Step.POPUPS])
    }

    @Test
    fun `a phone that held the app still is told so, even to somebody who has looked`() {
        val vivo = good.copy(maker = Maker.VIVO, froze = true)
        assertEquals(Mark.MISSING, Setup.of(vivo, Step.entries.toSet()).toMap()[Step.POWER])
        assertEquals("1 missing", Setup.sum(Setup.of(vivo, Step.entries.toSet())))
        assertEquals("other makers have no such page that is known", null, Setup.of(good.copy(froze = true)).toMap()[Step.POWER])
    }

    @Test
    fun `sleep is told from being held still`() {
        assertFalse("from one alarm to the next", Standstill.breaks(Standstill.EVERY + 30_000, alarm = true))
        assertTrue("two of them did not come", Standstill.breaks(3 * Standstill.EVERY, alarm = true))
        assertFalse("a phone in a pocket", Standstill.breaks(MINUTE, alarm = false))
        assertTrue(Standstill.breaks(3 * MINUTE, alarm = false))
        assertFalse(Standstill.froze(2 * Standstill.EVERY))
        assertTrue("a night", Standstill.froze(6 * HOUR))
    }

    @Test
    fun `a category without sound is named, and left alone once it was looked at`() {
        val mute = good.copy(sounds = false, pops = false)
        assertEquals(listOf("the banner", "the sound"), Setup.off(mute))
        assertEquals(Mark.MISSING, Setup.of(mute).toMap()[Step.SEEN])
        assertEquals("they may want it so", Mark.LOOKED, Setup.of(mute, setOf(Step.SEEN)).toMap()[Step.SEEN])
    }
}

class SoundTest {
    private val phone = Phone()
    private val own = Tell(own = true)

    @Test
    fun `Glassenger only sounds where it was asked to and the phone was silent`() {
        assertEquals(Noise.RING, Sound.own(own, phone, heard = false, Quiet()))
        assertEquals("never twice", Noise.NOTHING, Sound.own(own, phone, heard = true, Quiet()))
        assertEquals("not without being asked", Noise.NOTHING, Sound.own(Tell(), phone, heard = false, Quiet()))
        assertEquals("the category is silent on purpose", Noise.NOTHING, Sound.own(own, phone.copy(sounds = false), heard = false, Quiet()))
    }

    @Test
    fun `it keeps to how the phone is set`() {
        assertEquals(Noise.SHAKE, Sound.fit(Quiet(vibrates = true)))
        for (quiet in listOf(Quiet(silent = true), Quiet(disturb = false), Quiet(talking = true), Quiet(vibrates = true, talking = true))) assertEquals("$quiet", Noise.NOTHING, Sound.fit(quiet))
    }

    @Test
    fun `quiet hours may run past midnight`() {
        val night = Tell(hush = true)
        for (hour in listOf(22, 23, 0, 6)) assertTrue("$hour", night.hushedAt(hour))
        for (hour in listOf(7, 12, 21)) assertFalse("$hour", night.hushedAt(hour))
        val noon = Tell(hush = true, hushFrom = 12, hushUntil = 14)
        assertEquals(listOf(12, 13), (0..23).filter(noon::hushedAt))
        assertTrue("from and until the same hour is no time at all", (0..23).none(Tell(hush = true, hushFrom = 8, hushUntil = 8)::hushedAt))
        assertFalse("only when it is wanted", Tell().hushedAt(23))
    }
}
