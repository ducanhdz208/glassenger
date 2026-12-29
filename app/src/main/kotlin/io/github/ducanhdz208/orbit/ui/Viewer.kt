package io.github.ducanhdz208.orbit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.media.saveMediaToDevice
import io.github.ducanhdz208.orbit.ui.media.shareMedia
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.launch
import kotlin.math.abs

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
data class Gallery(val items: List<PhotoItem>, val start: Int = 0, val origin: Rect? = null)

/** All [photos] of a chat, beginning with the one that was tapped, which is already open at [address]. */
fun galleryOf(chat: String, photos: List<Message>, tapped: Message, address: String, origin: Rect? = null): Gallery {
    val all = photos.filter { it.kind == Message.PHOTO && it.url.isNotEmpty() }
    val start = all.indexOfFirst { it.id == tapped.id }
    if (start < 0) return Gallery(listOf(PhotoItem(address)), 0, origin)
    return Gallery(
        all.map { if (it.id == tapped.id) PhotoItem(address, chat, it.id) else PhotoItem(it.url, chat, it.id, it.isSecret) },
        start,
        origin,
    )
}

/** Root-level full-screen photo gallery overlay: hero flies from [Gallery.origin], swipe left/right between photos, pinch or double-tap to zoom, drag vertically to dismiss. */
@Composable
fun PhotoGalleryViewer(gallery: Gallery?, onClose: () -> Unit) {
    val kept = remember { mutableStateOf(gallery) }.apply { if (gallery != null && gallery.items.isNotEmpty()) value = gallery }.value
    val visible = gallery != null && gallery.items.isNotEmpty()
    val progress = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            progress.animateTo(1f, spring(0.84f, 400f))
        } else {
            progress.animateTo(0f, tween(190))
        }
    }
    if (kept == null || (!visible && progress.value <= 0.01f)) return
    WholeGallery(kept, visible, progress.value, onClose)
}

@Composable
private fun WholeGallery(gallery: Gallery, visible: Boolean, openProgress: Float, onClose: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val initial = gallery.start.coerceIn(0, (gallery.items.size - 1).coerceAtLeast(0))
    val pager = rememberPagerState(initialPage = initial, pageCount = { gallery.items.size })
    var pageZoom by remember { mutableFloatStateOf(1f) }
    val dragY = remember(gallery) { Animatable(0f) }
    val dismissDistPx = with(density) { 110.dp.toPx() }
    val fadeRangePx = with(density) { 260.dp.toPx() }

    LaunchedEffect(pager.currentPage) { pageZoom = 1f }
    BackHandler(visible, onClose)

    val dragProgress = (abs(dragY.value) / fadeRangePx).coerceIn(0f, 1f)
    val backdropAlpha = (openProgress * (1f - dragProgress * 0.72f)).coerceIn(0f, 1f)
    val dragScale = lerp(1f, 0.82f, dragProgress)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        val origin = gallery.origin
        val hasHero = origin != null && origin.width > 0f && origin.height > 0f && pager.currentPage == initial
        val startScale = if (hasHero) (origin.width / screenW).coerceIn(0.12f, 1f) else 0.86f
        val startTx = if (hasHero) origin.center.x - screenW / 2f else 0f
        val startTy = if (hasHero) origin.center.y - screenH / 2f else 0f

        val heroScale = lerp(startScale, 1f, openProgress.coerceIn(0f, 1.08f))
        val heroTx = lerp(startTx, 0f, openProgress.coerceIn(0f, 1f))
        val heroTy = lerp(startTy, 0f, openProgress.coerceIn(0f, 1f))

        // Black scrim
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = backdropAlpha)))

        // Swipeable pages with hero transition + vertical drag-to-dismiss when zoomed out.
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val s = heroScale * dragScale
                    scaleX = s
                    scaleY = s
                    translationX = heroTx
                    translationY = heroTy + dragY.value
                    alpha = if (hasHero) (openProgress * 2.2f).coerceIn(0f, 1f) else openProgress.coerceIn(0f, 1f)
                }
                .pointerInput(gallery, pageZoom) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (pageZoom > 1.02f) return@awaitEachGesture
                        val touchSlop = viewConfiguration.touchSlop
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var lockedVertical = false
                        var decided = false
                        var totalX = 0f
                        var totalY = 0f
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } > 1) break
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (lockedVertical) {
                                    val vy = tracker.calculateVelocity().y
                                    if (abs(dragY.value) > dismissDistPx || abs(vy) > 900f) {
                                        onClose()
                                    } else {
                                        scope.launch { dragY.animateTo(0f, spring(0.82f, 460f)) }
                                    }
                                }
                                break
                            }
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val delta = change.position - change.previousPosition
                            totalX += delta.x
                            totalY += delta.y
                            if (!decided && (abs(totalX) > touchSlop || abs(totalY) > touchSlop)) {
                                decided = true
                                lockedVertical = abs(totalY) > abs(totalX) * 1.25f
                            }
                            if (lockedVertical) {
                                scope.launch { dragY.snapTo(dragY.value + delta.y) }
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = pageZoom <= 1.02f && abs(dragY.value) < 6f,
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
        }

        // Top chrome fades cleanly during open/close and drag-to-dismiss.
        Row(
            Modifier.fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .graphicsLayer { alpha = (openProgress * (1f - dragProgress * 2.5f)).coerceIn(0f, 1f) },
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val current = gallery.items[pager.currentPage]
                suspend fun resolveCurrent(): String? {
                    return if (!current.secret) current.address
                    else context.orbit.messenger.media(current.chatId, current.messageId)?.let { "file://$it" }
                }
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                        .clickable(role = Role.Button) {
                            scope.launch { resolveCurrent()?.let { saveMediaToDevice(context, it, "image/jpeg") } }
                        }
                        .semantics { contentDescription = "Save photo" },
                    Alignment.Center,
                ) { Icon(Icons.Save, null, size = 17.dp, color = Color.White) }
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                        .clickable(role = Role.Button) {
                            scope.launch { resolveCurrent()?.let { shareMedia(context, it, "image/jpeg") } }
                        }
                        .semantics { contentDescription = "Share photo" },
                    Alignment.Center,
                ) { Icon(Icons.Share, null, size = 17.dp, color = Color.White) }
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
            // One finger turns the page or drags to dismiss when zoomed out. Two fingers, or one on a zoomed photo, pan/zoom the photo.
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
