package io.github.ducanhdz208.orbit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Measure
import io.github.ducanhdz208.orbit.core.Mention
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Piece
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update

const val MOST_PICTURES = 10
private const val LONGEST = 4096

/** What was chosen and not sent yet. While the photos are open, they show it themselves. */
@Composable
fun ChosenPictures(chosen: SnapshotStateList<Uri>, shown: Boolean) {
    // Stays while the row closes.
    val last = remember { mutableStateOf(emptyList<Uri>()) }.apply { if (chosen.isNotEmpty()) value = chosen.toList() }.value
    AnimatedVisibility(shown && chosen.isNotEmpty(), enter = expandVertically(spring(0.86f, 480f)) + fadeIn(), exit = shrinkVertically(spring(1f, 700f)) + fadeOut()) {
        LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(if (chosen.isEmpty()) last else chosen, { it.toString() }) { one ->
                Box(Modifier.animateItem().size(84.dp).clip(RoundedRectangle(18.dp)).background(LocalPalette.current.fill)) {
                    AsyncImage(one, "Chosen picture", Modifier.size(84.dp), contentScale = ContentScale.Crop)
                    PhotoEditButton(one)
                    Box(
                        Modifier.align(Alignment.TopEnd).size(40.dp).clickable(null, null, role = Role.Button) { chosen -= one }.semantics { contentDescription = "Leave this one out" }, Alignment.TopEnd,
                    ) {
                        Box(Modifier.padding(5.dp).size(24.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f)), Alignment.Center) {
                            Icon(Icons.Cross, null, size = 13.dp, color = androidx.compose.ui.graphics.Color.White)
                        }
                    }
                }
            }
        }
    }
}

/** Pictures that are being made ready for a chat, and are no messages yet. */
@Immutable
class Leaving(val key: Long, val chat: String, val pictures: List<Uri>)

/** More at a time would need too much memory: a photo of a phone takes some 50 MB while it is open. */
private val two = Dispatchers.IO.limitedParallelism(2)

/** Makes the pictures ready and sends them, then the words. Goes on when the chat is left. */
fun sendPictures(context: Context, chat: String, chosen: List<Uri>, words: String, replyTo: String = "", mentions: List<Mention> = emptyList()) {
    val app = context.orbit
    val messenger = app.messenger
    // Making them ready takes a moment for each, and until then nothing else would show that they are on their way.
    val batch = Leaving(System.nanoTime(), chat, chosen)
    app.leaving.update { it + batch }
    app.scope.launch {
        val files = try {
            withContext(two) {
                chosen.mapIndexed { index, uri ->
                    async { runCatching { ready(context, uri, index) }.onFailure { app.note("A picture could not be opened: ${it.javaClass.simpleName}") }.getOrNull() }
                }.awaitAll().filterNotNull()
            }
        } catch (e: Throwable) {
            app.leaving.update { it - batch }
            throw e
        }
        val problem = if (files.isEmpty()) null else messenger.sendPictures(chat, files.map { it.path }, replyTo)
        launch {
            delay(150) // by now they stand in the chat themselves
            app.leaving.update { it - batch }
        }
        withContext(Dispatchers.IO) { files.forEach { it.delete() } }
        if (words.isNotBlank()) messenger.send(chat, words, if (files.isEmpty()) replyTo else "", mentions)
        val lost = chosen.size - files.size
        val say = problem ?: if (lost == 1) "One picture could not be opened" else if (lost > 1) "$lost pictures could not be opened" else return@launch
        withContext(Dispatchers.Main) { Toast.makeText(context.applicationContext, say, Toast.LENGTH_LONG).show() }
    }
}

