package io.github.ducanhdz208.orbit.ui.media

import android.content.Intent
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Measure
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.rememberAddress
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import io.github.ducanhdz208.orbit.ui.theme.ownBubble
import io.github.ducanhdz208.orbit.ui.theme.ownWords
import io.github.ducanhdz208.orbit.ui.theme.theirBubble
import kotlinx.coroutines.launch
import java.io.File

/** An animated GIF or WebP message: animates image GIFs/WebPs via Coil AnimatedImageDecoder and loops MP4 GIFs silently via TextureView. */
@Composable
fun GifBubble(
    chat: Chat,
    message: Message,
    shape: Shape,
    onMenu: () -> Unit,
) {
    val app = LocalContext.current.orbit
    val palette = LocalPalette.current
    val isVideoGif = message.mime.startsWith("video/", ignoreCase = true)
    val posterAddr = if (message.url.isNotEmpty()) rememberAddress(chat, message) else null
    var downloaded by remember(message.id) { mutableStateOf<String?>(null) }
    var failed by remember(message.id) { mutableStateOf(false) }
    var tries by remember(message.id) { mutableIntStateOf(0) }
    var ratio by remember(message.id, message.width, message.height) {
        mutableFloatStateOf(
            if (message.width > 0 && message.height > 0) (message.width / message.height.toFloat()).coerceIn(0.55f, 2.2f) else 1.25f,
        )
    }

    val needsFileFetch = isVideoGif || message.url.isEmpty()
    LaunchedEffect(chat.id, message.id, needsFileFetch, tries) {
        if (!needsFileFetch || downloaded != null) return@LaunchedEffect
        failed = false
        val fetched = app.messenger.file(chat.id, message.id)
        if (fetched.path != null) downloaded = fetched.path else failed = true
    }

    val wide = if (ratio >= 1f) 232.dp else (260.dp * ratio).coerceIn(148.dp, 224.dp)
    val imageUrl = when {
        isVideoGif -> posterAddr?.value
        message.url.isNotEmpty() -> posterAddr?.value
        downloaded != null -> "file://$downloaded"
        else -> null
    }

    Box(
        Modifier.width(wide)
            .aspectRatio(ratio)
            .clip(shape)
            .background(palette.fill)
            .border(0.7.dp, palette.rule, shape)
            .combinedClickable(
                onLongClick = onMenu,
                onClick = {
                    if (failed) tries++
                    else if (posterAddr != null && posterAddr.value == "") posterAddr.again()
                },
            ),
        Alignment.Center,
    ) {
        if (!imageUrl.isNullOrEmpty()) {
            AsyncImage(
                rememberPicture(imageUrl),
                "GIF",
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { state ->
                    if (message.width <= 0 || message.height <= 0) {
                        val sz = state.painter.intrinsicSize
                        if (sz.width > 0f && sz.height > 0f) ratio = (sz.width / sz.height).coerceIn(0.55f, 2.2f)
                    }
                },
            )
        }
        if (isVideoGif && downloaded != null) {
            LoopingGifVideo(downloaded!!, Modifier.fillMaxSize())
        }
        if (imageUrl.isNullOrEmpty() && (!isVideoGif || downloaded == null)) {
            Text(
                if (failed || posterAddr?.value == "") "Tap to load GIF" else "Loading GIF…",
                style = Type.footnote,
                color = palette.secondary,
            )
        }
        Box(
            Modifier.align(Alignment.BottomStart)
                .padding(8.dp)
                .clip(Capsule())
                .background(Color.Black.copy(alpha = 0.52f))
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text("GIF", style = Type.caption, color = Color.White)
        }
    }
}

@Composable
private fun LoopingGifVideo(path: String, modifier: Modifier) {
    val playerRef = remember(path) { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(path) {
        onDispose {
            runCatching { playerRef.value?.release() }
            playerRef.value = null
        }
    }
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        runCatching {
                            val mp = MediaPlayer().apply {
                                setDataSource(path)
                                setSurface(Surface(st))
                                isLooping = true
                                setVolume(0f, 0f)
                                setOnPreparedListener { start() }
                                prepareAsync()
                            }
                            playerRef.value = mp
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        runCatching { playerRef.value?.release() }
                        playerRef.value = null
                        return true
                    }
                }
            }
        },
        modifier = modifier,
    )
}

