package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Wave
import io.github.ducanhdz208.glassenger.core.voiceAfter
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
    fun `what could run code is not opened, however its name is written`() {
        for (name in listOf("a.apk", "a.APK.", "a.apk . ", "a.apks", "a.xapk", "a.apkm", "a.jar", "a.dex", "page.html", "page.HTM", "a.svg", "a.mhtml", "a.xhtml", "a.js", "a.sh", ".apk")) {
            assertTrue(name, Measure.runs(name, "application/octet-stream"))
            assertTrue("the copy of $name", Measure.runs(Measure.fileName(name), ""))
        }
        for (mime in listOf("text/html; charset=utf-8", "IMAGE/SVG+XML", "application/vnd.android.package-archive;x=1", " application/x-sh ", "application/xhtml+xml")) assertTrue(mime, Measure.runs("a", mime))
        for (name in listOf("notes.pdf", "photo.jpg", "a.apk.txt", "sh", "html")) assertFalse(name, Measure.runs(name, "application/octet-stream"))
    }

    @Test
    fun `a file is opened as what its ending says, then as what the sender said`() {
        val known = mapOf("pdf" to "application/pdf", "shtm" to "text/html")
        assertEquals("application/pdf", Measure.type("a.PDF.", "text/plain", known::get))
        assertEquals("text/plain", Measure.type("a.unknown", "Text/Plain; charset=utf-8", known::get))
        assertEquals("*/*", Measure.type("a", "nonsense", known::get))
        assertTrue("an ending that stands for a page", Measure.runs("a.shtm", Measure.type("a.shtm", "text/plain", known::get)))
    }

    @Test
    fun `names of files can lie in a folder`() {
        assertEquals("file", Measure.fileName(""))
        assertEquals("file", Measure.fileName("."))
        assertEquals("file", Measure.fileName(".."))
        assertEquals("file", Measure.fileName(" . . "))
        assertEquals(".._.._a.txt", Measure.fileName("../../a.txt"))
        assertEquals("b_o_c_o.pdf", Measure.fileName("b\u00E1o c\u00E1o.pdf. "))
        val long = Measure.fileName("x".repeat(500) + ".pdf")
        assertEquals(120, long.length)
        assertTrue(long.endsWith(".pdf"))
        assertEquals(120, Measure.fileName("x." + "y".repeat(500)).length)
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
