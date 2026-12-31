package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Cut
import io.github.ducanhdz208.glassenger.core.Dot
import io.github.ducanhdz208.glassenger.core.Holding
import io.github.ducanhdz208.glassenger.core.Lens
import io.github.ducanhdz208.glassenger.core.Picked
import io.github.ducanhdz208.glassenger.core.Shelved
import io.github.ducanhdz208.glassenger.core.Tilt
import io.github.ducanhdz208.glassenger.core.Turn
import io.github.ducanhdz208.glassenger.core.coverScale
import io.github.ducanhdz208.glassenger.core.rotated
import io.github.ducanhdz208.glassenger.core.wordsGoWith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Decisions about pictures, videos and voice messages that need no phone. */
class MediaTest {
    @Test
    fun `the words go with the first picture, or behind the last where they are a message of their own`() {
        assertEquals(0, wordsGoWith(4, encrypted = false))
        assertEquals(3, wordsGoWith(4, encrypted = true))
        assertEquals(0, wordsGoWith(1, encrypted = true))
    }

    @Test
    fun `a finger that holds the button throws away to the left and locks upwards`() {
        fun way(dx: Float, dy: Float) = Holding.way(dx, dy, left = 100f, up = 80f)
        assertEquals(Holding.Way.HELD, way(0f, 0f))
        assertEquals(Holding.Way.HELD, way(-99f, -79f))
        assertEquals(Holding.Way.CANCEL, way(-120f, -30f))
        assertEquals(Holding.Way.LOCK, way(-10f, -90f))
        assertEquals("the longer way counts", Holding.Way.LOCK, way(-110f, -200f))
        assertEquals(Holding.Way.HELD, way(150f, 40f))
    }

    @Test
    fun `the ends of a cut keep a second between them and stay inside the video`() {
        val all = Cut(0, 10_000)
        assertTrue(all.whole(10_000))
        assertFalse(all.copy(mute = true).whole(10_000))
        assertEquals(Cut(9_000, 10_000), all.dragged(left = true, at = 12_000, millis = 10_000))
        assertEquals(Cut(0, 1_000), all.dragged(left = false, at = -5, millis = 10_000))
        assertEquals(Cut(2_000, 10_000), all.dragged(left = true, at = 2_000, millis = 10_000))
        assertEquals("shorter than that itself", Cut(0, 400), Cut(0, 400).dragged(left = true, at = 300, millis = 400))
    }

    @Test
    fun `a straightened picture is drawn large enough to leave no corner empty`() {
        assertEquals(1f, coverScale(0f, 400f, 300f), 0f)
        for (degrees in listOf(3f, -20f, 45f)) for ((wide, high) in listOf(400f to 300f, 300f to 400f, 500f to 500f)) {
            val scale = coverScale(degrees, wide, high)
            // Every corner of the frame lies on the picture as it was before.
            val tilt = Tilt(degrees, scale, Dot(wide / 2, high / 2))
            for (corner in listOf(Dot(0f, 0f), Dot(wide, 0f), Dot(0f, high), Dot(wide, high))) {
                val at = tilt.under(corner)
                assertTrue("$degrees of $wide x $high: $at", at.x in -0.01f..wide + 0.01f && at.y in -0.01f..high + 0.01f)
            }
        }
    }

    @Test
    fun `a frame of another shape leaves what is seen where it was`() {
        val lens = Lens(2f, 30f, -40f)
        val tilt = Tilt(12f, 1.3f, Dot(200f, 300f))
        val frame = Dot(260f, 280f)
        val moved = Tilt(12f, 1.55f, frame)
        val next = tilt.moved(lens, frame, moved.scale)
        for (at in listOf(Dot(0f, 0f), Dot(120f, 77f), Dot(-5f, 300f))) {
            val before = tilt.shown(lens.screen(at))
            val after = moved.shown(next.screen(at))
            assertTrue("$before $after", abs(before.x - after.x) < 0.01f && abs(before.y - after.y) < 0.01f)
        }
        val turned = rotated(Dot(1f, 0f), 90f)
        assertTrue("$turned", abs(turned.x) < 1e-5 && abs(turned.y - 1f) < 1e-5)
    }

    @Test
    fun `stickers that were sent come first, and a favourite stays one`() {
        var shelf = Shelved()
        for (number in 1..30) shelf = shelf.used(Picked("$number"))
        shelf = shelf.used(Picked("10"))
        assertEquals(Shelved.RECENT, shelf.recent.size)
        assertEquals("10", shelf.recent.first().id)
        assertEquals(1, shelf.recent.count { it.id == "10" })
        shelf = shelf.favoured(Picked("a"), true).favoured(Picked("b"), true).favoured(Picked("a"), true)
        assertEquals(listOf("a", "b"), shelf.favourites.map { it.id })
        assertFalse(shelf.favoured(Picked("a"), false).isFavourite(Picked("a")))
    }

    @Test
    fun `turning right undoes turning left, also of a mirrored photo`() {
        for (turn in listOf(Turn(), Turn(1), Turn(2, true), Turn(3, true))) {
            assertEquals(turn, turn.turnedLeft().turnedRight())
            assertEquals(turn, turn.turnedRight().turnedRight().turnedRight().turnedRight())
        }
        assertEquals(Turn(1), Turn().turnedRight())
    }
}
