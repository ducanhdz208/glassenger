package io.github.ducanhdz208.glassenger.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.github.ducanhdz208.glassenger.core.Emojis
import io.github.ducanhdz208.glassenger.core.Shared
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Size as CoilSize
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Carrier
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.media.Film
import io.github.ducanhdz208.glassenger.ui.media.FilmBar
import io.github.ducanhdz208.glassenger.ui.media.FilmSurface
import io.github.ducanhdz208.glassenger.ui.media.Reel
import io.github.ducanhdz208.glassenger.ui.media.saveMediaToDevice
import io.github.ducanhdz208.glassenger.ui.media.shareMedia
import io.github.ducanhdz208.glassenger.ui.parts.Clock
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.StaysLit
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val CLOSEST = 6f
private const val JUMP = 10_000

/** A photo or a video of a chat. [address] is where its picture can be loaded from, or empty while that is still encrypted. */
@Immutable
data class GalleryItem(val message: Message, val chat: String, val address: String = "") {
    val film: Boolean get() = message.kind == Message.VIDEO
}

/** What the chat of a photo or video can do with it while it is looked at. */
class ViewerDeeds(
    /** The message as the chat has it now, or null if it is further up than what is loaded. */
    val message: (String) -> Message?,
    /** One's own reaction on it, also one that is still on its way. */
    val chosen: (Message) -> String,
    val react: (Message, String) -> Unit,
    val reply: (Message) -> Unit,
    val forward: (Message) -> Unit,
    /** Whether anything can be said in the chat. */
    val open: () -> Boolean,
)

@Immutable
data class Gallery(
    val items: List<GalleryItem>,
    val start: Int = 0,
    /** Where the photo stands on its page now: that moves when the keyboard goes, or when the phone is turned. */
    val origin: (() -> Rect)? = null,
    val originCornerDp: Float = 20f,
    val originKey: String = "",
    val originCropped: Boolean = true,
    /** Only where it was opened from its chat. */
    val deeds: ViewerDeeds? = null,
) {
    /** Whether it has a place to grow out of. Asked once, or every step of that place would draw the pages anew. */
    internal val flies = origin?.invoke()?.let { it.width > 1f && it.height > 1f } == true
}

/** All photos and videos among [messages], beginning with the one that was tapped, whose picture is already open at [address]. */
fun galleryOf(
    chat: String,
    messages: List<Message>,
    tapped: Message,
    address: String,
    origin: (() -> Rect)? = null,
    originCornerDp: Float = 20f,
    originCropped: Boolean = true,
    deeds: ViewerDeeds? = null,
): Gallery {
    val all = messages.filter { it.kind == Message.PHOTO && it.url.isNotEmpty() || it.kind == Message.VIDEO }.ifEmpty { listOf(tapped) }
        .let { list -> if (list.any { it.id == tapped.id }) list else listOf(tapped) }
    return Gallery(
        items = all.map { GalleryItem(it, chat, if (it.id == tapped.id) address else if (it.isSecret) "" else it.url) },
        start = all.indexOfFirst { it.id == tapped.id },
        origin = origin,
        originCornerDp = originCornerDp,
        originKey = tapped.key,
        originCropped = originCropped,
        deeds = deeds,
    )
}

