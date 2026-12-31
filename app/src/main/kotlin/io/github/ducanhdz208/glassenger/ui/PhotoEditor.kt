package io.github.ducanhdz208.glassenger.ui

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector3D
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import io.github.ducanhdz208.glassenger.core.Frame
import io.github.ducanhdz208.glassenger.core.Lens
import io.github.ducanhdz208.glassenger.core.Shape
import io.github.ducanhdz208.glassenger.core.Dot
import io.github.ducanhdz208.glassenger.core.Turn
import io.github.ducanhdz208.glassenger.core.Tilt
import io.github.ducanhdz208.glassenger.core.coverScale
import io.github.ducanhdz208.glassenger.core.dragged
import io.github.ducanhdz208.glassenger.core.handleAt
import io.github.ducanhdz208.glassenger.core.shaped
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.media.Choices
import io.github.ducanhdz208.glassenger.ui.media.VideoCut
import io.github.ducanhdz208.glassenger.ui.media.isVideo
import io.github.ducanhdz208.glassenger.ui.media.mimeOf
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.Clock
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.plainPalette
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import android.graphics.Path as NativePath
import android.graphics.Paint as NativePaint
import android.graphics.RectF as NativeRect

/** The chosen photo that is being edited, and where each of them stands, so that the editor can grow out of there and go back. */
@Stable
class PhotoEditing {
    var photo by mutableStateOf<Uri?>(null)
        private set
    internal val places = HashMap<Uri, Frame>()

    fun open(one: Uri) { photo = one }
    fun close() { photo = null }
}

val LocalPhotoEditing = staticCompositionLocalOf<PhotoEditing?> { null }

private val originals = HashMap<Uri, Uri>()

/** What was chosen from the phone, if this is an edited copy of it: the photos of the phone still show that one as chosen. */
internal fun originalOf(one: Uri): Uri = originals[one] ?: one

/** Over a chosen photo: a tap anywhere opens the editor, and a small pen says so. A video can be cut there, a GIF stays as it is. */
@Composable
internal fun PhotoEditButton(photo: Uri) {
    val editing = LocalPhotoEditing.current ?: return
    val context = LocalContext.current
    if (remember(photo) { mimeOf(context, photo) == "image/gif" }) return
    val video = remember(photo) { isVideo(context, photo) }
    Box(
        Modifier.size(84.dp).onGloballyPositioned {
            val at = it.positionInWindow()
            val size = it.size.toSize()
            editing.places[photo] = Frame(at.x, at.y, at.x + size.width, at.y + size.height)
        }.clickable(null, null, role = Role.Button) { editing.open(photo) }.semantics { contentDescription = if (video) "Cut or mute this video" else "Edit this photo" },
        Alignment.BottomStart,
    ) {
        Box(Modifier.padding(5.dp).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) { Icon(if (video) Icons.Crop else Icons.Pen, null, size = 13.dp, color = Color.White) }
    }
}

/** The editor over the whole screen, while one of [chosen] is being edited. What comes back takes its place. */
@Composable
fun PhotoEditorOver(editing: PhotoEditing, chosen: SnapshotStateList<Uri>, pickEmoji: ((onPicked: (String) -> Unit) -> Unit)? = null) {
    val photo = editing.photo ?: return
    val context = LocalContext.current
    if (remember(photo) { isVideo(context, photo) }) return key(photo) { VideoCut(photo, editing::close) }
    key(photo) {
        val made = remember { arrayOfNulls<Uri>(1) }
        PhotoEditor(
            photo,
            from = { made[0]?.let(editing.places::get) ?: editing.places[photo] },
            onDone = { new ->
                originals[new] = originalOf(photo)
                // What was to be looked at one time stays that.
                if (Choices.once.remove(photo)) Choices.once += new
                made[0] = new
                val at = chosen.indexOf(photo)
                if (at >= 0) chosen[at] = new
            },
            onClose = editing::close,
            pickEmoji = pickEmoji,
        )
    }
}

/**
 * A photo to crop, draw and write on, on black in every theme. [from] is where it stands on the screen, to grow out of it and to go back.
 * [onDone] gets the edited copy, only if anything was changed; [onClose] comes when the editor has gone.
 */
@Composable
fun PhotoEditor(photo: Uri, from: () -> Frame?, onDone: (Uri) -> Unit, onClose: () -> Unit, pickEmoji: ((onPicked: (String) -> Unit) -> Unit)? = null) {
    val context = LocalContext.current
    var opened by remember { mutableStateOf<Opened?>(null) }
    var closing by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(photo) {
        keyboard?.hide()
        focus.clearFocus()
        opened = withContext(Dispatchers.IO) { runCatching { openPhoto(context, photo) }.onFailure { context.glassenger.note("A photo could not be opened for editing: ${it.javaClass.simpleName}") }.getOrNull() }
        if (opened == null) {
            Toast.makeText(context, "This picture can't be edited", Toast.LENGTH_SHORT).show()
            onClose()
        }
    }
    if (!closing) Clock(night = true)
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures {} }) {
        val ready = opened
        if (ready == null) BackHandler { onClose() } else Desk(photo, ready, from, pickEmoji, onDone, { closing = true }, onClose)
    }
}

private enum class Tool { CROP, DRAW, FILTER }

private val COLOURS = listOf(
    "White" to 0xFFFFFFFF, "Black" to 0xFF000000, "Red" to 0xFFFF3B30, "Orange" to 0xFFFF9500, "Yellow" to 0xFFFFD60A,
    "Green" to 0xFF30D158, "Blue" to 0xFF0A84FF, "Purple" to 0xFFBF5AF2, "Pink" to 0xFFFF375F,
).map { (name, colour) -> name to Color(colour).toArgb() }
private val WIDTHS = listOf(4, 8, 14, 24) // dp on the screen, the marker twice as wide
private const val TEXT_DP = 30
private const val EMOJI_DP = 64

/** What is being done with one photo. */
@Stable
private class Studio(val width: Float, val height: Float) {
    private val first = Edit(Turn(), Frame(0f, 0f, width, height), Shape.FREE, false, emptyList())
    var edit by mutableStateOf(first)
        private set
    private var earlier by mutableStateOf(emptyList<Edit>())
    private var later by mutableStateOf(emptyList<Edit>()) // what a step back has left, until something else is done
    var tool by mutableStateOf<Tool?>(null)
    var colour by mutableIntStateOf(COLOURS[2].second)
    var thickness by mutableIntStateOf(1)
    var marker by mutableStateOf(false)
    var mosaic by mutableStateOf(false)

