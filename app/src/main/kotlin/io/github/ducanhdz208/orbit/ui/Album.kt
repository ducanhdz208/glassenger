package io.github.ducanhdz208.orbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import coil3.compose.AsyncImage
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type

private val cut = RoundedCornerShape(5.dp)

/** Several pictures that came in one go, as one block. Each of them is still a message of its own. */
@Composable
fun Album(chat: Chat, messages: List<Message>, shape: Shape, hides: (String) -> Boolean, onOpen: (Message, String, () -> Rect) -> Unit, onMenu: (HeldMessage) -> Unit) {
    val rows = remember(messages.size) { Talk.rows(messages.size) }
    Column(Modifier.width(252.dp).clip(shape), Arrangement.spacedBy(2.dp)) {
        var from = 0
        for (count in rows) {
            val row = messages.subList(from, (from + count).coerceAtMost(messages.size))
            from += count
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp)) {
                for (message in row) key(message.key) { Cell(chat, message, Modifier.weight(1f).aspectRatio(if (count == 1) 1.5f else 1f), hides, onOpen, onMenu) }
            }
        }
    }
}

@Composable
private fun Cell(chat: Chat, message: Message, modifier: Modifier, hides: (String) -> Boolean, onOpen: (Message, String, () -> Rect) -> Unit, onMenu: (HeldMessage) -> Unit) {
    val palette = LocalPalette.current
    val address = rememberAddress(chat, message)
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val open = LocalOpenPhotoKey.current == message.key
    Box(
        modifier.background(palette.fill).onGloballyPositioned { bounds = Rect(it.positionInRoot(), it.size.toSize()) }
            .graphicsLayer { alpha = if (open || hides(message.key)) 0f else 1f }
            .combinedClickable(
                role = Role.Image, onLongClickLabel = "Message options",
                onLongClick = { onMenu(HeldMessage(message, bounds, cut, address.value, cut = true) { bounds }) },
            ) { address.value.let { if (it == null) Unit else if (it.isEmpty()) address.again() else onOpen(message, it) { bounds } } },
        Alignment.Center,
    ) {
        // An own picture gets another address once it is sent. The first one stays below until the other has loaded.
        val first = remember { mutableStateOf<String?>(null) }.apply { if (value == null && message.mine && !address.value.isNullOrEmpty()) value = address.value }.value
        val at = address.value
        if (first != null && first != at) AsyncImage(rememberPicture(first), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (!at.isNullOrEmpty()) AsyncImage(rememberPicture(at), Message.PHOTO, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (at != null && first == null) Icon(Icons.Replay, "Load again", size = 20.dp, color = palette.secondary)
        if (message.reactions.isNotEmpty()) Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 7.dp, vertical = 3.dp)) {
            val count = message.reactions.sumOf { it.count }
            Text(message.reactions.take(3).joinToString("") { colorEmoji(it.emoji) } + if (count > 1) " $count" else "", style = Type.caption.copy(fontSize = 13.sp), color = Color.White)
        }
    }
}