private const val OLDER = 400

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
    // Older ones are added in front when somebody comes to the first one, and then everything has another place.
    var items by remember { mutableStateOf(gallery.items) }
    val first = gallery.items[initial].message.key
    val pager = rememberPagerState(initialPage = initial, pageCount = { items.size })
    val deeds = gallery.deeds
    val visible = motion.visible
    val zoomed = remember { mutableStateOf(false) }
    val app = context.glassenger
    val films = remember { HashMap<String, Film>() }
    fun filmOf(item: GalleryItem) = if (item.film) films.getOrPut(item.message.id) { Film(app) } else null
    val eager = remember { booleanArrayOf(true) } // the video that was tapped is fetched without being asked for again
    var chrome by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var touches by remember { mutableIntStateOf(0) }
    val scrubbing = remember { mutableStateOf(false) }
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
            returning = origin != null && !origin().isEmpty && items[pager.currentPage].message.key == first &&
                !pager.isScrollInProgress && !zoomed.value
            dragReturn?.cancel()
            motion.close(returning)
        }
    }
    BackHandler(onBack = close)
    val photo = rememberLayerBackdrop()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    // It would lie over the photo.
    LaunchedEffect(Unit) {
        keyboard?.hide()
        focus.clearFocus()
    }
    if (visible) Clock(night = true)

    val current = items[pager.currentPage.coerceAtMost(items.lastIndex)]
    val message = deeds?.message?.invoke(current.message.id) ?: current.message
    val film = filmOf(current)
    var choosing by remember(current.message.id) { mutableStateOf(false) } // a reaction
    var whole by remember(current.message.id) { mutableStateOf(false) } // all of the words
    if (deeds != null && current.chat.isNotEmpty()) {
        val atFirst = pager.settledPage == 0
        LaunchedEffect(atFirst) {
            if (!atFirst) return@LaunchedEffect
            val here = items.mapTo(HashSet()) { it.message.id }
            val oldest = items.first().message.ts
            val older = app.messenger.shared(current.chat, Shared.MEDIA, OLDER)
                .filter { it.id !in here && it.ts <= oldest && (it.kind == Message.PHOTO && it.url.isNotEmpty() || it.kind == Message.VIDEO) }
                .sortedBy { it.ts }
            if (older.isEmpty()) return@LaunchedEffect
            // Not under a finger that is just leafing.
            snapshotFlow { pager.isScrollInProgress }.first { !it }
            items = older.map { GalleryItem(it, current.chat, if (it.isSecret) "" else it.url) } + items
            // At once, or for one picture another one would be taken for the one that is looked at, and its video would stop.
            pager.requestScrollToPage(pager.currentPage + older.size)
        }
    }
    val playing = film?.phase == Reel.Playing
    StaysLit { playing }
    DisposableEffect(Unit) { onDispose { films.values.forEach { it.close() } } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { films.values.forEach { it.pause() } }
    LaunchedEffect(visible, film) { films.values.forEach { if (!visible || it !== film) it.pause() } }
    // Whoever stops a video, or has seen all of it, wants to do something.
    LaunchedEffect(film, playing) { if (film != null && !playing) chrome = true }
    val patience = LocalAccessibilityManager.current
    LaunchedEffect(film, playing, chrome, busy, touches, choosing, whole) {
        if (!playing || !chrome || busy || choosing || whole) return@LaunchedEffect
        delay(patience?.calculateRecommendedTimeoutMillis(3_400L, containsIcons = true, containsText = true, containsControls = true) ?: 3_400L)
        chrome = false
    }
    val fetch: (GalleryItem, Film) -> Unit = { item, one ->
        one.phase = Reel.Fetching
        scope.launch {
            val id = item.message.id
            app.messenger.progress.first { id !in it } // somebody asked for it before
            val found = app.messenger.file(item.chat, id)
            if (one.phase != Reel.Fetching) return@launch // it was left
            val path = found.path
            if (path != null) one.open(path, play = motion.visible && items[pager.currentPage] == item) else {
                one.phase = Reel.Offered
                if (found.problem.isNotEmpty() && found.problem != Carrier.STOPPED) Toast.makeText(app, found.problem, Toast.LENGTH_SHORT).show()
            }
        }
    }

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
                key = { items[it].message.key },
            ) { page ->
                val item = items[page]
                val flyingPhoto = item.message.key == first && origin != null && (visible || returning)
                val reel = filmOf(item)
                if (reel != null) {
                    val settled = visible && page == pager.settledPage && !scrubbing.value
                    LaunchedEffect(settled) {
                        if (!settled || reel.phase != Reel.Empty) return@LaunchedEffect
                        val kept = app.messenger.kept(item.chat, item.message.id)
                        if (kept != null) reel.open(kept, play = true)
                        else if (eager[0] && item.message.key == first) fetch(item, reel)
                        else reel.phase = Reel.Offered
                        eager[0] = false
                    }
                    DisposableEffect(reel) { onDispose { reel.close() } }
                }
                ZoomablePage(
                    item = item,
                    film = reel,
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
                    onTap = { chrome = !chrome },
                )
            }
        }

        val seen = animateFloatAsState(if (chrome) 1f else 0f, spring(1f, 520f), label = "chrome")
        val there by remember { derivedStateOf { chrome || seen.value > 0.01f } }
        // Goes with the photo when that is drawn away, and slides out over its own edge when it is sent away.
        fun Modifier.edge(way: Float) = graphicsLayer {
            alpha = (motion.progress.value * seen.value * (1f - (abs(dragY.value) / fadeRangePx).coerceIn(0f, 1f) * 2.5f)).coerceIn(0f, 1f)
            translationY = way.dp.toPx() * (1f - seen.value * motion.progress.value)
        }

        if (film != null) FilmSign(
            film, photo, current.message.id,
            Modifier.align(Alignment.Center).graphicsLayer {
                alpha = (motion.progress.value * (1f - abs(dragY.value) / fadeRangePx * 2.5f) * (1f - abs(pager.currentPageOffsetFraction) * 2.5f)).coerceIn(0f, 1f)
            },
            onStop = { app.messenger.cancel(current.chat, current.message.id) },
        ) { fetch(current, film) }

        if (there) {
            // As far from the one side as from the other, also where the camera takes a piece of only one: the middle has to be the middle.
            suspend fun loaded(): String? {
                if (current.chat.isEmpty()) return current.address // of this phone, and in no chat yet
                val found = app.messenger.file(current.chat, message.id)
                if (found.path != null) return "file://${found.path}"
                val small = if (current.film) null else current.address.ifEmpty { app.messenger.media(current.chat, message.id)?.let { "file://$it" } }
                return small?.ifEmpty { null } ?: null.also { Toast.makeText(app, "Could not load it. Try again.", Toast.LENGTH_SHORT).show() }
            }
            val mime = message.mime.ifBlank { if (current.film) "video/mp4" else "image/jpeg" }
            val name = if (current.film) message.name else ""
            val what = if (current.film) "video" else "photo"
            val side = 16.dp + WindowInsets.safeDrawing.asPaddingValues().run { maxOf(calculateLeftPadding(LayoutDirection.Ltr), calculateRightPadding(LayoutDirection.Ltr)) }
            Box(
                Modifier.fillMaxWidth().edge(-18f)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.42f), Color.Transparent)))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .padding(start = side, end = side, top = 8.dp, bottom = 22.dp),
            ) {
                Chrome(close, photo, "Close", chrome) { Icon(Icons.Cross, null, size = SIGN, color = Color.White) }
                // Saving goes on when the viewer is closed. What is to be shared is of no use any more then.
                Chrome(
                    { touches++; app.scope.launch(Dispatchers.Main) { loaded()?.let { saveMediaToDevice(app, it, mime, name, chosen = current.chat.isEmpty()) } } },
                    photo, "Save $what", chrome, Modifier.align(Alignment.TopEnd),
                ) { Icon(Icons.Save, null, size = SIGN, color = Color.White) }
                // In the middle of the screen, whatever stands beside it.
                Title(current.message, pager.currentPage, items.size, photo, Modifier.align(Alignment.Center).padding(horizontal = 58.dp))
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().edge(26f)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f))))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(start = side, end = side, top = 28.dp, bottom = 10.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
            ) {
                val words = message.text.takeIf { (message.kind == Message.PHOTO || message.kind == Message.VIDEO) && it.isNotBlank() && it != message.name }
                if (words != null) Text(
                    words,
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().animateContentSize(spring(0.9f, 500f))
                        .clickable(null, null, chrome, onClickLabel = if (whole) "Show less" else "Show all") { whole = !whole }
                        .heightIn(max = if (whole) 240.dp else Dp.Unspecified).verticalScroll(rememberScrollState(), whole),
                    Type.subhead, Color.White, TextAlign.Center, maxLines = if (whole) Int.MAX_VALUE else 3,
                )
                if (film != null && (film.ready || film.phase == Reel.Opening)) FilmBar(film, photo, CHROME, chrome) {
                    busy = it
                    touches++
                }
                val share: @Composable () -> Unit = {
                    Chrome({ touches++; scope.launch { loaded()?.let { shareMedia(context, it, mime, name, chosen = current.chat.isEmpty()) } } }, photo, "Share $what", chrome) { Icon(Icons.ShareOut, null, size = SIGN, color = Color.White) }
                }
                if (deeds == null || current.chat.isEmpty()) {
                    if (items.size > 1) Strip(items, pager, scrubbing, chrome, Modifier.widthIn(max = 560.dp).fillMaxWidth()) { touches++ }
                    share()
                } else {
                    var kept by remember(message.id) { mutableStateOf<String?>(null) } // of one that the chat has not loaded
                    val mine = if (deeds.message(message.id) == null) kept ?: deeds.chosen(message) else deeds.chosen(message)
                    val may = message.state == Message.SENT && message.kind != Message.UNSENT
                    if (items.size > 1) Strip(items, pager, scrubbing, chrome, Modifier.widthIn(max = 560.dp).fillMaxWidth()) { touches++ }
                    AnimatedVisibility(choosing, enter = fadeIn(tween(130)) + scaleIn(spring(0.7f, 600f), 0.8f) + expandVertically(spring(0.86f, 520f)), exit = fadeOut(tween(120)) + scaleOut(tween(140), 0.85f) + shrinkVertically(spring(1f, 700f))) {
                        QuickReactions(mine) { emoji ->
                            choosing = false
                            kept = emoji
                            deeds.react(message, emoji)
                        }
                    }
                    Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        if (may && deeds.open()) Chrome({ close(); deeds.reply(message) }, photo, "Reply", chrome) { Icon(Icons.Reply, null, size = SIGN, color = Color.White) }
                        if (may && deeds.open()) Chrome({ touches++; choosing = !choosing }, photo, "React", chrome) {
                            if (mine.isEmpty()) Icon(Icons.Smile, null, size = SIGN, color = Color.White) else {
                                // As large as the signs beside it whatever size letters have, and with the room it asks for, or it would end as three dots.
                                val (high, line) = with(LocalDensity.current) { 21.dp.toSp() to 25.dp.toSp() }
                                Text(colorEmoji(mine), Modifier.wrapContentSize(unbounded = true), Type.body.copy(fontSize = high, lineHeight = line), maxLines = 1)
                            }
                        }
                        if (may) Chrome({ close(); deeds.forward(message) }, photo, "Forward", chrome) { Icon(Icons.Share, null, size = SIGN, color = Color.White) }
                        share()
                    }
                }
            }
        }
    }
}

