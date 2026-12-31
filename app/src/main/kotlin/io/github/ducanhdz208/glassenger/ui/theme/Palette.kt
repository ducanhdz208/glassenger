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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** Colours by role. One accent marks what is on, running or about to happen, and nothing else. */
@Immutable
class Palette(
    val dark: Boolean,
    val ground: Color,
    val card: Color, // lets the glow behind it through, where there is one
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
    val glow: List<Color>, // the lights behind a page: top left, top right, bottom
    val mono: Boolean = false, // without the colours of the chats
    /** What others say in a chat. */
    val bubble: Color = plainBubble(dark),
    val bubbleInk: Color = ink,
    /** Below reactions. */
    val pill: Color = bubble,
    val pillInk: Color = secondary,
) {
    /** The same colour where nothing may shine through: sheets, and what a glass thumb on a card sees. */
    val cardSolid: Color = card.copy(alpha = 1f)
    val sheet: Color = if (dark) cardSolid else ground

    /** What the ground looks like at the top of a page, on the whole. */
    val sky: Color = if (glow.isEmpty()) ground else lerp(glow[0], glow[1], 0.5f).let { it.copy(alpha = it.alpha * 0.55f) }.compositeOver(ground)

    /** The colors for whatever stands on [bubble], see InBubble. Without a theme of Messenger they are the same. */
    val inBubble: Palette by lazy(LazyThreadSafetyMode.NONE) {
        if (bubbleInk == ink && reads(secondary, bubble)) this else Palette(
            dark = bubbleInk.luminance() > 0.4f, ground = bubble, card = bubble, ink = bubbleInk, secondary = towards(lerp(bubbleInk, bubble.copy(alpha = 1f), 0.4f), bubbleInk, bubble),
            faint = bubbleInk.copy(alpha = 0.4f), rule = bubbleInk.copy(alpha = 0.16f), fill = bubbleInk.copy(alpha = 0.12f), pressed = bubbleInk.copy(alpha = 0.2f), track = bubbleInk.copy(alpha = 0.2f),
            accent = accent, onAccent = onAccent, control = towards(control, bubbleInk, bubble), mark = mark, danger = towards(danger, bubbleInk, bubble), glass = glass, glow = glow, mono = mono,
            bubble = bubble, bubbleInk = bubbleInk, pill = pill, pillInk = pillInk,
        )
    }

    val glows: Boolean get() = glow.isNotEmpty()
    val accentBrush: Brush = if (accent.size == 1) SolidColor(accent[0]) else Brush.horizontalGradient(accent)
    val markBrush: Brush = if (mark.size == 1) SolidColor(mark[0]) else Brush.linearGradient(mark)
    val barBrush: Brush = if (mark.size == 1) SolidColor(mark[0]) else Brush.verticalGradient(mark.reversed())
}

fun plainBubble(dark: Boolean): Color = if (dark) Color(0xFF29292C) else Color(0xFFEDEDF1)

val LocalPalette = staticCompositionLocalOf { paletteOf(Look.entries.first(), dark = false) }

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

/**
 * A plain ground with the accent of a look. The pictures of people bring all the colour that a page of chats can bear.
 */
fun plainPalette(look: Look, dark: Boolean): Palette {
    val base = paletteOf(Look.MONO, dark)
    val accent = paletteOf(look, dark)
    return Palette(
        dark, ground = if (dark) Color.Black else Color.White, card = if (dark) base.card else Color(0xFFF2F2F7),
        ink = base.ink, secondary = base.secondary, faint = base.faint, rule = base.rule, fill = base.fill, pressed = base.pressed, track = base.track,
        accent = accent.accent, onAccent = accent.onAccent, control = accent.control, mark = accent.mark,
        danger = base.danger, glass = base.glass, glow = emptyList(), mono = look == Look.MONO,
    )
}

/** The ground as a picture that the graphics chip keeps: every glass above it looks at it anew in each frame. */
@Composable
fun Ground(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    Box(modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.ground(palette))
}

/** The ground of a page, with the lights of the look behind everything. */
fun Modifier.ground(palette: Palette): Modifier = drawBehind {
    drawRect(palette.ground)
    if (!palette.glows) return@drawBehind
    fun light(color: Color, x: Float, y: Float, reach: Float) {
        // Falls off softly, or the edge of the light would show.
        drawRect(
            Brush.radialGradient(
                0f to color, 0.35f to color.copy(alpha = color.alpha * 0.55f), 0.7f to color.copy(alpha = color.alpha * 0.14f),
                1f to color.copy(alpha = 0f), center = Offset(size.width * x, size.height * y), radius = size.width * reach,
            ),
        )
    }
    light(palette.glow[0], 0f, 0f, 1.15f)
    light(palette.glow[1], 1.05f, 0.16f, 1.05f)
    light(palette.glow[2], 0.5f, 1.04f, 1.1f)
}
