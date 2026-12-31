package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Sharing
import org.junit.Assert.assertEquals
import org.junit.Test

class SharingTest {

    @Test
    fun `only the first pictures go, and everything stays in its order`() {
        val shared = listOf("a.jpg", "film.mp4", "b.jpg", "c.jpg", "notes.pdf")
        assertEquals(listOf("a.jpg", "film.mp4", "b.jpg", "notes.pdf"), Sharing.atMost(shared, 2) { it.endsWith(".jpg") })
        assertEquals(shared, Sharing.atMost(shared, 10) { it.endsWith(".jpg") })
    }

    @Test
    fun `accounts take turns in the share sheet`() {
        assertEquals(listOf("a", "x", "b", "c"), Sharing.turns(listOf(listOf("a", "b", "c", "d"), listOf("x")), 4))
        assertEquals(listOf("a", "x", "b", "y"), Sharing.turns(listOf(listOf("a", "b", "c"), listOf("x", "y", "z")), 4))
        assertEquals(emptyList<String>(), Sharing.turns(emptyList<List<String>>(), 4))
    }

    @Test
    fun `a video is made to fit the smallest chat, unless it can't`() {
        assertEquals(25L, Sharing.limit(listOf(100L, 25L)) { true })
        assertEquals(100L, Sharing.limit(listOf(100L, 25L)) { it >= 100 })
        assertEquals(100L, Sharing.limit(listOf(100L)) { false })
    }
}
