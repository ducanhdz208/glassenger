package io.github.ducanhdz208.orbit.ui.parts

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette

/** Floating glass that holds words: more blur and more tint than the tab bar, or what lies below would run into them. */
@Composable
fun GlassBar(backdrop: Backdrop, modifier: Modifier = Modifier, shape: () -> Shape = { Capsule() }, content: @Composable RowScope.() -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier.drawBackdrop(
            backdrop, shape,
            effects = {
                vibrancy()
                blur(9.dp.toPx())
                lens(14.dp.toPx(), 22.dp.toPx())
            },
            highlight = { Highlight.Default.copy(alpha = 0.5f) },
            onDrawSurface = { drawRect(palette.glass.copy(alpha = 0.62f)) },
        ),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}
