package io.github.ducanhdz208.glassenger.call

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.delay

private val TAKE = Color(0xFF2FA84F)
private val END = Color(0xFFE5342B)

/** Leads back to a call that goes on, wherever one is in Glassenger meanwhile. Not there without one, and not while a small window shows the call. [below] is whether it lies at the bottom of the page. */
@Composable
fun CallBar(page: Backdrop, modifier: Modifier = Modifier, below: Boolean = false) {
    val line = LocalContext.current.glassenger.line
    val running by line.running.collectAsStateWithLifecycle()
    val there = running?.floats == false
    val shown = remember { MutableTransitionState(there) }.apply { targetState = there }
    // It leaves with what it said last.
    var last by remember { mutableStateOf(running) }
    running?.let { last = it }
    val call = last
    if (call == null || !shown.currentState && !shown.targetState) return
    val side = if (below) 1 else -1
    AnimatedVisibility(
        shown, modifier.padding(horizontal = 20.dp).widthIn(max = 420.dp).fillMaxWidth(),
        enter = fadeIn(tween(160)) + scaleIn(spring(0.72f, 420f), 0.8f, TransformOrigin(0.5f, if (below) 1f else 0f)) + slideInVertically(spring(0.78f, 420f)) { side * it / 2 },
        exit = fadeOut(tween(180)) + scaleOut(tween(220), 0.86f, TransformOrigin(0.5f, if (below) 1f else 0f)) + slideOutVertically(tween(220)) { side * it / 2 },
    ) {
        GlassBar(page, Modifier.height(56.dp).clip(Capsule()).clickable(role = Role.Button, onClickLabel = "Back to the call") { line.show() }) {
            Beating(if (call.video) Icons.Video else Icons.Call, call.since > 0, Modifier.padding(start = 9.dp))
            Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                Text(call.name.ifEmpty { "Call" }, style = Type.subheadStrong, maxLines = 1)
                Crossfade(call.since == 0L, animationSpec = tween(220), label = "state") { opening ->
                    if (opening) Text(if (call.rings) "Ringing…" else "Connecting…", style = Type.caption, color = LocalPalette.current.secondary, maxLines = 1) else Lasting(call.since)
                }
            }
            Box(Modifier.size(56.dp).clip(CircleShape).clickable(role = Role.Button) { line.hangUp() }.semantics { contentDescription = "End call" }, Alignment.Center) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(END), Alignment.Center) { Icon(Icons.HangUp, null, size = 20.dp, color = Color.White) }
            }
        }
    }
}

/** How much room [CallBar] needs at the bottom of a page now. */
@Composable
fun callRoom(): Dp {
    val running by LocalContext.current.glassenger.line.running.collectAsStateWithLifecycle()
    return animateDpAsState(if (running?.floats == false) 64.dp else 0.dp, spring(0.9f, 420f), label = "room").value
}

@Composable
private fun Lasting(since: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000 - (now - since).mod(1_000L))
        }
    }
    Text(CallPage.length(now - since), style = Type.caption.copy(fontFeatureSettings = "tnum"), color = LocalPalette.current.secondary, maxLines = 1)
}

/** A light that goes out from it slowly while they talk, and quicker while it rings. */
@Composable
private fun Beating(icon: androidx.compose.ui.graphics.vector.ImageVector, talking: Boolean, modifier: Modifier) {
    val beat by rememberInfiniteTransition("beat").animateFloat(0f, 1f, infiniteRepeatable(tween(if (talking) 2_200 else 1_100, easing = FastOutSlowInEasing), RepeatMode.Restart), "beat")
    Row(modifier, Arrangement.Center, Alignment.CenterVertically) {
        Box(
            Modifier.size(38.dp).drawBehind { drawCircle(TAKE.copy(alpha = 0.35f * (1 - beat)), size.minDimension / 2 * (1f + 0.32f * beat)) }.clip(CircleShape).background(TAKE), Alignment.Center,
        ) { Icon(icon, null, size = 19.dp, color = Color.White) }
    }
}
