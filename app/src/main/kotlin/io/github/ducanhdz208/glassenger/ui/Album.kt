package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import coil3.compose.AsyncImage
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.ui.media.Carry
import io.github.ducanhdz208.glassenger.ui.media.SendingStop
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val cut = RoundedCornerShape(5.dp)

/**
 * Several pictures and videos that came in one go, as one block. Each of them is still a message of its own, with its own reactions. [onTouch] hears
 * which one a finger has come down on, so that an answer is one to that one.
 */
@Composable
fun Album(
    chat: Chat, messages: List<Message>, shape: Shape, hides: (String) -> Boolean, onOpen: (Message, String, () -> Rect) -> Unit, onMenu: (HeldMessage) -> Unit,
    carry: Carry, onTouch: (Message) -> Unit,
) {
    val rows = remember(messages.size) { Talk.rows(messages.size) }
    Column(Modifier.width(252.dp).clip(shape), Arrangement.spacedBy(2.dp)) {
        var from = 0
        for (count in rows) {
            val row = messages.subList(from, (from + count).coerceAtMost(messages.size))
            from += count
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp)) {
                for (message in row) key(message.key) { Cell(chat, message, Modifier.weight(1f).aspectRatio(if (count == 1) 1.5f else 1f), hides, onOpen, onMenu, carry, onTouch) }
            }
        }
    }
}

@Composable
private fun Cell(
    chat: Chat, message: Message, modifier: Modifier, hides: (String) -> Boolean, onOpen: (Message, String, () -> Rect) -> Unit, onMenu: (HeldMessage) -> Unit,
    carry: Carry, onTouch: (Message) -> Unit,
) {
    val palette = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val hearts = LocalHearts.current
    val wish = hearts?.get(message.key)
    val reactions = if (wish == null) message.reactions else message.reactions.withMine(wish.emoji)
    val video = message.kind == Message.VIDEO
    val address = rememberAddress(chat, message)
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val open = LocalOpenPhotoKey.current == message.key
    val reactors = LocalReactors.current
    val heart = remember { Animatable(0f) }
    val latest by rememberUpdatedState(message) // the watch for the finger is set up only once
    // Nearly always it is there within a moment. Only what takes longer looks as if it were on its way.
    val sending by produceState(false, message.state) {
        value = false
        if (message.state == Message.SENDING) {
            delay(1_500)
            value = true
        }
    }
    val paleness = animateFloatAsState(if (sending) 0.55f else 1f, tween(220), label = "sending")
    if (video) DisposableEffect(message.key, carry) { onDispose { carry.places -= message.key } } // the viewer flies out of here and back
    Box(
        modifier.background(palette.fill).onGloballyPositioned {
            bounds = Rect(it.positionInRoot(), it.size.toSize())
            if (video) carry.places[message.key] = bounds
        }
            .graphicsLayer { alpha = if (open || hides(message.key)) 0f else paleness.value }
            .finger { onTouch(latest) }
            .combinedClickable(
                role = Role.Image, onLongClickLabel = "Message options",
                onDoubleClick = if (message.state != Message.SENT || hearts == null) null else ({
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    val on = !sameEmoji(hearts.chosen(message), "❤️")
                    hearts.react(message, if (on) "❤️" else "")
                    if (on) scope.launch {
                        heart.snapTo(0f)
                        heart.animateTo(1f, spring(0.5f, 500f))
                        delay(350)
                        heart.animateTo(0f, tween(180))
                    }
                }),
                onLongClick = { onMenu(HeldMessage(message, bounds, cut, address.value, cut = true) { bounds }) },
            ) {
                if (video) carry.tap(message)
                else address.value.let { if (it == null) Unit else if (it.isEmpty()) address.again() else onOpen(message, it) { bounds } }
            },
        Alignment.Center,
    ) {
        // An own picture gets another address once it is sent. The first one stays below until the other has loaded.
        val first = remember { mutableStateOf<String?>(null) }.apply { if (value == null && message.mine && !address.value.isNullOrEmpty()) value = address.value }.value
        val at = address.value
        if (first != null && first != at) AsyncImage(rememberPicture(first), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (!at.isNullOrEmpty()) AsyncImage(rememberPicture(at), message.kind, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (at != null && first == null && !video) Icon(Icons.Replay, "Load again", size = 20.dp, color = palette.secondary)
        if (video) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.56f)), Alignment.Center) { Icon(Icons.Play, "Play video", size = 15.dp, color = Color.White) }
            if (message.duration > 0) Box(Modifier.align(Alignment.BottomStart).padding(5.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.58f)).padding(horizontal = 7.dp, vertical = 2.dp)) {
                Text(Measure.clock(message.duration), style = Type.caption, color = Color.White, maxLines = 1)
            }
        }
        SendingStop(chat.id, message)
        if (heart.value > 0f) Text("❤️", Modifier.graphicsLayer { scaleX = heart.value; scaleY = heart.value; alpha = heart.value.coerceIn(0f, 1f) }, Type.body.copy(fontSize = 40.sp, lineHeight = 50.sp))
        // Stays what it was while it goes.
        val stood = remember { mutableStateOf(reactions) }.apply { if (reactions.isNotEmpty()) value = reactions }.value
        AnimatedVisibility(
            reactions.isNotEmpty(), Modifier.align(Alignment.BottomEnd), enter = fadeIn(tween(130)) + scaleIn(spring(0.55f, 600f), 0.4f), exit = fadeOut(tween(130)) + scaleOut(tween(150), 0.5f),
        ) {
            Box(
                Modifier.widthIn(min = 48.dp).heightIn(min = 40.dp).clickable(null, null, role = Role.Button) { reactors(message) }.semantics { contentDescription = "Who reacted" },
                Alignment.BottomEnd,
            ) {
                val count = stood.sumOf { it.count }
                Box(Modifier.padding(5.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                    Text(stood.take(3).joinToString("") { colorEmoji(it.emoji) } + if (count > 1) " $count" else "", style = Type.caption.copy(fontSize = 13.sp), color = Color.White, maxLines = 1)
                }
            }
        }
    }
}
