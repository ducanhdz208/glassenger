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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.orbit.ui.glass.DampedDragAnimation
import io.github.ducanhdz208.orbit.ui.glass.TabPlaces
import io.github.ducanhdz208.orbit.ui.glass.inspectDragGestures
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs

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

/** A few words of which one holds. Tap or drag the Liquid Glass lens pill across the track. */
@Composable
fun <T> Segments(all: List<T>, chosen: T, name: (T) -> String, modifier: Modifier = Modifier, onChoose: (T) -> Unit) {
    if (all.isEmpty()) return
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val scope = rememberCoroutineScope()
    val trackBackdrop = rememberLayerBackdrop()
    val selectedIndex = all.indexOf(chosen).coerceAtLeast(0)
    var currentIndex by remember { mutableIntStateOf(selectedIndex) }
    val drag = remember(scope, all.size) {
        DampedDragAnimation(
            animationScope = scope,
            initialValue = selectedIndex.toFloat(),
            valueRange = 0f..(all.size - 1).coerceAtLeast(0).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.08f,
        )
    }
    LaunchedEffect(selectedIndex, all.size) {
        if (currentIndex != selectedIndex) currentIndex = selectedIndex
        drag.animateToValue(selectedIndex.toFloat())
    }
    val moving by remember(drag) { derivedStateOf { drag.pressProgress > 0.002f } }

    BoxWithConstraints(modifier.fillMaxWidth().height(44.dp).clip(Capsule()).background(palette.fill).padding(3.dp)) {
        val count = all.size
        val oneWidth = maxWidth / count
        val padPx = with(density) { 3.dp.toPx() }

        // Background labels captured for lens refraction.
        Row(Modifier.fillMaxSize().layerBackdrop(trackBackdrop).selectableGroup()) {
            for (item in all) {
                val active = item == chosen
                Box(
                    Modifier.weight(1f).fillMaxHeight().selectable(active, null, null, role = Role.RadioButton) { onChoose(item) },
                    Alignment.Center,
                ) {
                    Text(name(item), style = Type.subheadStrong, color = if (active) palette.ink else palette.secondary, maxLines = 1)
                }
            }
        }

        // Sliding pill: crisp capsule at rest, Liquid Glass lens while pressed/dragged.
        val pillBase = if (palette.dark) palette.pressed else palette.ground
        if (!moving) {
            Box(
                Modifier.width(oneWidth).fillMaxHeight()
                    .graphicsLayer {
                        val w = oneWidth.toPx()
                        translationX = if (isLtr) drag.value * w else (count - 1 - drag.value) * w
                    }
                    .drawBackdrop(
                        backdrop = trackBackdrop,
                        shape = { Capsule() },
                        effects = {
                            vibrancy()
                            blur(6.dp.toPx())
                            lens(6.dp.toPx(), 12.dp.toPx())
                        },
                        highlight = { Highlight.Default.copy(alpha = 0.5f) },
                        shadow = { Shadow(radius = 8.dp, alpha = 0.5f) },
                        onDrawSurface = { drawRect(pillBase.copy(alpha = 0.86f)) },
                    ),
            )
            // Keep active label crisp above the opaque resting pill.
            Row(Modifier.fillMaxSize()) {
                for (item in all) {
                    val active = item == chosen
                    Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
                        if (active) Text(name(item), style = Type.subheadStrong, color = palette.ink, maxLines = 1)
                    }
                }
            }
        } else {
            Box(
                Modifier.width(oneWidth).fillMaxHeight()
                    .graphicsLayer {
                        val w = oneWidth.toPx()
                        translationX = if (isLtr) drag.value * w else (count - 1 - drag.value) * w
                    }
                    .drawBackdrop(
                        backdrop = trackBackdrop,
                        shape = { Capsule() },
                        effects = {
                            val p = drag.pressProgress
                            vibrancy()
                            blur(3.dp.toPx())
                            lens(10.dp.toPx() * p, 18.dp.toPx() * p, chromaticAberration = false)
                        },
                        highlight = { Highlight.Default.copy(alpha = 0.6f * drag.pressProgress) },
                        shadow = { Shadow(alpha = 0.55f * drag.pressProgress) },
                        innerShadow = { InnerShadow(radius = 6.dp * drag.pressProgress, alpha = 0.6f * drag.pressProgress) },
                        layerBlock = {
                            scaleX = drag.scaleX
                            scaleY = drag.scaleY
                            val velocity = drag.velocity / 10f
                            scaleX /= 1f - (velocity * 0.65f).fastCoerceIn(-0.18f, 0.18f)
                            scaleY *= 1f - (velocity * 0.22f).fastCoerceIn(-0.18f, 0.18f)
                        },
                        onDrawSurface = {
                            val p = drag.pressProgress
                            drawRect(pillBase.copy(alpha = lerp(0.85f, 0.28f, p)))
                            drawRect(Color.White.copy(alpha = if (palette.dark) 0.06f * p else 0.18f * p))
                        },
                    ),
            )
        }

        // Transparent gesture layer so tapping or dragging anywhere on the bar moves the lens pill smoothly.
        Box(
            Modifier.matchParentSize().pointerInput(drag, constraints.maxWidth, count, isLtr) {
                val places = TabPlaces(size.width.toFloat(), padPx, count, isLtr)
                var from = 0f
                var slid = false
                fun finish(index: Int) {
                    val safe = index.coerceIn(0, count - 1)
                    currentIndex = safe
                    drag.animateToValue(safe.toFloat())
                    onChoose(all[safe])
                }
                inspectDragGestures(
                    onDragStart = { down ->
                        from = down.position.x
                        slid = false
                        drag.press()
                        drag.updateValue(places.tabAt(from).toFloat())
                    },
                    onDragEnd = { up -> finish(places.tabAt(up.position.x)) },
                    onDragCancel = {
                        drag.animateToValue(currentIndex.toFloat())
                    },
                ) { change, _ ->
                    if (abs(change.position.x - from) > viewConfiguration.touchSlop) slid = true
                    if (slid) drag.updateValue(places.pillAt(change.position.x))
                }
            },
        )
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
                try {
                    val picture = photograph(view.context as? Activity, view.width, view.height)
                    left.snapTo(1f)
                    old = picture?.asImageBitmap()
                    change()
                    delay(160) // Android tells about light and dark a moment later
                    left.animateTo(0f, tween(360))
                } finally {
                    old = null
                }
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
