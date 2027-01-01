package io.github.ducanhdz208.glassenger.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import io.github.ducanhdz208.glassenger.core.Field

/**
 * The colour of one chat: its orb, the send button and one's own words. [ink] reads well on [all];
 * [pale] is for words on a dark ground and [deep] for words on a light one. TintTest works out the contrasts.
 */
@Immutable
interface Shade {
    val from: Color
    val to: Color
    val pale: Color
    val deep: Color
    val all: List<Color> get() = listOf(from, to)
    val ink: Color get() = Color.White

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
data class Mixed(override val all: List<Color>, override val pale: Color, override val deep: Color, override val ink: Color = Color.White) : Shade {
    override val from get() = all.first()
    override val to get() = all.last()

    companion object {
        /** What Messenger shows where nobody has chosen anything. Those chats keep the colours of the look. */
        private val usual = setOf(0x0084FF, 0x0A7CFF, 0x0078FF, 0x0088FF, 0x0099FF)

        /** Null where the chat has no colour of its own. The upper byte is not to be trusted. */
        fun of(argb: Long): Mixed? {
            val rgb = (argb and 0xFFFFFF).toInt()
            return if (rgb == 0 || rgb in usual) null else of(Color(0xFF000000 or rgb.toLong()))
        }

        fun of(color: Color, other: Color? = null): Mixed {
            val from = towards(color, Color.Black, Color.White)
            return Mixed(listOf(from, if (other == null) lerp(from, Color.Black, 0.16f) else towards(other, Color.Black, Color.White)), towards(color, Color.White, darkest), towards(from, Color.Black, lightest))
        }

        /** The colours of a look, whose words are not always white. */
        fun of(all: List<Color>, ink: Color, pale: Color, deep: Color) = Mixed(all, towards(pale, Color.White, darkest), towards(deep, Color.Black, lightest), ink)

        private val darkest = Color(0xFF4A2340) // the lightest and the darkest ground on which such words stand
        private val lightest = Color(0xFFE2E5FA)
    }
}

/** Goes from [color] to [end] until it can be read together with [other]. */
fun towards(color: Color, end: Color, other: Color): Color = (0..50).asSequence().map { lerp(color, end, it / 50f) }.firstOrNull { reads(it, other, 4.6f) } ?: end

fun contrast(a: Color, b: Color): Float {
    val one = a.luminance() + 0.05f
    val two = b.luminance() + 0.05f
    return maxOf(one, two) / minOf(one, two)
}

/** Whether words can be read on a ground. If something shines through, that may be anything between black and white. */
fun reads(words: Color, ground: Color, least: Float = 4.5f): Boolean =
    if (ground.alpha >= 0.999f) contrast(words, ground) >= least else contrast(words, ground.compositeOver(Color.Black)) >= least && contrast(words, ground.compositeOver(Color.White)) >= least

/** One's own words: the ground and the letters on it. Bubbles are drawn with ownBubble, which lets one light go through all of them. */
val ownWords: Pair<Color, Color>
    @Composable get() = LocalDress.current.let { it.own.first() to it.ownInk }

/** The colours of one's own bubbles within a single one, for small pictures of a chat. */
val ownBubbleBrush: Brush
    @Composable get() = Brush.verticalGradient(LocalDress.current.own.let { if (it.size == 1) it + it else it })

/** The colour of a person or a group, for their orb. */
@Composable
fun tintOf(id: String): Tint = if (LocalPalette.current.mono) Tint.GRAPHITE else remember(id) { Tint.of(id) }

/** For words that are marked by the colour of the chat. */
val spoken: Color
    @Composable get() = LocalPalette.current.let { if (LocalTint.current == Tint.GRAPHITE) it.control else LocalTint.current.voice(it.dark) }

val LocalTint = staticCompositionLocalOf<Shade> { Tint.VIOLET }
