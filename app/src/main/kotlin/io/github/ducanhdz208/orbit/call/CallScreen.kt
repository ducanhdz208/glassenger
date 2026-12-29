package io.github.ducanhdz208.orbit.call

import android.widget.FrameLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.delay

enum class CallDeed { ANSWER, DECLINE, END, MUTE, PLACE, CAMERA, FLIP, LEAVE, AGAIN, CLOSE, SETTINGS }

private val END = Color(0xFFE5342B)
private val TAKE = Color(0xFF2FA84F)

/** The page of Facebook lies below and is only seen when there is a picture. Everything else is drawn here. */
@Composable
fun CallScreen(state: CallState, stage: FrameLayout, act: (CallDeed) -> Unit, onEdges: (Int, Int) -> Unit) {
    val density = LocalDensity.current
    val seen = state.over == null && (state.now.theirs || state.now.mine)
    val chat = remember(state.callee) { Chat(state.callee.peer, state.callee.name, state.callee.picture) }
    val cover by animateFloatAsState(if (seen) 0f else 1f, tween(420), label = "cover")
    var flipTurns by remember { mutableIntStateOf(0) }
    val flipSpin by animateFloatAsState(flipTurns * 180f, spring(0.72f, 380f), label = "flip-spin")
    var bottom by remember { mutableIntStateOf(0) }
    val top = WindowInsets.statusBars.getTop(density)
    LaunchedEffect(seen, bottom, top) { with(density) { onEdges(top.toDp().value.toInt() + 64, bottom.toDp().value.toInt()) } }
    Box(Modifier.fillMaxSize().background(Color(0xFF0A0B0E))) {
        AndroidView({ stage }, Modifier.fillMaxSize())
        if (cover > 0f) Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = cover }.background(Color(0xFF0A0B0E)).clickable(null, null) {}, // the page below is not to be touched
        ) {
            if (state.callee.picture.isNotEmpty()) {
                AsyncImage(
                    rememberPicture(state.callee.picture), null,
                    Modifier.fillMaxSize().blur(72.dp).graphicsLayer { alpha = 0.34f; scaleX = 1.25f; scaleY = 1.25f },
                    contentScale = ContentScale.Crop,
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.68f)))))
        }
        Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            // With a picture the name is a small line at the top, without one it stands below the face.
            AnimatedContent(
                seen, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, contentAlignment = Alignment.TopCenter, label = "who",
            ) { small ->
                if (small) Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.callee.name, style = Type.headline, color = Color.White, maxLines = 1)
                    Status(state)
                } else Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        if (state.over == null && state.since == 0L) Waves()
                        Orb(chat, 132.dp)
                    }
                    Text(state.callee.name, Modifier.padding(top = 26.dp), Type.title, Color.White, TextAlign.Center, 2)
                    Status(state)
                }
            }
            AnimatedContent(
                if (state.over != null) 2 else if (state.rings) 1 else 0, Modifier.navigationBarsPadding().padding(bottom = 26.dp).onSizeChanged { bottom = it.height + with(density) { 40.dp.roundToPx() } },
                transitionSpec = { (fadeIn(tween(220)) + slideInVertically(spring(0.85f, 420f)) { it / 3 }) togetherWith (fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 3 }) }, label = "buttons",
            ) { which ->
                when (which) {
                    0 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AnimatedVisibility(state.blind, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
                            Text(
                                "The camera can be allowed in the phone's settings. Open settings",
                                Modifier.padding(start = 28.dp, end = 28.dp, bottom = 18.dp).clip(RoundedRectangle(20.dp)).background(Color.White.copy(alpha = 0.17f))
                                    .clickable(role = Role.Button) { act(CallDeed.SETTINGS) }.padding(horizontal = 18.dp, vertical = 12.dp),
                                Type.footnote, Color.White, TextAlign.Center,
                            )
                        }
                        Controls(state, act)
                    }
                    1 -> Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 52.dp), Arrangement.SpaceBetween) {
                        Knob(Icons.HangUp, "Decline", END, Color.White, big = true) { act(CallDeed.DECLINE) }
                        Knob(if (state.callee.video) Icons.Video else Icons.Call, "Answer", TAKE, Color.White, big = true) { act(CallDeed.ANSWER) }
                    }
                    else -> if (state.stays) After(state, act) else Box(Modifier.size(1.dp, 100.dp))
                }
            }
        }
        AnimatedVisibility(
            !state.rings && state.over == null, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp), enter = fadeIn() + scaleIn(initialScale = 0.7f), exit = fadeOut() + scaleOut(targetScale = 0.7f),
        ) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(role = Role.Button) { act(CallDeed.LEAVE) }.semantics { contentDescription = "Back to the chats, the call goes on" }, Alignment.Center) {
                Icon(Icons.Back, null, Modifier.graphicsLayer { rotationZ = -90f }, size = 20.dp, color = Color.White)
            }
        }
        AnimatedVisibility(
            state.now.mine && state.over == null, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp), enter = fadeIn() + scaleIn(initialScale = 0.7f), exit = fadeOut() + scaleOut(targetScale = 0.7f),
        ) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable(role = Role.Button) { flipTurns++; act(CallDeed.FLIP) }.semantics { contentDescription = "Turn the camera around" }, Alignment.Center) {
                Icon(Icons.Flip, null, Modifier.graphicsLayer { rotationZ = flipSpin }, size = 22.dp, color = Color.White)
            }
        }
    }
}

