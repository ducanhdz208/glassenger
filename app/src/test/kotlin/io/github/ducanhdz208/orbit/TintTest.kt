package io.github.ducanhdz208.orbit

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import io.github.ducanhdz208.orbit.ui.theme.Look
import io.github.ducanhdz208.orbit.ui.theme.Tint
import io.github.ducanhdz208.orbit.ui.theme.paletteOf
import io.github.ducanhdz208.orbit.ui.theme.tinted
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every word can be read, also where the light of a chat is brightest. */
class TintTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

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
            val palette = paletteOf(look, dark).tinted(tint)
            for (ground in listOf(palette.ground) + palette.glow.map { it.compositeOver(palette.ground) }) {
                check("$look $tint dark=$dark own words", tint.voice(dark), ground)
                check("$look $tint dark=$dark their words", palette.ink, ground)
                check("$look $tint dark=$dark small print", palette.secondary, ground)
            }
        }
    }
}
