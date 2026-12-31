package io.github.ducanhdz208.glassenger.share

import android.content.Context
import android.net.Uri
import io.github.ducanhdz208.glassenger.ui.media.Choices
import io.github.ducanhdz208.glassenger.ui.media.squeeze
import android.os.SystemClock
import android.net.ConnectivityManager
import android.media.MediaMetadataRetriever
import android.graphics.Bitmap
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Piece
import io.github.ducanhdz208.glassenger.core.Sharing
import io.github.ducanhdz208.glassenger.core.Squeeze
import io.github.ducanhdz208.glassenger.core.copyAtMost
import io.github.ducanhdz208.glassenger.ui.Leaving
import io.github.ducanhdz208.glassenger.ui.MOST_PICTURES
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.roundToInt

/** One file of what was shared, as far as the app that has it tells. */
class Carried(val uri: Uri, val mime: String, val name: String, val size: Long) {
    // A GIF keeps moving only as a file of its own.
    val picture: Boolean get() = mime.startsWith("image/") && mime != "image/gif" && !name.endsWith(".gif", true)
    val video: Boolean get() = mime.startsWith("video/")
}

fun describe(context: Context, uri: Uri): Carried {
    var name = ""
    var size = 0L
    // An app that does not tell is no reason not to send its file.
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { row ->
            if (row.moveToFirst()) {
                name = row.getString(0).orEmpty()
                if (!row.isNull(1)) size = row.getLong(1)
            }
        }
    }
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()).orEmpty()
    return Carried(uri, mime, name.ifBlank { uri.lastPathSegment?.substringAfterLast('/') ?: "File" }, size)
}

/** A copy of one shared file. It is Glassenger's own, and stays when the leave to read that of the other app has ended. */
class Held(val file: File, val name: String, val mime: String, val picture: Boolean, val video: Boolean)

/**
 * Copies what was shared, while it may still be read. [most] is the largest that one of the chosen chats takes. Gives the copies, and
 * what to tell the person about those that are not among them.
 */
suspend fun hold(context: Context, shared: List<Uri>, most: Long): Pair<List<Held>, String?> = withContext(Dispatchers.IO) {
    val all = shared.map { describe(context, it) }
    val taken = Sharing.atMost(all, MOST_PICTURES) { it.picture }
    var problem = if (taken.size < all.size) "Only the first $MOST_PICTURES pictures were sent" else null
    val held = ArrayList<Held>()
    try {
        for ((at, one) in taken.withIndex()) {
            ensureActive()
            // Pictures and videos may be made smaller before they go out.
            val limit = if (one.picture) LARGEST_PICTURE else if (one.video) LARGEST_VIDEO else most
            val ending = one.name.substringAfterLast('.', "").takeIf { it.length in 1..8 && it.all(Char::isLetterOrDigit) } ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(one.mime)
            val file = File(context.cacheDir, "outgoing-${System.nanoTime()}-$at" + if (ending == null) "" else ".$ending")
            val size = runCatching { context.contentResolver.openInputStream(one.uri)?.use { input -> file.outputStream().use { input.copyAtMost(it, limit) } } }.getOrNull() ?: 0
            if (size > 0) held += Held(file, one.name, one.mime, one.picture, one.video)
            else {
                file.delete()
                problem = if (size < 0) "File is larger than ${Measure.size(limit)}" else "Could not read that file"
            }
        }
        ensureActive()
    } catch (e: CancellationException) {
        held.forEach { it.file.delete() }
        throw e
    }
    held to problem
}

/**
 * Sends to each of the [chats] of [account] what was held, in its order, with [words] along. Each file is made ready once for all of
 * them. Null when it is on its way everywhere, otherwise what to tell the person.
 */