@Composable
private fun Status(state: CallState) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.since, state.over) {
        while (state.since > 0 && state.over == null) {
            now = System.currentTimeMillis()
            delay(1_000 - (now - state.since).mod(1_000L))
        }
    }
    val opening = state.over == null && !state.rings && state.now.phase == CallPage.Phase.OPENING
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(opening) {
        long = false
        if (opening) { delay(9_000); long = true }
    }
    val words = when {
        state.over != null -> state.over
        state.rings -> if (state.callee.video) "Video call" else "Voice call"
        state.since > 0 -> null
        state.now.phase == CallPage.Phase.CALLING -> "Ringing…"
        else -> if (long) "Still connecting…" else "Connecting…"
    }
    Crossfade(words, Modifier.padding(top = 4.dp), tween(240), "status") {
        Text(it ?: CallPage.length(now - state.since), Modifier.fillMaxWidth(), Type.body.copy(fontFeatureSettings = "tnum"), Color.White.copy(alpha = 0.78f), TextAlign.Center)
    }
}

/** Rings that go out from the face while nobody has answered. */
@Composable
private fun Waves() {
    val time by rememberInfiniteTransition("waves").animateFloat(0f, 1f, infiniteRepeatable(tween(2_800, easing = LinearEasing)), "wave")
    Box(
        Modifier.size(132.dp).drawBehind {
            for (index in 0 until 3) {
                val far = (time + index / 3f) % 1f
                drawCircle(Color.White.copy(alpha = 0.16f * (1 - far)), size.minDimension / 2 * (1f + far * 0.95f))
            }
        },
    )
}

/** What is left to do when a call did not come about or broke off. */
@Composable
private fun After(state: CallState, act: (CallDeed) -> Unit) {
    val two = state.again || state.settings
    Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 52.dp), if (two) Arrangement.SpaceBetween else Arrangement.Center) {
        Knob(Icons.Cross, "Close", Color.White.copy(alpha = 0.17f), Color.White, big = true) { act(CallDeed.CLOSE) }
        if (state.again) Knob(if (state.callee.video) Icons.Video else Icons.Call, "Call again", TAKE, Color.White, big = true) { act(CallDeed.AGAIN) }
        if (state.settings) Knob(Icons.Open, "Settings", Color.White, Color.Black, big = true) { act(CallDeed.SETTINGS) }
    }
}

@Composable
private fun Controls(state: CallState, act: (CallDeed) -> Unit) {
    val on = Color.White
    val off = Color.White.copy(alpha = 0.17f)
    Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceEvenly) {
        val loud = state.place == CallAudio.Place.SPEAKER
        Knob(Icons.Speaker, state.place?.label ?: "Speaker", if (loud) on else off, if (loud) Color.Black else on, state.places) { act(CallDeed.PLACE) }
        val filmed = state.cameraPending ?: (state.now.camera || state.now.mine)
        val canToggleCamera = filmed || state.now.cameraReady || state.now.phase == CallPage.Phase.TALKING || state.now.phase == CallPage.Phase.CALLING
        Knob(if (filmed) Icons.Video else Icons.VideoOff, "Camera", if (filmed) on else off, if (filmed) Color.Black else on, canToggleCamera) { act(CallDeed.CAMERA) }
        Knob(if (state.muted) Icons.MicOff else Icons.Mic, if (state.muted) "Muted" else "Mute", if (state.muted) on else off, if (state.muted) Color.Black else on) { act(CallDeed.MUTE) }
        Knob(Icons.HangUp, "End", END, on) { act(CallDeed.END) }
    }
}

@Composable
private fun Knob(icon: ImageVector, name: String, ground: Color, ink: Color, enabled: Boolean = true, big: Boolean = false, tap: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val size by animateFloatAsState(if (pressed) 0.9f else 1f, spring(0.6f, 900f), label = "press")
    val below by animateColorAsState(ground, tween(200), label = "ground")
    val above by animateColorAsState(ink, tween(200), label = "ink")
    val strength by animateFloatAsState(if (enabled) 1f else 0.4f, tween(200), label = "strength")
    Column(Modifier.width(if (big) 96.dp else 78.dp).graphicsLayer { alpha = strength }, Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) {
        Box(
            Modifier.graphicsLayer { scaleX = size; scaleY = size }.size(if (big) 76.dp else 62.dp).clip(CircleShape).background(below)
                .clickable(touch, null, enabled, role = Role.Button, onClick = tap).semantics { contentDescription = name },
            Alignment.Center,
        ) { Icon(icon, null, size = if (big) 30.dp else 25.dp, color = above) }
        Text(name, style = Type.footnote, color = Color.White.copy(alpha = 0.85f), align = TextAlign.Center, maxLines = 1)
    }
}
