package io.github.ducanhdz208.glassenger.ui

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Cut
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.Piece
import io.github.ducanhdz208.glassenger.core.Squeeze
import io.github.ducanhdz208.glassenger.core.copyAtMost
import io.github.ducanhdz208.glassenger.core.wordsGoWith
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.media.Choices
import io.github.ducanhdz208.glassenger.ui.media.isVideo
import io.github.ducanhdz208.glassenger.ui.media.mimeOf
import io.github.ducanhdz208.glassenger.ui.media.moves
import io.github.ducanhdz208.glassenger.ui.media.squeeze
import io.github.ducanhdz208.glassenger.ui.media.stillOf
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How many can be chosen at once. They go out one by one, and stand in the chat in blocks of ten. */
const val MOST_PICTURES = 30

/** What was chosen and not sent yet. While the photos are open, they show it themselves. */
@Composable
fun ChosenPictures(chosen: SnapshotStateList<Uri>, shown: Boolean) {
    val context = LocalContext.current
    // Stays while the row closes.
    val last = remember { mutableStateOf(emptyList<Uri>()) }.apply { if (chosen.isNotEmpty()) value = chosen.toList() }.value
    AnimatedVisibility(shown && chosen.isNotEmpty(), enter = expandVertically(spring(0.86f, 480f)) + fadeIn(), exit = shrinkVertically(spring(1f, 700f)) + fadeOut()) {
        Column {
            LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(if (chosen.isEmpty()) last else chosen, { it.toString() }) { one ->
                    Box(Modifier.animateItem().size(84.dp).clip(RoundedRectangle(18.dp)).background(LocalPalette.current.fill)) {
                        ChosenThumbnail(one, Modifier.size(84.dp))
                        PhotoEditButton(one)
                        Box(
                            Modifier.align(Alignment.TopEnd).size(40.dp).clickable(null, null, role = Role.Button) { chosen -= one; Choices.forget(listOf(one)) }.semantics { contentDescription = "Leave this one out" }, Alignment.TopEnd,
                        ) {
                            Box(Modifier.padding(5.dp).size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), Alignment.Center) {
                                Icon(Icons.Cross, null, size = 13.dp, color = Color.White)
                            }
                        }
                    }
                }
            }
            val only = chosen.singleOrNull()
            if (only != null && context.glassenger.messenger.mayOnce && (!moves(context, only) || isVideo(context, only))) OnceChip(only, Modifier.padding(start = 12.dp, top = 8.dp))
        }
    }
}

/** How much of a hundred is done. With [stop] a tap ends it. */
@Composable
internal fun Stopping(share: Int, stop: (() -> Unit)?) = Box(
    Modifier.heightIn(min = 48.dp).then(if (stop == null) Modifier else Modifier.clickable(null, null, role = Role.Button, onClickLabel = "Stop", onClick = stop)), Alignment.Center,
) {
    Row(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.56f)).padding(horizontal = 10.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        if (stop != null) Icon(Icons.Cross, null, size = 11.dp, color = Color.White)
        Text("$share%", style = Type.caption, color = Color.White, maxLines = 1)
    }
}

/** A small picture of something that is chosen. A video shows a still of it. */
@Composable
internal fun ChosenThumbnail(one: Uri, modifier: Modifier) {
    val context = LocalContext.current
    val video = remember(one) { isVideo(context, one) }
    if (!video) return AsyncImage(one, "Chosen picture", modifier, contentScale = ContentScale.Crop)
    val still by produceState<Bitmap?>(null, one) { value = withContext(Dispatchers.IO) { stillOf(context, one) } }
    Box(modifier, Alignment.Center) {
        still?.let { Image(remember(it) { it.asImageBitmap() }, "Chosen video", Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), Alignment.Center) { Icon(Icons.Play, null, size = 13.dp, color = Color.White) }
    }
}

