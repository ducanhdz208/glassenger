package io.github.ducanhdz208.glassenger.ui.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import io.github.ducanhdz208.glassenger.BuildConfig
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Reach
import io.github.ducanhdz208.glassenger.core.copyAtMost
import io.github.ducanhdz208.glassenger.share.mayTake
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Saves a downloaded or viewed photo/video/file to the user's Gallery or Downloads folder. [chosen] is as in [openAddressStream]. */
suspend fun saveMediaToDevice(context: Context, address: String, mime: String, displayName: String = "", chosen: Boolean = false) {
    val cleanMime = Measure.bare(mime).ifBlank { guessMime(address, displayName) }
    val name = displayName.ifBlank { "Glassenger_${System.currentTimeMillis()}.${extOf(cleanMime)}" }
    val ok = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val (collection, relPath) = when {
                cleanMime.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_PICTURES}/Glassenger"
                cleanMime.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MOVIES}/Glassenger"
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/Glassenger"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, cleanMime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val dest = resolver.insert(collection, values) ?: return@runCatching false
            val written = runCatching { openAddressStream(context, address, chosen)?.use { input -> resolver.openOutputStream(dest)?.use { input.copyAtMost(it, most(address)) >= 0 } } }.getOrNull() == true
            if (written) {
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(dest, values, null, null)
            } else {
                resolver.delete(dest, null, null) // or a half picture stays on the phone that no gallery shows
            }
            written
        }.getOrDefault(false)
    }
    withContext(Dispatchers.Main) {
        Toast.makeText(context, if (ok) "Saved" else "Could not save", Toast.LENGTH_SHORT).show()
    }
}

/** Shares a local or remote media file through Android's share sheet using [FileProvider]. */
suspend fun shareMedia(context: Context, address: String, mime: String, displayName: String = "", chosen: Boolean = false) {
    val cleanMime = Measure.bare(mime).ifBlank { guessMime(address, displayName) }
    val file = withContext(Dispatchers.IO) {
        var out: File? = null
        val written = runCatching {
            openAddressStream(context, address, chosen)?.use { input ->
                val to = Reach.place(context.cacheDir, address, displayName.ifBlank { "glassenger-${System.currentTimeMillis()}.${extOf(cleanMime)}" })
                out = to
                to.outputStream().use { input.copyAtMost(it, most(address)) >= 0 }
            }
        }.getOrNull() == true
        if (written) out else null.also { out?.delete() }
    }
    withContext(Dispatchers.Main) {
        if (file == null) {
            Toast.makeText(context, "Could not share this file", Toast.LENGTH_SHORT).show()
            return@withContext
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            // A name that Glassenger made up has no say in it.
            type = Measure.type(if (displayName.isBlank()) "" else file.name, cleanMime, MimeTypeMap.getSingleton()::getMimeTypeFromExtension)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share"))
        }.onFailure {
            Toast.makeText(context, "Nothing on this phone can share that", Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * What is saved or shared: a file that Glassenger keeps of pictures and files, see [Reach.mayRead], or one from the web by https. A content:// address
 * is only read where somebody has [chosen] that picture on this phone and it is in no chat yet: a message has no business naming one.
 */
private fun openAddressStream(context: Context, address: String, chosen: Boolean): InputStream? = when {
    address.startsWith("file://") || address.startsWith("/") -> {
        // Only the builds with made-up people keep any of theirs among the files that adb can reach.
        val made = if (BuildConfig.BUILD_TYPE == "release") null else context.getExternalFilesDir(null)
        File(address.removePrefix("file://")).canonicalFile.takeIf { it.isFile && Reach.mayRead(it, context.noBackupFilesDir, context.cacheDir, made) }?.inputStream()
    }
    address.startsWith("content://") -> Uri.parse(address).takeIf { chosen && mayTake(context, it) }?.let(context.contentResolver::openInputStream)
    address.startsWith("https://") -> fetch(address)
    else -> null
}

/** Follows where the server sends on, but never away from https, and never for ever. */
private fun fetch(address: String): InputStream? {
    var at = address
    repeat(HOPS) {
        val line = URL(at).openConnection() as HttpURLConnection
        line.instanceFollowRedirects = false
        line.connectTimeout = 15_000
        line.readTimeout = 30_000
        val code = line.responseCode
        if (code == HttpURLConnection.HTTP_OK) return line.inputStream
        val next = if (code in 300..399) Reach.next(at, line.getHeaderField("Location")) else null
        line.disconnect()
        at = next ?: return null
    }
    return null
}

/** What comes from the web here is a photo, a sticker or a GIF. A file of the phone is as large as it is, up to where the engine stops fetching. */
private fun most(address: String): Long = if (address.startsWith("https://")) 100L shl 20 else 1L shl 30

private const val HOPS = 5

private fun guessMime(address: String, name: String): String {
    val ext = (name.ifBlank { address.substringBefore('?') }).substringAfterLast('.', "").lowercase()
    return when (ext) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "mp4", "m4v" -> "video/mp4"
        "mov" -> "video/quicktime"
        "m4a", "aac" -> "audio/mp4"
        "pdf" -> "application/pdf"
        else -> "image/jpeg"
    }
}

private fun extOf(mime: String): String = when {
    mime == "image/png" -> "png"
    mime == "image/webp" -> "webp"
    mime == "image/gif" -> "gif"
    mime.startsWith("image/") -> "jpg"
    mime.startsWith("video/") -> "mp4"
    mime.startsWith("audio/") -> "m4a"
    mime == "application/pdf" -> "pdf"
    else -> "bin"
}