/** The six that are offered first, on the dark of the viewer. */
@Composable
private fun QuickReactions(mine: String, onPick: (String) -> Unit) {
    val settings by LocalContext.current.glassenger.settings.state.collectAsStateWithLifecycle()
    val quick = remember(settings.skinTone, settings.quick) { Emojis.reactions(settings.quick, settings.skinTone) }
    Row(Modifier.clip(CircleShape).background(CHROME).padding(horizontal = 4.dp)) {
        for (emoji in quick) {
            val on = sameEmoji(emoji, mine)
            Box(
                Modifier.size(46.dp, 52.dp).clickable(null, null, role = Role.Button) { onPick(if (on) "" else emoji) }.semantics { contentDescription = if (on) "Remove $emoji" else "React $emoji" },
                Alignment.Center,
            ) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(if (on) Color.White.copy(alpha = 0.24f) else Color.Transparent), Alignment.Center) {
                    Text(colorEmoji(emoji), style = Type.body.copy(fontSize = 26.sp, lineHeight = 32.sp))
                }
            }
        }
    }
}

/** The same in every look, since it lies on a photo or on black: light enough to stand out from black, dark enough for white signs on a white photo. */
private val CHROME = Color(0xCC55555C)

/** What stands in the round buttons. */
private val SIGN = 25.dp

