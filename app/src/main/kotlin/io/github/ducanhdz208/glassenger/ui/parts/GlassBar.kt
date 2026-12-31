package io.github.ducanhdz208.glassenger.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.glass.PlainBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette

/** Floating glass that holds words: more blur and more tint than the tab bar, or what lies below would run into them. */
@Composable
fun GlassBar(backdrop: Backdrop, modifier: Modifier = Modifier, shape: () -> Shape = { Capsule() }, tint: Color = LocalPalette.current.glass.copy(alpha = 0.62f), content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.drawBackdrop(
            backdrop, shape,
            effects = {
                if (backdrop !is PlainBackdrop) {
                    vibrancy()
                    blur(9.dp.toPx())
                    lens(14.dp.toPx(), 22.dp.toPx())
                }
            },
            highlight = { Highlight.Default.copy(alpha = 0.5f) },
            onDrawSurface = { drawRect(tint) },
        ),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

/** A small button on a card or in a row. One colour lies behind it, so its glass shows in the edge, in the light and in how it gives way. */
@Composable
fun SmallButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, lit: Boolean = false, height: Dp = 36.dp, padding: Dp = 15.dp, color: Color = LocalPalette.current.fill, content: @Composable RowScope.() -> Unit) =
    LiquidButton(onClick, rememberCardBackdrop(), modifier, enabled, height, padding, floats = false, lit = lit, surfaceColor = color, content = content)

/** What an overlay looks at: the page that it lies on. Only what is no part of that page may use it, or the page would look at itself. */
val LocalUnder = staticCompositionLocalOf<Backdrop?> { null }

/** The page for what opens in a window of its own beside something on it: a menu, the emoji of a message. */
val LocalPage = staticCompositionLocalOf<Backdrop?> { null }

/** [page] as it is seen from another window, which counts from its own corner and not from that of the screen. */
@Composable
fun rememberFromWindow(page: Backdrop): Backdrop = remember(page) { FromWindow(page) }

private class FromWindow(private val page: Backdrop) : Backdrop {
    override val isCoordinatesDependent: Boolean get() = page.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
        with(page) { drawBackdrop(density, coordinates?.let(::OnScreen), layerBlock) }
    }
}

/** Glassenger fills the screen, so a place on the screen is the same place in its window. */
private class OnScreen(private val real: LayoutCoordinates) : LayoutCoordinates by real {
    override fun localToWindow(relativeToLocal: Offset): Offset = real.localToScreen(relativeToLocal)
    override fun localPositionOf(sourceCoordinates: LayoutCoordinates, relativeToSource: Offset): Offset = error("another window")
    override fun localPositionOf(sourceCoordinates: LayoutCoordinates, relativeToSource: Offset, includeMotionFrameOfReference: Boolean): Offset = error("another window")
}

/**
 * The glass of a panel that floats above a page and holds words and buttons. Thicker than that of a bar: more blur, and a [veil] that keeps
 * small print readable whatever lies below. With nothing to look through it is solid.
 */
@Composable
fun Modifier.pane(behind: Backdrop?, shape: Shape, veil: Float = if (LocalPalette.current.dark) 0.58f else 0.66f): Modifier {
    val palette = LocalPalette.current
    val solid = if (palette.dark) palette.cardSolid else palette.ground
    if (behind == null) return shadow(14.dp, shape).clip(shape).background(solid).border(0.75.dp, palette.rule, shape)
    return drawBackdrop(
        behind, { shape },
        effects = {
            vibrancy()
            blur(18.dp.toPx())
            lens(14.dp.toPx(), 26.dp.toPx())
        },
        highlight = { Highlight.Default.copy(alpha = 0.5f) },
        shadow = { Shadow(radius = 22.dp, color = Color.Black.copy(alpha = if (palette.dark) 0.34f else 0.16f)) },
        onDrawSurface = { drawRect(solid.copy(alpha = veil)) },
    ).clip(shape)
}