suspend fun deliver(app: GlassengerApp, account: String, chats: List<String>, held: List<Held>, words: List<String>): String? {
    val messenger = app.accounts.messenger(account)
    var problem: String? = null
    val made = ArrayList<File>() // what goes once all chats have it
    val began = System.nanoTime()
    val rows = chats.mapIndexed { at, chat -> Leaving(began + at, chat, held.filter(Held::picture).map { one -> Uri.fromFile(one.file) }) }
    app.accounts.hold(account)
    try {
        app.leaving.update { all -> all + rows.filter { it.pictures.isNotEmpty() } }
        val limits = chats.map { messenger.mostBytes(it) }
        val pieces = held.mapNotNull { one ->
            if (one.picture) {
                val file = app.prepared.take("", Uri.fromFile(one.file)).await()
                if (file == null) problem = "One picture could not be opened" else made += file
                return@mapNotNull file?.let { Piece(Message.PHOTO, it.path, "image/jpeg") }
            }
            val kind = when {
                one.mime == "image/gif" || one.name.endsWith(".gif", true) -> Message.GIF
                one.video -> Message.VIDEO
                else -> Message.FILE
            }
            val mime = one.mime.ifEmpty { "application/octet-stream" }
            if (kind != Message.VIDEO) return@mapNotNull Piece(kind, one.file.path, mime, one.name)
            val film = withContext(Dispatchers.IO) { film(app, one.file) }
            film.poster?.let { poster ->
                made += poster
                // A video alone would not show in the chat while it is made smaller.
                app.leaving.update { all -> all + rows.filter { row -> all.none { it.key == row.key } }.map { Leaving(it.key, it.chat, listOf(Uri.fromFile(poster))) } }
            }
            val to = File(app.cacheDir, "media-${System.nanoTime()}").also { made += it }
            val bytes = one.file.length()
            val limit = Sharing.limit(limits) { bytes <= it || Squeeze.plan(film.wide, film.high, film.frames, film.millis, bytes, it, 0) != null }
            val smaller = shrink(app, one.file, film, limit, to) { share -> app.leaving.update { all -> all.map { row -> if (rows.any { it.key == row.key }) Leaving(row.key, row.chat, row.pictures, row.count, share) else row } } }
            val scale = if (smaller == null) 1f else smaller.short / minOf(film.wide, film.high).toFloat()
            Piece(
                kind, if (smaller != null) to.path else one.file.path, if (smaller != null) "video/mp4" else mime,
                if (smaller != null) one.name.substringBeforeLast('.') + ".mp4" else one.name, film.poster?.path.orEmpty(),
                width = (film.wide * scale).roundToInt(), height = (film.high * scale).roundToInt(), duration = film.millis,
            )
        }
        val caption = words.joinToString("\n")
        for ((at, chat) in chats.withIndex()) {
            val fitting = pieces.filter { File(it.file).length() <= limits[at] }
            if (fitting.size < pieces.size) problem = "File is larger than ${Measure.size(limits[at])}"
            if (fitting.isNotEmpty()) messenger.sendMedia(chat, fitting, caption)?.let { problem = it }
            else for (line in words) messenger.send(chat, line)
        }
    } finally {
        // The account keeps its connection until everything has left the phone.
        app.scope.launch {
            try {
                for (chat in chats) withTimeoutOrNull(LONGEST) { messenger.messages(chat, 30).first { list -> list.none { it.mine && it.state == Message.SENDING } } }
            } finally {
                withContext(NonCancellable + Dispatchers.Main) { app.accounts.release(account) }
            }
        }
        app.scope.launch(Dispatchers.IO) {
            delay(150) // by now they stand in the chats themselves
            app.leaving.update { all -> all.filterNot { row -> rows.any { it.key == row.key } } }
            delay(5_000) // the pictures of them fade away
            (made + held.map { it.file }).forEach { it.delete() }
        }
    }
    return problem
}

/** What a video tells of itself. [poster] is a still of it, which stands for it until it plays. */
private class Film(val wide: Int, val high: Int, val frames: Float, val millis: Long, val poster: File?)

private fun film(context: Context, file: File): Film {
    var poster: File? = null
    var wide = 0
    var high = 0
    var millis = 0L
    var frames = 0f
    // One that can't be read goes out as it is.
    runCatching {
        MediaMetadataRetriever().use { film ->
            film.setDataSource(file.path)
            fun number(what: Int) = film.extractMetadata(what)?.toLongOrNull() ?: 0L
            wide = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
            high = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
            // A phone that is held upright films lying down and writes beside it how it was held.
            if (number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) in listOf(90L, 270L)) wide = high.also { high = wide }
            millis = number(MediaMetadataRetriever.METADATA_KEY_DURATION)
            if (millis > 0) frames = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT) * 1000f / millis
            val scale = minOf(1f, POSTER / maxOf(wide, high, 1).toFloat())
            val frame = if (wide > 0 && high > 0) film.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, (wide * scale).roundToInt().coerceAtLeast(1), (high * scale).roundToInt().coerceAtLeast(1)) else film.getFrameAtTime(0)
            if (frame != null) {
                poster = File(context.cacheDir, "poster-${System.nanoTime()}.jpg").also { to -> to.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 82, it) } }
                frame.recycle()
            }
        }
    }
    return Film(wide, high, frames, millis, poster)
}

/** Makes a video smaller where that is worth it, see [Squeeze]. Null when it goes out as it is. */
private suspend fun shrink(app: GlassengerApp, video: File, film: Film, most: Long, to: File, onShare: (Int) -> Unit): Squeeze.Plan? {
    val network = app.getSystemService(ConnectivityManager::class.java)
    val ways = app.getSharedPreferences("sending", Context.MODE_PRIVATE)
    val upwards = runCatching { network.getNetworkCapabilities(network.activeNetwork)?.linkUpstreamBandwidthKbps }.getOrNull() ?: 0
    val bytes = video.length()
    val plan = Squeeze.plan(film.wide, film.high, film.frames, film.millis, bytes, most, upwards * 1000L, ways.getFloat("film pace", Squeeze.USUAL), Choices.saving(app)) ?: return null
    val begun = SystemClock.elapsedRealtime()
    val no = squeeze(app, Uri.fromFile(video), film.millis, plan, to, onShare = onShare)
    val took = SystemClock.elapsedRealtime() - begun
    val size = to.length()
    app.note("A video of ${film.millis / 1000} s: ${bytes / 1_000_000} MB, now ${size / 1_000_000} MB, in ${took / 1000} s" + if (no == null) "" else ", $no")
    ways.edit().putFloat("film pace", Squeeze.paceOf(film.wide, film.high, film.millis, took)).apply()
    if (no == null && size in 1..most && size < bytes) return plan
    to.delete()
    return null
}

private const val POSTER = 1280
private const val LARGEST_PICTURE = 200_000_000L
private const val LARGEST_VIDEO = 4_000_000_000L
private const val LONGEST = 10 * 60_000L
