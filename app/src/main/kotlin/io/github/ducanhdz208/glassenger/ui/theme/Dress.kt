package io.github.ducanhdz208.glassenger.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import io.github.ducanhdz208.glassenger.core.MessengerTheme
import io.github.ducanhdz208.glassenger.core.Scene
import io.github.ducanhdz208.glassenger.core.ThemeSide

/** What a chat wears, worked out for this phone: every word on it can be read. */
@Immutable
data class Dress(
    /** The send button, and words that are marked by the colour of the chat. */
    val shade: Shade,
    val scene: Scene,
    /** Whether the chat is dark. Some themes are, even by day. */
    val night: Boolean,
    /** One's own bubbles, from the top of the screen to its bottom, and the letters on them. */
    val own: List<Color>,
    val ownInk: Color,
    val theirs: List<Color>,
    val theirInk: Color,
    /** The theme of Messenger that gives the colours of one's own bubbles, null for a colour of Glassenger's. */
    val colored: ThemeSide? = null,
    /** The theme of Messenger that lies behind everything, and its half for the light that the app is in. */
    val theme: MessengerTheme? = null,
    val ground: ThemeSide? = null,
) {
    /** Whether something other than a plain colour lies behind the messages. */
    val busy: Boolean get() = if (scene == Scene.THEME) ground != null && (ground.picture.isNotEmpty() || ground.ground.size > 1) else scene != Scene.PLAIN
}

/**
 * The one place that decides what a chat wears. What somebody has chosen for themself ([tint], [scene]) comes first, then the theme
 * that the chat has in Messenger, then the look of the app ([Look.shade]): grey in Mono, which has no colours on purpose, and the
 * usual blue in Default. A theme that somebody has chosen in Messenger is shown in every look, and the usual blue is no such choice.
 * [color] is the colour of the bubbles as the chat itself names it, for as long as nobody has told how its theme looks.
 */
fun dressOf(theme: MessengerTheme?, color: Long, tint: Tint?, scene: Scene, around: Palette): Dress {
    val real = theme?.takeUnless { it.usual }
    val side = real?.side(around.dark)
    val colored = side.takeIf { tint == null }
    val ground = side.takeIf { scene == Scene.THEME }
    val shade = tint ?: side?.let(::shadeOf) ?: (if (theme == null) Mixed.of(color) else null) ?: if (around.mono && real != null) Tint.BLUE else around.look.shade
    val night = ground?.night ?: around.dark
    val plain = plainWear(shade, scene, night, plainPalette(around.look, night).bubble)
    val own = colored?.own?.takeIf { it.isNotEmpty() }?.let { speech(it.map(::Color), inkOf(colored.ownWords), Color.White) } ?: (plain.own to plain.ownInk)
    val theirs = ground?.theirs?.takeIf { it.isNotEmpty() }?.let { speech(it.map(::Color), inkOf(ground.theirWords), if (night) Color.White else INK) } ?: (plain.theirs to plain.theirInk)
    return Dress(shade, scene, night, own.first, own.second, theirs.first, theirs.second, colored, real.takeIf { ground != null }, ground)
}

private fun inkOf(argb: Long): Color? = if (argb == 0L) null else Color(argb).copy(alpha = 1f)

/** Without anything from Messenger. */
fun plainWear(shade: Shade, scene: Scene, night: Boolean, bubble: Color = plainBubble(night)): Dress {
    // Without a colour, one's own words stand out by light and dark alone.
    val (own, ink) = if (shade != Tint.GRAPHITE) shade.all to shade.ink else if (night) listOf(Color(0xFFE9E9ED)) to INK else listOf(Color(0xFF1C1C1E)) to Color.White
    return Dress(shade, scene, night, own, ink, listOf(bubbleOn(scene, night, bubble)), if (night) Color.White else INK)
}

private val INK = Color(0xFF0B0B0C)

/** Whether a theme is dark in itself, null if it does not say. */
private val ThemeSide.night: Boolean? get() = (listOf(bar, field) + ground + theirs).firstOrNull { it != 0L }?.let { Color(it).luminance() < 0.25f }

private fun shadeOf(side: ThemeSide): Shade? {
    val first = side.accent.takeIf { it != 0L } ?: side.own.firstOrNull() ?: return null
    return Mixed.of(Color(first).copy(alpha = 1f), Color(side.own.lastOrNull() ?: first).copy(alpha = 1f))
}

/**
 * Bubbles and the letters on them, as close to Messenger's as reading allows. A colour gives way a little; before it would lose too much
 * of itself, the letters change between light and dark. What shines through is made more solid until it no longer matters what is below.
 */
fun speech(colors: List<Color>, ink: Color?, usual: Color): Pair<List<Color>, Color> {
    for (words in listOfNotNull(ink, usual, Color.White, INK).distinct()) {
        val end = if (words.luminance() > 0.4f) Color.Black else Color.White
        val moved = colors.map { color -> (0..GIVES).firstNotNullOfOrNull { step -> solid(lerp(color, end.copy(alpha = color.alpha), step / 50f), words) } }
        if (null !in moved) return moved.filterNotNull() to words
    }
    return colors.map { towards(it.copy(alpha = 1f), Color.Black, Color.White) } to Color.White
}

private const val GIVES = 14 // of fifty steps to black or white