    // A shape that was chosen and cuts nothing off is no change.
    val changed get() = edit.turn != first.turn || edit.marks != first.marks || !same(edit.crop, first.crop) || edit.tilt != 0f || edit.tone != Tone.ORIGINAL
    val previous get() = earlier.lastOrNull()
    val following get() = later.lastOrNull()

    fun push(next: Edit) {
        if (next == edit) return
        earlier = earlier + edit
        later = emptyList()
        edit = next
    }

    fun back() {
        val to = earlier.lastOrNull() ?: return
        later = later + edit
        earlier = earlier.dropLast(1)
        edit = to
    }

    fun forth() {
        val to = later.lastOrNull() ?: return
        earlier = earlier + edit
        later = later.dropLast(1)
        edit = to
    }

    fun cropSeen(of: Edit = edit) = of.turn.seen(of.crop, width, height)
    fun wholeSeen(of: Edit = edit) = Frame(0f, 0f, of.turn.seenWidth(width, height), of.turn.seenHeight(width, height))

    /** A crop given as it is seen, kept on the photo. */
    fun cropped(seen: Frame) = edit.turn.photo(seen, width, height).overlap(Frame(0f, 0f, width, height))

    /** The same crop, but for what the arithmetic lost on the way. */
    fun same(a: Frame, b: Frame) = abs(a.left - b.left) < 0.5f && abs(a.top - b.top) < 0.5f && abs(a.right - b.right) < 0.5f && abs(a.bottom - b.bottom) < 0.5f
}

private val LensVector = TwoWayConverter<Lens, AnimationVector3D>({ AnimationVector3D(it.scale, it.x, it.y) }, { Lens(it.v1, it.v2, it.v3) })
private val FrameVector = TwoWayConverter<Frame, AnimationVector4D>({ AnimationVector4D(it.left, it.top, it.right, it.bottom) }, { Frame(it.v1, it.v2, it.v3, it.v4) })
private val LENS_SPRING = spring(0.9f, 380f, Lens(0.0002f, 0.5f, 0.5f))
private val FRAME_SPRING = spring(0.9f, 380f, Frame(0.5f, 0.5f, 0.5f, 0.5f))

private fun between(a: Frame, b: Frame, share: Float) = Frame(
    a.left + (b.left - a.left) * share, a.top + (b.top - a.top) * share, a.right + (b.right - a.right) * share, a.bottom + (b.bottom - a.bottom) * share,
)

private fun Offset.toDot() = Dot(x, y)

/** The line under the finger before it is a mark. */
private class Live(val trail: Trail, val colour: Int, val width: Float, val marker: Boolean, val mosaic: Boolean)

/** How a frame on the screen shows a picture that is straightened by [degrees]. */
private fun tiltOf(window: Frame, degrees: Float) = Tilt(degrees, coverScale(degrees, window.width, window.height), window.center)