/** A video message in the chat: poster thumbnail, duration pill, download progress, and tap-to-play. */
@Composable
fun VideoBubble(
    chat: Chat,
    message: Message,
    shape: Shape,
    onMenu: () -> Unit,
    onPlay: () -> Unit,
) {
    val app = LocalContext.current.orbit
    val palette = LocalPalette.current
    val progress by app.messenger.progress.collectAsStateWithLifecycle()
    val pct = progress[message.id]
    val address = rememberAddress(chat, message)
    val ratio = if (message.width > 0 && message.height > 0) (message.width / message.height.toFloat()).coerceIn(0.55f, 1.9f) else 0.78f
    val wide = if (ratio >= 1f) 244.dp else (300.dp * ratio).coerceIn(160.dp, 224.dp)

    Box(
        Modifier.width(wide)
            .aspectRatio(ratio)
            .clip(shape)
            .background(palette.fill)
            .border(0.7.dp, palette.rule, shape)
            .combinedClickable(onLongClick = onMenu, onClick = onPlay),
        Alignment.Center,
    ) {
        val poster = address.value
        if (!poster.isNullOrEmpty()) {
            AsyncImage(rememberPicture(poster), "Video", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Box(
            Modifier.size(48.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.56f)),
            Alignment.Center,
        ) {
            if (pct != null) {
                Text(if (pct < 0) "…" else "$pct%", style = Type.caption, color = Color.White)
            } else {
                Icon(Icons.Play, "Play video", size = 20.dp, color = Color.White)
            }
        }
        if (message.duration > 0) {
            Box(
                Modifier.align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(Capsule())
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(Measure.clock(message.duration), style = Type.caption, color = Color.White)
            }
        }
    }
}

/** A file attachment in the chat: extension badge, filename, size, and tap to download & open or save. */
@Composable
fun FileBubble(
    chat: Chat,
    message: Message,
    shape: Shape,
    onMenu: () -> Unit,
    onOpen: () -> Unit,
) {
    val app = LocalContext.current.orbit
    val palette = LocalPalette.current
    val progress by app.messenger.progress.collectAsStateWithLifecycle()
    val pct = progress[message.id]
    val title = message.name.ifBlank { message.text.ifBlank { "File" } }
    val ext = Measure.ending(title, message.mime)
    val sizeLabel = Measure.size(message.size)
    val subtitle = listOfNotNull(ext.takeIf { it.isNotEmpty() }, sizeLabel.takeIf { it.isNotEmpty() }).joinToString(" · ")
    val surface = if (message.mine) Modifier.clip(shape).ownBubble() else Modifier.clip(shape).theirBubble()
    val ink = if (message.mine) ownWords.second else palette.ink
    val secondary = if (message.mine) ownWords.second.copy(alpha = 0.72f) else palette.secondary

    Row(
        surface.widthIn(min = 180.dp, max = 264.dp)
            .combinedClickable(onLongClick = onMenu, onClick = onOpen)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp)
                .clip(CircleShape)
                .background(ink.copy(alpha = 0.14f)),
            Alignment.Center,
        ) {
            if (pct != null) {
                Text(if (pct < 0) "…" else "$pct%", style = Type.caption, color = ink)
            } else {
                Icon(Icons.File, null, size = 19.dp, color = ink)
            }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
            Text(title, style = Type.subheadStrong, color = ink, maxLines = 2)
            if (subtitle.isNotEmpty()) Text(subtitle, style = Type.caption, color = secondary, maxLines = 1)
        }
    }
}

/** Opens a downloaded file via FileProvider, blocking direct execution of APK/shell payloads. */
fun openDownloadedFile(context: android.content.Context, message: Message, path: String) {
    val file = File(path)
    if (!file.exists()) return
    val name = message.name.ifBlank { file.name }
    if (Measure.runs(name, message.mime)) {
        Toast.makeText(context, "Orbit does not open executable files directly", Toast.LENGTH_LONG).show()
        return
    }
    val cacheCopy = File(File(context.cacheDir, "shared").apply { mkdirs() }, name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
    runCatching { file.copyTo(cacheCopy, overwrite = true) }.onFailure { return }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", cacheCopy)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, message.mime.ifBlank { "*/*" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, "Nothing on this phone opens that", Toast.LENGTH_SHORT).show()
    }
}

/** Full-screen in-app video player with Save and Share actions. */
@Composable
fun VideoPlayerOverlay(video: Pair<Message, String>?, onClose: () -> Unit) {
    AnimatedVisibility(video != null, enter = fadeIn(), exit = fadeOut()) {
        val current = video ?: return@AnimatedVisibility
        val message = current.first
        val path = current.second
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var playing by remember(path) { mutableStateOf(true) }

        BackHandler(true, onClose)
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setVideoURI(Uri.fromFile(File(path)))
                        setOnPreparedListener { mp: MediaPlayer ->
                            mp.isLooping = false
                            start()
                            playing = true
                        }
                        setOnCompletionListener { playing = false }
                    }
                },
                Modifier.fillMaxSize().navigationBarsPadding(),
            )
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically,
            ) {
                CircleOverlayButton(Icons.Cross, "Close", onClose)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircleOverlayButton(Icons.Save, "Save") {
                        scope.launch { saveMediaToDevice(context, path, message.mime.ifBlank { "video/mp4" }, message.name) }
                    }
                    CircleOverlayButton(Icons.Share, "Share") {
                        scope.launch { shareMedia(context, path, message.mime.ifBlank { "video/mp4" }, message.name) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CircleOverlayButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Icon(icon, null, size = 17.dp, color = Color.White)
    }
}
