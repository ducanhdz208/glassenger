package io.github.ducanhdz208.glassenger

import androidx.compose.ui.graphics.Color
import io.github.ducanhdz208.glassenger.core.ChatLook
import io.github.ducanhdz208.glassenger.core.MessengerTheme
import io.github.ducanhdz208.glassenger.core.Scene
import io.github.ducanhdz208.glassenger.core.ThemeSide
import io.github.ducanhdz208.glassenger.ui.theme.Look
import io.github.ducanhdz208.glassenger.ui.theme.Palette
import io.github.ducanhdz208.glassenger.ui.theme.Tint
import io.github.ducanhdz208.glassenger.ui.theme.dressOf
import io.github.ducanhdz208.glassenger.ui.theme.plainPalette
import io.github.ducanhdz208.glassenger.ui.theme.reads
import io.github.ducanhdz208.glassenger.ui.theme.speech
import io.github.ducanhdz208.glassenger.ui.theme.wearing
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a chat wears, and that every word on it can be read. */
class ThemeTest {
    private val usual = MessengerTheme(MessengerTheme.USUAL, "Classic", usual = true, light = ThemeSide(own = listOf(0xFF0099FF)))
    private val harbour = MessengerTheme(
        "1", "Harbour",
        light = ThemeSide(own = listOf(0xFF1D5B8F, 0xFFE07A4B), theirs = listOf(0xE6FFFFFF), theirWords = 0xFF12263A, picture = "https://x/day", bar = 0xFFE3F1F8, accent = 0xFF1D5B8F),
        dark = ThemeSide(own = listOf(0xFF3A86C8, 0xFFB2522B), theirs = listOf(0xE61B2B3C), picture = "https://x/night", bar = 0xFF0B1B2A),
    )
    private val plum = MessengerTheme("2", "Plum", light = ThemeSide(own = listOf(0xFF8C3B73)))
    private val lanterns = MessengerTheme("3", "Lanterns", light = ThemeSide(own = listOf(0xFFB3261E), theirs = listOf(0xFF2B1B2E), theirWords = 0xFFFBE9D7, ground = listOf(0xFF140B1C), bar = 0xFF1A0F22))

    private fun around(look: Look = Look.DEFAULT, dark: Boolean = false) = plainPalette(look, dark)

    private fun check(what: String, palette: Palette) {
        val inside = palette.inBubble
        assertTrue("$what: their words", reads(palette.bubbleInk, palette.bubble))
        assertTrue("$what: in the bubble", reads(inside.ink, palette.bubble) && reads(inside.secondary, palette.bubble))
        assertTrue("$what: on the pill", reads(palette.pillInk, palette.pill))
        assertTrue("$what: on glass", reads(palette.ink, palette.glass.copy(alpha = 1f)) && reads(palette.secondary, palette.glass.copy(alpha = 1f), 4.4f))
        assertTrue("$what: on the button", palette.accent.all { reads(palette.onAccent, it) })
    }

    @Test
    fun `the usual blue is no choice, and Mono stays grey`() {
        for (theme in listOf(null, usual)) {
            assertEquals(Tint.BLUE, dressOf(theme, 0, null, Scene.THEME, around()).shade)
            assertEquals(Tint.GRAPHITE, dressOf(theme, 0, null, Scene.THEME, around(Look.MONO)).shade)
        }
        assertFalse(dressOf(usual, 0, null, Scene.THEME, around()).busy)
    }

    @Test
    fun `a theme from Messenger is shown in every look`() {
        for (look in Look.entries) for (dark in listOf(true, false)) {
            val dress = dressOf(harbour, 0, null, Scene.THEME, around(look, dark))
            assertEquals(harbour.side(dark), dress.ground)
            assertEquals(2, dress.own.size)
            assertEquals(dark, dress.night)
            assertTrue(dress.busy)
            check("$look $dark", around(look, dark).wearing(dress))
            assertEquals(Color(0xFF8C3B73), dressOf(plum, 0, null, Scene.THEME, around(look, dark)).own.single())
        }
    }

    @Test
    fun `the color of the chat has to do while its theme is not known`() {
        assertTrue(dressOf(null, 0xFFD6457F, null, Scene.THEME, around(Look.MONO)).shade != Tint.GRAPHITE)
        assertEquals("known by now", Tint.BLUE, dressOf(usual, 0xFFD6457F, null, Scene.THEME, around()).shade)
        assertEquals(Tint.GRAPHITE, dressOf(null, 0xFF0099FF, null, Scene.THEME, around(Look.MONO)).shade)
    }

