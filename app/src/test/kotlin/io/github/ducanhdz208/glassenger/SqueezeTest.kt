package io.github.ducanhdz208.glassenger

import io.github.ducanhdz208.glassenger.core.Squeeze
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which videos are made smaller before they are sent. */
class SqueezeTest {
    private val secret = 100_000_000L
    private val open = 25_000_000L
    private fun mega(bits: Double) = (bits * 1_000_000).toLong()

    /** A video of so many seconds that was filmed with so many million bits a second. */
    private fun plan(wide: Int, high: Int, seconds: Int, bits: Double, most: Long = secret, upwards: Double = 20.0, frames: Float = 30f) =
        Squeeze.plan(wide, high, frames, seconds * 1000L, mega(bits) * seconds / 8, most, mega(upwards))

    @Test
    fun `a large one is made as large as a phone shows it`() {
        val four = plan(2160, 3840, 15, 50.0)!!
        assertEquals(1080, four.short)
        assertTrue("${four.bits}", four.bits in 5_500_000..6_500_000)
        assertTrue("more pictures a second need more", plan(3840, 2160, 15, 80.0, frames = 60f)!!.bits > four.bits)
        assertEquals("never larger than it was", 720, plan(1280, 720, 60, 12.0)!!.short)
    }

    @Test
    fun `what is small or goes up at once is left alone`() {
        assertNull("a few megabytes", plan(1920, 1080, 3, 17.0))
        assertNull("little to gain", plan(1920, 1080, 30, 7.0))
        assertNull("a fast line is quicker than the phone", plan(1920, 1080, 10, 17.0, upwards = 300.0))
        assertNotNull("a slow one is not", plan(1920, 1080, 10, 17.0, upwards = 10.0))
        assertNotNull("nor one of which nothing is known", Squeeze.plan(1920, 1080, 0f, 20_000, mega(17.0) * 20 / 8, secret, 0))
        assertNull("nothing is known of it", Squeeze.plan(0, 0, 0f, 0, 50_000_000, secret, mega(5.0)))
    }

    @Test
    fun `a phone that is slow at it soon stops, and does it only where nothing else helps`() {
        val pace = Squeeze.paceOf(1920, 1080, 8_000, 25_000) // an emulator
        assertEquals(3.06f, pace, 0.01f)
        assertEquals("larger ones take longer anyway", 0.2f, Squeeze.paceOf(3840, 2160, 10_000, 4_000), 0.001f)
        fun slowly(most: Long) = Squeeze.plan(1920, 1080, 30f, 15_000, mega(17.0) * 15 / 8, most, mega(20.0), pace)
        assertNull(slowly(secret))
        assertNotNull(slowly(open))
    }

    @Test
    fun `what the chat would not take is made to fit`() {
        for (seconds in listOf(20, 60, 120, 170)) {
            val plan = plan(3840, 2160, seconds, 50.0, most = open, upwards = 500.0)!!
            assertTrue("$seconds s", (plan.bits + 160_000L) * seconds / 8 <= open * 0.94)
        }
        assertEquals("few bits look better on a small picture", 720, plan(1920, 1080, 120, 17.0, most = open)!!.short)
    }

    @Test
    fun `a long one gets smaller still instead of being refused`() {
        for ((seconds, side) in listOf(180 to 480, 260 to 480, 300 to 360, 420 to 360)) {
            val plan = plan(1920, 1080, seconds, 17.0, most = open)!!
            assertEquals("$seconds s", side, plan.short)
            assertTrue("$seconds s", (plan.bits + 160_000L) * seconds / 8 <= open * 0.94)
        }
        assertNull("ten minutes would show nothing", plan(1920, 1080, 600, 17.0, most = open))
        assertNull("one that fits as it is stays as it is", plan(640, 360, 300, 0.6, most = open))
        assertEquals("never larger than it was", 240, plan(426, 240, 420, 2.0, most = open)!!.short)
    }

    @Test
    fun `who saves data gets it smaller however fast the line is`() {
        val saving = Squeeze.plan(1920, 1080, 30f, 30_000, mega(17.0) * 30 / 8, secret, mega(300.0), saving = true)!!
        assertEquals(720, saving.short)
        assertTrue("${saving.bits}", saving.bits <= 2_200_000)
        assertNull("nothing to gain", Squeeze.plan(1280, 720, 30f, 30_000, mega(2.0) * 30 / 8, secret, mega(5.0), saving = true))
        assertNull("too small to matter", Squeeze.plan(1920, 1080, 30f, 800, mega(17.0) * 800 / 8000, secret, mega(5.0), saving = true))
    }

    @Test
    fun `what is written anew for a cut stays about as good`() {
        val kept = Squeeze.keep(1080, 1920, 10_000, mega(4.0) * 10 / 8)
        assertEquals(1080, kept.short)
        assertTrue("${kept.bits}", kept.bits in 3_700_000..4_000_000)
        assertEquals(360, Squeeze.keep(640, 360, 10_000, 500_000).short)
    }
}