/** Whether what is chosen may be looked at one time only. */
@Composable
internal fun OnceChip(one: Uri, modifier: Modifier = Modifier, onDark: Boolean = false) {
    val palette = LocalPalette.current
    val on = one in Choices.once
    val rest = if (onDark) Color.White.copy(alpha = 0.18f) else palette.fill
    val fill by animateColorAsState(if (on) (if (onDark) Color.White else palette.control) else rest, spring(1f, 700f), label = "once")
    val ink = if (on) (if (onDark || palette.dark) Color.Black else Color.White) else if (onDark) Color.White else palette.ink
    Row(
        modifier.heightIn(min = 48.dp).clip(CircleShape).background(fill).toggleable(on, role = Role.Switch) { if (it) Choices.once += one else Choices.once -= one }.padding(horizontal = 16.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Icon(if (on) Icons.Check else Icons.Timer, null, size = 17.dp, color = ink)
        Text("View once", style = Type.subheadStrong, color = ink, maxLines = 1)
    }
}

/**
 * Pictures or a video that are being made ready for a chat, and are no messages yet. [count] is how many there were at first, and [share] how much of
 * a hundred is done, where that takes long. [stop] ends what takes long.
 */
@Immutable
class Leaving(val key: Long, val chat: String, val pictures: List<Uri>, val count: Int = pictures.size, val share: Int? = null, val stop: (() -> Unit)? = null) {
    fun with(pictures: List<Uri> = this.pictures, share: Int? = this.share, stop: (() -> Unit)? = this.stop) = Leaving(key, chat, pictures, count, share, stop)
}

private fun GlassengerApp.leave(key: Long, change: (Leaving) -> Leaving?) = leaving.update { all -> all.mapNotNull { if (it.key == key) change(it) else it } }

private const val STOPPED = "stopped"
private const val UNOPENED = "unopened"

/**
 * Sends what was chosen, each as soon as it is ready, in the order in which it was chosen. The words go with it: on the first picture, or behind
 * the last one in an encrypted chat. Pictures that were chosen in the chat of this [key] mostly are ready by now: see [Prepared]. Goes on when the
 * chat is left.
 */
fun sendPictures(context: Context, chat: String, chosen: List<Uri>, words: String, replyTo: String = "", mentions: List<Mention> = emptyList(), key: String = "") {
    val app = context.glassenger
    val messenger = app.messenger
    val all = chosen.toList()
    // A chat that is not in the list yet is new, and new ones are encrypted.
    val encrypted = messenger.chats.value?.firstOrNull { it.id == chat }?.encrypted != false
    val once = all.singleOrNull()?.let { it in Choices.once } == true && messenger.mayOnce
    val moving = all.map { moves(app, it) }
    val cuts = all.map { Choices.cuts[it] }
    val files = all.mapIndexed { at, one -> if (moving[at]) null else app.prepared.take(key, one) } // right away: in a moment nothing is chosen any more
    Choices.forget(all)
    // Making them ready may take a moment, and until then nothing else would show that they are on their way.
    val batch = Leaving(System.nanoTime(), chat, all)
    app.leaving.update { it + batch }
    app.scope.launch {
        var sent = 0
        var unopened = 0
        var told = words.isBlank()
        var problem: String? = null
        val posters = ArrayList<File>()
        try {
            // A video can't be shown where pictures are, so its still stands there.
            withContext(Dispatchers.IO) {
                for ((at, one) in all.withIndex()) if (moving[at] && isVideo(app, one)) {
                    val still = stillOf(app, one, 480) ?: continue
                    val file = File(app.cacheDir, "poster-${System.nanoTime()}.jpg").also { file -> file.outputStream().use { still.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
                    posters += file
                    app.leave(batch.key) { left -> left.with(pictures = left.pictures.map { if (it == one) Uri.fromFile(file) else it }) }
                }
            }
            for ((at, one) in all.withIndex()) {
                val carries = !told && at >= wordsGoWith(all.size, encrypted) && (encrypted || sent == 0)
                val answer = if (sent == 0) replyTo else ""
                var carried = carries
                val no = if (moving[at]) {
                    val work = async {
                        sendOne(app, messenger, chat, one, cuts[at], if (carries) words else "", answer, if (carries) mentions else emptyList(), once) { share ->
                            app.leave(batch.key) { it.with(share = share) }
                        }
                    }
                    app.leave(batch.key) { it.with(stop = { work.cancel() }) }
                    try {
                        work.await()
                    } catch (e: CancellationException) {
                        if (!isActive) throw e
                        STOPPED // only this one was stopped, and the others still go
                    } finally {
                        app.leave(batch.key) { Leaving(it.key, it.chat, it.pictures, it.count) }
                    }
                } else {
                    // Android may have tidied it away, if it was chosen long ago.
                    val file = files[at]?.await()?.takeIf { it.length() > 0 } ?: app.prepared.take("", one).await()
                    if (file == null) UNOPENED else {
                        val no = when {
                            once -> messenger.sendMedia(chat, listOf(Piece(Message.PHOTO, file.path, if (file.extension == "png") "image/png" else "image/jpeg", once = true)), if (carries) words else "", answer, if (carries) mentions else emptyList())
                            carries -> messenger.sendPicturesWith(chat, listOf(file.path), words, answer, mentions)?.let {
                                carried = false // the words follow by themselves then, rather than being lost
                                messenger.sendPictures(chat, listOf(file.path), answer)
                            }
                            else -> messenger.sendPictures(chat, listOf(file.path), answer)
                        }
                        withContext(Dispatchers.IO) { file.delete() }
                        no
                    }
                }
                when (no) {
                    null -> { sent++; if (carried) told = true }
                    UNOPENED -> unopened++
                    STOPPED -> Unit
                    else -> problem = no
                }
                launch {
                    delay(150) // by now it stands in the chat itself
                    app.leave(batch.key) { left -> left.with(pictures = left.pictures.drop(1)).takeIf { it.pictures.isNotEmpty() } }
                }
            }
        } catch (e: Throwable) {
            app.leave(batch.key) { null }
            throw e
        } finally {
            app.scope.launch(Dispatchers.IO) {
                delay(5_000) // the picture of it fades away
                posters.forEach { it.delete() }
            }
        }
        if (!told) messenger.send(chat, words, if (sent == 0) replyTo else "", mentions)
        val say = problem ?: if (unopened == 1) "One picture could not be opened" else if (unopened > 1) "$unopened pictures could not be opened" else return@launch
        withContext(Dispatchers.Main) { Toast.makeText(context.applicationContext, say, Toast.LENGTH_LONG).show() }
    }
}

/** What is known of a picked video, GIF or file before it is read. */
private class Picked(val kind: String, val mime: String, val name: String, val bytes: Long, val poster: File?, val wide: Int, val high: Int, val frames: Float, val millis: Long)

/** What was last picked to be sent by itself in each chat, so that several files arrive in the order in which they were chosen. */
private val turns = ConcurrentHashMap<String, Job>()

/** Sends a picked video, GIF, or any other file. A video that is much larger than it need be is made smaller first, see [Squeeze]. */
fun sendPickedMedia(context: Context, chat: String, uri: Uri, replyTo: String = "") {
    val app = context.glassenger
    val messenger = app.messenger
    val cut = Choices.cuts[uri]
    Choices.forget(listOf(uri))
    val before = turns[chat]
    val job = app.scope.launch(start = CoroutineStart.LAZY) {
        val self = currentCoroutineContext().job
        val key = System.nanoTime()
        val problem = try {
            sendOne(
                app, messenger, chat, uri, cut, "", replyTo, emptyList(), once = false, before,
                onPoster = { poster -> app.leaving.update { it + Leaving(key, chat, listOf(Uri.fromFile(poster)), stop = { self.cancel() }) } },
            ) { share -> app.leave(key) { it.with(share = share) } }
        } finally {
            app.scope.launch {
                delay(150)
                app.leave(key) { null }
            }
        }
        if (problem != null) withContext(Dispatchers.Main) { Toast.makeText(app, problem, Toast.LENGTH_LONG).show() }
    }
    turns[chat] = job
    job.invokeOnCompletion { turns.remove(chat, job) }
    job.start()
}

/** Makes one video, GIF or file ready and hands it over, after what was picked [before] it. Null when it went well. */
private suspend fun sendOne(
    app: GlassengerApp, messenger: Messenger, chat: String, uri: Uri, cut: Cut?, words: String, replyTo: String, mentions: List<Mention>, once: Boolean,
    before: Job? = null, onPoster: (File) -> Unit = {}, onShare: (Int) -> Unit,
): String? {
    val most = messenger.mostBytes(chat)
    val picked = withContext(Dispatchers.IO) { look(app, uri, cut?.from ?: 0) }
    picked.poster?.let(onPoster)
    val file = File(app.cacheDir, "media-${System.nanoTime()}")
    try {
        val piece = cut?.takeIf { picked.kind == Message.VIDEO && !it.whole(picked.millis) }
        val (smaller, failed) = shrink(app, uri, picked, piece, most, file, onShare)
        // Who has cut something off does not want it to be sent after all.
        if (smaller == null && piece != null) return failed
        val scale = if (smaller == null) 1f else smaller.short / minOf(picked.wide, picked.high).toFloat()
        if (smaller == null) withContext(Dispatchers.IO) { copy(app, uri, picked, most, file) }?.let { return it }
        currentCoroutineContext().ensureActive()
        before?.join()
        return messenger.sendMedia(
            chat, listOf(
                Piece(
                    picked.kind, file.path, if (smaller != null) "video/mp4" else picked.mime, picked.name.ifBlank { file.name }.let { if (smaller != null) it.substringBeforeLast('.') + ".mp4" else it }, picked.poster?.path.orEmpty(),
                    width = (picked.wide * scale).roundToInt(), height = (picked.high * scale).roundToInt(), duration = piece?.length ?: picked.millis, gift = true, once = once && picked.kind == Message.VIDEO,
                ),
            ),
            words, replyTo, mentions,
        )
    } finally {
        app.scope.launch(Dispatchers.IO) {
            delay(150)
            file.delete()
            delay(5_000) // the picture of it fades away
            picked.poster?.delete()
        }
    }
}

/**
 * Makes a video smaller where that is worth it, or writes anew what [cut] leaves of it. The plan is null when it goes out as it is, or, with a
 * [cut], when it could not be done, and then the words say why.
 */
private suspend fun shrink(app: GlassengerApp, uri: Uri, picked: Picked, cut: Cut?, most: Long, to: File, onShare: (Int) -> Unit): Pair<Squeeze.Plan?, String> {
    val none = null to "The video could not be cut"
    if (picked.kind != Message.VIDEO) return none
    val network = app.getSystemService(ConnectivityManager::class.java)
    val ways = app.getSharedPreferences("sending", Context.MODE_PRIVATE)
    val upwards = runCatching { network.getNetworkCapabilities(network.activeNetwork)?.linkUpstreamBandwidthKbps }.getOrNull() ?: 0
    val millis = cut?.length ?: picked.millis
    val bytes = if (cut == null || picked.millis <= 0) picked.bytes else picked.bytes * millis / picked.millis
    val plan = Squeeze.plan(picked.wide, picked.high, picked.frames, millis, bytes, most, upwards * 1000L, ways.getFloat("film pace", Squeeze.USUAL), Choices.saving(app))
        ?: if (cut == null) return none else Squeeze.keep(picked.wide, picked.high, millis, bytes)
    onShare(0)
    val begun = SystemClock.elapsedRealtime()
    val no = squeeze(app, uri, millis, plan, to, cut, onShare)
    val took = SystemClock.elapsedRealtime() - begun
    val size = to.length()
    app.note("A video of ${millis / 1000} s: ${picked.bytes / 1_000_000} MB, now ${size / 1_000_000} MB, in ${took / 1000} s" + if (no == null) "" else ", $no")
    ways.edit().putFloat("film pace", Squeeze.paceOf(picked.wide, picked.high, millis, took)).apply()
    if (no == null && size in 1..most && (cut != null || size < picked.bytes)) return plan to ""
    to.delete()
    return if (no == null && size > most) null to "File is larger than ${Measure.size(most)}" else none
}

/** Null when it went well, otherwise what to tell the person. */
private fun copy(app: GlassengerApp, uri: Uri, picked: Picked, most: Long, to: File): String? {
    val large = "File is larger than ${Measure.size(most)}"
    if (picked.bytes > most) return large
    // What a provider says of the size need not be so, so the copy stops by itself where the file is too large.
    val size = runCatching { app.contentResolver.openInputStream(uri)?.use { input -> to.outputStream().use { input.copyAtMost(it, most) } } }.getOrNull() ?: 0
    if (size > 0) return null
    to.delete()
    return if (size < 0) large else "Could not read that file"
}

/** [from] is where the still of a video is taken, in thousandths of a second. */
private fun look(app: GlassengerApp, uri: Uri, from: Long): Picked {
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
    val mime = mimeOf(app, uri).ifEmpty { "application/octet-stream" }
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
            val option = if (from > 0) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            val frame = if (wide > 0 && high > 0) film.getScaledFrameAtTime(from * 1000, option, (wide * scale).roundToInt().coerceAtLeast(1), (high * scale).roundToInt().coerceAtLeast(1)) else film.getFrameAtTime(from * 1000, option)
            if (frame != null) {
                poster = File(app.cacheDir, "poster-${System.nanoTime()}.jpg").also { file -> file.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 82, it) } }
                frame.recycle()
            }
        }
    }
    return Picked(kind, mime, name, bytes, poster, wide, high, frames, millis)
}

private const val POSTER = 1280