@Composable
private fun Chrome(onClick: () -> Unit, photo: Backdrop, label: String, enabled: Boolean, modifier: Modifier = Modifier, icon: @Composable () -> Unit) =
    LiquidButton(onClick, photo, modifier.semantics { contentDescription = label }, enabled, height = 48.dp, padding = 11.dp, surfaceColor = CHROME) { Box(Modifier.size(26.dp), Alignment.Center) { icon() } }

/** Who sent it and when, and which one of how many it is. */
@Composable
private fun Title(message: Message, page: Int, count: Int, photo: Backdrop, modifier: Modifier) {
    val zone = remember { ZoneId.systemDefault() }
    val name = if (message.mine) "You" else message.sender
    val time = if (message.ts <= 0) "" else "${Talk.dayName(Instant.ofEpochMilli(message.ts).atZone(zone).toLocalDate(), LocalDate.now(zone))} ${Talk.clock(message.ts, zone)}"
    val below = listOf(time, if (count > 1) "${page + 1} of $count" else "").filter { it.isNotEmpty() }.joinToString(" · ")
    if (name.isEmpty() && below.isEmpty()) return
    GlassBar(photo, modifier.heightIn(min = 46.dp), tint = CHROME) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (name.isNotEmpty()) Text(name, style = Type.subheadStrong, color = Color.White, maxLines = 1)
            if (below.isNotEmpty()) Text(below, style = Type.caption.copy(fontFeatureSettings = "tnum"), color = Color.White.copy(alpha = 0.72f), maxLines = 1)
        }
    }
}

