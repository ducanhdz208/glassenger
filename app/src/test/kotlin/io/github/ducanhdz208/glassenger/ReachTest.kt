package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Reach
import io.github.ducanhdz208.glassenger.core.copyAtMost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

class ReachTest {
    @get:Rule val phone = TemporaryFolder()

    private fun file(path: String) = File(phone.root, path).also { it.parentFile!!.mkdirs(); it.writeText("x") }
    private val engines get() = File(phone.root, "no_backup")
    private val cache get() = File(phone.root, "cache")

    private fun may(file: File, more: File? = null) = Reach.mayRead(file, engines, cache, more)

    @Test
    fun `only the engine's pictures and what Glassenger made leave the phone`() {
        assertTrue(may(file("no_backup/engine/pictures/abc.whole")))
        assertTrue(may(file("no_backup/engine-2/pictures/face-1")))
        assertTrue(may(file("cache/outgoing-edit-1.jpg")))
        assertTrue(may(file("cache/camera/cam-1.jpg")))
        for (kept in listOf(
            "no_backup/engine/glassenger.db", "no_backup/engine/glassenger.db-wal", "no_backup/login.bin", "files/accounts.json", "files/drafts.json", "no_backup/other/pictures/a",
            "no_backup/pictures/a", "files/engine/pictures/a", "cache/webview_call/Default/a", "cache/image_cache/a", "shared_prefs/calls.xml",
        )) assertFalse(kept, may(file(kept)))
    }

    @Test
    fun `a way round does not lead out`() {
        file("files/accounts.json")
        file("no_backup/engine/pictures/a")
        assertFalse(may(File(cache.apply { mkdirs() }, "../files/accounts.json")))
        assertFalse(may(File(engines, "engine/pictures/../../../files/accounts.json")))
        val link = File(cache, "innocent.jpg")
        java.nio.file.Files.createSymbolicLink(link.toPath(), File(phone.root, "files/accounts.json").toPath())
        assertFalse(may(link))
    }

    @Test
    fun `the made-up people keep theirs where a build has them`() {
        val film = file("outside/files/film-1.mp4")
        assertFalse(may(film))
        assertTrue(may(film, more = File(phone.root, "outside/files")))
        assertFalse(may(file("outside/filesystem"), more = File(phone.root, "outside/files")))
    }

    @Test
    fun `a server may send on to https only`() {
        val from = "https://scontent.example.com/a/b.jpg"
        assertEquals("https://other.example.com/c", Reach.next(from, "https://other.example.com/c"))
        assertEquals("https://scontent.example.com/c.jpg", Reach.next(from, "/c.jpg"))
        assertEquals("https://scontent.example.com/a/c.jpg", Reach.next(from, "c.jpg"))
        for (to in listOf("http://scontent.example.com/c", "file:///data/a", "content://a/b", "ftp://a/b", "", null)) assertNull("$to", Reach.next(from, to))
    }

    @Test
    fun `two files of one name keep apart, and nothing leaves the shared folder`() {
        val one = Reach.place(cache, "/a/1", "notes.pdf")
        val two = Reach.place(cache, "/a/2", "notes.pdf")
        assertNotEquals(one, two)
        assertEquals(one, Reach.place(cache, "/a/1", "notes.pdf"))
        for (name in listOf("..", ".", "../../files/accounts.json", "a/b")) {
            val place = Reach.place(cache, "/a/1", name)
            assertEquals(name, File(cache, "shared").canonicalFile, place.canonicalFile.parentFile!!.parentFile)
            assertFalse(name, place.isDirectory)
        }
    }

    @Test
    fun `a copy stops at its limit`() {
        val out = ByteArrayOutputStream()
        assertEquals(5L, "12345".byteInputStream().copyAtMost(out, 5))
        assertEquals("12345", out.toString())
        assertEquals(-1L, "123456".byteInputStream().copyAtMost(ByteArrayOutputStream(), 5))
        assertEquals(0L, "".byteInputStream().copyAtMost(ByteArrayOutputStream(), 5))
        val endless = object : java.io.InputStream() {
            override fun read() = 0
            override fun read(b: ByteArray, off: Int, len: Int) = len
        }
        val cut = ByteArrayOutputStream()
        assertEquals(-1L, endless.copyAtMost(cut, 1_000_000))
        assertTrue(cut.size() <= 1_000_000)
    }
}
