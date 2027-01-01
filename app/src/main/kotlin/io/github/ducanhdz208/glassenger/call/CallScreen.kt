package io.github.ducanhdz208.glassenger.call

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.ui.theme.Tint
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.delay

enum class CallDeed { ANSWER, DECLINE, END, MUTE, CAMERA, FLIP, LEAVE, AGAIN, CLOSE, SETTINGS }

private val END = Color(0xFFFF3B3F)
private val TAKE = Color(0xFF31CC46)

/** The page of Facebook lies below and is only seen when there is a picture. Everything else is drawn here. */
@Composable
fun CallScreen(state: CallState, stage: Stage, act: (CallDeed) -> Unit, onPlace: (CallAudio.Place) -> Unit, onEdges: (Int, Int) -> Unit) {
    val density = LocalDensity.current
    val seen = state.over == null && (state.now.theirs || state.now.mine)
    val chat = remember(state.callee) { Chat(state.callee.peer, state.callee.name, state.callee.picture) }
    val cover by animateFloatAsState(if (seen) 0f else 1f, tween(420), label = "cover")
    var flipTurns by remember { mutableIntStateOf(0) }
    val flipSpin by animateFloatAsState(flipTurns * 180f, spring(0.72f, 380f), label = "flip-spin")
    var bottom by remember { mutableIntStateOf(0) }
    var choosing by remember { mutableStateOf(false) } // where to hear it
    val sheet = choosing && !state.rings && state.over == null && !state.small && state.places.size > 1
    // With nothing but the two of the phone itself a tap goes from the one to the other, as on the phone's own screen of a call.
    fun place() {
        val other = state.places.singleOrNull { it != state.place }
        if (state.places.size == 2 && CallAudio.Place.PHONE in state.places && CallAudio.Place.SPEAKER in state.places && other != null) onPlace(other) else choosing = true
    }
    val top = WindowInsets.statusBars.getTop(density)
    LaunchedEffect(seen, bottom, top, state.small) { if (state.small) onEdges(0, 0) else with(density) { onEdges(top.toDp().value.toInt() + 64, bottom.toDp().value.toInt()) } }
    val dressed = remember { Animatable(if (state.small || state.shrinks) 0f else 1f) }
    LaunchedEffect(state.small || state.shrinks) { if (state.small) dressed.snapTo(0f) else dressed.animateTo(if (state.shrinks) 0f else 1f, tween(if (state.shrinks) 90 else 260)) }
    Box(Modifier.fillMaxSize().background(Color(0xFF0A0B0E))) {
        AndroidView({ stage }, Modifier.fillMaxSize())
        if (cover > 0f) Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = cover }.background(Color(0xFF0A0B0E)).clickable(null, null) {}, // the page below is not to be touched
        ) { Ground(state.callee) }
        if (state.small) return@Box Small(state, chat, seen)
        // White words and buttons have to be read on every picture.
        if (cover < 1f) Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = (1 - cover) * dressed.value }
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.2f to Color.Transparent, 0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.62f))),
        )
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = dressed.value }.statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            // With a picture the name is a small line at the top, without one it stands below the face.
            AnimatedContent(
                seen, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, contentAlignment = Alignment.TopCenter, label = "who",
            ) { small ->
                if (small) Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.callee.name, style = Type.headline, color = Color.White, maxLines = 1)
                    Status(state)
                } else Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(72.dp))
                    Box(contentAlignment = Alignment.Center) {
                        if (state.over == null && state.since == 0L) Breath()
                        Orb(chat, FACE)
                    }
                    Text(state.callee.name, Modifier.padding(top = 20.dp), Type.title.copy(fontSize = 25.sp, lineHeight = 31.sp), Color.White, TextAlign.Center, 2)
                    Status(state)
                    Spacer(Modifier.weight(1f))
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
                        Controls(state, act, ::place)
                    }
                    1 -> Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 52.dp), Arrangement.SpaceBetween) {
                        Knob(Icons.HangUp, "Decline", END, Color.White) { act(CallDeed.DECLINE) }
                        Knob(if (state.callee.video) Icons.Video else Icons.Call, "Answer", TAKE, Color.White) { act(CallDeed.ANSWER) }
                    }
                    else -> if (state.stays) After(state, act) else Box(Modifier.size(1.dp, 100.dp))
                }
            }
        }
        Second(state)
        AnimatedVisibility(
            !state.rings && state.over == null, Modifier.align(Alignment.TopStart).graphicsLayer { alpha = dressed.value }.statusBarsPadding().padding(8.dp), enter = fadeIn() + scaleIn(initialScale = 0.7f), exit = fadeOut() + scaleOut(targetScale = 0.7f),
        ) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { act(CallDeed.LEAVE) }.semantics { contentDescription = "Back to the chats, the call goes on" }, Alignment.Center) {
                Icon(Icons.Back, null, Modifier.graphicsLayer { rotationZ = -90f }, size = 24.dp, color = Color.White)
            }
        }
        AnimatedVisibility(
            state.now.mine && state.over == null, Modifier.align(Alignment.TopEnd).graphicsLayer { alpha = dressed.value }.statusBarsPadding().padding(8.dp), enter = fadeIn() + scaleIn(initialScale = 0.7f), exit = fadeOut() + scaleOut(targetScale = 0.7f),
        ) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { flipTurns++; act(CallDeed.FLIP) }.semantics { contentDescription = "Turn the camera around" }, Alignment.Center) {
                Icon(Icons.Flip, null, Modifier.graphicsLayer { rotationZ = flipSpin }, size = 25.dp, color = Color.White)
            }
        }
        Places(state, sheet, { choosing = false }) {
            choosing = false
            onPlace(it)
        }
    }
}

