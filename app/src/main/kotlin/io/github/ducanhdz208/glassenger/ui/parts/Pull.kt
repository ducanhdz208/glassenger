package io.github.ducanhdz208.glassenger.ui.parts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/** A list that is asked for news by pulling it down. A little moon goes around while the answer is on its way. */
@Composable
fun PullToRefresh(top: Dp, onRefresh: suspend () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val far = with(density) { 74.dp.toPx() }
    val rest = with(density) { 58.dp.toPx() }
    val pull = remember { Animatable(0f) }
    var busy by remember { mutableStateOf(false) }
    val refresh by rememberUpdatedState(onRefresh)
    val connection = remember(far) {
        object : NestedScrollConnection {
            // The way back up belongs to the pull before it belongs to the list.
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || busy || pull.value <= 0f || available.y >= 0f) return Offset.Zero
                val next = (pull.value + available.y * 0.5f).coerceAtLeast(0f)
                scope.launch { pull.snapTo(next) }
                return Offset(0f, available.y)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || busy || available.y <= 0f) return Offset.Zero
                // It gets heavier the further it is pulled.
                val next = pull.value + available.y * 0.5f * (1f - pull.value / (far * 2.2f)).coerceIn(0f, 1f)
                if (pull.value < far && next >= far) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                scope.launch { pull.snapTo(next) }
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (busy || pull.value <= 0f) return Velocity.Zero
                if (pull.value < far) {
                    scope.launch { pull.animateTo(0f, spring(1f, 500f)) }
                } else {
                    busy = true
                    scope.launch {
                        launch { pull.animateTo(rest, spring(0.8f, 500f)) }
                        try {
                            refresh()
                        } finally {
                            busy = false
                            pull.animateTo(0f, spring(1f, 380f))
                        }
                    }
                }
                return available
            }
        }
    }
    Box(Modifier.nestedScroll(connection)) {
        Box(Modifier.graphicsLayer { translationY = pull.value }, content = content)
        if (busy || pull.value > 0f) Moon(busy, { (pull.value / far).coerceIn(0f, 1f) }, Modifier.align(Alignment.TopCenter).offset(y = top))
    }
}

@Composable
private fun Moon(busy: Boolean, share: () -> Float, modifier: Modifier) {
    val palette = LocalPalette.current
    val turn = if (busy) rememberInfiniteTransition("refresh").animateFloat(0f, 360f, infiniteRepeatable(tween(850, easing = LinearEasing)), "turn") else null
    Box(
        modifier.size(38.dp).graphicsLayer { alpha = share(); val size = 0.6f + 0.4f * share(); scaleX = size; scaleY = size }.drawBehind {
            val radius = size.minDimension / 2 - 4.dp.toPx()
            drawCircle(palette.track, radius, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(palette.control, 4.5.dp.toPx())
            val angle = Math.toRadians((turn?.value ?: (share() * 300f)) - 90.0)
            drawCircle(palette.control, 3.5.dp.toPx(), center + Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat()))
        },
    )
}
