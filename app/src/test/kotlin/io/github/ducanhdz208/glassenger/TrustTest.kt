package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Stamp
import io.github.ducanhdz208.glassenger.core.Trust
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Glassenger takes from outside. Getting the first two wrong would end updates on every installed phone, so they are tried both ways. */
class TrustTest {
    private val github = "https://api.github.com"
    private val trial = "http://127.0.0.1:8765"

    private fun loads(address: String, server: String = github) = Trust.mayLoad(address, server)

    @Test
    fun `the addresses of a download from GitHub are taken`() {
        assertTrue(loads("https://github.com/ducanhdz208/glassenger/releases/download/v1.9.0/Glassenger-1.9.0.apk"))
        // Where GitHub sends on to today, with the long signed question that it adds.
        assertTrue(loads("https://release-assets.githubusercontent.com/github-production-release-asset/1/a-b?sp=r&sv=2018-11-09&se=2027-01-01T00%3A00%3A00Z&sig=a%2Bb%3D&response-content-disposition=attachment%3B%20filename%3DGlassenger.apk"))
        assertTrue(loads("https://objects.githubusercontent.com/github-production-release-asset/1/a"))
        // And wherever GitHub moves them next on its own host.
        assertTrue(loads("https://somewhere-new.githubusercontent.com/a"))
        assertTrue(loads("https://GitHub.com/a"))
        assertTrue(loads("https://github.com:443/a"))
        assertTrue(loads("https://api.github.com/repos/ducanhdz208/glassenger/releases/assets/1"))
    }

    @Test
    fun `nothing else is`() {
        for (address in listOf(
            "http://github.com/a", "http://release-assets.githubusercontent.com/a", "file:///data/a.apk", "content://a/b", "ftp://github.com/a", "",
            "github.com/a", "/relative", "https://example.com/a", "https://github.com.example.com/a", "https://evilgithub.com/a",
            "https://evilgithubusercontent.com/a", "https://githubusercontent.com.example.com/a", "https://github.com@example.com/a",
            "https://user@github.com/a", "https://example.com\\@github.com/a", "https://example.com\\.githubusercontent.com/a",
            "https://github.com:8443/a", "https://127.0.0.1:8765/a", "http://127.0.0.1:8765/a", "http://api.github.com/a",
        )) assertFalse(address, loads(address))
    }

    @Test
    fun `the trial build reaches the stand-in on the computer, and nothing else in the clear`() {
        assertTrue(loads("http://127.0.0.1:8765/Glassenger.apk", trial))
        assertTrue(loads("https://github.com/a", trial))
        assertFalse(loads("http://127.0.0.1:8766/Glassenger.apk", trial))
        assertFalse(loads("http://127.0.0.1/Glassenger.apk", trial))
        assertFalse(loads("http://192.168.1.2:8765/Glassenger.apk", trial))
        assertFalse(loads("http://github.com/a", trial))
    }

    private val name = "io.github.ducanhdz208.glassenger"
    private val installed = Stamp(name, 49, setOf("ours"), setOf("ours"))

    private fun refusal(next: Stamp, now: Stamp = installed) = Trust.refusal(now, next)

    @Test
    fun `a newer Glassenger of the same key goes in`() {
        assertNull(refusal(Stamp(name, 50, setOf("ours"), setOf("ours"))))
        assertNull(refusal(Stamp(name, 9999, setOf("ours"))))
        // A key that was changed the way Android allows: the new one vouches for the old one.
        assertNull(refusal(Stamp(name, 50, setOf("new"), setOf("ours", "new"))))
    }

    @Test
    fun `another app, an older one or another key does not`() {
        assertEquals("another app", refusal(Stamp("$name.demo", 50, setOf("ours"))))
        assertEquals("not a newer version", refusal(Stamp(name, 49, setOf("ours"))))
        assertEquals("not a newer version", refusal(Stamp(name, 48, setOf("ours"))))
        assertEquals("signed with another key", refusal(Stamp(name, 50, setOf("theirs"), setOf("theirs"))))
        assertEquals("signed with another key", refusal(Stamp(name, 50, setOf("theirs"))))
        // Signed by several, all of them have to be there.
        assertEquals("signed with another key", refusal(Stamp(name, 50, setOf("ours")), Stamp(name, 49, setOf("ours", "second"))))
    }

    @Test
    fun `where the phone does not tell who signed, Android decides`() {
        assertNull(refusal(Stamp(name, 50)))
        assertNull(refusal(Stamp(name, 50, setOf("ours")), Stamp(name, 49)))
        // The rest is still looked at.
        assertEquals("not a newer version", refusal(Stamp(name, 49)))
        assertEquals("another app", refusal(Stamp("other", 50)))
    }

    @Test
    fun `the picture of a message is only fetched from afar`() {
        assertTrue(Trust.mayShow("https://scontent.xx.fbcdn.net/a.jpg", madeUp = false))
        for (address in listOf(
            "file:///data/user/0/$name/files/accounts.json", "/data/data/$name/cache/told/a/1.jpg", "content://$name.files/told/a/1.jpg",
            "android.resource://$name/1", "http://example.com/a.jpg", "",
        )) assertFalse(address, Trust.mayShow(address, madeUp = false))
        assertTrue("the made-up people of the trial builds", Trust.mayShow("file:///data/a.jpg", madeUp = true))
        assertFalse(Trust.mayShow("content://a/b", madeUp = true))
    }
}
