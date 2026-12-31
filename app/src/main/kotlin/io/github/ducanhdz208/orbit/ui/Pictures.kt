package io.github.ducanhdz208.orbit.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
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
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.core.Measure
import io.github.ducanhdz208.orbit.core.Mention
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Piece
import io.github.ducanhdz208.orbit.core.Squeeze
import io.github.ducanhdz208.orbit.core.copyAtMost
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.media.squeeze
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update

const val MOST_PICTURES = 10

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

/** Pictures or a video that are being made ready for a chat, and are no messages yet. [count] is how many there were at first, and [share] how much of a hundred is done, where that takes long. */
@Immutable
class Leaving(val key: Long, val chat: String, val pictures: List<Uri>, val count: Int = pictures.size, val share: Int? = null)

private fun OrbitApp.leave(key: Long, change: (Leaving) -> Leaving?) = leaving.update { all -> all.mapNotNull { if (it.key == key) change(it) else it } }

/**
 * Sends the pictures, each as soon as it is ready, and then the words. Those that were chosen in the chat of this [key] mostly are by now: see
 * [Prepared]. Goes on when the chat is left.
 */
fun sendPictures(context: Context, chat: String, chosen: List<Uri>, words: String, replyTo: String = "", mentions: List<Mention> = emptyList(), key: String = "") {
    val app = context.orbit
    val messenger = app.messenger
    val files = chosen.map { app.prepared.take(key, it) } // right away: in a moment nothing is chosen any more
    // Making them ready may take a moment, and until then nothing else would show that they are on their way.
    val batch = Leaving(System.nanoTime(), chat, chosen)
    app.leaving.update { it + batch }
    app.scope.launch {
        var sent = 0
        var problem: String? = null
        try {
            for ((at, one) in files.withIndex()) {
                // Android may have tidied it away, if it was chosen long ago.
                val file = one.await()?.takeIf { it.length() > 0 } ?: app.prepared.take("", chosen[at]).await()
                if (file != null) {
                    val no = messenger.sendPictures(chat, listOf(file.path), if (sent == 0) replyTo else "")
                    if (no == null) sent++ else problem = no
                    withContext(Dispatchers.IO) { file.delete() }
                }
                launch {
                    delay(150) // by now it stands in the chat itself
                    app.leave(batch.key) { left -> Leaving(left.key, chat, left.pictures.drop(1), left.count).takeIf { it.pictures.isNotEmpty() } }
                }
            }
        } catch (e: Throwable) {
            app.leave(batch.key) { null }
            throw e
        }
        if (words.isNotBlank()) messenger.send(chat, words, if (sent == 0) replyTo else "", mentions)
        val lost = chosen.size - sent
        val say = problem ?: if (lost == 1) "One picture could not be opened" else if (lost > 1) "$lost pictures could not be opened" else return@launch
        withContext(Dispatchers.Main) { Toast.makeText(context.applicationContext, say, Toast.LENGTH_LONG).show() }
    }
}

/** What is known of a picked video, GIF or file before it is read. */
private class Picked(val kind: String, val mime: String, val name: String, val bytes: Long, val poster: File?, val wide: Int, val high: Int, val frames: Float, val millis: Long)

/** Sends a picked video, GIF, or any other file. A video that is much larger than it need be is made smaller first, see [Squeeze]. */
fun sendPickedMedia(context: Context, chat: String, uri: Uri, replyTo: String = "") {
    val app = context.orbit
    val messenger = app.messenger
    app.scope.launch {
        val most = messenger.mostBytes(chat)
        val picked = withContext(Dispatchers.IO) { look(app, uri) }
        val key = System.nanoTime()
        if (picked.poster != null) app.leaving.update { it + Leaving(key, chat, listOf(Uri.fromFile(picked.poster))) }
        val file = File(app.cacheDir, "media-${System.nanoTime()}")
        val problem = try {
            val smaller = shrink(app, uri, picked, most, file) { share -> app.leave(key) { Leaving(key, chat, it.pictures, it.count, share) } }
            val scale = if (smaller == null) 1f else smaller.short / minOf(picked.wide, picked.high).toFloat()
            val said = if (smaller != null) null else withContext(Dispatchers.IO) { copy(app, uri, picked, most, file) }
            said ?: messenger.sendMedia(
                chat, listOf(
                    Piece(
                        picked.kind, file.path, if (smaller != null) "video/mp4" else picked.mime, picked.name.ifBlank { file.name }.let { if (smaller != null) it.substringBeforeLast('.') + ".mp4" else it }, picked.poster?.path.orEmpty(),
                        width = (picked.wide * scale).roundToInt(), height = (picked.high * scale).roundToInt(), duration = picked.millis, gift = true,
                    ),
                ),
                replyTo = replyTo,
            )
        } finally {
            app.scope.launch(Dispatchers.IO) {
                delay(150)
                app.leave(key) { null }
                file.delete()
                delay(5_000) // the picture of it fades away
                picked.poster?.delete()
            }
        }
        if (problem != null) withContext(Dispatchers.Main) { Toast.makeText(app, problem, Toast.LENGTH_LONG).show() }
    }
}

