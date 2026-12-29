package io.github.ducanhdz208.orbit

import io.github.ducanhdz208.orbit.core.Measure
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Wave
import io.github.ducanhdz208.orbit.core.voiceAfter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarriedTest {
    @Test
    fun `loudness comes back as it was written`() {
        val wave = Wave.write(listOf(0f, 0.25f, 0.5f))
        assertEquals("0gv", wave)
        assertEquals(listOf(0f, 16 / 31f, 1f), Wave.bars(wave, 3))
    }

    @Test
    fun `fewer bars keep what is loud, more repeat it`() {
        assertEquals(listOf(1f, 0f), Wave.bars("0v00", 2))
        assertEquals(listOf(1f, 1f, 0f, 0f), Wave.bars("v0", 4))
        assertEquals(300, Wave.write(List(5000) { it / 5000f }).length)
    }

    @Test
    fun `silence and nonsense have no bars`() {
        assertEquals("", Wave.write(listOf(0f, 0f, 0f)))
        assertEquals("", Wave.write(listOf(1f)))
        assertTrue(Wave.bars("", 5).isEmpty())
        assertTrue(Wave.bars("ab!", 5).isEmpty())
        assertEquals(30, Wave.calm(30).size)
    }

    @Test
    fun `times and sizes`() {
        assertEquals("0:00", Measure.clock(-5))
        assertEquals("0:07", Measure.clock(7_100))
        assertEquals("2:05", Measure.clock(125_000))
        assertEquals("1:01:01", Measure.clock(3_661_000))
        assertEquals("", Measure.size(0))
        assertEquals("999 B", Measure.size(999))
        assertEquals("12 KB", Measure.size(12_300))
        assertEquals("1.0 MB", Measure.size(999_600))
        assertEquals("24 MB", Measure.size(24_400_000))
        assertEquals("1.5 GB", Measure.size(1_500_000_000))
    }

    @Test
    fun `the kind of a file in a few letters`() {
        assertEquals("PDF", Measure.ending("notes.pdf", ""))
        assertEquals("ZIP", Measure.ending("file", "application/zip"))
        assertEquals("", Measure.ending("file", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
        assertTrue(Measure.runs("game.APK", "application/octet-stream"))
        assertTrue(Measure.runs("x", "application/vnd.android.package-archive"))
        assertFalse(Measure.runs("notes.pdf", "application/pdf"))
    }

    @Test
    fun `the next voice message follows only if nothing was said in between`() {
        fun one(id: String, kind: String) = Message(id, kind = kind)
        val list = listOf(one("1", Message.VOICE), one("2", Message.INFO), one("3", Message.VOICE), one("4", Message.TEXT), one("5", Message.VOICE))
        assertEquals("3", voiceAfter(list, list[0])?.id)
        assertNull(voiceAfter(list, list[2]))
        assertNull(voiceAfter(list, list[4]))
        assertNull(voiceAfter(list, one("9", Message.VOICE)))
    }

    @Test
    fun `the name of a file is not said twice`() {
        assertEquals("", Message("1", kind = Message.FILE, text = "a.pdf", name = "a.pdf").words)
        assertEquals("read this", Message("1", kind = Message.FILE, text = "read this", name = "a.pdf").words)
    }
}