    @Test
    fun `what somebody chose for themself hides that part of the theme and no other`() {
        val color = dressOf(harbour, 0, Tint.ROSE, Scene.THEME, around())
        assertEquals(listOf(Tint.ROSE.from, Tint.ROSE.to), color.own)
        assertEquals(harbour.light, color.ground)
        val scene = dressOf(harbour, 0, null, Scene.HEARTS, around())
        assertNull(scene.ground)
        assertTrue(scene.busy)
        assertEquals(Color(0xFF1D5B8F), scene.own[0])
        assertEquals(Color(0xFFFFE1EB), scene.theirs.single())
        assertFalse("a plain ground hides the picture too", dressOf(harbour, 0, null, Scene.PLAIN, around()).busy)
    }

    @Test
    fun `looks from before the themes keep what was chosen`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val untouched = json.decodeFromString<ChatLook>("""{"tint":null,"scene":"PLAIN","photo":"","emoji":"🔥"}""")
        assertFalse(untouched.own)
        assertEquals("🔥", untouched.emoji)
        assertEquals(ChatLook(Tint.PINK, Scene.HEARTS), json.decodeFromString<ChatLook>("""{"tint":"PINK","scene":"HEARTS"}"""))
        assertEquals(Scene.PHOTO, json.decodeFromString<ChatLook>("""{"scene":"PHOTO","photo":"/x.jpg"}""").scene)
        for (scene in Scene.entries) ChatLook(scene = scene).let { assertEquals(it, json.decodeFromString<ChatLook>(json.encodeToString(ChatLook.serializer(), it))) }
    }

    @Test
    fun `a theme that is dark in itself is dark by day`() {
        val dress = dressOf(lanterns, 0, null, Scene.THEME, around(dark = false))
        val palette = around(dark = false).wearing(dress)
        assertTrue(dress.night && palette.dark)
        assertEquals(Color.White, palette.ink)
        check("lanterns", palette)
        assertFalse("not behind a ground of one's own", dressOf(lanterns, 0, null, Scene.SEA, around(dark = false)).night)
    }

    @Test
    fun `colors give way a little, and then the letters change`() {
        assertEquals("nothing to do", listOf(Color(0xFF8C3B73)) to Color.White, speech(listOf(Color(0xFF8C3B73)), null, Color.White))
        val (blue, onBlue) = speech(listOf(Color(0xFF0084FF)), null, Color.White)
        assertEquals(Color.White, onBlue)
        assertTrue(blue.single().blue > 0.75f && reads(onBlue, blue.single()))
        val (mango, onMango) = speech(listOf(Color(0xFFFFDC2D), Color(0xFFFF8F1F)), null, Color.White)
        assertEquals("light colors stay as they are", listOf(Color(0xFFFFDC2D), Color(0xFFFF8F1F)), mango)
        assertTrue(mango.all { reads(onMango, it) })
    }

    @Test
    fun `whatever Messenger sends can be read`() {
        val steps = 0..255 step 85
        val inks = listOf(0L, 0xFFFFFFFF, 0xFF000000, 0xFF808080)
        for (r in steps) for (g in steps) for (b in steps) for (alpha in listOf(0x40L, 0xCCL, 0xFFL)) for (ink in inks) for (dark in listOf(true, false)) {
            val color = alpha shl 24 or (r shl 16 or (g shl 8) or b).toLong()
            val side = ThemeSide(own = listOf(color or 0xFF000000, 0xFF30A0B0), ownWords = ink, theirs = listOf(color, 0xFFF0D0A0), theirWords = ink, bar = color, pill = color)
            val dress = dressOf(MessengerTheme("9", light = side), 0, null, Scene.THEME, around(dark = dark))
            for (one in dress.own) assertTrue("own %x %x".format(color, ink), reads(dress.ownInk, one))
            for (one in dress.theirs) assertTrue("theirs %x %x".format(color, ink), reads(dress.theirInk, one))
            check("%x %x $dark".format(color, ink), around(dark = dark).wearing(dress))
        }
    }

    @Test
    fun `nothing changes inside a bubble without a theme`() {
        for (dark in listOf(true, false)) around(dark = dark).wearing(dressOf(null, 0, null, Scene.THEME, around(dark = dark))).let { assertSame(it, it.inBubble) }
    }

    @Test
    fun `themes come from the engine as they are written there`() {
        val text = """[{"id":"7001","name":"Harbour","offered":true,"light":{"own":[4280307840],"theirs":[3875536895],"picture":"https://x/a"},"dark":{}}]"""
        val theme = Json { ignoreUnknownKeys = true }.decodeFromString<List<MessengerTheme>>(text).single()
        assertTrue(theme.pictured && theme.offered && !theme.usual)
        assertEquals(emptyList<Long>(), theme.side(true).own)
    }
}