/** Makes a video smaller where that is worth it. Null when it goes out as it is. */
private suspend fun shrink(app: OrbitApp, uri: Uri, picked: Picked, most: Long, to: File, onShare: (Int) -> Unit): Squeeze.Plan? {
    if (picked.kind != Message.VIDEO) return null
    val network = app.getSystemService(ConnectivityManager::class.java)
    val ways = app.getSharedPreferences("sending", Context.MODE_PRIVATE)
    val upwards = runCatching { network.getNetworkCapabilities(network.activeNetwork)?.linkUpstreamBandwidthKbps }.getOrNull() ?: 0
    val plan = Squeeze.plan(picked.wide, picked.high, picked.frames, picked.millis, picked.bytes, most, upwards * 1000L, ways.getFloat("film pace", Squeeze.USUAL)) ?: return null
    val begun = SystemClock.elapsedRealtime()
    val no = squeeze(app, uri, picked.millis, plan, to, onShare)
    val took = SystemClock.elapsedRealtime() - begun
    val size = to.length()
    app.note("A video of ${picked.millis / 1000} s: ${picked.bytes / 1_000_000} MB, now ${size / 1_000_000} MB, in ${took / 1000} s" + if (no == null) "" else ", $no")
    ways.edit().putFloat("film pace", Squeeze.paceOf(picked.wide, picked.high, picked.millis, took)).apply()
    if (no == null && size in 1..most && size < picked.bytes) return plan
    to.delete()
    return null
}

/** Null when it went well, otherwise what to tell the person. */
private fun copy(app: OrbitApp, uri: Uri, picked: Picked, most: Long, to: File): String? {
    val large = "File is larger than ${Measure.size(most)}"
    if (picked.bytes > most) return large
    // What a provider says of the size need not be so, so the copy stops by itself where the file is too large.
    val size = runCatching { app.contentResolver.openInputStream(uri)?.use { input -> to.outputStream().use { input.copyAtMost(it, most) } } }.getOrNull() ?: 0
    if (size > 0) return null
    to.delete()
    return if (size < 0) large else "Could not read that file"
}

private fun look(app: OrbitApp, uri: Uri): Picked {
    val resolver = app.contentResolver
    var name = ""
    var bytes = -1L
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0).orEmpty()
                if (!c.isNull(1)) bytes = c.getLong(1)
            }
        }
    }
    if (bytes <= 0) bytes = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1
    val ending = name.ifEmpty { uri.lastPathSegment.orEmpty() }.substringAfterLast('.', "").lowercase()
    val mime = resolver.getType(uri).orEmpty().ifEmpty { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ending) ?: "application/octet-stream" }
    val kind = when {
        mime == "image/gif" || name.lowercase().endsWith(".gif") -> Message.GIF
        mime.startsWith("video/") -> Message.VIDEO
        else -> Message.FILE
    }
    var poster: File? = null
    var wide = 0
    var high = 0
    var millis = 0L
    var frames = 0f
    if (kind == Message.VIDEO) runCatching {
        MediaMetadataRetriever().use { film ->
            film.setDataSource(app, uri)
            fun number(what: Int) = film.extractMetadata(what)?.toLongOrNull() ?: 0L
            wide = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
            high = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
            // A phone that is held upright films lying down and writes beside it how it was held.
            if (number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) in listOf(90L, 270L)) wide = high.also { high = wide }
            millis = number(MediaMetadataRetriever.METADATA_KEY_DURATION)
            if (millis > 0) frames = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT) * 1000f / millis
            // As large as the other one sees it before it plays, and no larger.
            val scale = minOf(1f, POSTER / maxOf(wide, high, 1).toFloat())
            val frame = if (wide > 0 && high > 0) film.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, (wide * scale).roundToInt().coerceAtLeast(1), (high * scale).roundToInt().coerceAtLeast(1)) else film.getFrameAtTime(0)
            if (frame != null) {
                poster = File(app.cacheDir, "poster-${System.nanoTime()}.jpg").also { file -> file.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 82, it) } }
                frame.recycle()
            }
        }
    }
    return Picked(kind, mime, name, bytes, poster, wide, high, frames, millis)
}

private const val POSTER = 1280