private fun icon(place: CallAudio.Place?): ImageVector = when (place) {
    CallAudio.Place.BLUETOOTH -> Icons.Bluetooth
    CallAudio.Place.HEADSET -> Icons.Headset
    CallAudio.Place.PHONE -> Icons.Call
    CallAudio.Place.SPEAKER, null -> Icons.Speaker
}

/** Where the call can be heard, from the bottom of the screen. A tap beside it or a step back puts it away. */
@Composable
private fun BoxScope.Places(state: CallState, shown: Boolean, onClose: () -> Unit, onChoose: (CallAudio.Place) -> Unit) {
    BackHandler(shown) { onClose() }
    AnimatedVisibility(shown, Modifier.matchParentSize(), enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(null, null, onClickLabel = "Close") { onClose() })
    }
    AnimatedVisibility(
        shown, Modifier.align(Alignment.BottomCenter).statusBarsPadding().navigationBarsPadding().padding(12.dp).widthIn(max = 420.dp),
        enter = fadeIn(tween(180)) + slideInVertically(spring(0.86f, 420f)) { it }, exit = fadeOut(tween(160)) + slideOutVertically(tween(220)) { it },
    ) {
        Column(Modifier.fillMaxWidth().clip(RoundedRectangle(30.dp)).background(Color(0xFF202127)).verticalScroll(rememberScrollState()).selectableGroup().padding(vertical = 8.dp)) {
            for (one in listOf(CallAudio.Place.PHONE, CallAudio.Place.SPEAKER, CallAudio.Place.HEADSET, CallAudio.Place.BLUETOOTH)) if (one in state.places) Row(
                Modifier.fillMaxWidth().selectable(one == state.place, role = Role.RadioButton) { onChoose(one) }.heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 8.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Icon(icon(one), null, size = 23.dp, color = Color.White)
                Text(one.label, Modifier.weight(1f), color = Color.White)
                Box(Modifier.size(18.dp)) { if (one == state.place) Icon(Icons.Check, null, size = 18.dp, color = Color.White) }
            }
        }
    }
}

/** Somebody else calls while this call goes on. It comes down below the top row and goes again. */
@Composable
private fun BoxScope.Second(state: CallState) {
    // Stays what it was while it goes.
    val words = remember { mutableStateOf("") }.apply { if (state.other.isNotEmpty()) value = state.other }.value
    AnimatedVisibility(
        state.other.isNotEmpty() && state.over == null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 28.dp, end = 28.dp),
        enter = fadeIn(tween(220)) + slideInVertically(spring(0.8f, 420f)) { -it / 2 }, exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it / 2 },
    ) {
        Text(
            words, Modifier.clip(RoundedRectangle(20.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 18.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            Type.subheadStrong, Color.White, TextAlign.Center, 2,
        )
    }
}

/** What the small window shows beside the pictures. Its buttons are Android's. */
@Composable
private fun BoxScope.Small(state: CallState, chat: Chat, seen: Boolean) {
    if (!seen) Column(Modifier.align(Alignment.Center).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Orb(chat, 52.dp)
        Status(state, Type.caption)
    }
    AnimatedVisibility(state.silent && state.over == null, Modifier.align(Alignment.BottomStart).padding(7.dp), enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut() + scaleOut(targetScale = 0.6f)) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) { Icon(Icons.MicOff, "Muted", size = 13.dp, color = Color.White) }
    }
}

@Composable
private fun Status(state: CallState, style: TextStyle = Type.body) {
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
        state.held -> "Paused for a phone call"
        state.rings -> if (state.callee.video) "Video call" else "Voice call"
        state.since > 0 -> null
        state.now.phase == CallPage.Phase.CALLING -> "Ringing…"
        state.now.offline -> "Waiting for a connection…"
        else -> if (long) "Still connecting…" else "Calling…"
    }
    Crossfade(words, Modifier.padding(top = 4.dp), tween(240), "status") {
        Text(it ?: CallPage.length(now - state.since), Modifier.fillMaxWidth(), style.copy(fontFeatureSettings = "tnum"), Color.White.copy(alpha = 0.78f), TextAlign.Center)
    }
}