/** Stands in the middle of a video that is not here yet: fetches it, and shows how much of it has come. */
@Composable
private fun FilmSign(film: Film, photo: Backdrop, id: String, modifier: Modifier, onStop: () -> Unit, onFetch: () -> Unit) {
    val phase = film.phase
    if (phase != Reel.Offered && phase != Reel.Fetching && phase != Reel.Failed) return
    val fetching = phase == Reel.Fetching
    Column(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            LiquidButton(
                if (fetching) onStop else onFetch, photo,
                Modifier.semantics { contentDescription = if (fetching) "Stop loading" else if (phase == Reel.Failed) "Try again" else "Play video" },
                height = 72.dp, padding = 23.dp, surfaceColor = CHROME,
            ) { Icon(if (fetching) Icons.Cross else if (phase == Reel.Failed) Icons.Replay else Icons.Play, null, size = 26.dp, color = Color.White) }
            if (fetching) {
                val progress by LocalContext.current.glassenger.messenger.progress.collectAsStateWithLifecycle()
                val part = animateFloatAsState((progress[id] ?: 0).coerceIn(6, 100) / 100f, spring(1f, 200f), label = "loaded")
                val turn = rememberInfiniteTransition(label = "turn").animateFloat(0f, 360f, infiniteRepeatable(tween(1_600, easing = LinearEasing)), label = "turn")
                Spacer(Modifier.size(64.dp).drawBehind {
                    drawArc(Color.White, turn.value - 90f, 360f * part.value, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                })
            }
        }
        if (phase == Reel.Failed) Text("Can't play this video", style = Type.subhead, color = Color.White)
    }
}

private val SLOT = 40.dp