private fun solid(color: Color, words: Color): Color? =
    if (!reads(words, color.copy(alpha = 1f), 4.6f)) null else (0..10).firstNotNullOf { step -> color.copy(alpha = color.alpha + (1f - color.alpha) * step / 10f).takeIf { step == 10 || reads(words, it, 4.6f) } }

/** What others say, on a ground that asks for a colour of its own. */
private fun bubbleOn(scene: Scene, dark: Boolean, plain: Color): Color = when (scene) {
    Scene.HEARTS -> if (dark) Color(0xFF4A2340) else Color(0xFFFFE1EB)
    Scene.NIGHT -> if (dark) Color(0xFF232849) else Color(0xFFE2E5FA)
    else -> plain
}

/** The colours of the app for one chat. */
fun Palette.wearing(dress: Dress): Palette {
    val base = plainPalette(look, dress.night)
    val own = dress.colored == null && dress.shade == look.shade
    val all = if (dress.colored == null) dress.shade.all else dress.own
    val pill = dress.ground?.pill?.takeIf { it != 0L }?.let { speech(listOf(Color(it)), base.secondary, base.ink) }
    return Palette(
        base.dark, look, base.ground, base.card, base.ink, base.secondary, base.faint, base.rule, base.fill, base.pressed, base.track,
        accent = if (own) base.accent else all, onAccent = if (own) base.onAccent else if (dress.colored == null) dress.shade.ink else dress.ownInk,
        control = if (own) base.control else if (dress.colored == null) dress.shade.from else dress.shade.voice(base.dark), mark = if (own) base.mark else all,
        danger = base.danger, glass = glassOf(base, dress.ground), bubble = dress.theirs[dress.theirs.size / 2], bubbleInk = dress.theirInk,
        pill = pill?.first?.first() ?: dress.theirs.first(), pillInk = pill?.second ?: if (reads(base.secondary, dress.theirs.first())) base.secondary else dress.theirInk,
    )
}

/** Glass takes on as much of the header's colour as the words on it bear. */
private fun glassOf(base: Palette, side: ThemeSide?): Color {
    val bar = side?.let { if (it.bar != 0L) it.bar else it.field }?.takeIf { it != 0L } ?: return base.glass
    val clear = base.glass.copy(alpha = 1f)
    val share = (6 downTo 1).firstOrNull { reads(base.secondary, lerp(clear, Color(bar).copy(alpha = 1f), it / 10f)) } ?: return base.glass
    return lerp(clear, Color(bar).copy(alpha = 1f), share / 10f).copy(alpha = base.glass.alpha)
}

/** The colours of the app with the accent of one chat, for the ground that lies behind it. */
fun Palette.tinted(tint: Shade, scene: Scene = Scene.PLAIN): Palette = wearing(plainWear(tint, scene, dark, plainPalette(look, dark).bubble))

val LocalDress = staticCompositionLocalOf { plainWear(Tint.VIOLET, Scene.PLAIN, false) }

/** [whole] is for the chat itself. A page about it takes over the colours, but stays as light or dark as the app is. */
@Composable
fun DressedTheme(dress: Dress, whole: Boolean = true, content: @Composable () -> Unit) {
    val around = LocalPalette.current
    val worn = if (whole || dress.night == around.dark) dress else remember(dress, around) { dress.copy(night = around.dark, theirs = listOf(plainPalette(around.look, around.dark).bubble), theirInk = around.ink, ground = null, theme = null) }
    CompositionLocalProvider(LocalPalette provides remember(around, worn) { around.wearing(worn) }, LocalTint provides worn.shade, LocalDress provides worn, content = content)
}

/** Puts the right colours on whatever stands in a bubble of somebody else. In Messenger these can be anything. */
@Composable
fun InBubble(content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    if (palette.inBubble === palette) content() else CompositionLocalProvider(LocalPalette provides palette.inBubble, content = content)
}

@Composable
fun Modifier.ownBubble(): Modifier = through(LocalDress.current.own)

@Composable
fun Modifier.theirBubble(): Modifier = through(LocalDress.current.theirs)

/**
 * As in Messenger, one light goes over the whole screen, and every bubble is a window to it. Where a bubble stands is only looked up
 * for drawing, so scrolling composes nothing anew.
 */
fun Modifier.through(colors: List<Color>): Modifier = if (colors.all { it == colors[0] }) background(colors[0]) else this then Through(colors)

private data class Through(val colors: List<Color>) : ModifierNodeElement<Window>() {
    override fun create() = Window(colors)
    override fun update(node: Window) = node.paint(colors)
    override fun InspectorInfo.inspectableProperties() { name = "through" }
}

private class Window(private var colors: List<Color>) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var above = 0f
    private var whole = 0f
    private var light: Brush? = null

    fun paint(new: List<Color>) {
        colors = new
        light = null
        invalidateDraw()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val now = coordinates.positionInRoot().y
        val height = coordinates.findRootCoordinates().size.height.toFloat()
        if (now == above && height == whole) return
        if (height != whole) light = null
        above = now
        whole = height
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        // One brush for as long as the colours stay: moving the paper below it is cheaper than making a new one in each frame.
        val brush = light ?: Brush.verticalGradient(colors, 0f, whole.coerceAtLeast(1f)).also { light = it }
        translate(top = -above) { drawRect(brush, Offset(0f, above), size) }
        drawContent()
    }
}
