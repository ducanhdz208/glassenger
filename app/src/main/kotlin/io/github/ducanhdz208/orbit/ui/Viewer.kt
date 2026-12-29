package io.github.ducanhdz208.orbit.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Size
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.media.saveMediaToDevice
import io.github.ducanhdz208.orbit.ui.media.shareMedia
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val origin: Rect? = null,
    val originCornerDp: Float = 20f,
    val originKey: String = "",
)

/** All [photos] of a chat, beginning with the one that was tapped, which is already open at [address]. */
fun galleryOf(
    chat: String,
    photos: List<Message>,
    tapped: Message,
    address: String,
    origin: Rect? = null,
    originCornerDp: Float = 20f,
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
    )
}

/** Root-level full-screen photo gallery overlay: zero-recomposition rect-to-rect hero flight from [Gallery.origin], full-res viewing, pinch/double-tap zoom, vertical drag-to-dismiss. */
@Composable
fun PhotoGalleryViewer(
    gallery: Gallery?,
    onHiddenKeyChanged: (String?) -> Unit = {},
    onClose: () -> Unit,
) {
    val kept = remember { mutableStateOf<Gallery?>(null) }.apply { if (gallery != null && gallery.items.isNotEmpty()) value = gallery }.value
    val visible = gallery != null && gallery.items.isNotEmpty()
    val progress = remember { Animatable(0f, 0.001f) }

    LaunchedEffect(visible, kept) {
        if (visible) {
            progress.animateTo(1f, spring(0.84f, 380f, 0.001f))
        } else if (progress.value > 0f) {
            progress.animateTo(0f, spring(0.9f, 440f, 0.001f))
        }
    }
    val active by remember(visible, kept) { derivedStateOf { kept != null && (visible || progress.value > 0.004f) } }
    LaunchedEffect(active, kept?.originKey) {
        onHiddenKeyChanged(if (active) kept?.originKey?.ifEmpty { null } else null)
    }
    if (!active || kept == null) return
    WholeGallery(kept, visible, { progress.value }, onClose)
}

