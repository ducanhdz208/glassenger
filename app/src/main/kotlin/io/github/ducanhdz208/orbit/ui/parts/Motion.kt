package io.github.ducanhdz208.orbit.ui.parts

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

// Nothing in Orbit is suddenly there or suddenly gone: it grows out of what was touched and goes back into it.

/** Something small beside what was touched. It stays until it has gone back, and a tap can turn it around at any moment. */
@Composable
fun Pop(shown: Boolean, onClose: () -> Unit, place: PopupPositionProvider, origin: TransformOrigin, room: Dp = 12.dp, content: @Composable () -> Unit) {
    val state = remember { MutableTransitionState(false) }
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

/** A few words of which one holds. What marks it slides to the finger. */
@Composable
fun <T> Segments(all: List<T>, chosen: T, name: (T) -> String, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    val palette = LocalPalette.current
    val at by animateFloatAsState(all.indexOf(chosen).coerceAtLeast(0).toFloat(), spring(0.78f, 520f), label = "chosen")
    BoxWithConstraints(modifier.fillMaxWidth().height(44.dp).clip(Capsule()).background(palette.fill).padding(3.dp)) {
        val one = maxWidth / all.size
        Box(
            Modifier.width(one).fillMaxHeight().graphicsLayer { translationX = at * one.toPx() }.shadow(3.dp, Capsule()).clip(Capsule())
                .background(if (palette.dark) palette.pressed else palette.ground),
        )
        Row(Modifier.fillMaxSize().selectableGroup()) {
            for (item in all) Box(Modifier.weight(1f).fillMaxHeight().selectable(item == chosen, null, null, role = Role.RadioButton) { onChoose(item) }, Alignment.Center) {
                Text(name(item), style = Type.subheadStrong, color = if (item == chosen) palette.ink else palette.secondary, maxLines = 1)
            }
        }
    }
}

/** Changes how everything looks at once: the old picture fades into the new one. */
val LocalRepaint = staticCompositionLocalOf<(() -> Unit) -> Unit> { { it() } }

@Composable
fun Repainting(content: @Composable () -> Unit) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var old by remember { mutableStateOf<ImageBitmap?>(null) }
    val left = remember { Animatable(0f) }
    val repaint = remember(view) {
        { change: () -> Unit ->
            scope.launch {
                val picture = photograph(view.context as? Activity, view.width, view.height)
                left.snapTo(1f)
                old = picture?.asImageBitmap()
                change()
                delay(160) // Android tells about light and dark a moment later
                left.animateTo(0f, tween(360))
                old = null
            }
            Unit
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
