package io.github.ducanhdz208.orbit

import android.app.NotificationManager
import android.media.AudioManager
import io.github.ducanhdz208.orbit.call.CallPage
import io.github.ducanhdz208.orbit.call.CallPage.Door
import io.github.ducanhdz208.orbit.call.CallPage.Phase
import io.github.ducanhdz208.orbit.call.CallPage.Sight
import io.github.ducanhdz208.orbit.call.Opener
import io.github.ducanhdz208.orbit.call.Opener.Move
import io.github.ducanhdz208.orbit.call.Ringing
import io.github.ducanhdz208.orbit.call.Tones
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
        assertEquals("window.orbitRing&&window.orbitRing(\"" + "A".repeat(120) + "\")", CallPage.handOn("\"" + "A".repeat(120) + "\""))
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
        assertTrue(done.toString(), done[0].second == Move.GIVE_UP && done[0].first in 30_000..31_000)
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
        for (notes in listOf(Tones.RINGBACK, Tones.BUSY, Tones.COMES, Tones.GOES)) {
            val all = Tones.samples(notes)
            assertEquals(notes.sumOf { it.millis * Tones.RATE / 1_000 }, all.size)
            assertEquals(0 to 0, all.first().toInt() to all.last().toInt())
            assertTrue(all.maxOf { kotlin.math.abs(it.toInt()) } in 8_000..10_000)
            assertTrue("a jump", (1 until all.size).all { kotlin.math.abs(all[it] - all[it - 1]) < 4_000 })
        }
    }
}
