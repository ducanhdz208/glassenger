package io.github.ducanhdz208.glassenger.ui.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ducanhdz208.glassenger.core.Cut

/** What the person has chosen about pictures and videos that are not sent yet. */
object Choices {
    private var asked: Boolean? = null
    private var saving by mutableStateOf(false)

    /** Whether they go out smaller, to save data. It is remembered. */
    fun saving(context: Context): Boolean {
        if (asked == null) asked = kept(context).getBoolean("save data", false).also { saving = it }
        return saving
    }

    fun save(context: Context, on: Boolean) {
        asked = on
        saving = on
        kept(context).edit().putBoolean("save data", on).apply()
    }

    private fun kept(context: Context) = context.getSharedPreferences("sending", Context.MODE_PRIVATE)

    /** Those that may be looked at one time only. */
    val once = mutableStateListOf<Uri>()

    /** The videos of which only a piece is sent, or none of their sound. */
    val cuts = mutableStateMapOf<Uri, Cut>()

    fun forget(sent: List<Uri>) {
        once.removeAll(sent.toSet())
        sent.forEach(cuts::remove)
    }
}

/** What kind of thing was chosen. A file of one's own says it by its ending, what another app keeps says it itself. */
fun mimeOf(context: Context, uri: Uri): String =
    runCatching { context.contentResolver.getType(uri) }.getOrNull()
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase()).orEmpty()

fun isVideo(context: Context, uri: Uri): Boolean = mimeOf(context, uri).startsWith("video/")

/** Videos and GIFs go the way of files, or they would stand still. */
fun moves(context: Context, uri: Uri): Boolean = mimeOf(context, uri).let { it.startsWith("video/") || it == "image/gif" }

/** A small still of a video, or null. Reads the file, so not for the screen's thread. */
fun stillOf(context: Context, uri: Uri, side: Int = 320): Bitmap? = runCatching {
    if (uri.scheme == "content") context.contentResolver.loadThumbnail(uri, Size(side, side), null) else MediaMetadataRetriever().use {
        it.setDataSource(context, uri)
        it.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, side, side)
    }
}.getOrNull()
