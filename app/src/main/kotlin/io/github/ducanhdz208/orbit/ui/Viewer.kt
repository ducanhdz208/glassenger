package io.github.ducanhdz208.orbit.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Size as CoilSize
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.media.saveMediaToDevice
import io.github.ducanhdz208.orbit.ui.media.shareMedia
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.Clock
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import io.github.ducanhdz208.orbit.ui.parts.GlassBar
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.Backdrop

private const val CLOSEST = 6f

/** One item in a swipeable photo viewer. Encrypted items resolve on demand via [chatId] + [messageId]. */
@Immutable
data class PhotoItem(
    val address: String,
    val chatId: String = "",
    val messageId: String = "",
    val secret: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
)

@Immutable
data class Gallery(
    val items: List<PhotoItem>,
    val start: Int = 0,
    /** Where the photo stands on its page now: that moves when the keyboard goes, or when the phone is turned. */
    val origin: (() -> Rect)? = null,
    val originCornerDp: Float = 20f,
    val originKey: String = "",
    val originCropped: Boolean = true,
) {
    /** Whether it has a place to grow out of. Asked once, or every step of that place would draw the pages anew. */
    internal val flies = origin?.invoke()?.let { it.width > 1f && it.height > 1f } == true
}

/** All [photos] of a chat, beginning with the one that was tapped, which is already open at [address]. */
fun galleryOf(
    chat: String,
    photos: List<Message>,
    tapped: Message,
    address: String,
    origin: (() -> Rect)? = null,
    originCornerDp: Float = 20f,
    originCropped: Boolean = true,
): Gallery {
    val all = photos.filter { it.kind == Message.PHOTO && it.url.isNotEmpty() }
    val start = all.indexOfFirst { it.id == tapped.id }
    if (start < 0) {
        return Gallery(
            items = listOf(PhotoItem(address, chat, tapped.id, false, tapped.width, tapped.height)),
            start = 0,
            origin = origin,
            originCornerDp = originCornerDp,
            originKey = tapped.key,
            originCropped = originCropped,
        )
    }
    return Gallery(
        items = all.map {
            if (it.id == tapped.id) PhotoItem(address, chat, it.id, false, it.width, it.height)
            else PhotoItem(it.url, chat, it.id, it.isSecret, it.width, it.height)
        },
        start = start,
        origin = origin,
        originCornerDp = originCornerDp,
        originKey = tapped.key,
        originCropped = originCropped,
    )
}

@Stable
internal class GalleryMotion {
    var gallery by mutableStateOf<Gallery?>(null)
        private set
    var visible by mutableStateOf(false)
        private set
    private var returnToSource by mutableStateOf(true)
    val progress = Animatable(0f, 0.001f)

    val hiddenKey: String?
        get() = gallery?.takeIf { it.flies && returnToSource }?.originKey?.ifEmpty { null }

    fun open(gallery: Gallery) {
        if (gallery.items.isEmpty()) return
        this.gallery = gallery
        returnToSource = true
        visible = true
    }

    fun close(flyBack: Boolean) {
        returnToSource = flyBack
        visible = false
    }

    suspend fun animate() {
        if (visible) {
            progress.animateTo(1f, spring(0.95f, 380f, 0.001f))
        } else {
            progress.animateTo(0f, spring(1f, 440f, 0.001f))
            gallery = null
        }
    }
}

@Composable
internal fun PhotoGalleryViewer(motion: GalleryMotion) {
    val gallery = motion.gallery ?: return
    LaunchedEffect(motion.visible, gallery) { motion.animate() }
    key(gallery) { WholeGallery(gallery, motion) }
}