@Composable
private fun BoxScope.Desk(
    photo: Uri,
    opened: Opened,
    from: () -> Frame?,
    pickEmoji: ((onPicked: (String) -> Unit) -> Unit)?,
    onDone: (Uri) -> Unit,
    onLeaving: () -> Unit,
    onClose: () -> Unit,
) = BoxWithConstraints(Modifier.matchParentSize()) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val studio = remember { Studio(opened.width, opened.height) }
    val ink = remember { Ink(context) }
    val look = remember { context.glassenger.settings.state.value.look }
    val accent = remember(look) { plainPalette(look, dark = true) }

    // Where the photo may lie: between the buttons at the top and the tools at the bottom. On a phone that lies on its side there is little
    // height and much width, so there it stands between the buttons and not below them.
    val edges = WindowInsets.navigationBars.union(WindowInsets.displayCutout).union(WindowInsets.statusBars)
    val layout = LocalLayoutDirection.current
    val wide = constraints.maxWidth.toFloat()
    val high = constraints.maxHeight.toFloat()
    val stageOf: (Tool?) -> Frame = { tool ->
        with(density) {
            val lies = wide > high
            val side = (if (lies) 124 else 8).dp.toPx()
            val top = edges.getTop(this) + (if (lies) 8 else 68).dp.toPx()
            val bottom = high - edges.getBottom(this) - (TOOLS + if (tool == null) 8 else if (tool == Tool.CROP && !lies) CROP_OPTIONS else OPTIONS).dp.toPx()
            Frame(edges.getLeft(this, layout) + side, top, wide - edges.getRight(this, layout) - side, max(bottom, top + 100f))
        }
    }
    fun aim(edit: Edit, tool: Tool?): Pair<Lens, Frame> {
        // In the crop there is room around the frame: for its handles, and to drag it further out.
        val stage = stageOf(tool).let { if (tool == Tool.CROP) with(density) { Frame(it.left + 22.dp.toPx(), it.top + 14.dp.toPx(), it.right - 22.dp.toPx(), it.bottom - 14.dp.toPx()) } else it }
        val seen = studio.cropSeen(edit)
        val lens = Lens.fit(seen, stage)
        return lens to lens.screen(seen)
    }

    val target = aim(studio.edit, studio.tool)
    val lens = remember { Animatable(target.first, LensVector) }
    val window = remember { Animatable(target.second, FrameVector) }
    var touching by remember { mutableStateOf(false) }
    var settle by remember { mutableIntStateOf(0) }
    LaunchedEffect(target, settle, touching) {
        if (touching) return@LaunchedEffect
        launch { lens.animateTo(target.first, LENS_SPRING) }
        launch { window.animateTo(target.second, FRAME_SPRING) }
    }
    val spin = remember { Animatable(0f) }
    val grown = remember { Animatable(1f) }
    val mirror = remember { Animatable(1f) }

    // It grows out of the chosen photo, or fades in where that is not known.
    val hero = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { hero.animateTo(1f, spring(0.86f, 380f, 0.001f)) }
    fun leave() {
        if (closing) return
        closing = true
        asking = false
        studio.tool = null
        onLeaving()
        scope.launch {
            hero.animateTo(0f, spring(1f, 500f, 0.004f))
            onClose()
        }
    }

    val cropness = animateFloatAsState(if (studio.tool == Tool.CROP) 1f else 0f, spring(1f, 400f), label = "cropness")
    val cropShows by remember { derivedStateOf { cropness.value > 0f } }
    // While the dial is drawn, and while a handle is: then the photo must not move under the finger.
    var dialled by remember { mutableStateOf<Float?>(null) }
    var frozen by remember { mutableStateOf<Tilt?>(null) }
    fun lay(window: Frame) = frozen ?: tiltOf(window, dialled ?: studio.edit.tilt)
    val grid by animateFloatAsState(if ((touching || dialled != null) && studio.tool == Tool.CROP) 1f else 0f, spring(1f, 500f), label = "grid")
    // Made once, when somebody first wants to hide something.
    fun blocks(tone: Tone) {
        val paint = ink.mosaic ?: mosaicOf(opened.bitmap, NativeRect(0f, 0f, studio.width, studio.height), studio.width, studio.height).also { ink.mosaic = it }
        paint.colorFilter = tone.filter()
    }

    var live by remember { mutableStateOf<Live?>(null) }
    var liveTick by remember { mutableIntStateOf(0) }
    var held by remember { mutableStateOf<Label?>(null) } // under a finger, or on its way back
    var gone by remember { mutableStateOf<Label?>(null) } // on its way into the bin
    var finger by remember { mutableStateOf(Offset.Zero) }
    var overBin by remember { mutableStateOf(false) }
    var carrying by remember { mutableStateOf(false) }
    val vanishing = remember { Animatable(1f) }
    var writing by remember { mutableStateOf<Label?>(null) }
    var picking by remember { mutableStateOf(false) }

    val bin = with(density) { Offset(wide / 2, high - edges.getBottom(this) - 56.dp.toPx()) }

    /** The next or an earlier state, with the movement that belongs to the step. */
    fun change(next: Edit, apply: () -> Unit) {
        val old = studio.edit
        val before = lens.value.scale
        apply()
        if (next.turn == old.turn) return
        val (to, frame) = aim(next, studio.tool)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { lens.snapTo(to) }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { window.snapTo(frame) }
        if (next.turn.mirrored != old.turn.mirrored) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) { mirror.snapTo(-1f); mirror.animateTo(1f, spring(0.9f, 320f)) }
        } else {
            val quarters = (next.turn.quarters - old.turn.quarters + 4) % 4
            scope.launch(start = CoroutineStart.UNDISPATCHED) { spin.snapTo(if (quarters == 3) 90f else if (quarters == 1) -90f else 180f); spin.animateTo(0f, spring(0.86f, 320f)) }
            scope.launch(start = CoroutineStart.UNDISPATCHED) { grown.snapTo(before / to.scale); grown.animateTo(1f, spring(0.9f, 320f, 0.001f)) }
        }
    }
    fun push(next: Edit) = change(next) { studio.push(next) }
    fun undo() {
        val earlier = studio.previous ?: return
        change(earlier) { studio.back() }
    }
    fun redo() {
        val next = studio.following ?: return
        change(next) { studio.forth() }
    }

    fun done() {
        if (saving || closing) return
        if (!studio.changed) return leave()
        saving = true
        val edit = studio.edit
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                try {
                    savePhoto(context, photo, edit, Ink(context))
                } catch (e: Throwable) { // running out of memory, too
                    context.glassenger.note("An edited photo could not be saved: ${e.javaClass.simpleName}")
                    null
                }
            }
            if (file == null) {
                saving = false
                Toast.makeText(context, "The photo could not be saved", Toast.LENGTH_SHORT).show()
            } else {
                onDone(Uri.fromFile(file))
                leave()
            }
        }
    }

    /** A new word or emoji goes to the middle of what is seen, upright and as large on the screen as [dp]. */
    fun fresh(text: String, emoji: Boolean, dp: Int): Label {
        val (to, frame) = aim(studio.edit, null)
        val size = with(density) { dp.dp.toPx() } / to.scale
        val at = studio.edit.turn.photo(to.seen(frame.center), studio.width, studio.height)
        val wrap = if (emoji) 4000 else (frame.width * 0.86f / (size * to.scale) * 100).roundToInt()
        return Label(System.nanoTime(), text, studio.colour, ground = false, emoji, at, size, studio.edit.turn.photoAngle(0f), wrap)
    }
    fun write() {
        studio.tool = null
        picking = false
        writing = fresh("", false, TEXT_DP).copy(colour = COLOURS[0].second)
    }
    fun emoji() {
        studio.tool = null
        val add = { one: String -> studio.push(studio.edit.copy(marks = studio.edit.marks + fresh(one, true, EMOJI_DP))) }
        if (pickEmoji != null) pickEmoji(add) else picking = !picking
    }

    BackHandler(!closing) {
        if (saving) return@BackHandler
        if (picking) picking = false else if (asking) asking = false else if (studio.changed) asking = true else leave()
    }

    // Where the photo lies this frame, on its way or at rest.
    val placed = { ->
        val start = from()
        val share = hero.value
        if (start != null && share != 1f) {
            val frame = between(start, window.value, share)
            Lens.cover(studio.cropSeen(), frame) to frame
        } else lens.value to window.value
    }
    // Turning and mirroring move everything together, around the middle of the frame.
    val turning = Modifier.fillMaxSize().graphicsLayer {
        val middle = window.value.center
        transformOrigin = TransformOrigin(middle.x / size.width, middle.y / size.height)
        rotationZ = spin.value
        scaleX = grown.value * mirror.value
        scaleY = grown.value
        if (from() == null) {
            alpha = hero.value.coerceIn(0f, 1f)
            scaleX *= 0.9f + 0.1f * hero.value
            scaleY *= 0.9f + 0.1f * hero.value
        }
    }

    val stage by rememberUpdatedState(stageOf(studio.tool))
    val binAt by rememberUpdatedState(bin)
    val busy by rememberUpdatedState(saving || closing || writing != null || picking || asking)
    Box(
        Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = hero.value.coerceIn(0f, 1f)) }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (picking) picking = false
                if (asking) asking = false
                if (busy || held != null) return@awaitEachGesture
                when (studio.tool) {
                    Tool.DRAW -> {
                        if (!window.value.holds(down.position.toDot())) return@awaitEachGesture
                        val edit = studio.edit
                        val to = lens.value
                        val lies = lay(window.value)
                        fun onPhoto(at: Offset) = edit.turn.photo(to.seen(lies.under(at.toDot())), studio.width, studio.height)
                        val dp = WIDTHS[studio.thickness] * if (studio.mosaic) 3 else if (studio.marker) 2 else 1
                        if (studio.mosaic) blocks(edit.tone)
                        val line = Live(Trail(onPhoto(down.position)), studio.colour, dp.dp.toPx() / to.scale / lies.scale, studio.marker, studio.mosaic)
                        var last = down.position
                        live = line
                        liveTick++
                        fun reach(at: Offset) {
                            if ((at - last).getDistance() < 1.5.dp.toPx()) return
                            line.trail.add(onPhoto(at))
                            last = at
                        }
                        val kept = follow(down) { change ->
                            for (past in change.historical) reach(past.position)
                            reach(change.position)
                            liveTick++
                        }
                        live = null
                        if (kept) studio.push(studio.edit.copy(marks = studio.edit.marks + Stroke(line.trail.points.toList(), line.colour, line.width, line.marker, line.mosaic)))
                    }
                    Tool.CROP -> {
                        val edit = studio.edit
                        val start = window.value
                        val began = lens.value
                        val whole = studio.wholeSeen()
                        val handle = start.handleAt(down.position.toDot(), 26.dp.toPx())
                        var to = began
                        var frame = start
                        var moved = false
                        val lies = tiltOf(start, edit.tilt)
                        frozen = lies.takeIf { handle != null }
                        touching = true
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { lens.snapTo(began) }
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { window.snapTo(start) }
                        try {
                            if (handle != null) {
                                val ratio = edit.shape.ratio(edit.tall, whole.width, whole.height)
                                // No further than the photo goes, and not under the buttons.
                                val bounds = began.screen(whole).overlap(stage)
                                follow(down) { change ->
                                    val by = change.position - down.position
                                    moved = moved || by.getDistance() > viewConfiguration.touchSlop
                                    if (moved) {
                                        frame = start.dragged(handle, by.x, by.y, bounds, ratio, max(64.dp.toPx(), 32 * began.scale))
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) { window.snapTo(frame) }
                                    }
                                }
                            } else {
                                // One or two fingers move the photo under the frame.
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.any { it.isConsumed }) break
                                    if (event.changes.none { it.pressed }) break
                                    val pan = event.calculatePan()
                                    val zoom = event.calculateZoom()
                                    if (pan != Offset.Zero || zoom != 1f) {
                                        moved = true
                                        val about = event.calculateCentroid(useCurrent = false)
                                        val way = lies.undone(pan.toDot())
                                        to = to.moved(lies.under(about.toDot()), zoom, way.x, way.y).filling(start, whole.width, whole.height, min(start.width, start.height) / 32)
                                        val now = to
                                        scope.launch(start = CoroutineStart.UNDISPATCHED) { lens.snapTo(now) }
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        } finally {
                            // A frame of another shape straightens a little differently. The photo stays where it is seen all the same.
                            if (handle != null && moved) {
                                val kept = lies.moved(to, frame.center, tiltOf(frame, edit.tilt).scale)
                                to = kept
                                scope.launch(start = CoroutineStart.UNDISPATCHED) { lens.snapTo(kept) }
                            }
                            frozen = null
                            val crop = studio.cropped(to.seen(frame))
                            if (moved && !studio.same(crop, edit.crop)) studio.push(studio.edit.copy(crop = crop))
                            touching = false
                            settle++
                        }
                    }
                    null, Tool.FILTER -> {
                        val edit = studio.edit
                        val to = lens.value
                        val lies = lay(window.value)
                        fun find(at: Offset) = if (!window.value.holds(at.toDot())) null else edit.marks.asReversed().filterIsInstance<Label>()
                            .firstOrNull { ink.hits(it, lies.under(at.toDot()), edit.turn, to, studio.width, studio.height, 48.dp.toPx()) }
                        var taken = find(down.position)
                        var now = taken
                        var moved = false
                        var travelled = Offset.Zero
                        var cancelled = false
                        overBin = false
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.isConsumed }) { cancelled = true; break }
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (taken == null && pressed.size > 1) {
                                taken = find(event.calculateCentroid())
                                now = taken
                            }
                            val label = now ?: continue
                            val pan = event.calculatePan()
                            val zoom = event.calculateZoom()
                            val turned = event.calculateRotation()
                            travelled += pan
                            if (!moved && (travelled.getDistance() > viewConfiguration.touchSlop || pressed.size > 1)) {
                                moved = true
                                carrying = true
                            }
                            if (moved) {
                                val middle = to.screen(edit.turn.seen(label.at, studio.width, studio.height))
                                // What was held back until it was sure to be a drag comes along now.
                                val by = lies.undone((if (held == null) travelled else pan).toDot())
                                val next = label.copy(
                                    at = edit.turn.photo(to.seen(Dot(middle.x + by.x, middle.y + by.y)), studio.width, studio.height),
                                    size = (label.size * zoom).coerceIn(12.dp.toPx() / to.scale, 600.dp.toPx() / to.scale),
                                    angle = label.angle + if (edit.turn.mirrored) -turned else turned,
                                )
                                now = next
                                held = next
                                finger = event.calculateCentroid()
                                val over = pressed.size == 1 && (finger - binAt).getDistance() < 60.dp.toPx()
                                if (over != overBin) haptics.performHapticFeedback(if (over) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick)
                                overBin = over
                                event.changes.forEach { it.consume() }
                            }
                        }
                        carrying = false
                        val label = now
                        val old = taken
                        if (old == null || label == null) return@awaitEachGesture
                        if (!moved) {
                            if (!cancelled && !old.emoji) writing = old
                        } else if (overBin && !cancelled) {
                            gone = label
                            held = null
                            studio.push(studio.edit.copy(marks = studio.edit.marks.filterNot { it === old }))
                            scope.launch {
                                vanishing.snapTo(1f)
                                vanishing.animateTo(0f, spring(1f, 600f))
                                gone = null
                                overBin = false
                            }
                        } else {
                            overBin = false
                            // Its middle stays on the photo, or it could never be taken again.
                            val inside = edit.crop.within(label.at)
                            scope.launch {
                                if (inside != label.at) animate(0f, 1f, animationSpec = spring(0.8f, 500f)) { share, _ ->
                                    held = label.copy(at = Dot(label.at.x + (inside.x - label.at.x) * share, label.at.y + (inside.y - label.at.y) * share))
                                }
                                studio.push(studio.edit.copy(marks = studio.edit.marks.map { if (it === old) label.copy(at = inside) else it }))
                                held = null
                            }
                        }
                    }
                }
            }
        },
    )

    // The photo with everything on it, and dark around the frame.
    val paint = remember { NativePaint(NativePaint.FILTER_BITMAP_FLAG) }
    val clip = remember { NativePath() }
    Canvas(turning) {
        val (to, frame) = placed()
        val edit = studio.edit
        val crop = cropness.value
        val round = if (from() == null) 0f else 18.dp.toPx() * (1 - hero.value).coerceAtLeast(0f)
        val hidden = held?.id ?: writing?.id
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            if (crop == 0f) {
                clip.rewind()
                clip.addRoundRect(frame.left, frame.top, frame.right, frame.bottom, round, round, NativePath.Direction.CW)
                native.clipPath(clip)
            }
            straighten(native, lay(frame))
            native.save()
            ink.onPhoto(native, edit.turn, to, studio.width, studio.height)
            paint.colorFilter = edit.tone.filter()
            native.drawBitmap(opened.bitmap, null, NativeRect(0f, 0f, studio.width, studio.height), paint)
            native.restore()
            if (edit.marks.any { it is Stroke && it.mosaic }) blocks(edit.tone)
            for (mark in edit.marks) if (mark !is Label || mark.id != hidden) ink.draw(native, mark, edit.turn, to, studio.width, studio.height)
            native.restore()
        }
        if (crop > 0f) shade(frame, 1 - 0.56f * crop)
    }
    // Zoomed in, the photo reaches under the buttons and the tools. It fades away there.
    if (cropShows) Canvas(Modifier.fillMaxSize()) {
        val dim = (cropness.value * hero.value).coerceIn(0f, 1f)
        val top = stageOf(Tool.CROP).top + 8.dp.toPx()
        val bottom = stageOf(Tool.CROP).bottom - 8.dp.toPx()
        drawRect(Brush.verticalGradient(0.6f to Color.Black.copy(alpha = 0.92f * dim), 1f to Color.Transparent, startY = 0f, endY = top), size = Size(size.width, top))
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color.Black.copy(alpha = 0.92f * dim), startY = bottom, endY = size.height), Offset(0f, bottom), Size(size.width, size.height - bottom))
    }
    Canvas(turning) {
        liveTick // drawn anew for each point
        val line = live ?: return@Canvas
        val (to, frame) = placed()
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.save()
            native.clipRect(frame.left, frame.top, frame.right, frame.bottom)
            straighten(native, lay(frame))
            ink.onPhoto(native, studio.edit.turn, to, studio.width, studio.height)
            val points = line.trail.points
            if (points.size == 1) ink.dot(native, points[0], line.colour, line.width, line.marker, line.mosaic) else ink.line(native, line.trail.line(), line.colour, line.width, line.marker, line.mosaic)
            native.restore()
        }
    }

    // The bin comes up while something is carried.
    val binSize by animateFloatAsState(if (overBin) 1.3f else 1f, spring(0.55f, 600f), label = "bin")
    AnimatedVisibility(
        carrying, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
        enter = fadeIn(tween(160)) + scaleIn(spring(0.6f, 600f), 0.5f), exit = fadeOut(tween(160)) + scaleOut(spring(1f, 600f), 0.6f),
    ) {
        val fill by animateColorAsState(if (overBin) Color(0xFFFF453A) else Color(0xB31C1C1E), tween(140), label = "binFill")
        Box(
            Modifier.size(64.dp).graphicsLayer { scaleX = binSize; scaleY = binSize }.clip(CircleShape).background(fill).border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                .semantics { contentDescription = "Drop here to remove" },
            Alignment.Center,
        ) { Icon(Icons.Trash, null, size = 26.dp, color = Color.White) }
    }

    // What is carried lies above everything, also outside the photo.
    val shrink by animateFloatAsState(if (overBin) 0.45f else 1f, spring(0.8f, 600f), label = "shrink")
    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            val away = gone != null && held == null
            val size = shrink * if (away) vanishing.value else 1f
            transformOrigin = TransformOrigin((finger.x / this.size.width).coerceIn(0f, 1f), (finger.y / this.size.height).coerceIn(0f, 1f))
            scaleX = size
            scaleY = size
            alpha = (if (overBin) 0.75f else 1f) * if (away) vanishing.value else 1f
        },
    ) {
        val label = held ?: gone ?: return@Canvas
        val to = lens.value
        drawIntoCanvas {
            val native = it.nativeCanvas
            native.save()
            straighten(native, lay(window.value))
            ink.draw(native, label, studio.edit.turn, to, studio.width, studio.height)
            native.restore()
        }
    }

    if (cropShows) Canvas(turning) { cropFrame(placed().second, cropness.value * hero.value.coerceIn(0f, 1f), grid) }

    // The buttons above and the tools below. They step back while something is carried or written.
    val calm by animateFloatAsState(if (carrying || writing != null) 0f else 1f, spring(1f, 600f), label = "calm")
    val chrome = Modifier.graphicsLayer {
        alpha = ((hero.value - 0.4f) / 0.6f).coerceIn(0f, 1f) * calm
    }
    Row(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
            .graphicsLayer { translationY = -(1 - hero.value) * 24.dp.toPx() }.then(chrome),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        Key("Close the editor", { if (!saving) if (studio.changed) asking = !asking else leave() }) { Icon(Icons.Cross, null, size = 18.dp, color = Color.White) }
        val can = studio.previous != null
        val there by animateFloatAsState(if (can) 1f else 0.35f, label = "undo")
        Key("Undo", { if (!saving && !closing) undo() }, Modifier.graphicsLayer { alpha = there }, enabled = can) { Icon(Icons.Undo, null, size = 21.dp, color = Color.White) }
        val again = studio.following != null
        val back by animateFloatAsState(if (again) 1f else 0.35f, label = "redo")
        Key("Redo", { if (!saving && !closing) redo() }, Modifier.graphicsLayer { alpha = back }, enabled = again) { Icon(Icons.Undo, null, Modifier.graphicsLayer { scaleX = -1f }, size = 21.dp, color = Color.White) }
        Box(Modifier.weight(1f))
        Box(
            Modifier.heightIn(min = 44.dp).widthIn(min = 84.dp).clip(CircleShape).background(accent.accentBrush)
                .clickable(role = Role.Button) { done() }.semantics { contentDescription = if (saving) "Saving" else "Done" }.padding(horizontal = 18.dp),
            Alignment.Center,
        ) {
            if (saving) Spinner(accent.onAccent) else Text("Done", style = Type.headline, color = accent.onAccent, maxLines = 1)
        }
    }

    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().graphicsLayer { translationY = (1 - hero.value) * 32.dp.toPx() }.then(chrome),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(
            studio.tool,
            transitionSpec = { (fadeIn(spring(1f, 500f)) + slideInVertically(spring(0.86f, 420f)) { it / 2 }) togetherWith (fadeOut(spring(1f, 900f)) + slideOutVertically(spring(1f, 600f)) { it / 2 }) using null },
            contentAlignment = Alignment.BottomCenter,
            label = "options",
        ) { tool ->
            when (tool) {
                Tool.CROP -> CropOptions(studio, wide > high, ::push) { dialled = it }
                Tool.DRAW -> DrawOptions(studio)
                Tool.FILTER -> Column(Modifier.fillMaxWidth().height(OPTIONS.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
                        for (tone in Tone.entries) Chip(tone.label, studio.edit.tone == tone, "Filter ${tone.label}") { studio.push(studio.edit.copy(tone = tone)) }
                    }
                }
                null -> Box(Modifier.fillMaxWidth())
            }
        }
        Row(Modifier.height(TOOLS.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Way("Crop", Icons.Crop, studio.tool == Tool.CROP) { studio.tool = if (studio.tool == Tool.CROP) null else Tool.CROP }
            Way("Draw", Icons.Pen, studio.tool == Tool.DRAW) { studio.tool = if (studio.tool == Tool.DRAW) null else Tool.DRAW }
            Way("Filter", Icons.Flash, studio.tool == Tool.FILTER) { studio.tool = if (studio.tool == Tool.FILTER) null else Tool.FILTER }
            Way("Text", Icons.Letters, false) { write() }
            Way("Emoji", Icons.Smile, picking) { emoji() }
        }
    }

    AnimatedVisibility(
        picking, Modifier.align(Alignment.BottomCenter),
        enter = fadeIn(tween(140)) + slideInVertically(spring(0.86f, 420f)) { it }, exit = fadeOut(tween(160)) + slideOutVertically(spring(1f, 600f)) { it },
    ) {
        // All of them, on the dark of the editor in every look.
        CompositionLocalProvider(LocalPalette provides accent) {
            Box(
                Modifier.fillMaxWidth().height(with(density) { (high * 0.55f).toDp() }).clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Color(0xFF1C1C1E))
                    .pointerInput(Unit) { detectTapGestures {} }.imePadding().navigationBarsPadding(),
            ) {
                EmojiPicker("", Modifier.fillMaxSize().padding(top = 8.dp)) { one ->
                    picking = false
                    studio.push(studio.edit.copy(marks = studio.edit.marks + fresh(one, true, EMOJI_DP)))
                }
            }
        }
    }

    AnimatedVisibility(
        asking, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 12.dp, top = 58.dp),
        enter = scaleIn(spring(0.74f, 620f), 0.62f, TransformOrigin(0.08f, 0f)) + fadeIn(tween(130)), exit = scaleOut(tween(170), 0.8f, TransformOrigin(0.08f, 0f)) + fadeOut(tween(150)),
    ) {
        Column(Modifier.width(250.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF242426)).pointerInput(Unit) { detectTapGestures {} }.padding(vertical = 6.dp)) {
            Text("Discard your changes?", Modifier.padding(horizontal = 18.dp, vertical = 10.dp), Type.footnote, Color(0xFF98989F), maxLines = 2)
            Choice("Discard", Color(0xFFFF453A)) { leave() }
            Choice("Keep editing", Color.White) { asking = false }
        }
    }

    val last = remember { mutableStateOf<Label?>(null) }.apply { if (writing != null) value = writing }.value
    AnimatedVisibility(writing != null, enter = fadeIn(spring(1f, 600f)) + scaleIn(spring(0.86f, 500f), 0.94f), exit = fadeOut(spring(1f, 900f))) {
        if (last != null) key(last.id) {
            Writer(last, accent.accent.first(), writing != null) { text, colour, ground ->
                writing = null
                val edit = studio.edit
                val next = last.copy(text = text, colour = colour, ground = ground)
                val there = edit.marks.any { it is Label && it.id == last.id }
                val marks = if (there) edit.marks.mapNotNull { if (it !is Label || it.id != last.id) it else next.takeIf { text.isNotEmpty() } }
                else if (text.isNotEmpty()) edit.marks + next else edit.marks
                studio.push(edit.copy(marks = marks))
            }
        }
    }
}

