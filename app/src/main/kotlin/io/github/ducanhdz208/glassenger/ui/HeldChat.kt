package io.github.ducanhdz208.glassenger.ui

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalWindowInfo
import io.github.ducanhdz208.glassenger.call.CallActivity
import io.github.ducanhdz208.glassenger.call.callElsewhere
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.notify.Bubbles
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import io.github.ducanhdz208.glassenger.ui.parts.Lift
import io.github.ducanhdz208.glassenger.ui.parts.LocalUnder
import io.github.ducanhdz208.glassenger.ui.parts.pane

private data class HoldAction(val icon: ImageVector, val name: String, val on: Boolean = false, val danger: Boolean = false, val tap: () -> Unit)

/** A line of the chat list under the finger, and where it lies on the screen. [now] is where it lies later: a chat that is pinned moves up. */
@Immutable
data class Held(val chat: Chat, val time: String, val place: Rect, val now: () -> Rect = { place })

val LocalHold = staticCompositionLocalOf<(Held) -> Unit> { {} }

/** Which line of the chat list is held above it. */
val LocalHeldLine = staticCompositionLocalOf { Lift() }

/** The chat steps forward, everything else into the dark, and what can be done with it stands beside it. */
@Composable
fun HeldChat(held: Held, lift: Lift, onOpen: (Chat) -> Unit, onGone: () -> Unit) {
    val context = LocalContext.current
    val app = context.glassenger
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val rise = lift.rise
    var leaving by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf("") } // what the first tap has only asked about
    LaunchedEffect(Unit) {
        lift.take(held.chat.id)
        rise.animateTo(1f, spring(0.74f, 520f))
    }
    fun leave(then: suspend () -> Unit = {}) {
        if (leaving) return
        leaving = true
        app.scope.launch(Dispatchers.Main) { then() }
        scope.launch { rise.animateTo(0f, spring(1f, 1100f, 0.001f)); onGone() }
    }
    BackHandler(!leaving) { leave() }
    val chat = held.chat
    val messenger = app.messenger
    val ground = if (palette.dark) palette.cardSolid else palette.ground
    val card = remember { RoundedRectangle(26.dp) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().around(held.place, card, if (palette.dark) 0.62f else 0.38f, rise::value) { if (leaving) (held.now().top - held.place.top) * (1f - rise.value.coerceIn(0f, 1f)) else 0f }.clickable(null, null, onClickLabel = "Close") { leave() })
        Box(
            Modifier.offset { IntOffset(held.place.left.roundToInt(), held.place.top.roundToInt()) }.width(with(density) { held.place.width.toDp() })
                // The card under it comes and goes with it. What is only there or not would flash in the end.
                .graphicsLayer {
                    val there = rise.value.coerceIn(0f, 1f)
                    val size = grown(rise.value)
                    scaleX = size
                    scaleY = size
                    alpha = if (lift.up) 1f else 0f
                    if (leaving) translationY = (held.now().top - held.place.top) * (1f - there)
                    shape = card
                    clip = true
                }.drawBehind { drawRect(ground, alpha = rise.value.coerceIn(0f, 1f)) }.clickable(role = Role.Button) { leave(); onOpen(chat) }.padding(horizontal = 12.dp, vertical = 9.dp),
        ) { ChatLine(chat, held.time) }
        val gap = with(density) { 14.dp.roundToPx() }
        val end = WindowInsets.navigationBars.getBottom(density) + gap
        // A chat of somebody who was not let in, or one that Messenger holds back, has other things to do with it.
        val asking = chat.folder == "requests" || chat.folder == "spam"
        val apart = asking || chat.folder == "restricted"
        fun tell(deed: suspend () -> String?): suspend () -> Unit = { deed()?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
        val actions = buildList {
            if (apart) {
                if (asking && !chat.blocked) add(HoldAction(Icons.Check, "Accept") { leave(tell { messenger.acceptRequest(chat.id) }) })
            } else {
                add(HoldAction(Icons.Pin, if (chat.pinned) "Unpin" else "Pin", chat.pinned) { leave { messenger.pin(chat.id, !chat.pinned) } })
                add(HoldAction(Icons.Muted, if (chat.muted) "Unmute" else "Mute", chat.muted) { leave(tell { messenger.mute(chat.id, !chat.muted) }) })
                if (chat.unread) add(HoldAction(Icons.Check, "Read") { leave { messenger.seen(chat.id) } })
                else add(HoldAction(Icons.MarkUnread, "Unread") { leave(tell { messenger.markUnread(chat.id) }) })
                add(HoldAction(Icons.Call, "Call") { leave(); if (CallActivity.canCall(context, chat)) CallActivity.call(context, chat, video = false) else callElsewhere(context, chat) })
                if (Bubbles.allowed(context)) add(HoldAction(Icons.Bubble, "Bubble") {
                    leave { app.bell.float(app.accounts.seat.value.key, chat)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
                })
                val archived = chat.folder == "archived"
                add(HoldAction(Icons.Archive, if (archived) "Unarchive" else "Archive", archived) {
                    if (archived) leave(tell { messenger.archive(chat.id, false) }) else leave { archive(app, chat) }
                })
            }
            // It is gone in Messenger too, and the button lies beside others. So the first tap only asks.
            add(HoldAction(Icons.Trash, if (sure == "delete") "Tap to delete" else "Delete", danger = true) {
                if (sure != "delete") sure = "delete" else leave(tell { messenger.deleteChat(chat.id) })
            })
            if (apart && !chat.group) add(HoldAction(Icons.Block, if (chat.blocked) "Unblock" else if (sure == "block") "Tap to block" else "Block", danger = !chat.blocked) {
                if (!chat.blocked && sure != "block") sure = "block" else leave(tell { messenger.block(chat.id, !chat.blocked) })
            })
        }
        // On a phone that lies on its side there is only room for one row, but for all of them in it.
        val lies = LocalWindowInfo.current.containerDpSize.let { it.width > it.height && it.width >= 620.dp }
        val rows = actions.chunked(if (lies) actions.size else if (actions.size > 6) 4 else 3)
        Column(
            Modifier.layout { measurable, constraints ->
                val tiles = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val below = held.place.bottom.roundToInt() + gap
                    val y = if (below + tiles.height <= constraints.maxHeight - end) below else (held.place.top.roundToInt() - gap - tiles.height).coerceAtLeast(gap)
                    tiles.placeWithLayer((constraints.maxWidth - tiles.width) / 2, y) {
                        val size = 0.72f + 0.28f * rise.value
                        scaleX = size
                        scaleY = size
                        alpha = (rise.value * 1.5f - 0.2f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.5f, if (y == below) 0f else 1f)
                    }
                }
            }.pane(LocalUnder.current, RoundedRectangle(30.dp)).padding(horizontal = 10.dp, vertical = 12.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            for (row in rows) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (action in row) Tile(action.icon, action.name, on = action.on, danger = action.danger, lines = 2, tap = action.tap)
            }
        }
    }
}

