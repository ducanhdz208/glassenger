package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type

/** How far an own message has come: a ring while it is on its way, with a check when Messenger has it, and full when it has arrived. */
@Composable
fun MarkSign(mark: String, modifier: Modifier = Modifier, size: Dp = 14.dp) {
    val palette = LocalPalette.current
    val words = when (mark) { "sending" -> "Sending"; "failed" -> "Not sent"; "sent" -> "Sent"; "delivered" -> "Delivered"; "seen" -> "Seen"; else -> return }
    Crossfade(mark, modifier.semantics { contentDescription = words }, tween(180), "mark") { now ->
        Canvas(Modifier.size(size)) {
            val line = this.size.width * 0.105f
            val color = if (now == "failed") palette.danger else palette.secondary
            val full = now == "delivered" || now == "failed" || now == "seen"
            if (full) drawCircle(color) else drawCircle(color, this.size.width / 2 - line / 2, style = Stroke(line))
            val inside = if (full) palette.ground else color
            val pen = Stroke(line * 1.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun at(x: Float, y: Float) = Offset(this.size.width * x, this.size.height * y)
            when (now) {
                "sending" -> Unit
                "failed" -> {
                    drawLine(inside, at(0.5f, 0.27f), at(0.5f, 0.54f), pen.width, StrokeCap.Round)
                    drawCircle(inside, pen.width * 0.62f, at(0.5f, 0.73f))
                }
                else -> drawPath(Path().apply { at(0.3f, 0.52f).let { moveTo(it.x, it.y) }; at(0.44f, 0.66f).let { lineTo(it.x, it.y) }; at(0.71f, 0.37f).let { lineTo(it.x, it.y) } }, inside, style = pen)
            }
        }
    }
}

/** How long the bar keeps showing what a tap went to before it turns to the next. */
private const val LOOKED = 1_600L

/** The pinned messages of a chat, one at a time. A tap goes to the one that is shown, and [onAll] shows all of them. */
@Composable
fun PinnedBar(pins: List<Message>, page: Backdrop, modifier: Modifier = Modifier, onAll: () -> Unit, onGo: (String) -> Unit) {
    val palette = LocalPalette.current
    // Stays while it goes.
    val last = remember { mutableStateOf(pins) }.apply { if (pins.isNotEmpty()) value = pins }.value
    var at by remember(last.map { it.id }) { mutableIntStateOf(0) }
    // While the chat goes there the bar still shows where it goes. A tap after that leads to the next one, which it shows by then.
    var went by remember(last.map { it.id }) { mutableStateOf(false) }
    LaunchedEffect(went, at) {
        if (!went) return@LaunchedEffect
        delay(LOOKED)
        at = (at + 1) % last.size
        went = false
    }
    AnimatedVisibility(
        pins.isNotEmpty(), modifier, enter = expandVertically(spring(0.86f, 460f)) + fadeIn(tween(180)) + slideInVertically(spring(0.86f, 460f)) { -it / 2 }, exit = shrinkVertically(spring(1f, 700f)) + fadeOut(tween(120)) + slideOutVertically { -it / 2 },
    ) {
        val message = last.getOrNull(at) ?: return@AnimatedVisibility
        GlassBar(
            page, Modifier.padding(horizontal = 14.dp).widthIn(max = 480.dp).fillMaxWidth().heightIn(min = 44.dp).clip(Capsule())
                .combinedClickable(role = Role.Button, onClickLabel = "Go to the pinned message", onLongClickLabel = "All pinned messages", onLongClick = onAll) {
                    if (went) at = (at + 1) % last.size
                    onGo(last[at.coerceIn(last.indices)].id)
                    went = true
                },
        ) {
            Icon(Icons.Pin, "Pinned", Modifier.padding(start = 16.dp), size = 15.dp, color = palette.secondary)
            AnimatedContent(
                message, Modifier.weight(1f).padding(horizontal = 11.dp, vertical = 6.dp),
                transitionSpec = { fadeIn(tween(180, 40)) + slideInVertically(spring(0.86f, 500f)) { it / 2 } togetherWith fadeOut(tween(100)) + slideOutVertically(tween(140)) { -it / 2 } }, contentKey = { it.id }, label = "pinned",
            ) { one ->
                Column(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.Start) {
                    Text(if (one.mine) "You" else one.sender.ifEmpty { "Pinned" }, style = Type.caption, color = palette.secondary, maxLines = 1)
                    Text(one.words.ifBlank { one.kind }.replace('\n', ' '), style = Type.footnoteStrong, maxLines = 1)
                }
            }
            Box(
                Modifier.heightIn(min = 44.dp).widthIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "All pinned messages", onClick = onAll).padding(start = 6.dp, end = 16.dp),
                Alignment.Center,
            ) { Text(if (last.size > 1) "${at + 1} of ${last.size}" else "All", style = Type.caption, color = palette.control, maxLines = 1) }
        }
    }
}