/** Small pictures of all of them. The one that is shown stands in the middle, and whoever draws the strip leafs through them. */
@Composable
private fun Strip(items: List<GalleryItem>, pager: PagerState, scrubbing: MutableState<Boolean>, enabled: Boolean, modifier: Modifier, onTouch: () -> Unit) {
    val all by rememberUpdatedState(items) // older ones may come in while it stands
    val list = rememberLazyListState(pager.currentPage)
    val scope = rememberCoroutineScope()
    val slot = with(LocalDensity.current) { SLOT.toPx() }
    val held by list.interactionSource.collectIsDraggedAsState()
    val touched by rememberUpdatedState(onTouch)
    LaunchedEffect(held) {
        if (held) scrubbing.value = true else if (scrubbing.value) {
            snapshotFlow { list.isScrollInProgress }.first { !it }
            scrubbing.value = false
        }
    }
    LaunchedEffect(scrubbing.value) {
        if (scrubbing.value) snapshotFlow { list.firstVisibleItemIndex + if (list.firstVisibleItemScrollOffset > slot / 2) 1 else 0 }.collect {
            touched()
            pager.scrollToPage(it.coerceIn(all.indices))
        } else {
            list.animateScrollToItem(pager.currentPage)
            snapshotFlow { pager.currentPage to pager.currentPageOffsetFraction }.collect { (page, part) -> list.scrollToItem(page, (part * slot).roundToInt()) }
        }
    }
    BoxWithConstraints(
        modifier.height(56.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.88f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        },
    ) {
        LazyRow(Modifier.fillMaxSize(), list, PaddingValues(horizontal = ((maxWidth - SLOT) / 2).coerceAtLeast(0.dp)), verticalAlignment = Alignment.CenterVertically, userScrollEnabled = enabled) {
            items(items.size, { items[it].message.key }) { index ->
                val item = items[index]
                val loaded = rememberAddress(remember(item.chat) { Chat(item.chat) }, item.message)
                val address = item.address.ifEmpty { loaded.value.orEmpty() }
                Box(
                    Modifier.width(SLOT).height(56.dp)
                        .graphicsLayer {
                            val near = 1f - abs(index - pager.currentPage - pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                            scaleX = lerp(0.88f, 1.08f, near)
                            scaleY = scaleX
                            alpha = lerp(0.5f, 1f, near)
                        }
                        .clickable(null, null, enabled, role = Role.Image) {
                            touched()
                            scope.launch { if (abs(index - pager.currentPage) > 3) pager.scrollToPage(index) else pager.animateScrollToPage(index) }
                        }
                        .semantics { contentDescription = "${item.message.kind} ${index + 1} of ${items.size}" },
                    Alignment.Center,
                ) {
                    Box(Modifier.size(36.dp, 48.dp).clip(RoundedRectangle(9.dp)).background(Color.White.copy(alpha = 0.14f)), Alignment.Center) {
                        if (address.isNotEmpty()) AsyncImage(rememberPicture(address), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        if (item.film) Icon(Icons.Play, null, size = 13.dp, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomablePage(
    item: GalleryItem,
    film: Film?,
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
    var resolved by remember(item) { mutableStateOf(item.address.takeUnless { it.isEmpty() && item.message.isSecret }) }
    var fullRes by remember(item) { mutableStateOf<String?>(null) }
    var still by remember(item) {
        mutableStateOf(item.message.run { if (width > 0 && height > 0) width.toFloat() / height else 0f })
    }
    fun ratio() = film?.ratio?.takeIf { it > 0f } ?: still
    val tap by rememberUpdatedState(onTap)
    var jumped by remember(item) { mutableIntStateOf(0) } // -1 back, 1 on, 0 no jump to tell of
    var jumps by remember(item) { mutableIntStateOf(0) }
    LaunchedEffect(jumps) {
        delay(600)
        jumped = 0
    }

    LaunchedEffect(item) {
        if (resolved == null) {
            resolved = context.glassenger.messenger.media(item.chat, item.message.id)?.let { "file://$it" }.orEmpty()
        } else if (!item.film && item.chat.isNotEmpty() && !item.address.startsWith("file://")) {
            val fetched = context.glassenger.messenger.file(item.chat, item.message.id).path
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
    val empty = url.isNullOrEmpty() && film == null
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { if (transform.scale > 1f) transform = keepPhotoInView(transform.scale, transform.shift, it.toSize(), fittedPhoto(it.toSize(), ratio())) } // the phone was turned
            .semantics { onClick("Show or hide the controls") { tap(); true } }
            .pointerInput(item, interactive, active, empty) {
                if (!interactive || !active) return@pointerInput
                detectTapGestures(
                    onTap = { tap() },
                    onDoubleTap = { at ->
                        // At the sides of a video it goes ten seconds back or on, in the middle it comes closer.
                        val way = if (at.x < size.width * 0.35f) -1 else if (at.x > size.width * 0.65f) 1 else 0
                        if (film != null && film.ready && way != 0 && transform.scale <= 1f) {
                            film.readPosition()
                            film.seek(film.position + way * JUMP)
                            jumped = way
                            jumps++
                            return@detectTapGestures
                        }
                        if (empty) return@detectTapGestures
                        zoomAnimation?.cancel()
                        val start = transform
                        val target = if (start.scale < 1.5f) 2.8f else 1f
                        val viewport = size.toSize()
                        val fit = fittedPhoto(viewport, ratio())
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
            .pointerInput(item, interactive, active, empty) {
                if (!interactive || !active || empty) return@pointerInput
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
                        transform = keepPhotoInView(s, shift, viewport, fittedPhoto(viewport, ratio()))
                        onZoomChanged(s > 1f)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            },
        Alignment.Center,
    ) {
        when {
            film == null && url == null -> Text("Opening…", style = Type.subhead, color = Color.White.copy(alpha = 0.7f))
            film == null && url.isNullOrEmpty() -> Text("Can't open this photo right now", style = Type.subhead, color = Color.White.copy(alpha = 0.7f))
            else -> Box(
                Modifier.fillMaxSize().drawWithCache {
                    val viewport = size
                    val corners = Path()
                    val cornerPx = originCornerDp.dp.toPx()
                    onDrawWithContent {
                        val p = flightProgress().coerceIn(0f, 1f)
                        val fit = fittedPhoto(viewport, ratio())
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
                Alignment.Center,
            ) {
                if (film != null) {
                    val shape = ratio()
                    FilmSurface(film, if (shape > 0f) Modifier.aspectRatio(shape) else Modifier.fillMaxSize())
                }
                if (!url.isNullOrEmpty()) AsyncImage(
                    remember(url) {
                        ImageRequest.Builder(context).data(url).size(CoilSize.ORIGINAL).precision(Precision.EXACT)
                            .placeholderMemoryCacheKey(url.substringBefore('?'))
                            .memoryCacheKey("whole ${url.substringBefore('?')}").build()
                    },
                    item.message.kind,
                    // The still of a video goes with its first picture, and comes back on the way to its bubble, which shows it too.
                    if (film == null) Modifier.fillMaxSize() else Modifier.fillMaxSize().graphicsLayer {
                        alpha = if (!film.drawn) 1f else if (returning) 1f - flightProgress().coerceIn(0f, 1f) else 0f
                    },
                    contentScale = ContentScale.Fit,
                    onSuccess = { state ->
                        val dimensions = state.painter.intrinsicSize
                        if (dimensions.width > 0f && dimensions.height > 0f) still = dimensions.width / dimensions.height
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
        if (film != null) {
            val way = remember { mutableIntStateOf(1) }.apply { if (jumped != 0) intValue = jumped }.intValue // while it goes
            AnimatedVisibility(jumped != 0, Modifier.align(if (way < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 36.dp), enter = fadeIn(tween(100)) + scaleIn(spring(0.6f, 700f), 0.7f), exit = fadeOut(tween(220))) {
                Box(Modifier.clip(CircleShape).background(CHROME).padding(horizontal = 18.dp, vertical = 12.dp)) { Text(if (way < 0) "− 10 s" else "+ 10 s", style = Type.subheadStrong, color = Color.White, maxLines = 1) }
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
