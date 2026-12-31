package io.github.ducanhdz208.glassenger.ui

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageAndVideo
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.VideoOnly
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kyant.backdrop.Backdrop
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.media.Choices
import io.github.ducanhdz208.glassenger.ui.media.isVideo
import io.github.ducanhdz208.glassenger.ui.media.moves
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.pane
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** The photos of the phone where the keyboard was. Pulled up they fill the screen, pulled down they go. Heights are in pixels. */
@Stable
class PhotoPanel(private val scope: CoroutineScope) {
    var height by mutableFloatStateOf(0f)
        private set
    var open by mutableStateOf(false)
        private set

    /** As high as the keyboard, and as high as it gets. */
    var base by mutableFloatStateOf(1f)
    var full by mutableFloatStateOf(1f)
    private var moving: Job? = null

    /** What the chat makes room for. Above that the photos lie over it. */
    val lift: Int get() = height.coerceAtMost(base).roundToInt()

    /** 0 at the height of the keyboard, 1 on the whole screen. */
    val spread: Float get() = ((height - base) / (full - base).coerceAtLeast(1f)).coerceIn(0f, 1f)

    /** Where a keyboard of [keyboard] pixels stands, the photos already lie below it, and it only has to slide away. */
    fun show(keyboard: Int) {
        open = true
        if (keyboard > height) height = keyboard.toFloat()
        go(base)
    }

    fun close() {
        open = false
        go(0f)
    }

    /** The keyboard covers it now. */
    fun vanish() {
        moving?.cancel()
        open = false
        height = 0f
    }

    fun smaller() = if (height > (base + full) / 2) go(base) else close()

    fun drag(by: Float) {
        moving?.cancel()
        height = (height - by).coerceIn(0f, full)
    }

    /** Rests at the nearest height, or at the next one in the direction of a fling. */
    fun settle(velocity: Float) {
        val stops = listOf(0f, base, full)
        val to = if (abs(velocity) < 700f) stops.minBy { abs(it - height) } else if (velocity < 0) stops.firstOrNull { it > height } ?: full else stops.lastOrNull { it < height } ?: 0f
        open = to > 0f
        go(to, -velocity)
    }

    private fun go(to: Float, velocity: Float = 0f) {
        moving?.cancel()
        moving = scope.launch { animate(height, to, velocity, spring(0.88f, 420f)) { value, _ -> height = value.coerceAtLeast(0f) } }
    }

    val scroll = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f || height >= full) return Offset.Zero
            val part = available.y.coerceAtLeast(height - full)
            drag(part)
            return Offset(0f, part)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            drag(available.y)
            return available
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (height == base || height == full) return Velocity.Zero
            settle(available.y)
            return available
        }
    }
}

/** Keeps room below, without composing anything anew while it changes. */
fun Modifier.above(room: () -> Int): Modifier = layout { measurable, constraints ->
    val below = room()
    val placed = measurable.measure(constraints.offset(vertical = -below))
    layout(placed.width, placed.height + below) { placed.place(0, 0) }
}

private val all = arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
private val wanted = if (Build.VERSION.SDK_INT >= 34) all + Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED else all

private fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun MutableList<Uri>.choose(more: List<Uri>) = more.filterNot { it in this }.take(MOST_PICTURES - size).let(::addAll)

/**
 * Opens and closes the photos, and asks for them the first time. Where only some of them may be seen it asks once for all, and then leaves it at
 * that. Who says no still has the buttons above them, for the phone's own pickers.
 */
@Composable
fun PictureButton(panel: PhotoPanel, chosen: SnapshotStateList<Uri>, onOpen: () -> Unit) {
    val context = LocalContext.current
    val app = context.glassenger
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { onOpen() }
    fun open() {
        val some = wanted.any(context::has)
        if (all.all(context::has) || some && app.settings.state.value.photosAsked) return onOpen()
        if (some) app.settings.update { it.copy(photosAsked = true) }
        ask.launch(wanted)
    }
    Box(
        Modifier.size(38.dp, 54.dp).clickable(null, null, role = Role.Button) { if (panel.open) panel.close() else open() }
            .semantics { contentDescription = if (panel.open) "Close photos" else "Send pictures" },
        Alignment.Center,
    ) { Icon(Icons.Picture, null, size = 24.dp, color = LocalPalette.current.control) }
}

