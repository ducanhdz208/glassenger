package io.github.ducanhdz208.glassenger.ui.theme

import io.github.ducanhdz208.glassenger.Light
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** Colours by role. One accent marks what is on, running or about to happen, and nothing else. */
@Immutable
class Palette(
    val dark: Boolean,
    val look: Look,
    val ground: Color,
    val card: Color,
    val ink: Color,
    val secondary: Color,
    val faint: Color, // chevrons and other decoration, never text
    val rule: Color,
    val fill: Color,
    val pressed: Color,
    val track: Color,
    val accent: List<Color>, // the fill of a main button, from left to right
    val onAccent: Color,
    val control: Color, // switches and sliders
    val mark: List<Color>, // rings and bars
    val danger: Color,
    val glass: Color,
    /** What others say in a chat. */
    val bubble: Color = plainBubble(dark),
    val bubbleInk: Color = ink,
    /** Below reactions. */
    val pill: Color = bubble,
    val pillInk: Color = secondary,
) {
    /** Without the colours of the chats. */
    val mono: Boolean get() = look == Look.MONO

    /** The same colour where nothing may shine through: sheets, and what a glass thumb on a card sees. */
    val cardSolid: Color = card.copy(alpha = 1f)
    val sheet: Color = if (dark) cardSolid else ground

    /** The colors for whatever stands on [bubble], see InBubble. Without a theme of Messenger they are the same. */
    val inBubble: Palette by lazy(LazyThreadSafetyMode.NONE) {
        if (bubbleInk == ink && reads(secondary, bubble)) this else Palette(
            dark = bubbleInk.luminance() > 0.4f, look = look, ground = bubble, card = bubble, ink = bubbleInk, secondary = towards(lerp(bubbleInk, bubble.copy(alpha = 1f), 0.4f), bubbleInk, bubble),
            faint = bubbleInk.copy(alpha = 0.4f), rule = bubbleInk.copy(alpha = 0.16f), fill = bubbleInk.copy(alpha = 0.12f), pressed = bubbleInk.copy(alpha = 0.2f), track = bubbleInk.copy(alpha = 0.2f),
            accent = accent, onAccent = onAccent, control = towards(control, bubbleInk, bubble), mark = mark, danger = towards(danger, bubbleInk, bubble), glass = glass,
            bubble = bubble, bubbleInk = bubbleInk, pill = pill, pillInk = pillInk,
        )
    }

    val accentBrush: Brush = if (accent.size == 1) SolidColor(accent[0]) else Brush.horizontalGradient(accent)
    val markBrush: Brush = if (mark.size == 1) SolidColor(mark[0]) else Brush.linearGradient(mark)
    val barBrush: Brush = if (mark.size == 1) SolidColor(mark[0]) else Brush.verticalGradient(mark.reversed())
}

fun plainBubble(dark: Boolean): Color = if (dark) Color(0xFF29292C) else Color(0xFFEDEDF1)

val LocalPalette = staticCompositionLocalOf { plainPalette(Look.DEFAULT, dark = false) }

/** Whether it is dark now, for somebody who chose this. */
@Composable
fun Light.isDark(): Boolean = when (this) {
    Light.PHONE -> isSystemInDarkTheme()
    Light.LIGHT -> false
    Light.DARK -> true
}

@Composable
fun GlowTheme(look: Look, dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalPalette provides remember(look, dark) { plainPalette(look, dark) }, content = content)

/** The ground as a picture that the graphics chip keeps: every glass above it looks at it anew in each frame. */
@Composable
fun Ground(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.ground(palette))
}

/** The ground of a page. */
fun Modifier.ground(palette: Palette): Modifier = drawBehind { drawRect(palette.ground) }
