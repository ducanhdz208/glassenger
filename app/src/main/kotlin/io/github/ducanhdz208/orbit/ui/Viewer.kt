package io.github.ducanhdz208.orbit.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

private const val CLOSEST = 6f

/** One picture on the whole screen. Two fingers or a double tap bring it closer, a tap closes it. */
@Composable
fun Viewer(address: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zoom = remember { Animatable(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }

    fun held(at: Offset, scale: Float, size: IntSize): Offset {
        val x = size.width * (scale - 1f) / 2
        val y = size.height * (scale - 1f) / 2
        return Offset(at.x.coerceIn(-x, x), at.y.coerceIn(-y, y))
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onClose() },
                        onDoubleTap = { at ->
                            scope.launch {
                                val closer = zoom.value < 1.5f
                                // The spot under the finger stays under it.
                                if (closer) shift = held((Offset(size.width / 2f, size.height / 2f) - at) * 1.8f, 2.8f, size) else shift = Offset.Zero
                                zoom.animateTo(if (closer) 2.8f else 1f, spring(0.85f, 320f))
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, change, _ ->
                        val scale = (zoom.value * change).coerceIn(1f, CLOSEST)
                        scope.launch { zoom.snapTo(scale) }
                        shift = held(shift + pan, scale, size)
                    }
                },
            Alignment.Center,
        ) {
            AsyncImage(
                // In full, or the small print would stay blurred.
                remember(address) { ImageRequest.Builder(context).data(address).size(Size.ORIGINAL).memoryCacheKey("whole ${address.substringBefore('?')}").build() },
                "Photo",
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom.value
                    scaleY = zoom.value
                    translationX = shift.x
                    translationY = shift.y
                },
                contentScale = ContentScale.Fit,
            )
        }
    }
}
