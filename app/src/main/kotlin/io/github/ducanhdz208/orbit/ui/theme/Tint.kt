package io.github.ducanhdz208.orbit.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.ducanhdz208.orbit.core.Field

/**
 * The colour of one chat: its orb, the send button and one's own words. White reads well on [from] and [to];
 * [pale] is for words on a dark ground. TintTest works out the contrasts.
 */
@Immutable
enum class Tint(val from: Color, val to: Color, val pale: Color) {
    VIOLET(Color(0xFF7C3AED), Color(0xFFA21CAF), Color(0xFFD3C4FF)),
    PINK(Color(0xFFA21CAF), Color(0xFFBE185D), Color(0xFFFBBCE0)),
    ROSE(Color(0xFFBE123C), Color(0xFFC2410C), Color(0xFFFFBFC8)),
    AMBER(Color(0xFF9A3412), Color(0xFFA16207), Color(0xFFFCD581)),
    LEAF(Color(0xFF166534), Color(0xFF0F766E), Color(0xFF9BEFC4)),
    TEAL(Color(0xFF0F766E), Color(0xFF0369A1), Color(0xFF8DECEA)),
    SKY(Color(0xFF0369A1), Color(0xFF2563EB), Color(0xFFA9DCFF)),
    INDIGO(Color(0xFF4338CA), Color(0xFF7C3AED), Color(0xFFC3CDFF)),
    GRAPHITE(Color(0xFF4B4B52), Color(0xFF66666E), Color(0xFFE4E4E7));

    private val deep = lerp(from, Color.Black, 0.22f)

    /** For words in the colour of the chat. */
    fun voice(dark: Boolean): Color = if (dark) pale else deep

    companion object {
        /** Always the same for the same chat. */
        fun of(id: String): Tint = coloured[(Field.direction(id) * coloured.size).toInt().coerceIn(coloured.indices)]

        private val coloured = entries - GRAPHITE
    }
}

/** One's own words: the ground and the letters on it. Without a colour they stand out by light and dark alone. */
val ownWords: Pair<Color, Color>
    @Composable get() {
        val tint = LocalTint.current
        return if (tint != Tint.GRAPHITE) tint.from to Color.White else if (LocalPalette.current.dark) Color(0xFFE9E9ED) to Color(0xFF0B0B0C) else Color(0xFF1C1C1E) to Color.White
    }

/** The colour of a chat for which nobody has chosen one. */
@Composable
fun tintOf(id: String): Tint = if (LocalPalette.current.mono) Tint.GRAPHITE else remember(id) { Tint.of(id) }

/** The colours of the app with the accent of one chat. */
fun Palette.tinted(tint: Tint): Palette = if (mono && tint == Tint.GRAPHITE) this else Palette(
    dark, ground, card, ink, secondary, faint, rule, fill, pressed, track,
    accent = listOf(tint.from, tint.to), onAccent = Color.White, control = tint.from, mark = listOf(tint.from, tint.to),
    danger = danger, glass = glass,
    glow = emptyList(), mono = mono,
)

val LocalTint = staticCompositionLocalOf { Tint.VIOLET }

@Composable
fun TintedTheme(tint: Tint, content: @Composable () -> Unit) {
    val around = LocalPalette.current
    CompositionLocalProvider(
        LocalPalette provides remember(around, tint) { around.tinted(tint) }, LocalTint provides tint, content = content,
    )
}
