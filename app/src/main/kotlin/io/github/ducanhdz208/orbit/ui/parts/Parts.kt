package io.github.ducanhdz208.orbit.ui.parts

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Look
import io.github.ducanhdz208.orbit.ui.theme.Type
import io.github.ducanhdz208.orbit.ui.theme.ground
import io.github.ducanhdz208.orbit.ui.theme.paletteOf

@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Type.body,
    color: Color = Color.Unspecified,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
) {
    val ink = if (color.isSpecified) color else LocalPalette.current.ink
    BasicText(
        text, modifier, style.copy(color = ink, textAlign = align),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

/** A group of rows on one white (or dark grey) card. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedRectangle(26.dp)).background(LocalPalette.current.card),
        content = content,
    )
}

/** A ring that shows how much is left, clockwise from the top. */
@Composable
fun Ring(
    left: () -> Float, modifier: Modifier = Modifier, width: Dp = 5.dp,
    track: Color = LocalPalette.current.track,
) {
    Box(modifier) {
        LitArc(width, 0.dp, { left().coerceIn(0f, 1f) }, Modifier.matchParentSize()) { at, box ->
            drawArc(track, 0f, 360f, false, at, box, style = Stroke(width.toPx()))
        }
    }
}

/**
 * The lit part of a ring that lies [inset] from the edge, over whatever [below] draws.
 * In a look that glows, its light spills over the edges.
 */
@Composable
fun LitArc(
    width: Dp, inset: Dp, share: () -> Float, modifier: Modifier = Modifier, below: DrawScope.(at: Offset, box: Size) -> Unit,
) {
    val palette = LocalPalette.current
    fun DrawScope.place(draw: DrawScope.(at: Offset, box: Size) -> Unit) {
        val edge = inset.toPx() + width.toPx() / 2
        draw(Offset(edge, edge), Size(size.width - 2 * edge, size.height - 2 * edge))
    }
    fun DrawScope.arc(alpha: Float) = place { at, box ->
        val sweep = 360f * share()
        if (sweep > 0.5f) drawArc(palette.markBrush, -90f, sweep, false, at, box, alpha, Stroke(width.toPx(), cap = StrokeCap.Round))
    }
    Box(modifier) {
        Canvas(Modifier.matchParentSize()) { place(below) }
        if (palette.glows) {
            Canvas(Modifier.matchParentSize().blur(width * 0.7f + 3.dp, BlurredEdgeTreatment.Unbounded)) { arc(0.75f) }
        }
        Canvas(Modifier.matchParentSize()) { arc(1f) }
    }
}

/** The light behind the one hero object of a page: it shines past the edge of whatever round thing lies on it. */
@Composable
fun Halo(modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    if (palette.glows) Canvas(modifier) {
        val reach = size.minDimension * 0.78f
        val light = palette.mark[palette.mark.size / 2]
        drawCircle(
            Brush.radialGradient(0.55f to light.copy(alpha = 0.5f), 0.75f to light.copy(alpha = 0.16f), 1f to light.copy(alpha = 0f), radius = reach),
            reach,
        )
    }
}

/** What lies behind the glass thumb of a switch or slider that sits on a card. */
@Composable
fun rememberCardBackdrop(color: Color = LocalPalette.current.cardSolid): Backdrop = rememberCanvasBackdrop { drawRect(color) }

/** Two to four choices in one capsule. */
@Composable
fun Segments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) =
    Segments(labels.size, selected, onSelect, modifier) { index ->
        Text(
            labels[index], Modifier.padding(horizontal = 6.dp),
            if (index == selected) Type.footnoteStrong else Type.footnote, maxLines = 1, align = TextAlign.Center,
        )
    }

@Composable
fun Segments(
    count: Int, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, height: Dp = 44.dp,
    label: @Composable (Int) -> Unit,
) {
    val palette = LocalPalette.current
    BoxWithConstraints(
        modifier.fillMaxWidth().height(height).clip(Capsule()).background(palette.fill).padding(3.dp),
    ) {
        val width = maxWidth / count
        val at by animateDpAsState(width * selected, spring(0.82f, 520f), label = "segment")
        Box(
            Modifier.offset(x = at).size(width, height - 6.dp).shadow(3.dp, Capsule(), ambientColor = Color(0x40000000))
                .clip(Capsule()).background(if (!palette.dark) Color.White else if (palette.glows) palette.faint else Color(0xFF636366)),
        )
        Row(Modifier.fillMaxSize().selectableGroup()) {
            repeat(count) { index ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().selectable(
                        index == selected, interactionSource = null, indication = null, role = Role.RadioButton,
                    ) { onSelect(index) },
                    Alignment.Center,
                ) { label(index) }
            }
        }
    }
}

/** Blurs and fades what scrolls up under the status bar and the floating buttons. */
@Composable
fun TopEdge(backdrop: Backdrop, modifier: Modifier = Modifier, below: Int = 14, full: Float = 0.35f, tint: Float = 0.72f) {
    val palette = LocalPalette.current
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier.fillMaxWidth().height(status + below.dp).drawPlainBackdrop(
            backdrop, { RectangleShape },
            effects = {
                blur(6.dp.toPx())
                runtimeShaderEffect("EdgeFade", EDGE_FADE, "content") {
                    setFloatUniform("size", size.width, size.height)
                    setColorUniform("tint", palette.sky)
                    setFloatUniform("full", full)
                    setFloatUniform("share", tint)
                }
            },
        ),
    )
}

private const val EDGE_FADE = """
uniform shader content;
uniform float2 size;
uniform float full; // how much of the height is covered before the fading starts
uniform float share;
layout(color) uniform half4 tint;

half4 main(float2 at) {
    float strength = smoothstep(size.y, size.y * full, at.y);
    half4 seen = mix(content.eval(at), tint, half(share));
    return seen * strength;
}"""

/** Every look as a small page of its own. A tap puts it on at once. */
@Composable
fun LookPicker(chosen: Look, names: (Look) -> String, onChoose: (Look) -> Unit, modifier: Modifier = Modifier) {
    val around = LocalPalette.current
    val shape = RoundedRectangle(28.dp)
    Column(modifier.selectableGroup(), Arrangement.spacedBy(12.dp)) {
        for (pair in Look.entries.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (look in pair) {
                val palette = paletteOf(look, around.dark)
                CompositionLocalProvider(LocalPalette provides palette) {
                    Column(
                        Modifier.weight(1f).clip(shape).ground(palette)
                            .border(if (look == chosen) 2.5.dp else 1.dp, if (look == chosen) around.ink else around.rule, shape)
                            .selectable(look == chosen, role = Role.RadioButton) { onChoose(look) }
                            .padding(horizontal = 16.dp).padding(top = 26.dp, bottom = 16.dp),
                        Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally,
                    ) {
                        Ring({ 0.7f }, Modifier.size(84.dp), width = 9.dp)
                        Box(Modifier.fillMaxWidth().height(10.dp).clip(Capsule()).background(palette.accentBrush))
                        Text(names(look), Modifier.fillMaxWidth(), Type.subheadStrong)
                    }
                }
            }
        }
    }
}
