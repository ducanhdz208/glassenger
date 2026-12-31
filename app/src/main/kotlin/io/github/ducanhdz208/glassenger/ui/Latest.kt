package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.LocalTint
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.launch

/** Above the first message that was not read when the chat was opened. */
@Composable
internal fun UnreadLine(modifier: Modifier = Modifier) {
    val color = LocalTint.current.voice(LocalPalette.current.dark)
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(color.copy(alpha = 0.45f)))
        Aside("Unread messages", style = Type.footnoteStrong)
        Box(Modifier.weight(1f).height(1.dp).background(color.copy(alpha = 0.45f)))
    }
}

/** Back to where the chat goes on, for somebody who reads further up. A number says how much the others said meanwhile. */
@Composable
internal fun ToLatest(list: LazyListState, messages: List<Message>?, page: Backdrop, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val palette = LocalPalette.current
    val far by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 2 } }
    val latest = messages?.lastOrNull()
    // Up to when it was seen, which was when one was last at the end.
    var seen by remember { mutableStateOf(latest?.ts) }
    LaunchedEffect(far, latest?.key) { if (!far || seen == null) seen = latest?.ts }
    val count = remember(messages, seen, far) { seen.let { if (!far || it == null) 0 else Talk.arrived(messages.orEmpty(), it) } }
    AnimatedVisibility(far, modifier, enter = fadeIn(tween(140)) + scaleIn(spring(0.7f, 600f), 0.6f), exit = fadeOut(tween(120)) + scaleOut(tween(140), 0.7f)) {
        Box {
            LiquidButton(
                {
                    scope.launch {
                        if (list.firstVisibleItemIndex > 14) list.scrollToItem(8) // the last bit is enough to see where it goes
                        list.animateScrollToItem(0)
                    }
                }, page,
                Modifier.semantics { contentDescription = if (count == 0) "To the latest message" else if (count == 1) "To the latest message, 1 new" else "To the latest message, $count new" },
                height = 48.dp, padding = 14.dp,
            ) { Icon(Icons.Back, null, Modifier.graphicsLayer { rotationZ = -90f }, size = 18.dp) }
            // Stays what it was while it goes.
            var shown by remember { mutableIntStateOf(count) }
            if (count > 0) shown = count
            androidx.compose.animation.AnimatedVisibility(
                count > 0, Modifier.align(Alignment.TopEnd), enter = fadeIn(tween(140)) + scaleIn(spring(0.6f, 700f), 0.4f), exit = fadeOut(tween(100)) + scaleOut(tween(120), 0.5f),
            ) {
                Box(Modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).clip(CircleShape).background(palette.accentBrush).padding(horizontal = 6.dp).clearAndSetSemantics {}, Alignment.Center) {
                    Text(if (shown > 99) "99+" else "$shown", style = Type.caption.copy(fontWeight = FontWeight.SemiBold), color = palette.onAccent, maxLines = 1)
                }
            }
        }
    }
}

/** While older pages are fetched for a message that somebody wants to see. */
@Composable
internal fun Seeking(looking: Boolean, page: Backdrop, onStop: () -> Unit) {
    AnimatedVisibility(looking, enter = fadeIn(tween(180)) + scaleIn(spring(0.8f, 500f), 0.9f), exit = fadeOut(tween(140)) + scaleOut(tween(140), 0.9f)) {
        GlassBar(page, Modifier.padding(horizontal = 14.dp).heightIn(min = 48.dp)) {
            Text("Looking for that message…", Modifier.weight(1f, fill = false).padding(start = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }, Type.footnoteStrong, maxLines = 2)
            Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onStop).padding(horizontal = 16.dp), Alignment.Center) {
                Text("Stop", style = Type.footnoteStrong, color = LocalPalette.current.control)
            }
        }
    }
}