private const val TOOLS = 72
private const val OPTIONS = 112
private const val CROP_OPTIONS = 164
private const val MOST_TILT = 45f

/** Waits for one finger until it is lifted. False if the gesture was taken away, by the system for one. */
private suspend fun AwaitPointerEventScope.follow(down: PointerInputChange, move: (PointerInputChange) -> Unit): Boolean {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return false
        if (change.isConsumed) return false
        move(change)
        change.consume()
        if (!change.pressed) return true
    }
}

/** Black over everything but [frame]. */
private fun DrawScope.shade(frame: Frame, strength: Float) {
    val far = max(size.width, size.height)
    val black = Color.Black.copy(alpha = strength.coerceIn(0f, 1f))
    drawRect(black, Offset(-far, -far), Size(size.width + 2 * far, frame.top + far))
    drawRect(black, Offset(-far, frame.bottom), Size(size.width + 2 * far, size.height - frame.bottom + far))
    drawRect(black, Offset(-far, frame.top), Size(frame.left + far, frame.height))
    drawRect(black, Offset(frame.right, frame.top), Size(size.width - frame.right + far, frame.height))
}

private fun DrawScope.cropFrame(frame: Frame, alpha: Float, grid: Float) {
    val white = Color.White.copy(alpha = alpha.coerceIn(0f, 1f))
    drawRect(white, Offset(frame.left, frame.top), Size(frame.width, frame.height), style = Outline(1.dp.toPx()))
    if (grid > 0f) for (third in 1..2) {
        val fine = white.copy(alpha = white.alpha * grid * 0.6f)
        val x = frame.left + frame.width * third / 3
        val y = frame.top + frame.height * third / 3
        drawLine(fine, Offset(x, frame.top), Offset(x, frame.bottom), 1.dp.toPx())
        drawLine(fine, Offset(frame.left, y), Offset(frame.right, y), 1.dp.toPx())
    }
    // Thick at the corners and in the middle of the sides, just outside the photo.
    val thick = 3.5.dp.toPx()
    val out = thick / 2
    val long = min(20.dp.toPx(), min(frame.width, frame.height) / 3)
    fun bar(from: Offset, to: Offset) = drawLine(white, from, to, thick, StrokeCap.Round)
    for ((x, inward) in listOf(frame.left - out to long, frame.right + out to -long)) {
        bar(Offset(x, frame.top - out), Offset(x, frame.top + long))
        bar(Offset(x, frame.bottom + out), Offset(x, frame.bottom - long))
        bar(Offset(x, frame.top - out), Offset(x + inward, frame.top - out))
        bar(Offset(x, frame.bottom + out), Offset(x + inward, frame.bottom + out))
        bar(Offset(x, frame.center.y - long / 2), Offset(x, frame.center.y + long / 2))
    }
    for (y in listOf(frame.top - out, frame.bottom + out)) bar(Offset(frame.center.x - long / 2, y), Offset(frame.center.x + long / 2, y))
}