/** Copies a picked video, GIF, or arbitrary file to cache, builds its [Piece], checks chat size limit, and sends it. */
fun sendPickedMedia(context: Context, chat: String, uri: Uri, replyTo: String = "") {
    val app = context.orbit
    val messenger = app.messenger
    app.scope.launch {
        val most = messenger.mostBytes(chat)
        val built = withContext(Dispatchers.IO) { preparePickedPiece(context, uri, most) }
        val piece = built.first
        if (piece == null) {
            withContext(Dispatchers.Main) { Toast.makeText(context.applicationContext, built.second, Toast.LENGTH_LONG).show() }
            return@launch
        }
        val err = messenger.sendMedia(chat, listOf(piece), replyTo = replyTo)
        withContext(Dispatchers.IO) {
            File(piece.file).delete()
            if (piece.poster.isNotEmpty()) File(piece.poster).delete()
        }
        if (err != null) {
            withContext(Dispatchers.Main) { Toast.makeText(context.applicationContext, err, Toast.LENGTH_LONG).show() }
        }
    }
}

private fun preparePickedPiece(context: Context, uri: Uri, mostBytes: Long): Pair<Piece?, String> {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri).orEmpty().ifEmpty { "application/octet-stream" }
    var displayName = ""
    var reportedSize = -1L
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                displayName = c.getString(0).orEmpty()
                if (!c.isNull(1)) reportedSize = c.getLong(1)
            }
        }
    }
    if (reportedSize > mostBytes) {
        return null to "File is larger than ${Measure.size(mostBytes)}"
    }
    val kind = when {
        mime == "image/gif" || displayName.lowercase().endsWith(".gif") -> Message.GIF
        mime.startsWith("video/") -> Message.VIDEO
        else -> Message.FILE
    }
    val temp = File(context.cacheDir, "media-${System.nanoTime()}")
    val copied = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { out -> input.copyTo(out) }
            temp.length()
        } ?: -1L
    }.getOrDefault(-1L)
    if (copied <= 0L) {
        temp.delete()
        return null to "Could not read that file"
    }
    if (copied > mostBytes) {
        temp.delete()
        return null to "File is larger than ${Measure.size(mostBytes)}"
    }
    var posterPath = ""
    var width = 0
    var height = 0
    var duration = 0L
    if (kind == Message.VIDEO) {
        runCatching {
            MediaMetadataRetriever().use { mmr ->
                mmr.setDataSource(context, uri)
                width = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                height = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                // A phone that is held upright films lying down and writes beside it how it was held.
                if (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() in setOf(90, 270)) width = height.also { height = width }
                duration = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val frame = mmr.getFrameAtTime(0)
                if (frame != null) {
                    val posterFile = File(context.cacheDir, "poster-${System.nanoTime()}.jpg")
                    posterFile.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                    posterPath = posterFile.path
                    frame.recycle()
                }
            }
        }
    }
    return Piece(
        kind = kind,
        file = temp.path,
        mime = mime,
        name = displayName.ifBlank { temp.name },
        poster = posterPath,
        width = width,
        height = height,
        duration = duration,
    ) to ""
}

/** Upright, not larger than anybody needs, and as a new file: where and with what it was taken stays on the phone. */
private fun ready(context: Context, uri: Uri, index: Int): File {
    val opened = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = max(info.size.width, info.size.height)
        if (longest > LONGEST) decoder.setTargetSize(max(1, (info.size.width * (LONGEST / longest.toFloat())).roundToInt()), max(1, (info.size.height * (LONGEST / longest.toFloat())).roundToInt()))
    }
    // A JPEG can't be seen through, and what was clear would turn black.
    val solid = if (!opened.hasAlpha()) opened else Bitmap.createBitmap(opened.width, opened.height, Bitmap.Config.ARGB_8888).also { Canvas(it).run { drawColor(Color.WHITE); drawBitmap(opened, 0f, 0f, null) } }
    return File(context.cacheDir, "outgoing-${System.nanoTime()}-$index.jpg").also { file -> file.outputStream().use { solid.compress(Bitmap.CompressFormat.JPEG, 95, it) } }
}
