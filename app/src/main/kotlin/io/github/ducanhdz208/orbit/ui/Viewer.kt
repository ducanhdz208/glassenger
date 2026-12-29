package io.github.ducanhdz208.orbit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.launch

private const val CLOSEST = 6f

/** One item in a swipeable photo viewer. Encrypted items resolve on demand via [chatId] + [messageId]. */
@Immutable
data class PhotoItem(
    val address: String,
    val chatId: String = "",
    val messageId: String = "",
    val secret: Boolean = false,
)

@Immutable
data class Gallery(val items: List<PhotoItem>, val start: Int = 0)

/** All [photos] of a chat, beginning with the one that was tapped, which is already open at [address]. */
fun galleryOf(chat: String, photos: List<Message>, tapped: Message, address: String): Gallery {
    val all = photos.filter { it.kind == Message.PHOTO && it.url.isNotEmpty() }
    val start = all.indexOfFirst { it.id == tapped.id }
    if (start < 0) return Gallery(listOf(PhotoItem(address)))
    return Gallery(all.map { if (it.id == tapped.id) PhotoItem(address, chat, it.id) else PhotoItem(it.url, chat, it.id, it.isSecret) }, start)
}

/** Swipeable full-screen photo gallery: swipe left/right between photos, pinch or double-tap to zoom. */
@Composable
fun PhotoGalleryViewer(gallery: Gallery?, onClose: () -> Unit) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = gallery != null && gallery.items.isNotEmpty()
    val kept = remember { mutableStateOf(gallery) }.apply { if (gallery != null && gallery.items.isNotEmpty()) value = gallery }.value
    if (kept != null && (state.currentState || state.targetState)) WholeGallery(kept, state, onClose)
}

@Composable
private fun WholeGallery(gallery: Gallery, state: MutableTransitionState<Boolean>, onClose: () -> Unit) {
    val initial = gallery.start.coerceIn(0, (gallery.items.size - 1).coerceAtLeast(0))
    val pager = rememberPagerState(initialPage = initial, pageCount = { gallery.items.size })
    var pageZoom by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(pager.currentPage) { pageZoom = 1f }

    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        (LocalView.current.parent as? DialogWindowProvider)?.window?.apply { setDimAmount(0f); setWindowAnimations(0) }
        AnimatedVisibility(
            state,
            enter = fadeIn(tween(200)) + scaleIn(spring(0.84f, 420f), 0.86f),
            exit = fadeOut(tween(180)) + scaleOut(tween(200), 0.9f),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = pageZoom <= 1.02f,
                    beyondViewportPageCount = 1,
                ) { page ->
                    val item = gallery.items[page]
                    ZoomablePhotoPage(
                        item = item,
                        active = page == pager.currentPage,
                        onZoomChanged = { if (page == pager.currentPage) pageZoom = it },
                        onTap = onClose,
                    )
                }
                // Top bar with close button and photo counter when viewing multiple photos.
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                            .clickable(role = Role.Button, onClick = onClose)
                            .semantics { contentDescription = "Close" },
                        Alignment.Center,
                    ) {
                        Icon(Icons.Cross, null, size = 16.dp, color = Color.White)
                    }
                    if (gallery.items.size > 1) {
                        Box(
                            Modifier.clip(Capsule()).background(Color.Black.copy(alpha = 0.52f)).padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("${pager.currentPage + 1} / ${gallery.items.size}", style = Type.footnoteStrong, color = Color.White)
                        }
                    }
                    Box(Modifier.size(40.dp))
                }
            }
        }
    }
}

@Composable
private fun ZoomablePhotoPage(
    item: PhotoItem,
    active: Boolean,
    onZoomChanged: (Float) -> Unit,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zoom = remember(item) { Animatable(1f) }
    var shift by remember(item) { mutableStateOf(Offset.Zero) }
    var resolved by remember(item) { mutableStateOf(if (item.secret) null else item.address) }

    LaunchedEffect(item) {
        if (item.secret && resolved == null) {
            resolved = context.orbit.messenger.media(item.chatId, item.messageId)?.let { "file://$it" }.orEmpty()
        }
    }
    LaunchedEffect(active) {
        if (!active && zoom.value > 1f) {
            zoom.snapTo(1f)
            shift = Offset.Zero
        }
    }

    fun held(at: Offset, scale: Float, size: IntSize): Offset {
        val x = size.width * (scale - 1f) / 2
        val y = size.height * (scale - 1f) / 2
        return Offset(at.x.coerceIn(-x, x), at.y.coerceIn(-y, y))
    }

    val url = resolved
    Box(
        Modifier.fillMaxSize()
            .pointerInput(item) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { at ->
                        scope.launch {
                            val closer = zoom.value < 1.5f
                            val target = if (closer) 2.8f else 1f
                            shift = if (closer) held((Offset(size.width / 2f, size.height / 2f) - at) * 1.8f, target, size) else Offset.Zero
                            onZoomChanged(target)
                            zoom.animateTo(target, spring(0.85f, 320f))
                        }
                    },
                )
            }
            // One finger turns the page as long as the picture has its own size. Two fingers, or one on a larger picture, belong to the picture.
            .pointerInput(item) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var scale = zoom.value
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || fingers == 1 && scale > 1.02f) {
                            val middle = event.calculateCentroid(useCurrent = false)
                            val before = scale
                            scale = (scale * event.calculateZoom()).coerceIn(1f, CLOSEST)
                            if (middle != Offset.Unspecified) {
                                // What lies between the fingers stays there.
                                val from = middle - Offset(size.width / 2f, size.height / 2f)
                                shift = held(from - (from - shift) * (scale / before) + event.calculatePan(), scale, size)
                            }
                            val now = scale
                            scope.launch { zoom.snapTo(now) }
                            onZoomChanged(now)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        Alignment.Center,
    ) {
        when {
            url == null -> Text("Opening…", style = Type.subhead, color = Color.White.copy(alpha = 0.7f))
            url.isEmpty() -> Text("Can't open this photo right now", style = Type.subhead, color = Color.White.copy(alpha = 0.7f))
            else -> AsyncImage(
                remember(url) { ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).memoryCacheKey("whole ${url.substringBefore('?')}").build() },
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
