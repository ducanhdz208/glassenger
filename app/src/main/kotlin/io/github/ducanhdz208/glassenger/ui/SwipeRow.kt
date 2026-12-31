package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Swipe
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Which line of a list stands aside. Only one does at a time. */
@Stable
class Swiping {
    var open by mutableStateOf<String?>(null)
}

/** One of the things that wait behind a line. */
internal class SwipeDeed(val icon: ImageVector, val name: String, val tap: () -> Unit)

/**
 * A line that can be pushed aside. To the left there is [away], which also happens when the line is pushed far enough and let go. To
 * the right wait the [marks], which are tapped. The list above and below keeps every finger that goes up or down.
 */
@Composable
internal fun SwipeRow(key: String, swiping: Swiping, marks: List<SwipeDeed>, away: SwipeDeed, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val width = remember { floatArrayOf(0f, 0f) } // how wide, and how far from the left of the screen
    val button = with(density) { 78.dp.toPx() }
    val fling = with(density) { 600.dp.toPx() }
    val screen = LocalWindowInfo.current.containerSize.width.toFloat()
    val direction = LocalLayoutDirection.current
    val gestures = WindowInsets.systemGestures
    val edges by rememberUpdatedState(Pair(gestures.getLeft(density, direction).toFloat(), gestures.getRight(density, direction).toFloat()))
    var armed by remember { mutableStateOf(false) }
    val archive by rememberUpdatedState(away)

    val settle = spring<Float>(0.86f, 520f)
    LaunchedEffect(swiping.open) { if (swiping.open != key && offset.value != 0f) offset.animateTo(0f, settle) }

    fun close() {
        if (swiping.open == key) swiping.open = null
        scope.launch { offset.animateTo(0f, settle) }
    }
    fun putAway(speed: Float = 0f) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch {
            offset.animateTo(-width[0], spring(1f, 600f), speed)
            archive.tap()
            // It leaves the list by itself. Where it does not, it comes back.
            delay(900)
            if (swiping.open == key) swiping.open = null
            offset.animateTo(0f, settle)
        }
    }

    val side by remember { derivedStateOf { if (offset.value > 0.5f) 1 else if (offset.value < -0.5f) -1 else 0 } }
    Box(
        Modifier.onGloballyPositioned { width[0] = it.size.width.toFloat(); width[1] = it.positionInRoot().x }.clipToBounds().pointerInput(key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // There it is Android's: a step back.
                if (Swipe.atEdge(width[1] + down.position.x, screen, edges.first, edges.second)) return@awaitEachGesture
                var moved = Offset.Zero
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    // Taken by the list, which goes up or down, or by the menu of a line that was held.
                    if (!change.pressed || change.isConsumed) return@awaitEachGesture
                    moved += change.positionChange()
                    when (Swipe.claim(moved.x, moved.y, viewConfiguration.touchSlop)) {
                        Swipe.Claim.LEAVE -> return@awaitEachGesture
                        Swipe.Claim.TAKE -> {
                            change.consume()
                            break
                        }
                        Swipe.Claim.WAIT -> Unit
                    }
                }
                swiping.open = key
                val tracker = VelocityTracker()
                var finger = offset.value
                var at = finger
                armed = Swipe.armed(at, width[0])
                val ended = horizontalDrag(down.id) { change ->
                    finger += change.positionChange().x
                    tracker.addPosition(change.uptimeMillis, change.position)
                    at = Swipe.follow(finger, width[0], button)
                    scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.snapTo(at) }
                    val now = Swipe.armed(at, width[0])
                    if (now != armed) {
                        armed = now
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    }
                    change.consume()
                }
                val speed = tracker.calculateVelocity().x
                // Android took the finger away, for example for a step back. Nothing was chosen.
                when (if (ended) Swipe.rest(at, speed, width[0], button, fling) else Swipe.Rest.CLOSED) {
                    Swipe.Rest.CLOSED -> close()
                    Swipe.Rest.MARKS -> scope.launch { offset.animateTo(button * 2, settle, speed) }
                    Swipe.Rest.PUT -> scope.launch { offset.animateTo(-button, settle, speed) }
                    Swipe.Rest.ARCHIVE -> putAway(speed)
                }
                armed = false
            }
        },
    ) {
        // What waits is only there while the line is aside, so that nothing hides behind it for a screen reader.
        if (side > 0) Row(Modifier.matchParentSize()) {
            Row(
                Modifier.fillMaxHeight().layout { measurable, limits ->
                    val wide = offset.value.coerceAtLeast(0f).roundToInt()
                    val placed = measurable.measure(limits.copy(minWidth = wide, maxWidth = wide))
                    layout(wide, placed.height) { placed.place(0, 0) }
                }.padding(start = 8.dp),
                Arrangement.spacedBy(4.dp),
            ) {
                for (mark in marks) Deed(mark, Modifier.weight(1f), lit = false) {
                    close()
                    mark.tap()
                }
            }
        }
        if (side < 0) Row(Modifier.matchParentSize(), Arrangement.End) {
            Row(
                Modifier.fillMaxHeight().layout { measurable, limits ->
                    val wide = (-offset.value).coerceAtLeast(0f).roundToInt()
                    val placed = measurable.measure(limits.copy(minWidth = wide, maxWidth = wide))
                    layout(wide, placed.height) { placed.place(0, 0) }
                }.padding(end = 8.dp),
            ) {
                Deed(away, Modifier.weight(1f), lit = true, grown = armed) { putAway() }
            }
        }
        Box(Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }) { content() }
    }
}

@Composable
private fun Deed(deed: SwipeDeed, modifier: Modifier, lit: Boolean, grown: Boolean = false, tap: () -> Unit) {
    val palette = LocalPalette.current
    val size by animateFloatAsState(if (grown) 1.25f else 1f, spring(0.55f, 700f), label = "armed")
    val ink = if (lit) palette.onAccent else palette.ink
    Column(
        modifier.fillMaxHeight().padding(vertical = 3.dp).clip(RoundedRectangle(20.dp)).then(if (lit) Modifier.background(palette.accentBrush) else Modifier.background(palette.fill))
            .clickable(role = Role.Button, onClick = tap),
        Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(deed.icon, null, Modifier.graphicsLayer { scaleX = size; scaleY = size }, size = 21.dp, color = ink)
        Text(deed.name, Modifier.padding(horizontal = 2.dp), Type.footnoteStrong, ink, maxLines = 1)
    }
}
