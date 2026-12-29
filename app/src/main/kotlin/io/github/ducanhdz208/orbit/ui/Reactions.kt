package io.github.ducanhdz208.orbit.ui

import io.github.ducanhdz208.orbit.ui.parts.Pop
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Emojis
import io.github.ducanhdz208.orbit.core.Reaction
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type

/** Messenger writes some emoji with and some without the sign that asks for colour. */
fun sameEmoji(a: String, b: String): Boolean = a.replace("\uFE0F", "") == b.replace("\uFE0F", "")

/** What stands beside a message: it grows out of it and goes back. */
@Composable
private fun Beside(shown: Boolean, mine: Boolean, onClose: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val place = remember(mine, density) { with(density) { Above(mine, 6.dp.roundToPx(), 8.dp.roundToPx(), 100.dp.roundToPx()) } }
    Pop(shown, onClose, place, TransformOrigin(if (mine) 0.9f else 0.1f, 1f), 10.dp, content)
}

/** The emoji for a message. [onReact] gets an empty text when the reaction is taken back. */
@Composable
fun ReactionBar(shown: Boolean, mine: Boolean, reactions: List<Reaction>, onReact: (String) -> Unit, onClose: () -> Unit) = Beside(shown, mine, onClose) {
    val palette = LocalPalette.current
    val settings by androidx.compose.ui.platform.LocalContext.current.orbit.settings.state.collectAsStateWithLifecycle()
    val usual = remember(settings.skinTone) { Emojis.quickReactions(settings.skinTone) }
    val chosen = reactions.firstOrNull { it.mine }?.emoji.orEmpty()
    var all by remember { mutableStateOf(false) }
    val ground = if (palette.dark) palette.pressed else palette.ground
    val react: (String) -> Unit = { emoji ->
        onClose()
        onReact(if (sameEmoji(emoji, chosen)) "" else emoji)
    }
    AnimatedContent(all, transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(100)) using SizeTransform(false) { _, _ -> spring(0.8f, 500f) } }, contentAlignment = if (mine) Alignment.BottomEnd else Alignment.BottomStart, label = "emoji") { every ->
    if (every) {
        Column(Modifier.shadow(16.dp, RoundedRectangle(24.dp)).clip(RoundedRectangle(24.dp)).background(ground).width(312.dp).padding(8.dp)) { EmojiGrid(chosen.ifEmpty { usual[0] }, onChoose = react) }
    } else {
        Row(Modifier.shadow(16.dp, Capsule()).clip(Capsule()).background(ground).padding(horizontal = 5.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            for (emoji in if (chosen.isEmpty() || usual.any { sameEmoji(it, chosen) }) usual else usual.dropLast(1) + chosen) {
                val on = sameEmoji(emoji, chosen)
                Box(
                    Modifier.size(44.dp, 48.dp).clickable(null, null, role = Role.Button) { react(emoji) }.semantics { contentDescription = if (on) "Take back $emoji" else "React with $emoji" },
                    Alignment.Center,
                ) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(if (on) palette.fill else Color.Transparent), Alignment.Center) {
                        Text(emoji, style = Type.body.copy(fontSize = 27.sp, lineHeight = 34.sp))
                    }
                }
            }
            Box(Modifier.size(44.dp, 48.dp).clickable(null, null, role = Role.Button) { all = true }.semantics { contentDescription = "More emoji" }, Alignment.Center) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(palette.fill), Alignment.Center) { Icon(Icons.Plus, null, size = 17.dp, color = palette.secondary) }
            }
        }
    }
    }
}

/** Whose reactions they are. */
@Composable
fun WhoReacted(shown: Boolean, mine: Boolean, reactions: List<Reaction>, onClose: () -> Unit) = Beside(shown, mine, onClose) {
    val palette = LocalPalette.current
    Column(Modifier.shadow(16.dp, RoundedRectangle(20.dp)).clip(RoundedRectangle(20.dp)).background(if (palette.dark) palette.pressed else palette.ground).widthIn(min = 120.dp, max = 280.dp).padding(vertical = 5.dp)) {
        for (one in reactions) {
            val who = listOf(if (one.mine) "You" else "", one.who).filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "Somebody" }
            Text("${one.emoji}  $who", Modifier.padding(horizontal = 16.dp, vertical = 7.dp), Type.subhead, maxLines = 3)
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

/** The reactions, on the lower edge of what they are about. */
@Composable
fun ReactionPill(reactions: List<Reaction>, fresh: Boolean, modifier: Modifier, tap: () -> Unit) {
    val palette = LocalPalette.current
    val count = reactions.sumOf { it.count }
    val size = remember { Animatable(if (fresh) 0.3f else 1f) }
    LaunchedEffect(Unit) { size.animateTo(1f, spring(0.55f, 600f)) }
    Row(
        modifier.graphicsLayer { scaleX = size.value; scaleY = size.value }.clip(Capsule()).background(palette.bubble).border(1.5.dp, palette.ground, Capsule()).clickable(role = Role.Button, onClick = tap)
            .semantics(mergeDescendants = true) {}.padding(horizontal = 7.dp, vertical = 3.dp),
        Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
    ) {
        for (one in reactions.take(3)) Text(one.emoji, style = Type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp))
        if (count > 1) Text("$count", Modifier.padding(start = 2.dp), Type.caption, palette.secondary)
    }
}
