package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.core.Signs
import io.github.ducanhdz208.glassenger.ui.glass.LiquidToggle
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type

/** The little round number of what waits. It grows out of its place and goes back into it. The words for it are said by what it sits on. */
@Composable
internal fun Badge(count: Int, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    // Stays what it was while it goes.
    var last by remember { mutableIntStateOf(count) }
    if (count > 0) last = count
    AnimatedVisibility(count > 0, modifier, enter = scaleIn(spring(0.6f, 700f), 0.4f) + fadeIn(tween(120)), exit = scaleOut(tween(150), 0.4f) + fadeOut(tween(150))) {
        Box(Modifier.defaultMinSize(18.dp, 18.dp).clip(Capsule()).background(palette.accentBrush).padding(horizontal = 5.dp).clearAndSetSemantics {}, Alignment.Center) {
            Text(Signs.badge(last), style = Type.tab, color = palette.onAccent, maxLines = 1)
        }
    }
}

/**
 * A line with a switch and, below its name, what it does. [checked] is where the switch stands, and [ground] the colour that
 * it lies on, which its glass looks at.
 */
@Composable
internal fun SwitchRow(
    name: String, checked: () -> Boolean, about: String = "", modifier: Modifier = Modifier, ground: Color = LocalPalette.current.cardSolid, spoken: String = name,
    onChange: (Boolean) -> Unit,
) = Column(modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f).padding(vertical = 8.dp))
        LiquidToggle(checked, onChange, rememberCardBackdrop(ground), Modifier.semantics { contentDescription = spoken })
    }
    if (about.isNotEmpty()) Text(about, Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp), Type.footnote, LocalPalette.current.secondary)
}
