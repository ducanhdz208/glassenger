package io.github.ducanhdz208.glassenger

import androidx.compose.ui.graphics.Color
import io.github.ducanhdz208.glassenger.core.Scene
import io.github.ducanhdz208.glassenger.ui.theme.Look
import io.github.ducanhdz208.glassenger.ui.theme.Mixed
import io.github.ducanhdz208.glassenger.ui.theme.Tint
import io.github.ducanhdz208.glassenger.ui.theme.contrast
import io.github.ducanhdz208.glassenger.ui.theme.dressOf
import io.github.ducanhdz208.glassenger.ui.theme.plainPalette
import io.github.ducanhdz208.glassenger.ui.theme.tinted
import io.github.ducanhdz208.glassenger.ui.theme.wearing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every word can be read, in every colour and look. */
class TintTest {
    private fun check(what: String, front: Color, back: Color) {
        val found = contrast(front, back)
        assertTrue("$what: %.2f".format(found), found >= 4.5f)
    }

    @Test
    fun `white reads on every orb and button`() {
        for (tint in Tint.entries) for (colour in listOf(tint.from, tint.to)) check("$tint", Color.White, colour)
    }

    @Test
    fun `words read on the ground of a chat`() {
        for (look in Look.entries) for (dark in listOf(true, false)) for (tint in Tint.entries) {
            val palette = plainPalette(look, dark).tinted(tint)
            for (ground in listOf(palette.ground, palette.card, palette.bubble)) {
                check("$look $tint dark=$dark own words", tint.voice(dark), ground)
                check("$look $tint dark=$dark their words", palette.ink, ground)
                if (ground != palette.bubble) check("$look $tint dark=$dark small print", palette.secondary, ground)
            }
        }
    }

    @Test
    fun `every look can be read on cards and buttons`() {
        for (look in Look.entries) for (dark in listOf(true, false)) plainPalette(look, dark).run {
            for (ground in listOf(ground, cardSolid)) {
                check("$look dark=$dark what can be tapped", control, ground)
                check("$look dark=$dark what is dangerous", danger, ground)
            }
            for (colour in accent) check("$look dark=$dark button", onAccent, colour)
        }
    }

    @Test
    fun `a chat without a colour wears the look`() {
        for (look in Look.entries) for (dark in listOf(true, false)) {
            val around = plainPalette(look, dark)
            val dress = dressOf(null, 0, null, Scene.THEME, around)
            val palette = around.wearing(dress)
            assertEquals(look.shade, dress.shade)
            assertEquals(around.accent, palette.accent)
            assertEquals(around.bubble, palette.bubble)
            for (colour in dress.own) check("$look dark=$dark own words", dress.ownInk, colour)
            for (ground in listOf(palette.ground, palette.bubble)) check("$look dark=$dark marked words", dress.shade.voice(dark), ground)
            check("$look dark=$dark small print", palette.secondary, palette.bubble)
        }
        assertEquals("every look has bubbles of its own", Look.entries.size, Look.entries.map { dressOf(null, 0, null, Scene.THEME, plainPalette(it, false)).own }.toSet().size)
    }

    @Test
    fun `words read in the bubbles of every background`() {
        for (scene in Scene.entries) for (dark in listOf(true, false)) for (tint in Tint.entries) {
            val palette = plainPalette(Look.MONO, dark).tinted(tint, scene)
            check("$scene dark=$dark words", palette.ink, palette.bubble)
            check("$scene dark=$dark small print", palette.secondary, palette.bubble)
        }
    }

    @Test
    fun `any colour from Messenger can be read`() {
        val steps = 0..255 step 51
        for (r in steps) for (g in steps) for (b in steps) {
            val shade = Mixed.of(0xFF000000 or (r shl 16 or (g shl 8) or b).toLong()) ?: continue
            for (colour in listOf(shade.from, shade.to)) check("$r $g $b", Color.White, colour)
            for (look in Look.entries) for (scene in Scene.entries) for (dark in listOf(true, false)) check("$r $g $b $look $scene dark=$dark", shade.voice(dark), plainPalette(look, dark).tinted(shade, scene).bubble)
        }
    }

    @Test
    fun `a chat without a colour in Messenger keeps the one of Glassenger`() {
        for (none in listOf(0L, 0xFF000000, 0xFF0084FF, 0xFF0A7CFF)) assertNull(Mixed.of(none))
        assertEquals("the sign does not matter", Mixed.of(0xFFD696BB), Mixed.of(0xFFD696BB.toInt().toLong()))
    }

    @Test
    fun `a new colour does not change the one that people already have`() {
        assertTrue((1..500).none { Tint.of("$it") in listOf(Tint.BLUE, Tint.GRAPHITE) })
    }
}