private val FACE = 108.dp

/** The colours of the person all over the screen: those of their picture, or of their name where there is none. */
@Composable
private fun Ground(callee: Callee) {
    val tint = remember(callee.peer) { Tint.of(callee.peer) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(tint.from, Color.White, 0.06f), lerp(tint.to, Color.Black, 0.42f), lerp(tint.to, Color.Black, 0.76f)))))
    var there by remember(callee.picture) { mutableStateOf(false) }
    if (callee.picture.isNotEmpty()) AsyncImage(
        rememberPicture(callee.picture), null, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f }.blur(90.dp), onSuccess = { there = true }, contentScale = ContentScale.Crop,
    )
    // White words have to be read on every picture.
    if (there) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.30f), 0.4f to Color.Black.copy(alpha = 0.16f), 1f to Color.Black.copy(alpha = 0.26f))))
}

/** A soft ring that comes and goes around the face while nobody has answered. */
@Composable
private fun Breath() {
    val time by rememberInfiniteTransition("breath").animateFloat(0f, 1f, infiniteRepeatable(tween(1_900, easing = LinearOutSlowInEasing)), "breath")
    Box(
        Modifier.size(FACE).drawBehind {
            drawCircle(Color.White.copy(alpha = 0.30f * (1 - time)), size.minDimension / 2 * (1f + time * 0.34f))
        },
    )
}

/** What is left to do when a call did not come about or broke off. */
@Composable
private fun After(state: CallState, act: (CallDeed) -> Unit) {
    val two = state.again || state.settings
    Row(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 52.dp), if (two) Arrangement.SpaceBetween else Arrangement.Center) {
        Knob(Icons.Cross, "Close", Color.White.copy(alpha = 0.17f), Color.White) { act(CallDeed.CLOSE) }
        if (state.again) Knob(if (state.callee.video) Icons.Video else Icons.Call, "Call again", TAKE, Color.White) { act(CallDeed.AGAIN) }
        if (state.settings) Knob(Icons.Open, "Settings", Color.White, Color.Black) { act(CallDeed.SETTINGS) }
    }
}

/** The buttons of a running call, side by side on the colours of the person. Without words: everybody knows these. White is on, dark is off, for all of them. */
@Composable
private fun Controls(state: CallState, act: (CallDeed) -> Unit, place: () -> Unit) {
    val on = Color.White
    val off = Color.Black.copy(alpha = 0.46f)
    Row(
        Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 30.dp), Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        val filmed = state.filmed
        val canToggleCamera = filmed || state.now.cameraReady || state.now.phase == CallPage.Phase.TALKING || state.now.phase == CallPage.Phase.CALLING
        Dot(if (filmed) Icons.Video else Icons.VideoOff, if (filmed) "Turn the camera off" else "Turn the camera on", if (filmed) on else off, if (filmed) Color.Black else on, canToggleCamera) { act(CallDeed.CAMERA) }
        val muted = state.silent
        Dot(if (muted) Icons.MicOff else Icons.Mic, if (state.held) "Muted during a phone call" else if (muted) "Unmute" else "Mute", if (muted) off else on, if (muted) on else Color.Black, !state.held) { act(CallDeed.MUTE) }
        val loud = state.place != null && state.place != CallAudio.Place.PHONE // not only at the ear
        Dot(icon(state.place), "Heard on: ${state.place?.label ?: "Phone"}", if (loud) on else off, if (loud) Color.Black else on, state.places.size > 1, tap = place)
        Dot(Icons.HangUp, "End", END, on) { act(CallDeed.END) }
    }
}

@Composable
private fun Dot(icon: ImageVector, name: String, ground: Color, ink: Color, enabled: Boolean = true, size: Dp = 50.dp, face: Dp = 25.dp, tap: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(0.55f, 900f), label = "press")
    val below by animateColorAsState(ground, tween(200), label = "ground")
    val above by animateColorAsState(ink, tween(200), label = "ink")
    val strength by animateFloatAsState(if (enabled) 1f else 0.4f, tween(200), label = "strength")
    Box(
        Modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = strength }.size(size).clip(CircleShape).background(below)
            .clickable(touch, null, enabled, role = Role.Button, onClick = tap).semantics { contentDescription = name },
        Alignment.Center,
    ) { Icon(icon, null, size = face, color = above) }
}

/** A large button with its name, where there is something to decide. */
@Composable
private fun Knob(icon: ImageVector, name: String, ground: Color, ink: Color, tap: () -> Unit) {
    Column(Modifier.width(96.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Dot(icon, name, ground, ink, size = 68.dp, face = 30.dp, tap = tap)
        Text(name, Modifier.clearAndSetSemantics {}, Type.subhead, Color.White.copy(alpha = 0.9f), TextAlign.Center, 1)
    }
}
