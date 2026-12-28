package io.github.ducanhdz208.orbit.ui

import io.github.ducanhdz208.orbit.call.CallActivity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** A line of the chat list under the finger, and where it lies on the screen. */
@Immutable
data class Held(val chat: Chat, val time: String, val place: Rect)

val LocalHold = staticCompositionLocalOf<(Held) -> Unit> { {} }

/** The chat steps forward, everything else into the dark, and what can be done with it stands beside it. */
@Composable
fun HeldChat(held: Held, onOpen: (Chat) -> Unit, onGone: () -> Unit) {
    val context = LocalContext.current
    val app = context.orbit
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val rise = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { rise.animateTo(1f, spring(0.74f, 520f)) }
    fun leave(then: suspend () -> Unit = {}) {
        if (leaving) return
        leaving = true
        app.scope.launch(Dispatchers.Main) { then() }
        scope.launch { rise.animateTo(0f, spring(1f, 1100f)); onGone() }
    }
    BackHandler(!leaving) { leave() }
    val chat = held.chat
    val messenger = app.messenger
    val ground = if (palette.dark) palette.cardSolid else palette.ground
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = rise.value.coerceIn(0f, 1f) }.background(Color.Black.copy(alpha = if (palette.dark) 0.62f else 0.38f)).clickable(null, null, onClickLabel = "Close") { leave() })
        Box(
            Modifier.offset { IntOffset(held.place.left.roundToInt(), held.place.top.roundToInt()) }.width(with(density) { held.place.width.toDp() })
                .graphicsLayer { val size = 1f + 0.025f * rise.value; scaleX = size; scaleY = size }
                .shadow(14.dp, RoundedRectangle(26.dp)).clip(RoundedRectangle(26.dp)).background(ground).clickable(role = Role.Button) { leave(); onOpen(chat) }.padding(horizontal = 12.dp, vertical = 9.dp),
        ) { ChatLine(chat, held.time) }
        val gap = with(density) { 14.dp.roundToPx() }
        val end = WindowInsets.navigationBars.getBottom(density) + gap
        Row(
            Modifier.layout { measurable, constraints ->
                val tiles = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val below = held.place.bottom.roundToInt() + gap
                    val y = if (below + tiles.height <= constraints.maxHeight - end) below else held.place.top.roundToInt() - gap - tiles.height
                    tiles.placeWithLayer((constraints.maxWidth - tiles.width) / 2, y) {
                        val size = 0.72f + 0.28f * rise.value
                        scaleX = size
                        scaleY = size
                        alpha = (rise.value * 1.5f - 0.2f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.5f, if (y == below) 0f else 1f)
                    }
                }
            }.shadow(18.dp, RoundedRectangle(30.dp)).clip(RoundedRectangle(30.dp)).background(ground).padding(horizontal = 10.dp, vertical = 12.dp),
        ) {
            Tile(Icons.Pin, if (chat.pinned) "Unpin" else "Pin", chat.pinned) { leave { messenger.pin(chat.id, !chat.pinned) } }
            Tile(Icons.Muted, if (chat.muted) "Unmute" else "Mute", chat.muted) {
                leave { messenger.mute(chat.id, !chat.muted)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
            }
            if (chat.unread) Tile(Icons.Check, "Read") { leave { messenger.seen(chat.id) } }
            Tile(Icons.Call, "Call") { leave(); if (CallActivity.canCall(context, chat)) CallActivity.call(context, chat, video = false) else openInMessenger(context, chat) }
        }
    }
}

@Composable
private fun Tile(icon: ImageVector, name: String, on: Boolean = false, tap: () -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier.width(76.dp).clip(RoundedRectangle(20.dp)).clickable(role = Role.Button, onClick = tap).padding(vertical = 4.dp), Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(50.dp).clip(CircleShape).background(if (on) palette.ink else palette.fill), Alignment.Center) { Icon(icon, null, color = if (on) palette.ground else palette.ink) }
        Text(name, style = Type.footnoteStrong, maxLines = 1)
    }
}
