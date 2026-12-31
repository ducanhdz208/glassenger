package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.share.mayTake
import io.github.ducanhdz208.glassenger.share.words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingTest {
    private val own = "io.github.ducanhdz208.glassenger"

    @Test
    fun `takes only content of others, never paths or anything of Glassenger's own`() {
        assertTrue(mayTake("content", "media", own))
        assertTrue(mayTake("content", "com.example.files", own))
        assertTrue(mayTake("content", "10@media", own))
        assertFalse(mayTake("file", "", own))
        assertFalse(mayTake("android.resource", own, own))
        assertFalse(mayTake(null, null, own))
        assertFalse(mayTake("content", "$own.files", own))
        assertFalse(mayTake("content", "0@$own.files", own))
        assertFalse(mayTake("content", own, own))
        assertFalse(mayTake("content", "", own))
    }

    @Test
    fun `a subject is added only where it says something`() {
        assertEquals("A headline\nhttps://example.com/a", words("https://example.com/a", "A headline", files = false))
        assertEquals("Look: A headline https://example.com/a", words("Look: A headline https://example.com/a", "a headline", files = false))
        assertEquals("Only a subject", words(null, "Only a subject", files = false))
        assertEquals("", words(null, "IMG_2041.jpg", files = true))
        assertEquals("a caption", words("  a caption ", "IMG_2041.jpg", files = true))
    }
}
