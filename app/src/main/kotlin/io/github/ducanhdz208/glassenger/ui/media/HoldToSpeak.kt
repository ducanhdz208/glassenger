package io.github.ducanhdz208.glassenger.ui.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ducanhdz208.glassenger.core.Holding
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.delay

// A voice message that is spoken while the button is held: let go and it is sent, slide to the left and it is gone, slide up and it goes on
// without the finger. A tap begins one that goes on by itself as well.

/** Where the finger that holds the button is. */
@Stable
class HeldToSpeak {
    var held by mutableStateOf(false)
        internal set

    /** How far the finger has moved, in pixels. */
    var across by mutableFloatStateOf(0f)
        internal set
    var up by mutableFloatStateOf(0f)
        internal set
}

private const val HOLD = 220L // shorter than this is a tap
private val TO_CANCEL = 120.dp
private val TO_LOCK = 84.dp

/** [onBegin] says whether recording could begin. After [onLock] the recording goes on, and nothing more is told of this finger. */
@Composable
fun Modifier.holdToSpeak(state: HeldToSpeak, onTap: () -> Unit, onBegin: () -> Boolean, onSend: () -> Unit, onCancel: () -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val tap by rememberUpdatedState(onTap)
    val begin by rememberUpdatedState(onBegin)
    val send by rememberUpdatedState(onSend)
    val cancel by rememberUpdatedState(onCancel)
    return semantics {
        contentDescription = "Record voice message"
        role = Role.Button
        onClick { tap(); true }
    }.pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            // True when it was let go at once, false when the gesture was taken away, null while the finger stays.
            val lifted = withTimeoutOrNull(HOLD) {
                var result: Boolean? = null
                while (result == null) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (change == null || change.isConsumed) result = false else if (!change.pressed) result = true
                }
                result
            }
            if (lifted == true) {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                tap()
            }
            if (lifted != null || !begin()) return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            state.across = 0f
            state.up = 0f
            state.held = true
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break // it goes on, so that nothing is lost
                    if (change.isConsumed) break
                    val moved = change.position - down.position
                    change.consume()
                    state.across = moved.x.coerceAtMost(0f)
                    state.up = moved.y.coerceAtMost(0f)
                    val way = Holding.way(moved.x, moved.y, TO_CANCEL.toPx(), TO_LOCK.toPx())
                    if (way == Holding.Way.CANCEL) {
                        haptics.performHapticFeedback(HapticFeedbackType.Reject)
                        cancel()
                        break
                    }
                    if (way == Holding.Way.LOCK) {
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        break
                    }
                    if (!change.pressed) {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        send()
                        break
                    }
                }
            } finally {
                state.held = false
            }
        }
    }
}

/** The microphone itself, which grows and follows the finger while it is held. */
@Composable
fun HeldMic(state: HeldToSpeak) {
    val palette = LocalPalette.current
    val grown = animateFloatAsState(if (state.held) 1f else 0f, spring(0.6f, 500f), label = "held")
    Box(
        Modifier.size(40.dp).graphicsLayer {
            val scale = 1f + 0.4f * grown.value
            scaleX = scale
            scaleY = scale
            if (state.held) {
                translationX = state.across * 0.35f
                translationY = state.up * 0.5f
            }
        },
        Alignment.Center,
    ) {
        Box(Modifier.size(34.dp).graphicsLayer { alpha = grown.value.coerceIn(0f, 1f) }.clip(CircleShape).background(palette.accentBrush))
        Icon(Icons.Mic, null, size = 24.dp, color = if (state.held) palette.onAccent else palette.control)
    }
}

/** What stands in the place of the field while the button is held. */
@Composable
fun HoldingBar(state: HeldToSpeak, recorder: VoiceRecorder, modifier: Modifier) {
    val palette = LocalPalette.current
    AnimatedVisibility(state.held, modifier, enter = fadeIn(tween(140)), exit = fadeOut(tween(100))) {
        Row(Modifier.padding(start = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            val beat = rememberInfiniteTransition("speaking").animateFloat(1f, 0.3f, infiniteRepeatable(tween(700), RepeatMode.Reverse), "beat")
            Box(Modifier.size(10.dp).graphicsLayer { alpha = beat.value }.clip(CircleShape).background(palette.danger))
            Text(Measure.clock(recorder.elapsedMs), Modifier.width(48.dp), Type.subheadStrong.copy(fontFeatureSettings = "tnum"), maxLines = 1)
            // It goes along with the finger, and fades on the way to where it takes hold.
            Row(
                Modifier.weight(1f).graphicsLayer {
                    translationX = state.across * 0.6f
                    alpha = (1f + state.across / TO_CANCEL.toPx()).coerceIn(0.15f, 1f)
                },
                Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
            ) {
                Icon(Icons.Back, null, size = 13.dp, color = palette.secondary)
                Text("Slide to cancel", style = Type.subhead, color = palette.secondary, maxLines = 1)
            }
        }
    }
}

/** Above the button: up there it goes on without the finger. */
@Composable
fun LockHint(state: HeldToSpeak, modifier: Modifier) {
    val palette = LocalPalette.current
    // It lies above the bar and takes no room of its own, or the chat would move up for as long as the button is held.
    val above = Modifier.layout { measurable, constraints ->
        val placed = measurable.measure(constraints)
        layout(placed.width, 0) { placed.place(0, -placed.height - 8.dp.roundToPx()) }
    }
    AnimatedVisibility(
        state.held, modifier.then(above), enter = fadeIn(tween(140)) + slideInVertically(spring(0.8f, 420f)) { it / 2 } + scaleIn(spring(0.7f, 600f), 0.7f),
        exit = fadeOut(tween(120)) + slideOutVertically(spring(1f, 700f)) { it / 2 } + scaleOut(tween(120), 0.8f),
    ) {
        Column(
            Modifier.graphicsLayer { translationY = state.up * 0.25f }.clip(CircleShape).background(palette.sheet).padding(horizontal = 12.dp, vertical = 14.dp)
                .semantics { contentDescription = "Slide up to lock" },
            Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Lock, null, size = 19.dp, color = palette.ink)
            Icon(Icons.ArrowUp, null, size = 15.dp, color = palette.secondary)
        }
    }
}

/** Others see that somebody speaks for as long as [on]. */
@Composable
fun TellsRecording(chat: String, on: Boolean) {
    val messenger = LocalContext.current.glassenger.messenger
    LaunchedEffect(chat, on) {
        if (!on) return@LaunchedEffect
        try {
            while (true) {
                messenger.recording(chat, true)
                delay(4_000) // the others forget it by themselves after a while
            }
        } finally {
            messenger.recording(chat, false)
        }
    }
}
