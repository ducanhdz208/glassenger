package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Frame
import io.github.ducanhdz208.glassenger.core.Handle
import io.github.ducanhdz208.glassenger.core.Lens
import io.github.ducanhdz208.glassenger.core.Shape
import io.github.ducanhdz208.glassenger.core.Dot
import io.github.ducanhdz208.glassenger.core.Turn
import io.github.ducanhdz208.glassenger.core.dragged
import io.github.ducanhdz208.glassenger.core.handleAt
import io.github.ducanhdz208.glassenger.core.shaped
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CropTest {
    private val width = 400f
    private val height = 300f
    private val turns = (0..3).flatMap { listOf(Turn(it, false), Turn(it, true)) }

    private fun same(expected: Dot, found: Dot, what: String) {
        assertEquals("$what x", expected.x, found.x, 0.01f)
        assertEquals("$what y", expected.y, found.y, 0.01f)
    }

    private fun same(expected: Frame, found: Frame, what: String = "frame") {
        same(Dot(expected.left, expected.top), Dot(found.left, found.top), "$what corner")
        same(Dot(expected.right, expected.bottom), Dot(found.right, found.bottom), "$what other corner")
    }

    @Test
    fun `the corner of the photo goes where turning and mirroring take it`() {
        val corner = Dot(0f, 0f)
        same(Dot(300f, 0f), Turn(1).seen(corner, width, height), "a quarter turn")
        same(Dot(400f, 300f), Turn(2).seen(corner, width, height), "half a turn")
        same(Dot(0f, 400f), Turn(3).seen(corner, width, height), "three quarters")
        same(Dot(400f, 0f), Turn(0, true).seen(corner, width, height), "mirrored")
        same(Dot(300f, 400f), Turn(1, true).seen(corner, width, height), "mirrored and turned")
        same(Dot(0f, 0f), Turn(3, true).seen(corner, width, height), "mirrored and three quarters")
    }

    @Test
    fun `from the photo to the screen and back`() {
        val lens = Lens(2.5f, -37f, 91f)
        val at = Dot(123f, 45f)
        for (turn in turns) {
            val screen = lens.screen(turn.seen(at, width, height))
            same(at, turn.photo(lens.seen(screen), width, height), "$turn")
            val frame = Frame(10f, 20f, 110f, 90f)
            same(frame, turn.photo(turn.seen(frame, width, height), width, height), "$turn frame")
            val seen = turn.seen(frame, width, height)
            assertEquals("$turn wide", turn.seenWidth(frame.width, frame.height), seen.width, 0.01f)
        }
    }

    @Test
    fun `the buttons turn and mirror what is seen`() {
        val at = Dot(70f, 210f)
        for (turn in turns) {
            val before = turn.seen(at, width, height)
            val wide = turn.seenWidth(width, height)
            same(Dot(before.y, wide - before.x), turn.turnedLeft().seen(at, width, height), "$turn turned left")
            same(Dot(wide - before.x, before.y), turn.flipped().seen(at, width, height), "$turn mirrored")
        }
    }

    @Test
    fun `words turn with the photo and stay readable in a mirror`() {
        for (turn in turns) {
            for (angle in listOf(0f, 30f, -75f)) assertEquals("$turn", angle, turn.photoAngle(turn.seenAngle(angle)), 0.01f)
            val seen = turn.seenAngle(20f)
            assertEquals("$turn left", seen - 90f, turn.turnedLeft().seenAngle(20f).let { if (it > seen) it - 360 else it }, 0.01f)
            assertEquals("$turn mirrored", 0f, (turn.flipped().seenAngle(20f) + seen) % 360, 0.01f)
        }
    }

    @Test
    fun `a finger finds the corner or the edge it is on`() {
        val frame = Frame(100f, 100f, 300f, 500f)
        assertEquals(Handle.TOP_LEFT, frame.handleAt(Dot(90f, 115f), 40f))
        assertEquals(Handle.BOTTOM_RIGHT, frame.handleAt(Dot(330f, 480f), 40f))
        assertEquals(Handle.TOP, frame.handleAt(Dot(200f, 130f), 40f))
        assertEquals(Handle.LEFT, frame.handleAt(Dot(70f, 300f), 40f))
        assertEquals(Handle.RIGHT, frame.handleAt(Dot(300f, 250f), 40f))
        assertNull(frame.handleAt(Dot(200f, 300f), 40f))
        assertNull(frame.handleAt(Dot(20f, 20f), 40f))
        // A frame smaller than the reach: the nearer corner.
        assertEquals(Handle.BOTTOM_RIGHT, Frame(0f, 0f, 30f, 30f).handleAt(Dot(25f, 28f), 40f))
    }

    @Test
    fun `a free frame stays inside and keeps a smallest size`() {
        val frame = Frame(100f, 50f, 300f, 250f)
        val bounds = Frame(0f, 0f, 400f, 300f)
        same(Frame(0f, 0f, 300f, 250f), frame.dragged(Handle.TOP_LEFT, -500f, -500f, bounds, null, 40f))
        same(Frame(260f, 210f, 300f, 250f), frame.dragged(Handle.TOP_LEFT, 500f, 500f, bounds, null, 40f))
        same(Frame(100f, 50f, 400f, 250f), frame.dragged(Handle.RIGHT, 500f, 500f, bounds, null, 40f))
    }

    @Test
    fun `a fixed shape is kept inside the bounds by every handle`() {
        // The photo on its side, as after a quarter turn.
        val bounds = Turn(1).seen(Frame(0f, 0f, width, height), width, height)
        val frame = Frame(50f, 100f, 210f, 220f)
        for (handle in Handle.entries) for (dx in listOf(-900f, -30f, 0f, 45f, 900f)) for (dy in listOf(-900f, -20f, 35f, 900f)) {
            val next = frame.dragged(handle, dx, dy, bounds, 4f / 3f, 24f)
            val what = "$handle $dx $dy $next"
            assertEquals(what, 4f / 3f, next.width / next.height, 0.001f)
            assertTrue(what, next.left >= -0.01f && next.top >= -0.01f && next.right <= bounds.right + 0.01f && next.bottom <= bounds.bottom + 0.01f)
            assertTrue(what, next.height >= 23.99f)
        }
        // The other corner does not move.
        val pulled = frame.dragged(Handle.BOTTOM_RIGHT, 40f, 0f, bounds, 4f / 3f, 24f)
        same(Frame(50f, 100f, 250f, 250f), pulled)
    }

    @Test
    fun `another shape keeps the middle and fits`() {
        val bounds = Frame(0f, 0f, 400f, 300f)
        same(Frame(50f, 0f, 350f, 300f), bounds.shaped(1f, bounds).let { it }, "square of the whole")
        val corner = Frame(300f, 200f, 400f, 300f).shaped(Shape.WIDE.ratio(false, width, height)!!, bounds)
        assertEquals(16f / 9f, corner.width / corner.height, 0.001f)
        assertTrue(corner.right <= 400.01f && corner.bottom <= 300.01f)
        assertEquals(0.75f, Shape.ORIGINAL.ratio(true, width, height)!!, 0.001f)
        assertNull(Shape.FREE.ratio(false, width, height))
    }

    @Test
    fun `the photo always fills the frame`() {
        val window = Frame(100f, 100f, 300f, 300f)
        val lens = Lens(0.1f, 500f, -900f).filling(window, 400f, 300f, 8f)
        val photo = lens.screen(Frame(0f, 0f, 400f, 300f))
        assertTrue("$photo", photo.left <= 100.01f && photo.top <= 100.01f && photo.right >= 299.99f && photo.bottom >= 299.99f)
        assertEquals(8f, Lens(30f, 0f, 0f).filling(window, 400f, 300f, 8f).scale, 0.001f)
        // Fitting puts the middle in the middle.
        same(window.center, Lens.fit(Frame(0f, 0f, 400f, 300f), window).screen(Dot(200f, 150f)), "middle")
    }
}