/** A round button on black that gives way a little under the finger. */
@Composable
private fun Key(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val size by animateFloatAsState(if (pressed) 0.9f else 1f, spring(0.6f, 800f), label = "press")
    Box(
        modifier.size(44.dp).graphicsLayer { scaleX = size; scaleY = size }.clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) { content() }
}

@Composable
private fun Way(name: String, icon: ImageVector, on: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (on) Color.White else Color.Transparent, spring(1f, 600f), label = "way")
    val ink by animateColorAsState(if (on) Color.Black else Color.White, spring(1f, 600f), label = "wayInk")
    Column(
        Modifier.width(66.dp).clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = name; selected = on }.padding(vertical = 5.dp),
        Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(52.dp, 34.dp).clip(CircleShape).background(fill), Alignment.Center) { Icon(icon, null, size = 22.dp, color = ink) }
        Text(name, style = Type.tab, color = Color.White.copy(alpha = if (on) 1f else 0.7f), maxLines = 1)
    }
}

@Composable
private fun Choice(name: String, colour: Color, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp), Alignment.CenterStart,
) { Text(name, style = Type.headline, color = colour, maxLines = 1) }

@Composable
private fun Chip(name: String, on: Boolean, label: String, onClick: () -> Unit) {
    val fill by animateColorAsState(if (on) Color.White else Color.White.copy(alpha = 0.14f), spring(1f, 700f), label = "chip")
    val ink by animateColorAsState(if (on) Color.Black else Color.White, spring(1f, 700f), label = "chipInk")
    // The touch area is higher than the pill.
    Box(Modifier.clickable(null, null, role = Role.Button, onClick = onClick).semantics { contentDescription = label; selected = on }.padding(vertical = 6.dp)) {
        Box(Modifier.heightIn(min = 34.dp).widthIn(min = 52.dp).clip(CircleShape).background(fill).padding(horizontal = 13.dp), Alignment.Center) {
            Text(name, style = Type.footnoteStrong, color = ink, maxLines = 1)
        }
    }
}

