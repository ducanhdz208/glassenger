package io.github.ducanhdz208.orbit

import io.github.ducanhdz208.orbit.call.CallPage
import io.github.ducanhdz208.orbit.call.CallPage.Phase
import org.junit.Assert.assertEquals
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
        assertTrue(CallPage.LOOK.contains("bắt đầu", ignoreCase = true))
        assertTrue(CallPage.LOOK.contains("kết thúc", ignoreCase = true))
        assertTrue(CallPage.tap(CallPage.Tap.ACCEPT).contains("chấp nhận", ignoreCase = true))
    }

    @Test
    fun `e2ee nonce seed script works on redirected web facebook origin`() {
        val seed = CallPage.seedE2ee("ab12")
        assertTrue(seed, "isE2eeMandated" in seed && "'ab12':'true'" in seed)
        assertTrue(CallPage.isAllowedHost("web.facebook.com"))
        assertTrue(CallPage.isAllowedHost("www.messenger.com"))
        assertTrue(!CallPage.isAllowedHost("evilfacebook.com"))
    }
}
