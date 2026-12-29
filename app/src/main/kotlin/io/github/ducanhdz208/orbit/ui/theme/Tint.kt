package io.github.ducanhdz208.orbit.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Field
import io.github.ducanhdz208.orbit.core.Scene

/**
 * The colour of one chat: its orb, the send button and one's own words. White reads well on [from] and [to];
 * [pale] is for words on a dark ground and [deep] for words on a light one. TintTest works out the contrasts.
 */
@Immutable
interface Shade {
    val from: Color
    val to: Color
    val pale: Color
    val deep: Color

    /** For words in the colour of the chat. */
    fun voice(dark: Boolean): Color = if (dark) pale else deep
}

@Immutable
enum class Tint(override val from: Color, override val to: Color, override val pale: Color) : Shade {
    VIOLET(Color(0xFF7C3AED), Color(0xFFA21CAF), Color(0xFFD3C4FF)),
    PINK(Color(0xFFA21CAF), Color(0xFFBE185D), Color(0xFFFBBCE0)),
    ROSE(Color(0xFFBE123C), Color(0xFFC2410C), Color(0xFFFFBFC8)),
    AMBER(Color(0xFF9A3412), Color(0xFFA16207), Color(0xFFFCD581)),
    LEAF(Color(0xFF166534), Color(0xFF0F766E), Color(0xFF9BEFC4)),
    TEAL(Color(0xFF0F766E), Color(0xFF0369A1), Color(0xFF8DECEA)),
    SKY(Color(0xFF0369A1), Color(0xFF2563EB), Color(0xFFA9DCFF)),
    INDIGO(Color(0xFF4338CA), Color(0xFF7C3AED), Color(0xFFC3CDFF)),
    BLUE(Color(0xFF0066E0), Color(0xFF0057D1), Color(0xFFA8CEFF)), // the one of Messenger, dark enough for white words
    GRAPHITE(Color(0xFF4B4B52), Color(0xFF66666E), Color(0xFFE4E4E7));

    override val deep = lerp(from, Color.Black, 0.22f)

    companion object {
        /** Always the same for the same chat. */
        fun of(id: String): Tint = coloured[(Field.direction(id) * coloured.size).toInt().coerceIn(coloured.indices)]

        private val coloured = entries - GRAPHITE - BLUE // a new one in here would give everybody another colour
    }
}

/** Any colour that somebody has chosen in Messenger, made as dark and as light as words need it. */
@Immutable
data class Mixed(override val from: Color, override val to: Color, override val pale: Color, override val deep: Color) : Shade {
    companion object {
        /** What Messenger shows where nobody has chosen anything. Those chats keep the colours of Orbit. */
        private val usual = setOf(0x0084FF, 0x0A7CFF, 0x0078FF, 0x0088FF)

        /** Null where the chat has no colour of its own. The upper byte is not to be trusted. */
        fun of(argb: Long): Mixed? {
            val rgb = (argb and 0xFFFFFF).toInt()
            if (rgb == 0 || rgb in usual) return null
            val color = Color(0xFF000000 or rgb.toLong())
            val from = towards(color, Color.Black, Color.White)
            return Mixed(from, lerp(from, Color.Black, 0.16f), towards(color, Color.White, darkest), towards(from, Color.Black, lightest))
        }

        private val darkest = Color(0xFF4A2340) // the lightest and the darkest ground on which such words stand
        private val lightest = Color(0xFFE2E5FA)

        /** Goes from [color] to [end] until it can be read together with [other]. */
        private fun towards(color: Color, end: Color, other: Color): Color =
            (0..50).asSequence().map { lerp(color, end, it / 50f) }.first { contrast(it, other) >= 4.6f }
    }
}

fun contrast(a: Color, b: Color): Float {
    val one = a.luminance() + 0.05f
    val two = b.luminance() + 0.05f
    return maxOf(one, two) / minOf(one, two)
}

/** One's own words: the ground and the letters on it. Without a colour they stand out by light and dark alone. */
val ownWords: Pair<Color, Color>
    @Composable get() {
        val tint = LocalTint.current
        return if (tint != Tint.GRAPHITE) tint.from to Color.White else if (LocalPalette.current.dark) Color(0xFFE9E9ED) to Color(0xFF0B0B0C) else Color(0xFF1C1C1E) to Color.White
    }

/** Messenger-style subtle gradient brush for outgoing bubbles. */
val ownBubbleBrush: Brush
    @Composable get() {
        val tint = LocalTint.current
        return if (tint != Tint.GRAPHITE) Brush.verticalGradient(listOf(tint.from, tint.to))
        else Brush.verticalGradient(listOf(ownWords.first, ownWords.first))
    }

/** The colour of a chat for which nobody has chosen one. */
@Composable
fun tintOf(id: String): Tint = if (LocalPalette.current.mono) Tint.GRAPHITE else remember(id) { Tint.of(id) }

/** The colour that the chat has in Messenger, if somebody has chosen one. The look without colours stays without them. */
@Composable
fun syncedShade(chat: Chat): Shade? = if (LocalPalette.current.mono) null else remember(chat.themeColor) { Mixed.of(chat.themeColor) }

/** For words that are marked by the colour of the chat. */
val spoken: Color
    @Composable get() = LocalPalette.current.let { if (LocalTint.current == Tint.GRAPHITE) it.control else LocalTint.current.voice(it.dark) }

/** What others say, on a ground that asks for a colour of its own. */
private fun bubbleOn(scene: Scene, dark: Boolean): Color = when (scene) {
    Scene.HEARTS -> if (dark) Color(0xFF4A2340) else Color(0xFFFFE1EB)
    Scene.NIGHT -> if (dark) Color(0xFF232849) else Color(0xFFE2E5FA)
    else -> plainBubble(dark)
}

/** The colours of the app with the accent of one chat, for the ground that lies behind it. */
fun Palette.tinted(tint: Shade, scene: Scene = Scene.PLAIN): Palette {
    val grey = mono && tint == Tint.GRAPHITE
    val both = listOf(tint.from, tint.to)
    return Palette(
        dark, ground, card, ink, secondary, faint, rule, fill, pressed, track,
        accent = if (grey) accent else both, onAccent = if (grey) onAccent else Color.White, control = if (grey) control else tint.from, mark = if (grey) mark else both,
        danger = danger, glass = glass, glow = emptyList(), mono = mono, bubble = bubbleOn(scene, dark),
    )
}

val LocalTint = staticCompositionLocalOf<Shade> { Tint.VIOLET }

@Composable
fun TintedTheme(tint: Shade, scene: Scene = Scene.PLAIN, content: @Composable () -> Unit) {
    val around = LocalPalette.current
    CompositionLocalProvider(
        LocalPalette provides remember(around, tint, scene) { around.tinted(tint, scene) }, LocalTint provides tint, content = content,
    )
}