@Composable
private fun CropOptions(studio: Studio, lies: Boolean, push: (Edit) -> Unit, onDial: (Float?) -> Unit) =
    Column(Modifier.fillMaxWidth().height((if (lies) OPTIONS else CROP_OPTIONS).dp), Arrangement.Center, Alignment.CenterHorizontally) {
        val edit = studio.edit
        val whole = studio.wholeSeen()
        val shapes: @Composable () -> Unit = {
            for (shape in Shape.entries) {
                val on = edit.shape == shape
                // Upright to begin with where what is there is upright.
                val turned = if (on) edit.tall else (shape == Shape.FOUR_THREE || shape == Shape.WIDE) && studio.cropSeen().let { it.height > it.width }
                val name = when (shape) {
                    Shape.FREE -> "Free"
                    Shape.ORIGINAL -> "Original"
                    Shape.SQUARE -> "1:1"
                    Shape.FOUR_THREE -> if (turned) "3:4" else "4:3"
                    Shape.WIDE -> if (turned) "9:16" else "16:9"
                }
                Chip(name, on, "Shape $name") {
                    val tall = if (on) !edit.tall else turned
                    val ratio = shape.ratio(tall, whole.width, whole.height)
                    val crop = if (ratio == null) edit.crop else studio.cropped(studio.cropSeen().shaped(ratio, whole))
                    push(edit.copy(shape = shape, tall = tall && shape != Shape.FREE && shape != Shape.SQUARE, crop = crop))
                }
            }
        }
        val keys: @Composable () -> Unit = {
            // The shape of the crop turns with the photo.
            fun turned(to: (Turn) -> Turn) = push(studio.edit.let { it.copy(turn = to(it.turn), tall = it.shape != Shape.FREE && it.shape != Shape.SQUARE && it.shape != Shape.ORIGINAL && !it.tall) })
            Key("Turn left", { turned { it.turnedLeft() } }) { Icon(Icons.Turn, null, size = 22.dp, color = Color.White) }
            // A mirror turns a tilt the other way round.
            Key("Mirror", { push(studio.edit.let { it.copy(turn = it.turn.flipped(), tilt = -it.tilt) }) }) { Icon(Icons.Mirror, null, size = 22.dp, color = Color.White) }
            Key("Turn right", { turned { it.turnedRight() } }) { Icon(Icons.Turn, null, Modifier.graphicsLayer { scaleX = -1f }, size = 22.dp, color = Color.White) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            shapes()
            if (lies) keys()
        }
        Dial(edit.tilt, onDial) { push(studio.edit.copy(tilt = it)) }
        if (!lies) Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(28.dp)) { keys() }
    }