@Composable
private fun WholeGallery(gallery: Gallery, motion: GalleryMotion) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val initial = gallery.start.coerceIn(gallery.items.indices)
    val pager = rememberPagerState(initialPage = initial, pageCount = { gallery.items.size })
    val visible = motion.visible
    val zoomed = remember { mutableStateOf(false) }
    val dragY = remember { mutableStateOf(0f) }
    var dragReturn by remember { mutableStateOf<Job?>(null) }
    var returning by remember { mutableStateOf(false) }
    val dismissDistPx = with(density) { 110.dp.toPx() }
    val dismissSpeedPx = with(density) { 900.dp.toPx() }
    val fadeRangePx = with(density) { 260.dp.toPx() }
    val origin = gallery.origin.takeIf { gallery.flies }
    val interactive by remember { derivedStateOf { motion.visible && motion.progress.value >= 0.995f } }
    val close = {
        if (motion.visible) {
            returning = origin != null && pager.currentPage == initial &&
                !pager.isScrollInProgress && !zoomed.value
            dragReturn?.cancel()
            motion.close(returning)
        }
    }
    BackHandler(onBack = close)
    val photo = rememberLayerBackdrop()
    val app = context.orbit
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    // It would lie over the photo.
    LaunchedEffect(Unit) {
        keyboard?.hide()
        focus.clearFocus()
    }
    if (visible) Clock(night = true)

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val p = motion.progress.value
                    val drag = (abs(dragY.value) / fadeRangePx).coerceIn(0f, 1f)
                    alpha = (p * (1f - drag * 0.72f)).coerceIn(0f, 1f)
                }
                .background(Color.Black),
        )

        Box(
            Modifier.fillMaxSize().layerBackdrop(photo)
                .pointerInput(motion, interactive) {
                    if (!interactive) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (zoomed.value || pager.isScrollInProgress) return@awaitEachGesture
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var dragging = false
                        var distance = Offset.Zero
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } > 1) break
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (dragging && (abs(dragY.value) > dismissDistPx ||
                                            abs(tracker.calculateVelocity().y) > dismissSpeedPx)) close()
                                break
                            }
                            val delta = change.position - change.previousPosition
                            tracker.addPosition(change.uptimeMillis, change.position)
                            if (!dragging) {
                                distance += delta
                                if (abs(distance.x) > viewConfiguration.touchSlop &&
                                    abs(distance.y) <= abs(distance.x) * 1.25f) break
                                if (abs(distance.y) <= viewConfiguration.touchSlop) continue
                                dragReturn?.cancel()
                                dragging = true
                            }
                            dragY.value += delta.y
                            change.consume()
                        }
                        if (dragging && motion.visible) {
                            dragReturn = scope.launch {
                                Animatable(dragY.value).animateTo(0f, spring(0.88f, 460f)) { dragY.value = value }
                            }
                        }
                    }
                },
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val p = motion.progress.value
                    val flying = origin != null && (returning || visible && p < 1f)
                    if (flying) {
                        scaleX = 1f
                        scaleY = 1f
                        translationY = 0f
                        alpha = 1f
                    } else {
                        val dragScale = photoDragScale(dragY.value, fadeRangePx)
                        val s = lerp(0.94f, 1f, p) * dragScale
                        scaleX = s
                        scaleY = s
                        translationY = dragY.value
                        alpha = p.coerceIn(0f, 1f)
                    }
                },
                userScrollEnabled = interactive && !zoomed.value && abs(dragY.value) < 6f,
            ) { page ->
                val flyingPhoto = page == initial && origin != null && (visible || returning)
                ZoomablePhotoPage(
                    item = gallery.items[page],
                    active = page == pager.currentPage,
                    interactive = interactive,
                    origin = origin.takeIf { flyingPhoto },
                    returning = returning,
                    originCornerDp = gallery.originCornerDp,
                    originCropped = gallery.originCropped,
                    flightProgress = { motion.progress.value },
                    flightDrag = { dragY.value },
                    fadeRangePx = fadeRangePx,
                    onZoomChanged = { if (page == pager.currentPage) zoomed.value = it },
                    onTap = close,
                )
            }
        }

        // Top chrome fades cleanly in graphicsLayer during open/close and drag-to-dismiss.
        Row(
            Modifier.fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .graphicsLayer {
                    val p = motion.progress.value
                    val dragP = (abs(dragY.value) / fadeRangePx).coerceIn(0f, 1f)
                    alpha = (p * (1f - dragP * 2.5f)).coerceIn(0f, 1f)
                },
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Chrome(close, photo, "Close") { Icon(Icons.Cross, null, size = 17.dp, color = Color.White) }
            if (gallery.items.size > 1) {
                GlassBar(photo, tint = CHROME) {
                    Text("${pager.currentPage + 1} / ${gallery.items.size}", Modifier.padding(horizontal = 14.dp, vertical = 8.dp), Type.footnoteStrong, Color.White)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val current = gallery.items[pager.currentPage]
                suspend fun resolveBest(): String? {
                    if (current.chatId.isNotEmpty() && current.messageId.isNotEmpty()) {
                        val full = app.messenger.file(current.chatId, current.messageId).path
                        if (full != null) return "file://$full"
                    }
                    return (if (!current.secret) current.address else app.messenger.media(current.chatId, current.messageId)?.let { "file://$it" })
                        ?: null.also { Toast.makeText(app, "Could not load it. Try again.", Toast.LENGTH_SHORT).show() }
                }
                // Saving goes on when the photo is closed. What is to be shared is of no use any more then.
                Chrome({ app.scope.launch(Dispatchers.Main) { resolveBest()?.let { saveMediaToDevice(app, it, "image/jpeg") } } }, photo, "Save photo") { Icon(Icons.Save, null, size = 18.dp, color = Color.White) }
                Chrome({ scope.launch { resolveBest()?.let { shareMedia(context, it, "image/jpeg") } } }, photo, "Share photo") { Icon(Icons.Share, null, size = 18.dp, color = Color.White) }
            }
        }
    }
}

