package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.Backdrop
import io.github.ducanhdz208.glassenger.call.CallButton
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.core.Timers
import io.github.ducanhdz208.glassenger.core.Typist
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.LiveOrb
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberNow
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.spoken
import kotlin.math.PI
import kotlin.math.sin

/** The bar at the top of a chat: the way back, whom one talks with and what they are doing, and the calls. */
@Composable
internal fun Header(chat: Chat, page: Backdrop, lower: Dp, calls: Boolean, onBack: (() -> Unit)?, onInfo: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp).padding(top = 6.dp + lower),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        // A bubble is folded by a tap beside it, or with a step back.
        if (onBack != null) LiquidButton(onBack, page, Modifier.semantics { contentDescription = "Back" }, height = 52.dp, padding = 15.dp) { Icon(Icons.Back, null) }
        Box(Modifier.weight(1f), if (onBack == null) Alignment.CenterStart else Alignment.Center) {
            val hero = LocalHero.current
            GlassBar(
                page,
                Modifier.heightIn(min = 52.dp)
                    .onGloballyPositioned { at -> hero?.header = Rect(at.positionInRoot(), at.size.toSize()) }
                    .clickable(null, null, role = Role.Button, onClickLabel = "Chat info", onClick = onInfo),
            ) {
                val now = rememberNow()
                val typing by context.glassenger.messenger.typing.collectAsStateWithLifecycle()
                val typists by context.glassenger.messenger.typists.collectAsStateWithLifecycle()
                // The "12m" of the list comes along and fades on the way. Saved, so that it does not come back when the phone is turned.
                val flight = LocalFlight.current
                var ago by rememberSaveable { mutableStateOf(flight != null) }
                LaunchedEffect(Unit) { ago = false }
                Box(Modifier.padding(6.dp)) { LiveOrb(chat, 40.dp, now, ago = ago, around = Modifier.heroPlace(large = false).flies(chat.id)) }
                Column(Modifier.padding(start = 4.dp, end = 18.dp).padding(vertical = 5.dp)) {
                    Text(chat.title, style = Type.subheadStrong, maxLines = 1)
                    val busy = if (chat.id in typing) Talk.typing(typists[chat.id].orEmpty(), chat.group) ?: "typing…" else null
                    val state = busy ?: Talk.active(chat.seen, now) ?: if (chat.encrypted) "Encrypted" else null
                    // The lock and the timer stay, whatever the other one is doing.
                    if (state != null || chat.timer > 0) Row(Modifier.animateContentSize(spring(0.9f, 520f)), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                        if (chat.encrypted) Icon(Icons.Lock, if (state == "Encrypted") null else "Encrypted", size = 10.dp, color = palette.secondary)
                        if (state != null) Text(state, Modifier.weight(1f, fill = false), style = Type.caption, color = if (busy != null) spoken else palette.secondary, maxLines = 1)
                        if (chat.timer > 0) {
                            Icon(Icons.Timer, "Messages disappear after ${Timers.name(chat.timer)}", size = 12.dp, color = palette.secondary)
                            Text(Timers.short(chat.timer), style = Type.caption, color = palette.secondary, maxLines = 1)
                        }
                    }
                }
            }
        }
        if (calls) CallButton(chat, page)
    }
}

/** Three dots beside the faces of those who write, with a microphone while somebody speaks. */
@Composable
internal fun TypingBubble(chat: Chat, typists: List<Typist>) {
    val palette = LocalPalette.current
    val transition = rememberInfiniteTransition("typing-dots")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "phase",
    )
    val speakers = remember(chat, typists) {
        val known = if (chat.group) typists.filter { it.id.isNotEmpty() }.take(3).map { Chat(it.id, it.name.ifEmpty { "Somebody" }, it.picture) } else emptyList()
        known.ifEmpty { listOf(chat) }
    }
    val speaks = typists.isNotEmpty() && typists.all { it.recording }
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).semantics(mergeDescendants = true) { contentDescription = Talk.typing(typists, chat.group) ?: "typing…" },
        Arrangement.spacedBy(8.dp), Alignment.Bottom,
    ) {
        // Each lies a little over the one before.
        Row(Modifier.animateContentSize(spring(0.86f, 480f)), Arrangement.spacedBy((-12).dp)) {
            for (one in speakers) Orb(one, FACE)
        }
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(palette.bubble).animateContentSize(spring(0.86f, 480f)).padding(horizontal = 14.dp, vertical = 12.dp),
            Arrangement.spacedBy(5.dp),
            Alignment.CenterVertically,
        ) {
            if (speaks) Icon(Icons.Mic, null, Modifier.padding(end = 2.dp), size = 14.dp, color = palette.inBubble.secondary)
            for (i in 0..2) {
                Box(
                    Modifier.size(7.dp)
                        .graphicsLayer {
                            val wave = sin(phase.value - i * 0.85f).coerceAtLeast(0f)
                            translationY = -wave * 3.5.dp.toPx()
                            alpha = 0.42f + 0.58f * wave
                            val sc = 0.88f + 0.22f * wave
                            scaleX = sc
                            scaleY = sc
                        }
                        .clip(CircleShape)
                        .background(palette.inBubble.secondary),
                )
            }
        }
    }
}