/** Straightens by a few degrees: the finger draws the scale past the middle. [onMove] hears it on the way, and [onDone] where it was left. */
@Composable
private fun Dial(tilt: Float, onMove: (Float?) -> Unit, onDone: (Float) -> Unit) {
    var drawn by remember { mutableStateOf<Float?>(null) }
    val now = drawn ?: tilt
    val shown by rememberUpdatedState(tilt)
    val done by rememberUpdatedState(onDone)
    val move by rememberUpdatedState(onMove)
    val words = "${now.roundToInt()}°"
    Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(words, style = Type.caption.copy(fontFeatureSettings = "tnum"), color = if (now == 0f) Color.White.copy(alpha = 0.6f) else Color(0xFFFFD60A), maxLines = 1)
        Canvas(
            Modifier.fillMaxWidth().height(36.dp)
                .semantics {
                    contentDescription = "Straighten"
                    stateDescription = words
                    progressBarRangeInfo = ProgressBarRangeInfo(shown, -MOST_TILT..MOST_TILT)
                    setProgress { done(it.coerceIn(-MOST_TILT, MOST_TILT)); true }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { done(0f) }) }
                .pointerInput(Unit) {
                    var at = 0f
                    fun resting() = if (abs(at) < 0.8f) 0f else at // straight is easy to find
                    fun over() {
                        done(resting())
                        drawn = null
                        move(null)
                    }
                    detectHorizontalDragGestures(onDragStart = { at = shown }, onDragEnd = { over() }, onDragCancel = { over() }) { change, by ->
                        change.consume()
                        at = (at - by / 6.dp.toPx()).coerceIn(-MOST_TILT, MOST_TILT)
                        drawn = resting()
                        move(resting())
                    }
                },
        ) {
            val step = 6.dp.toPx()
            for (mark in -45..45 step 3) {
                val x = center.x + (mark - now) * step
                if (x < 0 || x > size.width) continue
                val long = if (mark % 15 == 0) 14.dp.toPx() else 8.dp.toPx()
                val faded = 1f - abs(x - center.x) / center.x
                drawLine(Color.White.copy(alpha = (0.15f + 0.6f * faded).coerceIn(0f, 1f)), Offset(x, center.y - long / 2), Offset(x, center.y + long / 2), 1.5.dp.toPx(), StrokeCap.Round)
            }
            drawLine(Color(0xFFFFD60A), Offset(center.x, center.y - 10.dp.toPx()), Offset(center.x, center.y + 10.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun DrawOptions(studio: Studio) = Column(Modifier.fillMaxWidth().height(OPTIONS.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    Colours(studio.colour) { studio.colour = it }
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Kind("Pen", Icons.Pen, !studio.marker && !studio.mosaic) { studio.marker = false; studio.mosaic = false }
        Kind("Marker", Icons.Marker, studio.marker) { studio.marker = true; studio.mosaic = false }
        Kind("Pixelate", Icons.Mosaic, studio.mosaic) { studio.mosaic = true; studio.marker = false }
        Box(Modifier.padding(horizontal = 14.dp).size(1.dp, 24.dp).background(Color.White.copy(alpha = 0.25f)))
        for ((index, width) in WIDTHS.withIndex()) {
            val on = studio.thickness == index
            val ring by animateColorAsState(if (on) Color.White else Color.Transparent, spring(1f, 700f), label = "width")
            Box(
                Modifier.size(44.dp).clickable(null, null, role = Role.Button) { studio.thickness = index }.semantics { contentDescription = "Width ${index + 1}"; selected = on },
                Alignment.Center,
            ) {
                Box(Modifier.size(36.dp).border(1.5.dp, ring, CircleShape), Alignment.Center) {
                    Box(Modifier.size((width * 0.8f + 2).dp).clip(CircleShape).background(Color(studio.colour)).border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun Kind(name: String, icon: ImageVector, on: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (on) Color.White else Color.Transparent, spring(1f, 700f), label = "kind")
    val ink by animateColorAsState(if (on) Color.Black else Color.White, spring(1f, 700f), label = "kindInk")
    Box(Modifier.size(48.dp, 44.dp).clickable(null, null, role = Role.Button, onClick = onClick).semantics { contentDescription = name; selected = on }, Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(fill), Alignment.Center) { Icon(icon, null, size = 21.dp, color = ink) }
    }
}

@Composable
private fun Colours(chosen: Int, modifier: Modifier = Modifier, onChoose: (Int) -> Unit) = Row(modifier.fillMaxWidth().padding(horizontal = 6.dp).widthIn(max = 480.dp)) {
    for ((name, colour) in COLOURS) {
        val on = colour == chosen
        val size by animateFloatAsState(if (on) 1.25f else 1f, spring(0.6f, 700f), label = "colour")
        Box(Modifier.weight(1f).height(44.dp).clickable(null, null, role = Role.Button) { onChoose(colour) }.semantics { contentDescription = name; selected = on }, Alignment.Center) {
            Box(Modifier.size(26.dp).graphicsLayer { scaleX = size; scaleY = size }.clip(CircleShape).background(Color(colour)).border(if (on) 2.5.dp else 1.5.dp, Color.White, CircleShape))
        }
    }
}

@Composable
private fun Spinner(colour: Color) {
    val turn = rememberInfiniteTransition("saving").animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart), "turn")
    Canvas(Modifier.size(20.dp).graphicsLayer { rotationZ = turn.value }) {
        drawArc(colour, 0f, 270f, false, style = Outline(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Words being written, large in the middle above the keyboard. */
@Composable
private fun Writer(label: Label, cursor: Color, open: Boolean, onDone: (String, Int, Boolean) -> Unit) {
    val field = remember { TextFieldState(label.text) }
    var colour by remember { mutableIntStateOf(label.colour) }
    var ground by remember { mutableStateOf(label.ground) }
    val focusRequester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun finish() {
        keyboard?.hide()
        focus.clearFocus()
        onDone(field.text.toString().trim(), colour, ground)
    }
    BackHandler(open) { finish() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }
    val ink by animateColorAsState(Color(if (ground) readableOn(colour) else colour), spring(1f, 700f), label = "ink")
    val behind by animateColorAsState(Color(colour).copy(alpha = if (ground) 1f else 0f), spring(1f, 700f), label = "behind")
    var lines by remember { mutableStateOf<(() -> TextLayoutResult?)?>(null) }
    Column(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.66f)).pointerInput(Unit) { detectTapGestures { finish() } }.statusBarsPadding().imePadding().navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Key(if (ground) "Take away the ground behind the words" else "Put a ground behind the words", { ground = !ground }) {
                val fill by animateColorAsState(if (ground) Color.White else Color.Transparent, spring(1f, 700f), label = "toggle")
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(fill), Alignment.Center) { Icon(Icons.Letters, null, size = 22.dp, color = if (ground) Color.Black else Color.White) }
            }
            Box(
                Modifier.heightIn(min = 44.dp).clip(CircleShape).background(Color.White).clickable(role = Role.Button) { finish() }.semantics { contentDescription = "Finish writing" }.padding(horizontal = 20.dp),
                Alignment.Center,
            ) { Icon(Icons.Check, null, size = 20.dp, color = Color.Black) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), Alignment.Center) {
            BasicTextField(
                field,
                Modifier.fillMaxWidth().focusRequester(focusRequester).drawBehind {
                    val layout = lines?.invoke() ?: return@drawBehind
                    if (field.text.isEmpty() || behind.alpha == 0f) return@drawBehind
                    val left = (0 until layout.lineCount).minOf { layout.getLineLeft(it) }
                    val right = (0 until layout.lineCount).maxOf { layout.getLineRight(it) }
                    val side = 9.dp.toPx()
                    drawRoundRect(behind, Offset(left - side, -4.dp.toPx()), Size(right - left + 2 * side, layout.size.height + 8.dp.toPx()), CornerRadius(9.dp.toPx()))
                },
                textStyle = Type.title.copy(fontSize = TEXT_DP.sp, lineHeight = (TEXT_DP + 7).sp, color = ink, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(if (ground) ink else cursor),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                onTextLayout = { result -> lines = result },
            )
        }
        Colours(colour, Modifier.pointerInput(Unit) { detectTapGestures {} }.padding(bottom = 6.dp)) { colour = it }
    }
}