/** Dark in every look, since it lies on a photo or on black. */
private val CHROME = Color(0x66141416)

@Composable
private fun Chrome(onClick: () -> Unit, photo: Backdrop, label: String, icon: @Composable () -> Unit) =
    LiquidButton(onClick, photo, Modifier.semantics { contentDescription = label }, height = 44.dp, padding = 13.dp, surfaceColor = CHROME) { icon() }

@Composable
private fun ZoomablePhotoPage(
    item: PhotoItem,
    active: Boolean,
    interactive: Boolean,
    origin: (() -> Rect)?,
    returning: Boolean,
    originCornerDp: Float,
    originCropped: Boolean,
    flightProgress: () -> Float,
    flightDrag: () -> Float,
    fadeRangePx: Float,
    onZoomChanged: (Boolean) -> Unit,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var transform by remember(item) { mutableStateOf(PhotoTransform()) }
    var zoomAnimation by remember(item) { mutableStateOf<Job?>(null) }
    var resolved by remember(item) { mutableStateOf(if (item.secret) null else item.address) }
    var fullRes by remember(item) { mutableStateOf<String?>(null) }
    var ratio by remember(item) {
        mutableStateOf(if (item.width > 0 && item.height > 0) item.width.toFloat() / item.height else 0f)
    }

    LaunchedEffect(item) {
        if (item.secret) {
            resolved = context.orbit.messenger.media(item.chatId, item.messageId)?.let { "file://$it" }.orEmpty()
        } else if (item.chatId.isNotEmpty() && item.messageId.isNotEmpty() && !item.address.startsWith("file://")) {
            val fetched = context.orbit.messenger.file(item.chatId, item.messageId).path
            if (fetched != null) fullRes = "file://$fetched"
        }
    }
    LaunchedEffect(active) {
        if (!active) {
            zoomAnimation?.cancel()
            transform = PhotoTransform()
        } else {
            onZoomChanged(transform.scale > 1f)
        }
    }

    val url = resolved
    Box(
        Modifier.fillMaxSize()
            .pointerInput(item, interactive, active, url) {
                if (!interactive || !active) return@pointerInput
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { at ->
                        if (url.isNullOrEmpty()) return@detectTapGestures
                        zoomAnimation?.cancel()
                        val start = transform
                        val target = if (start.scale < 1.5f) 2.8f else 1f
                        val viewport = size.toSize()
                        val fit = fittedPhoto(viewport, ratio)
                        val displacement = at - viewport.center
                        val photoPoint = (displacement - start.shift) / start.scale
                        val tappedPicture = photoPoint.coerceTo(fit.width / 2f, fit.height / 2f)
                        val anchor = tappedPicture * start.scale + start.shift
                        onZoomChanged(true)
                        zoomAnimation = scope.launch {
                            Animatable(0f).animateTo(1f, spring(0.93f, 420f)) {
                                val s = lerp(start.scale, target, value.coerceIn(0f, 1f))
                                transform = keepPhotoInView(s, anchor - tappedPicture * s, viewport, fit)
                            }
                            onZoomChanged(transform.scale > 1f)
                        }
                    },
                )
            }
            .pointerInput(item, interactive, active, url) {
                if (!interactive || !active || url.isNullOrEmpty()) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val viewport = size.toSize()
                    var panDistance = Offset.Zero
                    var moving = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers == 0) break
                        if (fingers < 2 && transform.scale <= 1f) continue
                        val middle = event.calculateCentroid(useCurrent = false)
                        if (middle == Offset.Unspecified || event.changes.none { it.positionChanged() }) continue
                        val pan = event.calculatePan()
                        if (!moving) {
                            panDistance += pan
                            if (fingers == 1 && panDistance.getDistance() < viewConfiguration.touchSlop) continue
                            moving = true
                        }
                        zoomAnimation?.cancel()
                        val before = transform
                        val s = (before.scale * event.calculateZoom()).coerceIn(1f, CLOSEST)
                        val anchor = middle - viewport.center
                        val shift = anchor - (anchor - before.shift) * (s / before.scale) + pan
                        transform = keepPhotoInView(s, shift, viewport, fittedPhoto(viewport, ratio))
                        onZoomChanged(s > 1f)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            },
        Alignment.Center,
    ) {
        when {
            url == null -> Text("Opening…", style = Type.subhead, color = Color.White.copy(alpha = 0.7f))
            url.isEmpty() -> Text("Can't open this photo right now", style = Type.subhead, color = Color.White.copy(alpha = 0.7f))
            else -> Box(
                Modifier.fillMaxSize().drawWithCache {
                    val viewport = size
                    val corners = Path()
                    val cornerPx = originCornerDp.dp.toPx()
                    onDrawWithContent {
                        val p = flightProgress().coerceIn(0f, 1f)
                        val fit = fittedPhoto(viewport, ratio)
                        val from = origin?.invoke()
                        if (from != null && (returning || p < 1f)) {
                            val drag = flightDrag()
                            val photoScale = photoDragScale(drag, fadeRangePx)
                            val destination = Rect(viewport.center + Offset(0f, drag) -
                                Offset(fit.width, fit.height) * (photoScale / 2f), fit * photoScale)
                            val rect = lerp(from, destination, p)
                            val startScale = if (originCropped) max(from.width / fit.width, from.height / fit.height)
                                else min(from.width / fit.width, from.height / fit.height)
                            val s = lerp(startScale, photoScale, p)
                            val shift = rect.center - viewport.center
                            corners.reset()
                            corners.addRoundRect(RoundRect(rect, CornerRadius(lerp(cornerPx, 0f, p))))
                            clipPath(corners) {
                                translate(shift.x, shift.y) {
                                    scale(s, s, viewport.center) { this@onDrawWithContent.drawContent() }
                                }
                            }
                        } else {
                            val (s, shift) = transform
                            translate(shift.x, shift.y) {
                                scale(s, s, viewport.center) { this@onDrawWithContent.drawContent() }
                            }
                        }
                    }
                },
            ) {
                AsyncImage(
                    remember(url) {
                        ImageRequest.Builder(context).data(url).size(CoilSize.ORIGINAL).precision(Precision.EXACT)
                            .placeholderMemoryCacheKey(url.substringBefore('?'))
                            .memoryCacheKey("whole ${url.substringBefore('?')}").build()
                    },
                    "Photo",
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    onSuccess = { state ->
                        val dimensions = state.painter.intrinsicSize
                        if (dimensions.width > 0f && dimensions.height > 0f) ratio = dimensions.width / dimensions.height
                    },
                )
                val hd = fullRes
                if (!hd.isNullOrEmpty() && hd != url) {
                    AsyncImage(
                        remember(hd) {
                            ImageRequest.Builder(context).data(hd).size(CoilSize.ORIGINAL).precision(Precision.EXACT)
                                .memoryCacheKey("hd $hd").build()
                        },
                        null,
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        }
    }
}

private data class PhotoTransform(val scale: Float = 1f, val shift: Offset = Offset.Zero)

private fun fittedPhoto(viewport: Size, ratio: Float): Size {
    if (ratio <= 0f) return viewport
    val width = min(viewport.width, viewport.height * ratio)
    return Size(width, width / ratio)
}

private fun keepPhotoInView(scale: Float, shift: Offset, viewport: Size, photo: Size): PhotoTransform {
    val x = ((photo.width * scale - viewport.width) / 2f).coerceAtLeast(0f)
    val y = ((photo.height * scale - viewport.height) / 2f).coerceAtLeast(0f)
    return PhotoTransform(scale, shift.coerceTo(x, y))
}

private fun Offset.coerceTo(x: Float, y: Float) = Offset(this.x.coerceIn(-x, x), this.y.coerceIn(-y, y))

private fun photoDragScale(drag: Float, range: Float): Float = lerp(1f, 0.82f, (abs(drag) / range).coerceIn(0f, 1f))
