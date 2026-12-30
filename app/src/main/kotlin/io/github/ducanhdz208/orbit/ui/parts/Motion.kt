package io.github.ducanhdz208.orbit.ui.parts

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.ducanhdz208.orbit.ui.glass.LiquidBottomTab
import io.github.ducanhdz208.orbit.ui.glass.LiquidBottomTabs
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

// Nothing in Orbit is suddenly there or suddenly gone: it grows out of what was touched and goes back into it.

/** Something small beside what was touched. It stays until it has gone back, and a tap can turn it around at any moment. */
@Composable
fun Pop(shown: Boolean, onClose: () -> Unit, place: PopupPositionProvider, origin: TransformOrigin, room: Dp = 12.dp, content: @Composable () -> Unit) {
    var state by remember { mutableStateOf(MutableTransitionState(false)) }
    // Another screen came over it while it went. Whoever comes back does not want to see the rest of that.
    LifecycleStartEffect(Unit) { onStopOrDispose { if (!state.targetState) state = MutableTransitionState(false) } }
    state.targetState = shown
    if (!state.currentState && !state.targetState) return
    Popup(place, onClose, PopupProperties(focusable = shown)) {
        AnimatedVisibility(
            state, enter = scaleIn(spring(0.74f, 620f), 0.62f, origin) + fadeIn(tween(130)), exit = scaleOut(tween(170), 0.8f, origin) + fadeOut(tween(150)),
        ) { Box(Modifier.padding(room)) { content() } } // the room is for the shadow
    }
}

/** Beside the corner of what was touched: [below] it or above, with the right or the left edges in one line. */
class Corner(private val right: Boolean, private val below: Boolean, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = if (right) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val y = if (below) anchorBounds.bottom + gap else anchorBounds.top - popupContentSize.height - gap
        return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)), y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

/**
 * A few words of which one holds: the bar of the tabs in small, with the same glass. [on] is the colour that it lies on. [late] waits with
 * [onChoose] until the pill lies still, for a choice that changes the whole screen: the glass could not move through that.
 */
@Composable
fun <T> Segments(all: List<T>, chosen: T, name: (T) -> String, modifier: Modifier = Modifier, on: Color = LocalPalette.current.cardSolid, late: Boolean = false, onChoose: (T) -> Unit) {
    if (all.isEmpty()) return
    val palette = LocalPalette.current
    val index by rememberUpdatedState(all.indexOf(chosen).coerceAtLeast(0))
    val selected = remember { { index } }
    key(all.size) {
        LiquidBottomTabs(
            selected, { if (!late) all.getOrNull(it)?.let(onChoose) }, rememberCardBackdrop(on), all.size, modifier.fillMaxWidth(), height = 48.dp, containerColor = palette.fill, plain = true,
            onRest = { if (late) all.getOrNull(it)?.let(onChoose) },
        ) {
            for (item in all) LiquidBottomTab(item == chosen, { onChoose(item) }, role = Role.RadioButton) {
                Text(name(item), style = Type.subheadStrong, color = palette.secondary, maxLines = 1)
            }
        }
    }
}

/**
 * Changes how everything looks at once: the old picture fades into the new one. `waits` is how long the new one may take to be there, in
 * milliseconds; when Android has made day into night it is. `after` is done when nothing moves any more.
 */
class Repainter(private val paint: (waits: Long, after: () -> Unit, change: () -> Unit) -> Unit) {
    operator fun invoke(waits: Long = 0, after: () -> Unit = {}, change: () -> Unit) = paint(waits, after, change)
}

val LocalRepaint = staticCompositionLocalOf { Repainter { _, after, change -> change(); after() } }

@Composable
fun Repainting(content: @Composable () -> Unit) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var old by remember { mutableStateOf<ImageBitmap?>(null) }
    val left = remember { Animatable(0f) }
    val night by rememberUpdatedState(isSystemInDarkTheme())
    val repaint = remember(view) {
        Repainter { waits, after, change ->
            scope.launch {
                try {
                    val picture = photograph(view.context as? Activity, view.width, view.height)
                    left.snapTo(1f)
                    old = picture?.asImageBitmap()
                    val before = night
                    change()
                    if (waits > 0) withTimeoutOrNull(waits) { snapshotFlow { night }.first { it != before } }
                    repeat(3) { withFrameNanos { } } // the new one is drawn below before the old one lets it through
                    left.animateTo(0f, tween(280))
                } finally {
                    old = null
                    after()
                }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalRepaint provides repaint, content = content)
        old?.let { Image(it, null, Modifier.fillMaxSize().graphicsLayer { alpha = left.value }, contentScale = ContentScale.FillBounds) }
    }
}

private suspend fun photograph(activity: Activity?, width: Int, height: Int): Bitmap? {
    if (activity == null || width <= 0 || height <= 0) return null
    val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { done ->
        runCatching {
            PixelCopy.request(activity.window, picture, { result -> if (done.isActive) done.resume(picture.takeIf { result == PixelCopy.SUCCESS }) }, Handler(Looper.getMainLooper()))
        }.onFailure { if (done.isActive) done.resume(null) }
    }
}