@Composable
fun PhotoPanelView(
    panel: PhotoPanel,
    chosen: SnapshotStateList<Uri>,
    onLook: (Uri) -> Unit,
    onSend: () -> Unit,
    onPickMedia: (Uri) -> Unit = {},
    modifier: Modifier = Modifier,
    behind: Backdrop? = null,
    onPoll: (() -> Unit)? = null,
) {
    BackHandler(panel.open) { panel.smaller() }
    if (!panel.open && panel.height <= 0f) return
    val context = LocalContext.current
    val palette = LocalPalette.current
    var looks by remember { mutableStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { looks++ } // a photo may have been taken meanwhile
    val photos by produceState<List<Shot>?>(null, looks) { value = withContext(Dispatchers.IO) { runCatching { latest(context) }.getOrDefault(emptyList()) } }
    val pick = rememberLauncherForActivityResult(PickMultipleVisualMedia(MOST_PICTURES)) { chosen.choose(it) }
    val pickFiles = rememberLauncherForActivityResult(OpenMultipleDocuments()) { files -> files.forEach(onPickMedia) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { looks++ }
    val editing = LocalPhotoEditing.current
    val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    Box(
        modifier.fillMaxWidth().layout { measurable, constraints ->
            // Never lower than the keyboard was: while it comes and goes it slides, and its photos keep their places.
            val room = panel.height.coerceAtLeast(panel.base).roundToInt()
            val placed = measurable.measure(constraints.copy(minHeight = room, maxHeight = room))
            layout(placed.width, panel.height.roundToInt()) { placed.place(0, 0) }
        }.pane(behind, shape, 0.7f),
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxWidth().draggable(rememberDraggableState(panel::drag), Orientation.Vertical, onDragStopped = { panel.settle(it) }), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.padding(top = 9.dp).size(38.dp, 5.dp).clip(CircleShape).background(palette.track))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    val only = chosen.singleOrNull()
                    if (only != null && context.glassenger.messenger.mayOnce && (!moves(context, only) || isVideo(context, only))) OnceChip(only)
                    if (looks >= 0 && all.any { !context.has(it) }) Way(Icons.Plus, "Allow more") { ask.launch(wanted) }
                    Quality()
                    Way(Icons.Picture, "Albums") { pick.launch(PickVisualMediaRequest(ImageAndVideo)) }
                    Way(Icons.Video, "Video") { pick.launch(PickVisualMediaRequest(VideoOnly)) }
                    Way(Icons.File, "File") { pickFiles.launch(arrayOf("*/*")) }
                    if (onPoll != null) Way(Icons.Poll, "Poll", onPoll)
                }
            }
            val list = photos
            val may = wanted.any(context::has)
            if (list?.isEmpty() == true) Text(
                if (may) "No photos here" else "Glassenger may not see your photos. You can still choose them with the buttons above.",
                Modifier.fillMaxWidth().padding(28.dp), Type.subhead, palette.secondary, TextAlign.Center,
            )
            LazyVerticalGrid(
                GridCells.Adaptive(104.dp), Modifier.fillMaxSize().nestedScroll(panel.scroll), rememberLazyGridState(), PaddingValues(start = 3.dp, end = 3.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(list.orEmpty(), { it.uri.toString() }) { one ->
                    val at = chosen.indexOfFirst { originalOf(it) == one.uri } // also where it was edited since
                    // A video is looked at where it can also be cut.
                    Cell(one, at, { if (one.millis == null) onLook(one.uri) else editing?.open(one.uri) }) {
                        if (at >= 0) Choices.forget(listOf(chosen.removeAt(at)))
                        else if (chosen.size < MOST_PICTURES) chosen += one.uri
                        else Toast.makeText(context, "$MOST_PICTURES at most", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        // The bar with its own button is covered up here.
        AnimatedVisibility(
            panel.spread > 0.25f && chosen.isNotEmpty(), Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
            enter = fadeIn() + scaleIn(spring(0.7f, 600f), 0.7f), exit = fadeOut() + scaleOut(targetScale = 0.7f),
        ) {
            Box(Modifier.clip(CircleShape).background(palette.accentBrush).clickable(role = Role.Button, onClick = onSend).heightIn(min = 52.dp).padding(horizontal = 30.dp), Alignment.Center) {
                Text(if (chosen.size > 1) "Send ${chosen.size}" else "Send", style = Type.headline, color = palette.onAccent)
            }
        }
    }
}

@Composable
private fun Way(icon: ImageVector, name: String, go: () -> Unit) = Row(
    Modifier.clip(CircleShape).background(LocalPalette.current.fill).clickable(role = Role.Button, onClick = go).heightIn(min = 44.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Icon(icon, null, size = 18.dp, color = LocalPalette.current.control)
    Text(name, style = Type.subheadStrong, maxLines = 1)
}

/** Whether pictures and videos go out as good as they are or smaller. */
@Composable
private fun Quality() {
    val context = LocalContext.current
    val saving = Choices.saving(context)
    Row(
        Modifier.clip(CircleShape).background(LocalPalette.current.fill).clickable(role = Role.Button) {
            Choices.save(context, !saving)
            context.glassenger.prepared.again()
            Toast.makeText(context, if (!saving) "Photos and videos are sent smaller, to save data" else "Photos and videos are sent in high quality", Toast.LENGTH_SHORT).show()
        }.semantics { contentDescription = if (saving) "Quality: standard" else "Quality: high" }.heightIn(min = 44.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Text(if (saving) "SD" else "HD", style = Type.subheadStrong, maxLines = 1) }
}

@Composable
private fun Cell(shot: Shot, place: Int, onLook: () -> Unit, onTap: () -> Unit) {
    val context = LocalContext.current
    val photo = shot.uri
    val palette = LocalPalette.current
    val picture by produceState(thumbnails[photo], photo) {
        if (value == null) value = withContext(loading) { runCatching { context.contentResolver.loadThumbnail(photo, Size(320, 320), null) }.getOrNull() }?.also { thumbnails.put(photo, it) }
    }
    val on = place >= 0
    val last = remember { mutableStateOf(0) }.apply { if (on) value = place }.value // while the number goes
    val inset = animateFloatAsState(if (on) 0.86f else 1f, spring(0.7f, 700f), label = "chosen")
    val seen = animateFloatAsState(if (picture != null) 1f else 0f, tween(160), label = "seen")
    Box(
        Modifier.aspectRatio(1f).background(palette.fill).combinedClickable(role = Role.Checkbox, onLongClickLabel = "Look at it", onLongClick = onLook, onClick = onTap)
            .semantics { contentDescription = if (shot.millis == null) "Photo" else "Video, ${Measure.clock(shot.millis)}"; selected = on },
    ) {
        picture?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxSize().graphicsLayer { scaleX = inset.value; scaleY = inset.value; alpha = seen.value }, contentScale = ContentScale.Crop) }
        if (shot.millis != null) Box(Modifier.align(Alignment.BottomStart).padding(5.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 3.dp)) {
            Text(Measure.clock(shot.millis), style = Type.caption, color = Color.White, maxLines = 1)
        }
        AnimatedVisibility(on, Modifier.align(Alignment.TopEnd).padding(5.dp), enter = fadeIn() + scaleIn(spring(0.55f, 800f), 0.4f), exit = fadeOut() + scaleOut(targetScale = 0.4f)) {
            Box(Modifier.size(25.dp).clip(CircleShape).background(palette.control).border(1.5.dp, Color.White, CircleShape), Alignment.Center) {
                Text("${last + 1}", style = Type.footnoteStrong, color = if (palette.dark) Color.Black else Color.White)
            }
        }
    }
}

private val loading = Dispatchers.IO.limitedParallelism(4)
private val thumbnails = object : LruCache<Uri, Bitmap>(24 * 1024) {
    override fun sizeOf(key: Uri, value: Bitmap) = value.byteCount / 1024
}

/** A photo of the phone, or with [millis] a video of that length. */
private data class Shot(val uri: Uri, val millis: Long? = null)

/** The photos and videos of the phone that Glassenger may see, the newest first. */
private fun latest(context: Context): List<Shot> {
    val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val videos = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    val columns = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.Files.FileColumns.DURATION)
    val kinds = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"
    return context.contentResolver.query(
        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), columns, kinds, null, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC, ${MediaStore.Files.FileColumns._ID} DESC",
    )?.use { found ->
        buildList {
            while (found.moveToNext()) {
                val video = found.getInt(1) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                add(Shot(ContentUris.withAppendedId(if (video) videos else images, found.getLong(0)), if (video) found.getLong(2) else null))
            }
        }
    }.orEmpty()
}
