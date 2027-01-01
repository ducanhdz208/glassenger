package io.github.ducanhdz208.glassenger

import android.app.NotificationManager
import android.media.AudioManager
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.call.CallPage
import io.github.ducanhdz208.glassenger.call.CallProcess
import io.github.ducanhdz208.glassenger.call.CallState
import io.github.ducanhdz208.glassenger.call.Wipes
import io.github.ducanhdz208.glassenger.call.Callee
import io.github.ducanhdz208.glassenger.call.Errand
import io.github.ducanhdz208.glassenger.call.Errand.Fate
import io.github.ducanhdz208.glassenger.call.Floating
import io.github.ducanhdz208.glassenger.call.CallPage.Door
import io.github.ducanhdz208.glassenger.call.CallPage.Phase
import io.github.ducanhdz208.glassenger.call.CallPage.Sight
import io.github.ducanhdz208.glassenger.call.HeadStart
import io.github.ducanhdz208.glassenger.call.Opener
import io.github.ducanhdz208.glassenger.call.Opener.Move
import io.github.ducanhdz208.glassenger.call.Pulse
import io.github.ducanhdz208.glassenger.call.Ringing
import io.github.ducanhdz208.glassenger.call.Tones
import io.github.ducanhdz208.glassenger.call.Wish
import io.github.ducanhdz208.glassenger.call.Wish.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallTest {
    @Test
    fun `the page is asked for one person and an encrypted call`() {
        val page = CallPage.begins("200", video = false, call = 5, nonce = "ab")
        assertTrue(page, "users_to_ring%5B0%5D=200" in page && "is_e2ee_mandated=true" in page && "has_video=false" in page && "'ab':'true'" in page)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `nothing but a number gets into the page`() { CallPage.begins("200'+alert(1)+'", video = false) }

    @Test
    fun `a ring is only handed on when it looks like one`() {
        assertNull(CallPage.handOn("\"\""))
        assertNull(CallPage.handOn("\"" + "A".repeat(120) + "\");alert(1)//\""))
        assertEquals("window.glassengerRing&&window.glassengerRing(\"" + "A".repeat(120) + "\")", CallPage.handOn("\"" + "A".repeat(120) + "\""))
    }

    @Test
    fun `how long it lasted`() = assertEquals(listOf("0:00", "1:05", "1:00:09"), listOf(0L, 65_000L, 3_609_000L).map(CallPage::length))

    private fun page(on: Boolean) = """{"start":false,"end":true,"redial":false,"muted":false,"camera":false,"cameraReady":true,"rings":false,"on":$on,"text":"","video":{}}"""

    @Test
    fun `a call goes from opening to its end`() {
        val opening = CallPage.read("""{"start":true,"end":false}""", Phase.OPENING)
        assertEquals(Phase.OPENING, opening.phase)
        assertTrue(opening.start)
        assertEquals(Phase.CALLING, CallPage.read(page(false), Phase.OPENING).phase)
        assertEquals(Phase.TALKING, CallPage.read(page(true), Phase.CALLING).phase)
        assertEquals("a gap in the connection is no new ringing", Phase.TALKING, CallPage.read(page(false), Phase.TALKING).phase)
        val over = CallPage.read("""{"redial":true,"text":"Mai\nNo answer"}""", Phase.CALLING)
        assertEquals(Phase.ENDED to "No answer", over.phase to over.reason)
    }

    @Test
    fun `a page that says that the call is over is believed without a button to call again`() {
        assertEquals(Phase.ENDED, CallPage.read("""{"text":"Mai\nCall ended"}""", Phase.TALKING).phase)
        assertEquals(Phase.ENDED, CallPage.read("""{"text":"Mai\nCuộc gọi đã kết thúc"}""", Phase.CALLING).phase)
        assertEquals("while there is a button to end it, it goes on", Phase.TALKING, CallPage.read("""{"end":true,"text":"Call ended"}""", Phase.TALKING).phase)
        assertEquals("the page of an older call", Phase.OPENING, CallPage.read("""{"start":true,"text":"Call ended"}""", Phase.OPENING).phase)
    }

    @Test
    fun `whoever is turned down gets no screen to read, and whoever is not heard does`() {
        fun out(reason: String?, rang: Long, talked: Boolean = false) = CallPage.ending(reason, incoming = false, talked, rang)
        assertEquals(CallPage.Ending(CallPage.DECLINED, brief = true), out(CallPage.DECLINED, 4_000))
        assertEquals("the page has only one word for both", CallPage.Ending(CallPage.UNHEARD, brief = true), out(CallPage.UNHEARD, 4_000))
        assertEquals(CallPage.Ending(CallPage.UNHEARD, brief = false), out(CallPage.UNHEARD, 55_000))
        assertEquals("it rang to the end", CallPage.Ending(CallPage.UNHEARD, brief = false), out(CallPage.DECLINED, 55_000))
        assertEquals(CallPage.Ending(CallPage.BUSY, brief = false), out(CallPage.BUSY, 4_000))
        assertEquals("they talked", CallPage.Ending(CallPage.OVER, brief = true), out(CallPage.DECLINED, 4_000, talked = true))
        assertEquals("the caller gave up just then", CallPage.Ending(CallPage.OVER, brief = true), CallPage.ending(CallPage.DECLINED, incoming = true, talked = false, 0))
        assertEquals(CallPage.Ending(CallPage.UNSTARTED, brief = false), CallPage.ending(CallPage.UNSTARTED, incoming = true, talked = false, 0))
    }

    @Test
    fun `a page that says nothing changes nothing`() {
        for (words in listOf(null, "null", "", "<html>")) assertEquals(Phase.CALLING, CallPage.read(words, Phase.CALLING).phase)
    }

    @Test
    fun `vietnamese call endings and labels are recognized`() {
        val noAnswer = CallPage.read("""{"redial":true,"text":"Mai\nKhông trả lời"}""", Phase.CALLING)
        assertEquals(Phase.ENDED to "No answer", noAnswer.phase to noAnswer.reason)
        val busy = CallPage.read("""{"redial":true,"text":"Mai đang trong cuộc gọi khác"}""", Phase.CALLING)
        assertEquals(Phase.ENDED to "In another call", busy.phase to busy.reason)
        assertTrue(CallPage.WORDS.contains("bắt đầu", ignoreCase = true))
        assertTrue(CallPage.WORDS.contains("kết thúc", ignoreCase = true))
        assertTrue(CallPage.tap(CallPage.Tap.ACCEPT).contains("chấp nhận", ignoreCase = true))
    }

    @Test
    fun `camera toggle labels match english and vietnamese variants`() {
        val on = Regex("^(${CallPage.Tap.CAMERA_ON.label})$", RegexOption.IGNORE_CASE)
        val off = Regex("^(${CallPage.Tap.CAMERA_OFF.label})$", RegexOption.IGNORE_CASE)
        for (s in listOf("Turn on video", "Turn on camera", "Turn camera on", "Start video", "Enable camera", "Bật video", "Bật camera", "Bật máy ảnh")) {
            assertTrue("expected CAMERA_ON to match '$s'", on.matches(s))
        }
        for (s in listOf("Turn off video", "Turn off camera", "Turn camera off", "Stop video", "Disable camera", "Tắt video", "Tắt camera", "Tắt máy ảnh")) {
            assertTrue("expected CAMERA_OFF to match '$s'", off.matches(s))
        }
    }

    @Test
    fun `e2ee nonce seed script works on redirected web facebook origin`() {
        val seed = CallPage.seedE2ee("ab12")
        assertTrue(seed, "isE2eeMandated" in seed && "'ab12':'true'" in seed)
        assertTrue(CallPage.isAllowedHost("web.facebook.com"))
        assertTrue(CallPage.isAllowedHost("www.messenger.com"))
        assertTrue(!CallPage.isAllowedHost("evilfacebook.com"))
    }

    @Test
    fun `the button of a chat is the one that calls, not an older call`() {
        fun fits(tap: CallPage.Tap, label: String) = Regex("^(${tap.label})$", RegexOption.IGNORE_CASE).matches(label)
        for (label in listOf("Start a voice call", "Voice call", "Audio call", "Bắt đầu cuộc gọi thoại", "Gọi thoại")) assertTrue(label, fits(CallPage.Tap.DIAL, label) && !fits(CallPage.Tap.DIAL_VIDEO, label))
        for (label in listOf("Start a video call", "Video call", "Gọi video")) assertTrue(label, fits(CallPage.Tap.DIAL_VIDEO, label) && !fits(CallPage.Tap.DIAL, label))
        for (label in listOf("Call back", "Missed voice call", "Audio call\n5 mins", "Call again", "End call")) assertFalse(label, fits(CallPage.Tap.DIAL, label) || fits(CallPage.Tap.DIAL_VIDEO, label))
        assertEquals("window.glassengerPage?glassengerPage.look(glassengerSaid,null,false):null", CallPage.look(null))
        assertEquals("window.glassengerPage?glassengerPage.look(glassengerSaid,'accept',true):null", CallPage.look(CallPage.Tap.ACCEPT))
        assertEquals("window.glassengerPage?glassengerPage.look(glassengerSaid,'dial',false):null", CallPage.look(CallPage.Tap.DIAL))
    }

    @Test
    fun `where there is another way the button is pressed twice at most`() {
        val opener = Opener(0, true, presses = 2)
        val done = watch(opener, 60_000) { _, _ -> Sight(open) }
        assertEquals(listOf(Move.CLICK, Move.FINGER, Move.GIVE_UP), done.map { it.second })
        assertTrue(done.toString(), done.last().first < 8_000 && !opener.joined)
        val rang = Opener(0, true, presses = 2)
        watch(rang, 60_000) { now, _ -> if (now in 3_000..6_000) Sight(open.copy(ready = false), live = 1) else Sight(open) }
        assertTrue("a phone may have rung, so nothing else may call", rang.joined)
    }

    @Test
    fun `a connection that stands is a call, whatever its button is called`() {
        assertEquals(Phase.TALKING, CallPage.read("""{"start":false,"end":false,"on":true}""", Phase.OPENING).phase)
        assertEquals("not while the page still asks", Phase.OPENING, CallPage.read("""{"start":true,"end":false,"on":true}""", Phase.OPENING).phase)
    }

    @Test
    fun `the log says what a page looks like, and never a word of it`() {
        val sight = CallPage.read(
            """{"start":true,"door":{"ready":false,"taken":false,"free":true,"x":0.5,"y":1.2},"signs":["start","close","Mai Phạm"],"strange":3,"dialogs":1,"live":2,"states":{"connecting":1,"closed":4,"Mai":1},
            "mic":{"asked":2,"given":0,"refused":2,"why":"NotAllowedError"},"host":"web.facebook.com","lang":"vi-VN","loaded":true,"text":"Mai Phạm 0912345678"}""",
            Phase.OPENING,
        ).sight
        assertEquals(Door(ready = false, taken = false, free = true, x = 0.5f, y = 1.2f), sight.door)
        assertEquals(
            "on web in vi; buttons: start close and 3 others; the button is off, not taken by the scripts yet; 1 questions; microphone asked for 2, given 0, refused 2 (NotAllowedError); connections: 1 connecting, 4 closed",
            CallPage.tells(sight),
        )
        val stuck = CallPage.read("""{"start":true,"text":"Mai Phạm\nSomething went wrong. Please try again","loaded":true,"host":"www.facebook.com"}""", Phase.OPENING).sight
        assertTrue(CallPage.tells(stuck), CallPage.tells(stuck).endsWith("; says: went wrong, try again"))
        val strange = CallPage.read("""{"host":"mai.example.com","lang":"<b>","mic":{"asked":1,"refused":1,"why":"Mai said no"}}""", Phase.OPENING).sight
        assertEquals("on elsewhere, still loading; buttons: none known and 0 others; microphone asked for 1, given 0, refused 1 (another problem); connections: none", CallPage.tells(strange))
    }

    @Test
    fun `what a page complains of is known by its kind only`() {
        assertEquals("React 418", CallPage.mishap("Uncaught Error: Minified React error #418; visit https://reactjs.org/docs/error-decoder.html?invariant=418&args[]=Mai"))
        assertEquals("not allowed: microphone", CallPage.mishap("Permissions policy violation: microphone is not allowed in this document."))
        assertEquals("not allowed: something else", CallPage.mishap("Permissions policy violation: mai is not allowed in this document."))
        assertEquals("SecurityError", CallPage.mishap("Uncaught SecurityError: Failed to read the 'localStorage' property from 'Window'"))
        assertNull(CallPage.mishap("Mai Phạm is not here"))
        assertEquals("invariant 18600", CallPage.mishap("Uncaught Error: Minified invariant #18600; Mai"))
        assertEquals("…", CallPage.masked("Mai Phạm 0912345678"))
        assertEquals("ErrorUtils caught an error … find thread for … in ZenonCallsManager code 1357", CallPage.masked("ErrorUtils caught an error: Couldst find thread for Mai Phạm 100012345678901 in ZenonCallsManager, code 1357"))
        assertEquals("no year, no price", "… in …", CallPage.masked("Mai1 in 2024 https://a.b/c"))
        assertEquals("search chats", CallPage.known("Search chats"))
        assertNull(CallPage.known("Chat with Mai"))
        assertNull(CallPage.known("Mai"))
    }

    private val open = Door(ready = true, taken = true, free = true, x = 0.5f, y = 1f)

    /** Looks at a page that shows [what] every 400 ms, as CallBrowser does, and writes down what was done when. */
    private fun watch(opener: Opener, until: Long, from: Long = 400, what: (Long, Int) -> Sight): List<Pair<Long, Move>> {
        val done = ArrayList<Pair<Long, Move>>()
        for (now in from..until step 400) {
            val move = opener.next(what(now, opener.pressed), now)
            if (move != Move.WAIT) done += now to move
            if (move == Move.GIVE_UP) break
        }
        return done
    }

    @Test
    fun `a page that is ready is pressed once`() {
        val done = watch(Opener(0, true), 60_000) { now, pressed -> if (pressed == 0) Sight(open) else if (now < 4_000) Sight(open, asked = 1) else Sight(asked = 1, given = 1, live = 1) }
        assertEquals(listOf(Move.CLICK), done.map { it.second }.dropLast(1))
        assertEquals("connecting has an end too", Move.GIVE_UP, done.last().second)
    }

    @Test
    fun `a button is not pressed before the scripts have it, or while it is off`() {
        val late = watch(Opener(0, true), 5_000) { now, _ -> Sight(open.copy(taken = now >= 2_400)) }
        assertEquals(2_400L to Move.CLICK, late.first())
        val off = watch(Opener(0, true), 9_000) { now, _ -> Sight(open.copy(ready = now >= 7_000)) }
        assertTrue(off.toString(), off.first().first >= 7_000)
        val mute = watch(Opener(0, true), 5_000) { _, _ -> Sight(open.copy(taken = false)) }
        assertTrue("one that shows no scripts is tried after a while: $mute", mute.first().first in 3_000..4_400)
    }

    @Test
    fun `a click that does nothing is followed by a finger, a handful of times, and then by the end`() {
        val opener = Opener(0, true)
        val done = watch(opener, 60_000) { _, _ -> Sight(open) }
        assertEquals(listOf(Move.CLICK, Move.FINGER, Move.CLICK, Move.FINGER, Move.CLICK, Move.GIVE_UP), done.map { it.second })
        assertTrue(done.toString(), done.zipWithNext { a, b -> b.first - a.first }.all { it >= 2_500 } && done.last().first < 30_000)
        assertEquals("Could not connect", opener.why(Sight(open)))
        val covered = watch(Opener(0, true), 60_000) { _, _ -> Sight(open.copy(free = false)) }
        assertFalse("a finger would press what lies above", covered.any { it.second == Move.FINGER })
    }

    @Test
    fun `nobody is rung twice`() {
        // The connection was there, and the page shows its first button again.
        val again = watch(Opener(0, true), 60_000) { now, _ -> if (now in 3_000..6_000) Sight(open.copy(ready = false), live = 1) else Sight(open) }
        assertEquals(listOf(Move.CLICK, Move.GIVE_UP), again.map { it.second })
        // Nothing but waiting, for as long as the page is at work.
        val busy = watch(Opener(0, true), 29_000) { _, pressed -> if (pressed == 0) Sight(open) else Sight(open.copy(ready = false)) }
        assertEquals(1, busy.size)
        val asking = watch(Opener(0, true), 29_000) { _, pressed -> if (pressed == 0) Sight(open) else Sight(open, asked = 1) }
        assertEquals("the phone asks for the microphone", 1, asking.size)
    }

    @Test
    fun `after the microphone alone it may be pressed again, later`() {
        val done = watch(Opener(0, true), 12_000) { _, pressed -> if (pressed == 0) Sight(open) else Sight(open, asked = 1, given = 1) }
        assertEquals(2, done.size)
        assertTrue(done.toString(), done[1].first - done[0].first >= 8_000)
    }

    @Test
    fun `a question in the way is put away, but not without need`() {
        val asked = watch(Opener(0, true), 8_000) { now, _ -> if (now < 3_000) Sight(open.copy(free = false), aside = true) else Sight(open) }
        assertEquals(Move.CLEAR, asked.first { it.second != Move.CLICK }.second)
        assertFalse(watch(Opener(0, true), 1_000) { _, _ -> Sight(open, aside = true) }.any { it.second == Move.CLEAR })
        assertFalse("never in the page that rings", watch(Opener(0, false), 20_000) { _, _ -> Sight(aside = true) }.any { it.second == Move.CLEAR })
        assertEquals("three at most", 3, watch(Opener(0, true), 29_000) { _, _ -> Sight(aside = true) }.count { it.second == Move.CLEAR })
    }

    @Test
    fun `a page that never comes is given up with a reason`() {
        val opener = Opener(0, true)
        val done = watch(opener, 60_000) { _, _ -> Sight() }
        assertEquals(1, done.size)
        assertTrue(done.toString(), done[0].second == Move.GIVE_UP && done[0].first in 45_000..46_000)
        assertEquals("Facebook's call page did not open", opener.why(Sight()))
        assertEquals("The microphone could not be used", opener.why(Sight(open, asked = 1, refused = 1, why = "NotAllowedError")))
        assertEquals("Another app is using the microphone", opener.why(Sight(open, asked = 1, refused = 1, why = "NotReadableError")))
    }

    @Test
    fun `ringing goes by how the phone is set`() {
        val all = NotificationManager.INTERRUPTION_FILTER_ALL
        assertEquals(Ringing(sound = true, shake = true, system = false), Ringing.of(AudioManager.RINGER_MODE_NORMAL, all, talking = false))
        assertEquals(Ringing(sound = false, shake = true, system = false), Ringing.of(AudioManager.RINGER_MODE_VIBRATE, all, talking = false))
        assertEquals(Ringing(sound = false, shake = false, system = false), Ringing.of(AudioManager.RINGER_MODE_SILENT, all, talking = false))
        assertEquals("not into another call", Ringing(sound = false, shake = true, system = false), Ringing.of(AudioManager.RINGER_MODE_NORMAL, all, talking = true))
        assertTrue("Android decides during Do Not Disturb", Ringing.of(AudioManager.RINGER_MODE_NORMAL, NotificationManager.INTERRUPTION_FILTER_PRIORITY, talking = false).system)
    }

    @Test
    fun `tones begin and end in silence, or they would click`() {
        for (notes in listOf(Tones.BUSY, Tones.COMES, Tones.GOES)) {
            val all = Tones.samples(notes)
            assertEquals(notes.sumOf { it.millis * Tones.RATE / 1_000 }, all.size)
            assertEquals(0 to 0, all.first().toInt() to all.last().toInt())
            assertTrue(all.maxOf { kotlin.math.abs(it.toInt()) } in 8_000..10_000)
            assertTrue("a jump", (1 until all.size).all { kotlin.math.abs(all[it] - all[it - 1]) < 4_000 })
        }
    }

    @Test
    fun `a press that brings a mistake and nothing else is not repeated`() {
        val opener = Opener(0, true, presses = 2)
        val done = ArrayList<Pair<Long, Move>>()
        for (now in 200L..10_000L step 200) {
            val move = opener.next(Sight(open), now, moaned = if (opener.pressed > 0) 700 else 0)
            if (move != Move.WAIT) done += now to move
            if (move == Move.GIVE_UP) break
        }
        assertEquals(listOf(Move.CLICK, Move.GIVE_UP), done.map { it.second })
        assertTrue(done.toString(), done[1].first - done[0].first < 2_000)
        val early = Opener(0, true, presses = 2)
        assertTrue("a mistake from before the press says nothing", (200L..3_800L step 200).map { early.next(Sight(open), it, moaned = 100) }.contains(Move.FINGER))
    }

    @Test
    fun `a call that Messenger tells of twice stands there once`() {
        fun call(id: String, at: Long, text: String) = Message(id, kind = Message.CALL, text = text, ts = at)
        val long = call("call:1", 1_000_000, "Video call\n6:49")
        val card = call("m1", 1_030_000, "Video call")
        assertEquals(listOf("call:1"), Talk.once(listOf(long, card)).map { it.id })
        assertEquals("a card from the beginning of it", listOf("call:1"), Talk.once(listOf(card.copy(ts = 600_000), long)).map { it.id })
        assertEquals("another call, much later", 2, Talk.once(listOf(long, card.copy(ts = 2_000_000))).size)
        assertEquals("two calls have two cards", 2, Talk.once(listOf(long, card, call("call:2", 1_090_000, "Video call\nNo answer"), card.copy(id = "m2", ts = 1_091_000))).size)
        assertEquals("a card alone stays", 1, Talk.once(listOf(card)).size)
        val words = Message("t", text = "hi", ts = 1_010_000)
        assertEquals(listOf("call:1", "t"), Talk.once(listOf(long, words, card)).map { it.id })
    }

    @Test
    fun `the card of a call does not belong to one that never got out`() {
        val failed = Message("call:failed/1000", ts = 1_000, mine = true, kind = Message.CALL, text = "Voice call\nCould not connect")
        val card = Message("card", ts = 9_000, mine = true, kind = Message.CALL, text = "Voice call")
        assertEquals(listOf(failed, card), Talk.once(listOf(failed, card)))
    }

    @Test
    fun `who answered whom`() {
        assertEquals("You replied to Mai", Talk.replied(Message("1", mine = true, replySender = "Mai"), "Mai"))
        assertEquals("Mai replied to you", Talk.replied(Message("1", sender = "Mai Phạm", replySender = "you"), "Mai"))
        assertEquals("Tuấn replied to Mai", Talk.replied(Message("1", sender = "Tuấn Lê", replySender = "Mai"), "Trip"))
        assertEquals("Mai replied", Talk.replied(Message("1"), "Mai"))
        assertEquals("Big Boss replied to you", Talk.replied(Message("1", sender = "Big Boss", called = "Big Boss", replySender = "you"), "Trip"))
        assertEquals("An replied to you", Talk.replied(Message("1", sender = "Lê Văn An", replySender = "you"), "Trip"))
    }

    @Test
    fun `a person is called by their own name, also where that of the family comes first`() {
        for ((name, short) in listOf(
            "Lê Văn An" to "An", "An Lê" to "An", "Nguyễn Hà" to "Hà", "Nam Nguyen" to "Nam", "Hoàng Lê" to "Hoàng", "Hoàng Minh Đức" to "Đức",
            "Vũ Trần" to "Vũ", "Mai Phạm" to "Mai", "Mia Parker" to "Mia", "Nora" to "Nora", "Lê" to "Lê", "  " to "", "" to "",
        )) assertEquals(name, short, Talk.first(name))
    }

    @Test
    fun `a call is prepared on a guess only for somebody who was called lately, and not often`() {
        val day = 86_400_000L
        val now = 100 * day
        assertTrue(HeadStart.likely(now - day, 0, now))
        assertFalse("never called", HeadStart.likely(0, 0, now))
        assertFalse("they have only just hung up", HeadStart.likely(now - 5_000, 0, now))
        assertTrue("a call that nobody took is put down as of a minute ago, to be called back at once", HeadStart.likely(now - 60_000, 0, now))
        assertFalse("long ago", HeadStart.likely(now - 31 * day, 0, now))
        assertFalse("just guessed", HeadStart.likely(now - day, now - 60_000, now))
    }

    @Test
    fun `the page's ringing is taken only when it is a file`() {
        assertNull(CallPage.tune("\"\""))
        assertNull(CallPage.tune("\"" + "A".repeat(300) + "<script>\""))
        fun handed(file: ByteArray) = CallPage.tune("\"" + java.util.Base64.getEncoder().encodeToString(file) + "\"")
        assertEquals(600, handed("OggS".toByteArray().copyOf(600))!!.size)
        assertNull("no sound", handed(ByteArray(600)))
        assertNull("too short to be one", handed("OggS".toByteArray().copyOf(400)))
    }

    @Test
    fun `only what begins like a sound goes to the player`() {
        fun begins(vararg bytes: Int) = CallPage.isSound(ByteArray(64).also { file -> bytes.forEachIndexed { i, one -> file[i] = one.toByte() } })
        fun words(first: String, at8: String = "", from: Int = 0) = CallPage.isSound(ByteArray(64).also {
            first.toByteArray().copyInto(it, from)
            at8.toByteArray().copyInto(it, 8)
        })
        assertTrue(words("OggS"))
        assertTrue(words("ID3"))
        assertTrue(words("ftypM4A ", from = 4))
        assertTrue(words("RIFF", at8 = "WAVE"))
        assertTrue("WebM", begins(0x1A, 0x45, 0xDF, 0xA3))
        assertTrue("an MP3 without a note about itself", begins(0xFF, 0xFB, 0x90, 0x00))
        assertFalse("a picture", words("RIFF", at8 = "WEBP"))
        assertFalse("a JPEG", begins(0xFF, 0xD8, 0xFF, 0xE0))
        assertFalse("a page", words("<!DOCTYPE html>"))
        assertFalse(begins(0x50, 0x4B, 0x03, 0x04))
        assertFalse(CallPage.isSound("OggS".toByteArray()))
    }

    @Test
    fun `the page's ringing is only fetched from Facebook or from the page itself`() {
        val from = Regex(CallPage.SOUNDS, RegexOption.IGNORE_CASE)
        fun may(address: String) = from.containsMatchIn(address)
        assertTrue(may("https://static.xx.fbcdn.net/rsrc.php/v4/a.ogg"))
        assertTrue(may("https://www.facebook.com/sounds/ring.mp3"))
        assertTrue(may("https://web.facebook.com:443/a"))
        assertTrue(may("https://www.messenger.com/a.mp4"))
        assertTrue(may("blob:https://www.facebook.com/0b1c"))
        assertTrue(may("data:audio/wav;base64,AAAA"))
        for (other in listOf(
            "http://static.xx.fbcdn.net/a.ogg", "https://example.com/a.ogg", "https://evilfbcdn.net/a", "https://fbcdn.net.example.com/a", "https://example.com/?https://www.facebook.com/",
            "https://www.facebook.com@example.com/a", "https://www.facebook.com:8080/a", "file:///etc/hosts", "",
        )) assertFalse(other, may(other))
        assertTrue("call_page.js finds it with the labels", "sounds:/${CallPage.SOUNDS}/i};" in CallPage.WORDS)
    }

    @Test
    fun `only the pages of calls may hear and see`() {
        for (host in listOf("www.facebook.com", "web.facebook.com", "facebook.com", "m.facebook.com", "www.messenger.com", "messenger.com", "WWW.Facebook.com.")) {
            assertTrue(host, CallPage.mayHear("https", host, -1))
        }
        assertTrue(CallPage.mayHear("https", "www.facebook.com", 443))
        for (host in listOf("apps.facebook.com", "meta.com", "www.meta.com", "evilfacebook.com", "facebook.com.example.com", "", null)) assertFalse("$host", CallPage.mayHear("https", host, -1))
        assertFalse(CallPage.mayHear("http", "www.facebook.com", -1))
        assertFalse(CallPage.mayHear("https", "www.facebook.com", 8443))
        // Both addresses at which calls are opened.
        for (home in listOf(CallPage.HOME, CallPage.WEB)) assertTrue(home, CallPage.mayHear("https", java.net.URI(home).host, -1))
    }

    @Test
    fun `a cookie says one thing, and the secret ones are kept from scripts`() {
        assertEquals("c_user=123; Domain=.facebook.com; Path=/; Secure", CallPage.cookie("c_user", "123"))
        assertEquals("xs=12%3Aab; Domain=.facebook.com; Path=/; Secure; HttpOnly", CallPage.cookie("xs", "12%3Aab"))
        for (name in listOf("datr", "sb", "fr")) assertTrue(name, CallPage.cookie(name, "a")!!.endsWith("; HttpOnly"))
        assertEquals("locale=en_US; Domain=.facebook.com; Path=/; Secure", CallPage.cookie("locale", "en_US"))
        assertNull(CallPage.cookie("xs", "a; Domain=example.com"))
        assertNull(CallPage.cookie("x;s", "a"))
        assertNull(CallPage.cookie("a=b", "c"))
        assertNull(CallPage.cookie("", "a"))
        assertNull(CallPage.cookie("a", "b\r\nc"))
        assertNull(CallPage.cookie("a\n", "b"))
    }

    @Test
    fun `the process waits until the login is out of the browser, but not for ever`() {
        val wipes = Wipes(longest = 3_000)
        assertFalse(wipes.pending(0))
        wipes.begins(1_000)
        assertTrue(wipes.pending(1_700))
        wipes.done()
        assertFalse(wipes.pending(1_700))
        wipes.begins(5_000)
        wipes.begins(5_100)
        wipes.done()
        assertTrue("one of two is still going", wipes.pending(5_200))
        assertFalse("no word came", wipes.pending(8_100))
        wipes.done()
        wipes.done()
        wipes.begins(9_000)
        assertTrue(wipes.pending(9_100))
    }

    @Test
    fun `what is played over and over has no seam`() {
        for ((strokes, millis) in listOf(Tones.RINGBACK to Tones.RINGING)) {
            val all = Tones.samples(strokes, millis)
            assertEquals(millis * Tones.RATE / 1_000, all.size)
            assertEquals(0 to 0, all.first().toInt() to all.last().toInt())
            assertTrue("a jump", (1 until all.size).all { kotlin.math.abs(all[it] - all[it - 1]) < 9_000 })
            assertTrue("never cut at the top", all.maxOf { kotlin.math.abs(it.toInt()) } in 2_000..26_000)
            assertTrue("quiet before it begins again", all.takeLast(all.size / 8).maxOf { kotlin.math.abs(it.toInt()) } < 900)
        }
    }

    private fun at(phase: Phase, on: Boolean = false, end: Boolean = false, live: Int = 0) = CallPage.Reading(phase, known = true, on = on, end = end, sight = Sight(live = live))

    @Test
    fun `a call that rings for ever is given up`() {
        val out = Pulse(incoming = false)
        assertNull(out.stops(at(Phase.CALLING, end = true), 1_000))
        assertNull(out.stops(at(Phase.CALLING, end = true), 121_000))
        assertEquals("No answer", out.stops(at(Phase.CALLING, end = true), 121_001))
        val into = Pulse(incoming = true)
        assertNull(into.stops(at(Phase.CALLING, end = true), 1_000))
        assertEquals("Could not connect", into.stops(at(Phase.CALLING, end = true), 41_001))
    }

    @Test
    fun `a call that fades away is over`() {
        val ringing = Pulse(incoming = false)
        assertNull(ringing.stops(at(Phase.CALLING), 1_000))
        assertNull(ringing.stops(at(Phase.CALLING), 6_000))
        assertEquals("Call ended", ringing.stops(at(Phase.CALLING), 6_001))
        val talking = Pulse(incoming = false)
        assertNull(talking.stops(at(Phase.TALKING), 1_000))
        assertNull("a connection that lives is a call", talking.stops(at(Phase.TALKING, live = 1), 9_000))
        assertNull("so the time starts anew", talking.stops(at(Phase.TALKING), 12_000))
        assertNull(talking.stops(at(Phase.TALKING), 15_000))
        assertEquals("Call ended", talking.stops(at(Phase.TALKING), 15_001))
    }

    @Test
    fun `a connection may be gone for a while, but not for good`() {
        val pulse = Pulse(incoming = false)
        assertNull(pulse.stops(at(Phase.TALKING, end = true), 1_000))
        assertNull(pulse.stops(at(Phase.TALKING, end = true, on = true), 50_000))
        assertNull(pulse.stops(at(Phase.TALKING, end = true), 60_000))
        assertNull(pulse.stops(at(Phase.TALKING, end = true), 120_000))
        assertEquals("The connection was lost", pulse.stops(at(Phase.TALKING, end = true), 120_001))
        assertNull("a page that says nothing decides nothing", pulse.stops(CallPage.Reading(Phase.TALKING), 900_000))
    }

    @Test
    fun `only the ring itself keeps its line`() {
        val ring = Errand("a", "200", incoming = true)
        assertEquals(Fate.USED, ring.fate(ring, spent = false, taken = false))
        assertEquals(Fate.BUSY, ring.fate(ring.copy(peer = "300"), spent = false, taken = true))
        assertEquals("nothing left to keep", Fate.CLOSED, ring.fate(ring, spent = true, taken = true))
        assertEquals("another one rings", Fate.CLOSED, ring.fate(ring.copy(peer = "300"), spent = false, taken = false))
        assertEquals("the same person, another account", Fate.CLOSED, ring.fate(ring.copy(account = "b"), spent = false, taken = false))
        assertEquals("one's own call", Fate.CLOSED, ring.fate(ring.copy(incoming = false), spent = false, taken = false))
    }

    @Test
    fun `a line that was prepared is for the same call only, and once`() {
        val early = Errand("a", "200", incoming = false)
        assertEquals(Fate.USED, early.fate(early, spent = false, taken = false))
        assertEquals("the next call", Fate.CLOSED, early.fate(early, spent = false, taken = true))
        assertEquals("the page failed meanwhile", Fate.CLOSED, early.fate(early, spent = true, taken = false))
        assertEquals("with pictures it is another page", Fate.CLOSED, early.fate(early.copy(video = true), spent = false, taken = false))
        assertEquals("somebody calls first", Fate.CLOSED, early.fate(early.copy(incoming = true), spent = false, taken = false))
    }

    @Test
    fun `a button that was there before the call is pressed at the first look`() {
        assertEquals(Move.CLICK, Opener(10_000, true, seen = 4_000).next(Sight(open), 10_001))
        assertEquals("one that has just come has to settle", Move.WAIT, Opener(10_000, true).next(Sight(open), 10_001))
        val gone = Opener(10_000, true, seen = 4_000)
        assertEquals(Move.WAIT, gone.next(Sight(open.copy(ready = false)), 10_001))
        assertEquals("and so has one that went away", Move.WAIT, gone.next(Sight(open), 10_200))
    }

    @Test
    fun `a page that stays without its button is opened again`() {
        val still = watch(Opener(0, true, again = true), 20_000) { _, _ -> Sight() }
        assertEquals(Move.AGAIN, still.first().second)
        assertTrue(still.toString(), still.first().first in 15_000..15_800)
        val chat = watch(Opener(0, false, again = true), 20_000) { _, _ -> Sight(loaded = true) }
        assertTrue("a chat has its question at once, or never: $chat", chat.first().first in 10_000..10_800)
        val slow = watch(Opener(0, true, again = true), 30_000) { now, _ -> Sight(loaded = true, fetched = (now / 400).toInt()) }
        assertTrue(slow.toString(), slow.first().first in 25_000..25_800)
    }

    @Test
    fun `opening again is only for a page that nothing came of`() {
        val opener = Opener(0, true)
        assertTrue(opener.mayReopen(before = false, refused = false, phase = Phase.OPENING))
        assertFalse("never a third time", opener.mayReopen(before = true, refused = false, phase = Phase.OPENING))
        assertFalse("never after a no", opener.mayReopen(before = false, refused = true, phase = Phase.OPENING))
        assertFalse(opener.mayReopen(before = false, refused = false, phase = Phase.CALLING))
        watch(opener, 2_000) { _, _ -> Sight(open) }
        assertFalse("the other phone could ring twice", opener.mayReopen(before = false, refused = false, phase = Phase.OPENING))
    }

    @Test
    fun `in the page that rings only the question counts`() {
        val ring = CallPage.read("""{"rings":true,"redial":true,"end":true,"on":true,"text":"No answer"}""", Phase.OPENING, ring = true)
        assertEquals(Phase.OPENING, ring.phase)
        assertTrue(ring.rings && ring.known && !ring.end && !ring.on && ring.reason == null)
        assertTrue(CallPage.read("""{"login":true}""", Phase.OPENING, ring = true).login)
    }

    @Test
    fun `calling again is offered only where it can help`() {
        for (why in listOf(CallPage.UNHEARD, CallPage.BUSY, CallPage.LOST, CallPage.FAILED, CallPage.UNSTARTED, CallPage.DEAF)) assertTrue(why, CallPage.mayRepeat(false, why))
        for (why in listOf(CallPage.OVER, CallPage.DECLINED, CallPage.CHECK, CallPage.REFUSED, CallPage.SHUT)) assertFalse(why, CallPage.mayRepeat(false, why))
        assertFalse("not for somebody else's call", CallPage.mayRepeat(true, CallPage.LOST))
    }

    @Test
    fun `a call that went wrong stays on the screen with what can be done`() {
        val state = CallState(Callee("a", "1", "200", "", "", video = false))
        assertFalse(state.stays || state.again || state.settings)
        assertFalse(state.copy(over = CallPage.OVER).stays)
        val lost = state.copy(over = CallPage.LOST)
        assertTrue(lost.stays && lost.again && !lost.settings)
        assertFalse("Facebook turned it down", state.copy(over = CallPage.UNSTARTED, barred = true).again)
        val shut = state.copy(over = CallPage.SHUT)
        assertTrue(shut.stays && shut.settings && !shut.again)
        assertTrue(CallPage.SHUT, "phone's settings" in CallPage.SHUT)
    }

    @Test
    fun `a call floats above other apps where there is something to see`() {
        val call = CallState(Callee("1", "10", "20", "Mai", "", video = true))
        val talking = call.copy(since = 5, now = CallPage.Reading(Phase.TALKING))
        assertTrue("one's own picture comes in a moment", call.floats)
        assertTrue(talking.copy(now = talking.now.copy(theirs = true)).floats && talking.copy(now = talking.now.copy(mine = true)).floats)
        assertFalse("both cameras are off", talking.floats)
        assertFalse("a voice call has its bar", call.copy(callee = call.callee.copy(video = false)).floats)
        assertFalse("nobody has answered yet", call.copy(rings = true).floats)
        assertFalse("it is over", talking.copy(now = talking.now.copy(theirs = true), over = CallPage.OVER).floats)
    }

    @Test
    fun `the small window has the shape of the picture, within reason`() {
        assertEquals("a phone held upright", 75 to 100, Floating.shape(480 / 640f))
        assertEquals("and on its side", 133 to 100, Floating.shape(640 / 480f))
        assertEquals("no picture yet", 56 to 100, Floating.shape(0f))
        assertEquals(56 to 100, Floating.shape(0.2f))
        assertEquals(178 to 100, Floating.shape(4f))
        fun shape(video: String) = CallPage.read("""{"end":true,"on":true,"video":{$video}}""", Phase.CALLING).shape
        assertEquals(listOf(0.75f, 0f, 0f, 0f), listOf(""""theirs":true,"shape":0.75""", """"theirs":true""", """"shape":"x"""", """"shape":-1""").map(::shape))
    }

    @Test
    fun `the camera shows what was asked of it until the page agrees`() {
        val call = CallState(Callee("1", "10", "20", "Mai", "", video = true), now = CallPage.Reading(Phase.TALKING, camera = true))
        assertTrue(call.filmed)
        assertFalse(call.copy(film = Wish(false, 0, Wish.CAMERA)).filmed)
        assertTrue("and so does the microphone", call.copy(mute = Wish(true, 0, Wish.MICROPHONE)).silent && !call.silent)
    }

    @Test
    fun `one's own picture does not hide that the other one sees no camera`() {
        fun read(camera: Boolean, ready: Boolean, end: Boolean = true) =
            CallPage.read("""{"end":$end,"on":$end,"camera":$camera,"cameraReady":$ready,"video":{"mine":true}}""", if (end) Phase.TALKING else Phase.OPENING)
        val off = read(camera = false, ready = true)
        assertFalse("the page's button says it is off", off.films)
        assertFalse(CallState(Callee("1", "10", "20", "Mai", "", video = true), now = off).filmed)
        assertEquals("so the lost press is made up for", Step.PRESS, Wish(true, 0, Wish.CAMERA).next(off.films, off.cameraReady, 3_100))
        assertTrue(read(camera = true, ready = true).films)
        assertTrue("the page has no such button that is known", read(camera = false, ready = false).films)
        assertTrue("the call has not begun", read(camera = false, ready = true, end = false).films)
    }

    @Test
    fun `a page that begins with the camera off is made to follow`() {
        val off = CallPage.read("""{"end":true,"on":true,"camera":false,"cameraReady":true,"video":{"mine":true}}""", Phase.TALKING)
        val call = CallState(Callee("1", "10", "20", "Mai", "", video = true), now = CallPage.Reading(Phase.OPENING, mine = true))
        val asks = call.asks(off, camera = true, at = 10_000)!!
        assertTrue("one's own picture is shown, so the button says so too", call.copy(now = off, film = asks).filmed)
        assertEquals("it may still turn it on by itself", Step.WAIT, asks.next(off.films, off.switches, 10_500))
        assertEquals(Step.PRESS, asks.next(off.films, off.switches, 11_100))
        val early = Wish(true, 1_000, Wish.CAMERA)
        assertEquals("the time counts from when the page has its switch", asks, call.copy(film = early).asks(off, camera = true, at = 10_000))
        assertEquals("but never anew while it is asked", early, call.copy(now = off, film = early).asks(off, camera = true, at = 10_000))
        assertEquals("the camera is meant to be off", null, call.asks(off, camera = false, at = 10_000))
        assertEquals("the page agrees", null, call.asks(off.copy(camera = true), camera = true, at = 10_000))
    }

    @Test
    fun `a switch never flickers back, and a press that got lost is made up for`() {
        val off = Wish(true, 1_000, Wish.MICROPHONE)
        assertEquals("the page is behind", Step.WAIT, off.next(shows = false, there = true, 1_300))
        assertEquals("it agrees, but may not have heard of the last of two taps", Step.WAIT, off.next(shows = true, there = true, 1_300))
        assertEquals(Step.DONE, off.next(shows = true, there = true, 1_800))
        assertEquals("the press was lost", Step.PRESS, off.next(shows = false, there = true, 1_700))
        assertEquals("the call has no such button yet", Step.WAIT, off.next(shows = false, there = false, 60_000))
        assertEquals("it does not do it, and the screen must not say so", Step.DONE, off.pressed(1_700).pressed(2_400).next(shows = false, there = true, 3_100))
        assertEquals("a camera takes a while to open", Step.WAIT, Wish(true, 0, Wish.CAMERA).next(shows = false, there = true, 2_500))
    }

    @Test
    fun `the process of calls is not ended while something is on its way there`() {
        assertTrue(CallProcess.mayEnd(sent = 1_000, held = false, now = 5_000))
        assertFalse("a call was just sent there", CallProcess.mayEnd(sent = 4_000, held = false, now = 5_000))
        assertFalse("somebody rings", CallProcess.mayEnd(sent = 1_000, held = true, now = 5_000))
    }

    @Test
    fun `only another account's process is in the way`() {
        assertTrue(CallProcess.inTheWay("a", "b", busy = false))
        assertFalse(CallProcess.inTheWay("a", "a", busy = false))
        assertFalse(CallProcess.inTheWay(null, "a", busy = false))
        assertFalse("never while somebody talks", CallProcess.inTheWay("a", "b", busy = true))
    }
}