@Composable
private fun WholeGallery(gallery: Gallery, visible: Boolean, openProgress: () -> Float, onClose: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val initial = gallery.start.coerceIn(0, (gallery.items.size - 1).coerceAtLeast(0))
    val pager = rememberPagerState(initialPage = initial, pageCount = { gallery.items.size })
    var pageZoom by remember(gallery) { mutableFloatStateOf(1f) }
    val dragY = remember(gallery) { Animatable(0f) }
    var measuredRatio by remember(gallery) { mutableFloatStateOf(0f) }
    var dismissStartDragY by remember(gallery) { mutableFloatStateOf(0f) }
    var dismissStartScale by remember(gallery) { mutableFloatStateOf(1f) }
    val dismissDistPx = with(density) { 110.dp.toPx() }
    val fadeRangePx = with(density) { 260.dp.toPx() }

    LaunchedEffect(pager.currentPage) { pageZoom = 1f }

    // Capture the exact dragged position when close begins so the hero flies back in one continuous arc.
    LaunchedEffect(visible) {
        if (!visible) {
            val curDrag = dragY.value
            dismissStartDragY = curDrag
            dismissStartScale = lerp(1f, 0.82f, (abs(curDrag) / fadeRangePx).coerceIn(0f, 1f))
        } else {
            dismissStartDragY = 0f
            dismissStartScale = 1f
            dragY.snapTo(0f)
        }
    }
    BackHandler(visible, onClose)

    val origin = gallery.origin
    val initialItem = gallery.items[initial]
    val hasHero = origin != null && origin.width > 1f && origin.height > 1f && pager.currentPage == initial && pageZoom <= 1.02f
    val flying by remember(hasHero, visible) { derivedStateOf { hasHero && (!visible || openProgress() < 0.995f) } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }

        // Black scrim driven purely in graphicsLayer.
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val p = openProgress()
                    val dragP = if (visible) (abs(dragY.value) / fadeRangePx).coerceIn(0f, 1f) else (abs(dismissStartDragY) / fadeRangePx).coerceIn(0f, 1f) * p
                    alpha = (p * (1f - dragP * 0.72f)).coerceIn(0f, 1f)
                }
                .background(Color.Black),
        )

        // Interactive swipeable/zoomable pager (visible once hero lands, hidden cleanly while hero is in flight).
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    if (flying) {
                        alpha = 0f
                    } else {
                        val p = openProgress()
                        val dragP = (abs(dragY.value) / fadeRangePx).coerceIn(0f, 1f)
                        val dragScale = lerp(1f, 0.82f, dragP)
                        val s = if (hasHero) dragScale else lerp(0.86f, 1f, p) * dragScale
                        scaleX = s
                        scaleY = s
                        translationY = dragY.value
                        alpha = p.coerceIn(0f, 1f)
                    }
                }
                .pointerInput(gallery, pageZoom, visible) {
                    if (!visible) return@pointerInput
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
                userScrollEnabled = visible && pageZoom <= 1.02f && abs(dragY.value) < 6f,
                beyondViewportPageCount = 1,
            ) { page ->
                val item = gallery.items[page]
                ZoomablePhotoPage(
                    item = item,
                    active = page == pager.currentPage,
                    onRatioMeasured = { r -> if (page == initial && r > 0f) measuredRatio = r },
                    onZoomChanged = { if (page == pager.currentPage) pageZoom = it },
                    onTap = onClose,
                )
            }
        }

        // Dedicated rect-to-rect hero layer driven inside layout/graphicsLayer (zero recomposition per frame).
        if (flying && origin != null) {
            val itemRatio = when {
                measuredRatio > 0f -> measuredRatio
                initialItem.width > 0 && initialItem.height > 0 -> initialItem.width / initialItem.height.toFloat()
                else -> origin.width / origin.height
            }.coerceIn(0.25f, 4f)
            val screenRatio = (screenW / screenH).coerceAtLeast(0.1f)
            val fittedW = if (itemRatio >= screenRatio) screenW else screenH * itemRatio
            val fittedH = if (itemRatio >= screenRatio) screenW / itemRatio else screenH

            val endScale = if (visible) 1f else dismissStartScale
            val endW = fittedW * endScale
            val endH = fittedH * endScale
            val endLeft = (screenW - endW) / 2f
            val endTop = (screenH - endH) / 2f + if (visible) 0f else dismissStartDragY

            Box(
                Modifier
                    .layout { measurable, constraints ->
                        val t = openProgress().coerceIn(0f, 1.04f)
                        val curW = lerp(origin.width, endW, t).roundToInt().coerceAtLeast(1)
                        val curH = lerp(origin.height, endH, t).roundToInt().coerceAtLeast(1)
                        val curLeft = lerp(origin.left, endLeft, t).roundToInt()
                        val curTop = lerp(origin.top, endTop, t).roundToInt()
                        val placeable = measurable.measure(Constraints.fixed(curW, curH))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.placeWithLayer(curLeft, curTop) {
                                clip = true
                                shape = RoundedCornerShape(lerp(gallery.originCornerDp, 0f, openProgress().coerceIn(0f, 1f)).dp)
                            }
                        }
                    },
            ) {
                AsyncImage(
                    rememberPicture(initialItem.address),
                    null,
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }

        // Top chrome fades cleanly in graphicsLayer during open/close and drag-to-dismiss.
        Row(
            Modifier.fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .graphicsLayer {
                    val p = openProgress()
                    val dragP = if (visible) (abs(dragY.value) / fadeRangePx).coerceIn(0f, 1f) else (abs(dismissStartDragY) / fadeRangePx).coerceIn(0f, 1f) * p
                    alpha = (p * (1f - dragP * 2.5f)).coerceIn(0f, 1f)
                },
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
                suspend fun resolveBest(): String? {
                    if (current.chatId.isNotEmpty() && current.messageId.isNotEmpty()) {
                        val full = context.orbit.messenger.file(current.chatId, current.messageId).path
                        if (full != null) return "file://$full"
                    }
                    return if (!current.secret) current.address
                    else context.orbit.messenger.media(current.chatId, current.messageId)?.let { "file://$it" }
                }
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                        .clickable(role = Role.Button) {
                            scope.launch { resolveBest()?.let { saveMediaToDevice(context, it, "image/jpeg") } }
                        }
                        .semantics { contentDescription = "Save photo" },
                    Alignment.Center,
                ) { Icon(Icons.Save, null, size = 17.dp, color = Color.White) }
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))
                        .clickable(role = Role.Button) {
                            scope.launch { resolveBest()?.let { shareMedia(context, it, "image/jpeg") } }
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
    onRatioMeasured: (Float) -> Unit,
    onZoomChanged: (Float) -> Unit,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zoom = remember(item) { Animatable(1f) }
    var shift by remember(item) { mutableStateOf(Offset.Zero) }
    var resolved by remember(item) { mutableStateOf(if (item.secret) null else item.address) }
    var fullRes by remember(item) { mutableStateOf<String?>(null) }

    LaunchedEffect(item) {
        if (item.secret && resolved == null) {
            resolved = context.orbit.messenger.media(item.chatId, item.messageId)?.let { "file://$it" }.orEmpty()
        } else if (!item.secret && item.chatId.isNotEmpty() && item.messageId.isNotEmpty() && !item.address.startsWith("file://")) {
            // Upgrade open-chat photos silently to their highest-resolution file (PlayableUrl / PreviewUrlLarge).
            val fetched = context.orbit.messenger.file(item.chatId, item.messageId).path
            if (fetched != null) fullRes = "file://$fetched"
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
        val layerMod = Modifier.fillMaxSize().graphicsLayer {
            scaleX = zoom.value
            scaleY = zoom.value
            translationX = shift.x
            translationY = shift.y
        }
        when {
            url == null -> Text("Opening…", style = Type.subhead, color = Color.White.copy(alpha = 0.7f))
            url.isEmpty() -> Text("Can't open this photo right now", style = Type.subhead, color = Color.White.copy(alpha = 0.7f))
            else -> {
                // Base image stays visible while full-res loads seamlessly over it (zero blank flash).
                AsyncImage(
                    remember(url) {
                        ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).precision(Precision.EXACT)
                            .memoryCacheKey("whole ${url.substringBefore('?')}").build()
                    },
                    "Photo",
                    layerMod,
                    contentScale = ContentScale.Fit,
                    onSuccess = { state ->
                        val sz = state.painter.intrinsicSize
                        if (sz.width > 0f && sz.height > 0f) onRatioMeasured(sz.width / sz.height)
                    },
                )
                val hd = fullRes
                if (!hd.isNullOrEmpty() && hd != url) {
                    AsyncImage(
                        remember(hd) {
                            ImageRequest.Builder(context).data(hd).size(Size.ORIGINAL).precision(Precision.EXACT)
                                .memoryCacheKey("hd $hd").build()
                        },
                        null,
                        layerMod,
                        contentScale = ContentScale.Fit,
                        onSuccess = { state ->
                            val sz = state.painter.intrinsicSize
                            if (sz.width > 0f && sz.height > 0f) onRatioMeasured(sz.width / sz.height)
                        },
                    )
                }
            }
        }
    }
}
