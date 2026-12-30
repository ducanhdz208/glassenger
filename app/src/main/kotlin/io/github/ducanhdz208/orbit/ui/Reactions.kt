package io.github.ducanhdz208.orbit.ui

import io.github.ducanhdz208.orbit.ui.parts.Pop
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Reaction
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.Type
import io.github.ducanhdz208.orbit.ui.parts.LocalPage
import io.github.ducanhdz208.orbit.ui.parts.pane

/** Messenger writes some emoji with and some without the sign that asks for colour. */
fun sameEmoji(a: String, b: String): Boolean = a.replace("\uFE0F", "") == b.replace("\uFE0F", "")

/** Adds the colour variation selector when Messenger returns a text-default emoji like bare ❤ (which Android otherwise draws black). */
fun colorEmoji(emoji: String): String = when (emoji) {
    "\u2764", "\u2665" -> "\u2764\uFE0F"
    "\u2763", "\u263A", "\u2639", "\u270C", "\u261D", "\u2600", "\u2708", "\u2744" -> "$emoji\uFE0F"
    else -> emoji
}

/** What stands beside a message: it grows out of it and goes back. */
@Composable
private fun Beside(shown: Boolean, mine: Boolean, onClose: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val place = remember(mine, density) { with(density) { Above(mine, 6.dp.roundToPx(), 8.dp.roundToPx(), 100.dp.roundToPx()) } }
    Pop(shown, onClose, place, TransformOrigin(if (mine) 0.9f else 0.1f, 1f), 10.dp, content)
}

/** Whose reactions they are. */
@Composable
fun WhoReacted(shown: Boolean, mine: Boolean, reactions: List<Reaction>, onClose: () -> Unit) = Beside(shown, mine, onClose) {
    val shape = RoundedRectangle(20.dp)
    Column(Modifier.pane(LocalPage.current, shape).widthIn(min = 120.dp, max = 280.dp).padding(vertical = 5.dp)) {
        for (one in reactions) {
            val who = listOf(if (one.mine) "You" else "", one.who).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "Somebody" }
            Text("${colorEmoji(one.emoji)}  $who", Modifier.padding(horizontal = 16.dp, vertical = 7.dp), Type.subhead, maxLines = 3)
        }
    }
}

/** Above the message, or below it where the header would be in the way. */
private class Above(val mine: Boolean, val gap: Int, val edge: Int, val top: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = if (mine) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val above = anchorBounds.top - popupContentSize.height + gap
        val y = if (above >= top) above else anchorBounds.bottom - gap
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            y.coerceIn(top, (windowSize.height - popupContentSize.height - edge).coerceAtLeast(top)),
        )
    }
}
