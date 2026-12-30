package io.github.ducanhdz208.orbit.ui.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/** Saves a downloaded or viewed photo/video/file to the user's Gallery or Downloads folder. */
suspend fun saveMediaToDevice(context: Context, address: String, mime: String, displayName: String = "") {
    val cleanMime = mime.ifBlank { guessMime(address, displayName) }
    val name = displayName.ifBlank { "Orbit_${System.currentTimeMillis()}.${extOf(cleanMime)}" }
    val ok = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val (collection, relPath) = when {
                cleanMime.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_PICTURES}/Orbit"
                cleanMime.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_MOVIES}/Orbit"
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to "${Environment.DIRECTORY_DOWNLOADS}/Orbit"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, cleanMime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val dest = resolver.insert(collection, values) ?: return@runCatching false
            val written = runCatching { openAddressStream(context, address)?.use { input -> resolver.openOutputStream(dest)?.use { input.copyTo(it) } } }.getOrNull() != null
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
suspend fun shareMedia(context: Context, address: String, mime: String, displayName: String = "") {
    val cleanMime = mime.ifBlank { guessMime(address, displayName) }
    val file = withContext(Dispatchers.IO) {
        runCatching {
            val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
            val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "orbit-${System.currentTimeMillis()}.${extOf(cleanMime)}" }
            val out = File(sharedDir, safeName)
            openAddressStream(context, address)?.use { input ->
                out.outputStream().use { input.copyTo(it) }
                out
            }
        }.getOrNull()
    }
    withContext(Dispatchers.Main) {
        if (file == null) {
            Toast.makeText(context, "Could not share this file", Toast.LENGTH_SHORT).show()
            return@withContext
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = cleanMime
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

private fun openAddressStream(context: Context, address: String): InputStream? = when {
    address.startsWith("file://") -> File(address.removePrefix("file://")).takeIf { it.exists() }?.inputStream()
    address.startsWith("/") -> File(address).takeIf { it.exists() }?.inputStream()
    address.startsWith("content://") -> context.contentResolver.openInputStream(Uri.parse(address))
    address.startsWith("https://") || address.startsWith("http://") -> java.net.URL(address).openStream()
    else -> null
}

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