/**
 * The dark around the card that lies at [place], [deep] once it is all the way up, and the shadow of the card, which is [moved] on its way back. Both
 * leave out the card itself. Its ground comes and goes, and whatever lay below it would be seen through it: on a light page that is a flash.
 */
private fun Modifier.around(place: Rect, shape: Shape, deep: Float, rise: () -> Float, moved: () -> Float): Modifier = drawWithCache {
    val outline = shape.createOutline(place.size, layoutDirection, this)
    val card = Path()
    val moves = Matrix()
    val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(16.dp.toPx(), BlurMaskFilter.Blur.NORMAL) }
    val falls = 6.dp.toPx()
    onDrawBehind {
        val there = rise().coerceIn(0f, 1f)
        val size = grown(rise())
        moves.reset()
        moves.translate(place.center.x, place.center.y + moved())
        moves.scale(size, size)
        moves.translate(-place.width / 2, -place.height / 2)
        card.reset()
        card.addOutline(outline)
        card.transform(moves)
        clipPath(card, ClipOp.Difference) {
            drawRect(Color.Black, alpha = deep * there)
            soft.alpha = (0.3f * there * 255).roundToInt()
            translate(top = falls) { drawContext.canvas.nativeCanvas.drawPath(card.asAndroidPath(), soft) }
        }
    }
}

/** How big the card is for what it has risen. */
private fun grown(rise: Float) = 1f + 0.025f * rise

/** One of the few things that can be done with somebody or something: a symbol, and below what it is called. */
@Composable
internal fun Tile(icon: ImageVector, name: String, modifier: Modifier = Modifier.width(78.dp), on: Boolean = false, danger: Boolean = false, lines: Int = 1, tap: () -> Unit) {
    val palette = LocalPalette.current
    val bg = when {
        danger -> palette.danger.copy(alpha = 0.12f)
        on -> palette.ink
        else -> palette.fill
    }
    val fg = when {
        danger -> palette.danger
        on -> palette.ground
        else -> palette.ink
    }
    Column(
        modifier.clip(RoundedRectangle(20.dp)).clickable(role = Role.Button, onClick = tap).padding(vertical = 4.dp), Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(50.dp).clip(CircleShape).background(bg), Alignment.Center) { Icon(icon, null, color = fg) }
        Text(name, style = Type.footnoteStrong, color = if (danger) palette.danger else palette.ink, align = TextAlign.Center, maxLines = lines)
    }
}
