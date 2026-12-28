package io.github.ducanhdz208.orbit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Field
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.Spot
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
import io.github.ducanhdz208.orbit.ui.parts.rememberNow
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.ball
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlin.math.roundToInt

/** The people around you. Who wrote last is close and large. */
@Composable
fun OrbitPage(chats: List<Chat>?, onYou: () -> Unit, onOpen: (Chat) -> Unit) {
    val palette = LocalPalette.current
    val link by LocalContext.current.orbit.messenger.link.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(top = topRoom(), bottom = bottomRoom())) {
        PageTitle(headline(chats, link), Modifier.padding(horizontal = 20.dp))
        Trouble(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp, vertical = 6.dp), Alignment.Center) {
            val width = maxWidth.value
            val height = maxHeight.value
            // Who has written comes before everybody else, so nobody waits at the edge.
            val shown = remember(chats, width, height) {
                chats.orEmpty().sortedByDescending { it.unread }.take(Field.room(width, height))
            }
            val spots = remember(shown.map { it.id }, width, height) { Field.place(shown.map { it.id }, width, height) }
            val paths = remember(shown.size, width, height) { Field.paths(shown.size, width, height) }
            Box(
                Modifier.fillMaxSize().drawBehind {
                    for (path in paths) drawOval(
                        palette.rule, Offset(center.x - path.x.dp.toPx(), center.y - path.y.dp.toPx()), Size(path.x.dp.toPx() * 2, path.y.dp.toPx() * 2), style = Stroke(1.dp.toPx()),
                    )
                },
            )
            val now = rememberNow()
            You(link, onYou)
            shown.forEachIndexed { index, chat -> key(chat.id) { Floating(chat, spots[index], now, onOpen) } }
            if (chats?.isEmpty() == true && link.state in listOf(Link.CONNECTING, Link.ONLINE)) {
                Text(
                    if (link.state == Link.CONNECTING) "Fetching your chats…" else "No chats yet. They appear here as soon as somebody writes.",
                    Modifier.offset(y = 84.dp).width(240.dp), Type.subhead, palette.secondary, TextAlign.Center,
                )
            }
        }
    }
}

private fun headline(chats: List<Chat>?, link: Link): String {
    val new = chats.orEmpty().filter { it.unread }
    return when {
        chats.isNullOrEmpty() -> if (link.state == Link.CONNECTING) "One moment" else "Orbit"
        new.isEmpty() -> "All quiet"
        new.size == 1 -> "${new[0].short} wrote"
        else -> "${new.size} new chats"
    }
}

@Composable
private fun Floating(chat: Chat, spot: Spot, now: Long, onOpen: (Chat) -> Unit) {
    val palette = LocalPalette.current
    val density = LocalDensity.current.density
    val glide = spring<Float>(0.78f, 260f)
    val x = animateFloatAsState(spot.x, glide, label = "x")
    val y = animateFloatAsState(spot.y, glide, label = "y")
    val size = animateFloatAsState(spot.size, glide, label = "size")
    val arrival = remember { Animatable(0f) }
    LaunchedEffect(Unit) { arrival.animateTo(1f, spring(0.8f, 380f)) }
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed) 0.93f else 1f, spring(0.6f, 900f), label = "press")
    Column(
        Modifier
            .offset { IntOffset((x.value * density).roundToInt(), (y.value * density).roundToInt()) }
            .graphicsLayer {
                val scale = press.value * (0.7f + 0.3f * arrival.value)
                scaleX = scale
                scaleY = scale
                alpha = arrival.value.coerceIn(0f, 1f)
                clip = false
            }
            .clickable(touch, null, role = Role.Button) { onOpen(chat) }
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = if (chat.unread) "${chat.title}, new: ${chat.snippet}" else chat.title
                onClick("Open chat") { onOpen(chat); true }
            },
        Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
    ) {
        // The orb is laid out in its final size and scaled while it grows, so nothing around it is measured again.
        LiveOrb(
            chat, spot.size.dp, now,
            Modifier.graphicsLayer { (size.value / spot.size).let { scaleX = it; scaleY = it }; clip = false }.flies(chat.id), lit = chat.unread,
        )
        Text(
            chat.short, Modifier.width(Field.LABEL_WIDTH.dp), if (chat.unread) Type.subheadStrong else Type.subhead,
            palette.ink, TextAlign.Center, maxLines = 1,
        )
    }
}

/** The middle of it all. Its ring tells how the connection stands. */
@Composable
private fun You(link: Link, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val app = LocalContext.current.orbit
    val book by app.accounts.book.collectAsStateWithLifecycle()
    val me = book.current.me
    val away = link.state in listOf(Link.OFFLINE, Link.OFF)
    val connecting = link.state == Link.CONNECTING
    val turn = if (connecting) {
        rememberInfiniteTransition("connecting").animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), "turn")
    } else null
    val state = when (link.state) {
        Link.ONLINE -> "connected"
        Link.CONNECTING -> "connecting"
        else -> "not connected"
    }
    Box(
        Modifier.size(66.dp)
            .drawBehind {
                val width = 2.5.dp.toPx()
                val radius = (size.minDimension - width) / 2
                drawCircle(palette.track, radius, style = Stroke(width))
                if (link.state == Link.ONLINE) drawCircle(palette.markBrush, radius, style = Stroke(width))
                turn?.let {
                    drawArc(
                        palette.markBrush, it.value, 100f, false, androidx.compose.ui.geometry.Offset(width / 2, width / 2),
                        androidx.compose.ui.geometry.Size(radius * 2, radius * 2), style = Stroke(width, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                    )
                }
            }
            .clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Open settings", onClick = onClick)
            .clearAndSetSemantics { role = Role.Button; contentDescription = "You, $state"; onClick("Open settings") { onClick(); true } },
        Alignment.Center,
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).ball(palette.accent.let { if (it.size == 1) it + it else it }), Alignment.Center) {
            // Seen until the picture is there, and when there is none.
            Text(if (away) "Off" else "You", style = Type.footnoteStrong, color = palette.onAccent)
            if (me.picture.isNotEmpty()) AsyncImage(
                rememberPicture(me.picture), null, Modifier.fillMaxSize().graphicsLayer { alpha = if (away) 0.45f else 1f },
                onError = { app.messenger.noPicture(me.id, "one's own") }, contentScale = ContentScale.Crop,
            )
        }
    }
}
