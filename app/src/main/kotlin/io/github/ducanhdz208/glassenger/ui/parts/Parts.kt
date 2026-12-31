package io.github.ducanhdz208.glassenger.ui.parts

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.runtimeShaderEffect
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.ui.glass.PlainBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Look
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.paletteOf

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
        // What comes and goes on a card moves the card with it.
        modifier.fillMaxWidth().clip(RoundedRectangle(26.dp)).background(LocalPalette.current.card).animateContentSize(spring(0.9f, 520f)),
        content = content,
    )
}

/**
 * A few words of which one holds, on a sheet: like the filters above the chats. They are flat, because a sheet lets the page shine through
 * and glass that sees only one colour would be a white patch on it.
 */
@Composable
fun <T> Chips(all: List<T>, chosen: T, name: (T) -> String, modifier: Modifier = Modifier, onChoose: (T) -> Unit) = Row(
    modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp),
) {
    val palette = LocalPalette.current
    for (one in all) {
        val on = one == chosen
        val ground by animateColorAsState(if (on) palette.ink else palette.fill, tween(200), label = "chip")
        val words by animateColorAsState(if (on) palette.ground else palette.ink, tween(200), label = "chip words")
        // Looks 37 high and can be hit on 48.
        Box(Modifier.height(48.dp).selectable(on, null, null, role = Role.Tab) { onChoose(one) }, Alignment.Center) {
            Box(Modifier.height(37.dp).clip(Capsule()).background(ground).padding(horizontal = 16.dp), Alignment.Center) { Text(name(one), style = Type.subheadStrong, color = words, maxLines = 1) }
        }
    }
}

/**
 * A few words of which one holds, on a card, without glass and without anything that moves: for a choice that changes the whole screen, which fades
 * from the one to the other as a whole.
 */
@Composable
fun <T> Plate(all: List<T>, chosen: T, name: (T) -> String, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    val palette = LocalPalette.current
    // Looks 40 high and can be hit on 48.
    Box(modifier.fillMaxWidth().height(48.dp), Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(40.dp).clip(Capsule()).background(palette.fill))
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            for (one in all) {
                val on = one == chosen
                Box(Modifier.weight(1f).height(48.dp).selectable(on, null, null, role = Role.RadioButton) { onChoose(one) }, Alignment.Center) {
                    if (on) Box(Modifier.fillMaxWidth().padding(3.dp).height(34.dp).clip(Capsule()).background(if (palette.dark) palette.ink.copy(alpha = 0.26f).compositeOver(palette.cardSolid) else Color.White))
                    Text(name(one), style = Type.subheadStrong, color = if (on) palette.ink else palette.secondary, maxLines = 1)
                }
            }
        }
    }
}

/** What lies behind the glass thumb of a switch or slider that sits on a card. */
@Composable
fun rememberCardBackdrop(color: Color = LocalPalette.current.cardSolid): Backdrop {
    // Glass is only drawn anew for a state that it has read. A colour that was simply given to it would stay after a change from day to night.
    val now = rememberUpdatedState(color)
    val drawn = rememberCanvasBackdrop { drawRect(now.value) }
    return remember(drawn) { PlainBackdrop(drawn) }
}

/** Blurs and fades what scrolls up under the status bar and the floating buttons. */
@Composable
fun TopEdge(backdrop: Backdrop, modifier: Modifier = Modifier, below: Int = 14, full: Float = 0.35f, tint: Float = 0.72f, blur: Float = 6f) {
    val palette = LocalPalette.current
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier.fillMaxWidth().height(status + below.dp).drawPlainBackdrop(
            backdrop, { RectangleShape },
            effects = {
                blur(blur.dp.toPx())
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

/** The accents of the looks as balls, four in a row. A tap puts one on at once. */
@Composable
fun AccentPicker(chosen: Look, names: (Look) -> String, onChoose: (Look) -> Unit, modifier: Modifier = Modifier) {
    val around = LocalPalette.current
    Column(modifier.fillMaxWidth().selectableGroup().padding(horizontal = 10.dp, vertical = 12.dp), Arrangement.spacedBy(4.dp)) {
        for (row in Look.entries.chunked(4)) Row { for (look in row) {
            val colors = paletteOf(look, around.dark).let { if (look == Look.MONO) it.accent else it.mark }
            val ring by animateColorAsState(if (look == chosen) around.ink else Color.Transparent, tween(220), label = "ring")
            Column(
                Modifier.weight(1f).clip(RoundedRectangle(16.dp)).selectable(look == chosen, role = Role.RadioButton) { onChoose(look) }.padding(vertical = 6.dp),
                Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(46.dp).border(2.dp, ring, CircleShape).padding(5.dp)
                        .clip(CircleShape).background(if (colors.size == 1) SolidColor(colors[0]) else Brush.linearGradient(colors)),
                )
                Text(names(look), style = if (look == chosen) Type.footnoteStrong else Type.footnote, color = if (look == chosen) around.ink else around.secondary, maxLines = 1)
            }
        } }
    }
}
