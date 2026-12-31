package io.github.ducanhdz208.glassenger

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import io.github.ducanhdz208.glassenger.core.Reaction
import io.github.ducanhdz208.glassenger.ui.along
import io.github.ducanhdz208.glassenger.ui.forPill
import io.github.ducanhdz208.glassenger.ui.mine
import io.github.ducanhdz208.glassenger.ui.openedFor
import io.github.ducanhdz208.glassenger.ui.pillAt
import io.github.ducanhdz208.glassenger.ui.poppingAt
import io.github.ducanhdz208.glassenger.ui.withLeaving
import io.github.ducanhdz208.glassenger.ui.withMine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartTest {
    private val laugh = Reaction("😆", 2, who = "Linh, Kiên")
    private val heart = Reaction("❤️", who = "Mai")

    @Test
    fun `one's own reaction comes, moves and goes`() {
        assertEquals(listOf(Reaction("❤️", mine = true)), emptyList<Reaction>().withMine("❤️"))
        assertEquals(listOf(laugh, Reaction("👍", mine = true)), listOf(laugh).withMine("👍"))
        assertEquals(listOf(laugh, heart.copy(count = 2, mine = true)), listOf(laugh, heart).withMine("❤️"))
        // From one emoji to another: it is counted once.
        val moved = listOf(laugh, heart).withMine("❤️").withMine("😆")
        assertEquals(listOf(laugh.copy(count = 3, mine = true), heart), moved)
        assertEquals("😆", moved.mine)
        assertEquals(listOf(laugh, heart), moved.withMine(""))
        assertEquals(emptyList<Reaction>(), listOf(Reaction("❤️", mine = true)).withMine(""))
    }

    @Test
    fun `an emoji without the sign for colour is the same one`() {
        val plain = listOf(Reaction("❤", mine = true))
        assertEquals(plain, plain.withMine("❤️"))
        assertEquals(listOf(Reaction("❤", 2, mine = true, who = "Mai")), listOf(Reaction("❤", who = "Mai")).withMine("❤️"))
    }

    @Test
    fun `one's own is always seen`() {
        val many = listOf("😆", "👍", "😮", "😢").map { Reaction(it) }
        assertEquals(many.take(3), many.forPill())
        assertEquals(listOf("😆", "👍", "❤️"), many.withMine("❤️").forPill().map { it.emoji })
        assertEquals(listOf("😆", "👍", "😮"), many.withMine("👍").forPill().map { it.emoji })
    }

    @Test
    fun `what leaves stays in its place until it is gone`() {
        assertEquals(listOf("a", "b", "c"), withLeaving(listOf("a", "b", "c"), listOf("a", "c")))
        assertEquals(listOf("a", "b", "c", "d"), withLeaving(listOf("a", "b", "c"), listOf("c", "d")))
        assertEquals(listOf("a", "b", "c"), withLeaving(listOf("a", "b"), listOf("c")))
        assertEquals(listOf("a"), withLeaving(emptyList(), listOf("a")))
    }

    @Test
    fun `it pops up at the finger, but inside the bubble`() {
        val photo = Size(600f, 900f)
        assertEquals(Offset(200f, 500f), poppingAt(Offset(200f, 500f), photo, 90f))
        assertEquals(Offset(90f, 810f), poppingAt(Offset(3f, 899f), photo, 90f))
        assertEquals(Offset(300f, 450f), poppingAt(null, photo, 90f))
        // A short word is smaller than the heart.
        assertEquals(Offset(60f, 50f), poppingAt(Offset(100f, 10f), Size(120f, 100f), 90f))
        assertEquals(Offset(510f, 50f), poppingAt(Offset(590f, 10f), Size(600f, 100f), 90f))
    }

    @Test
    fun `it lands exactly in its place`() {
        val from = Offset(300f, 100f)
        val to = Offset(40f, 180f)
        assertEquals(from, along(from, to, 0f))
        assertEquals(to, along(from, to, 1f))
        assertTrue(along(from, to, 0.5f).y < 140f) // over a bow
        assertEquals(listOf(0f, 0f, 1f), listOf(0f, 0.8f, 1f).map(::openedFor))
    }

    @Test
    fun `the pill never pushes the bubble or leaves the screen`() {
        assertEquals(18, pillAt(400, 90, 18, mine = true))
        assertEquals(292, pillAt(400, 90, 18, mine = false))
        assertEquals(-30, pillAt(100, 130, 18, mine = true)) // to the left, away from the edge
        assertEquals(0, pillAt(100, 130, 18, mine = false))
    }
}
