package io.github.ducanhdz208.orbit.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import io.github.ducanhdz208.orbit.OrbitApp
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Makes pictures ready as soon as somebody chooses them, so that nothing is left to be done for that when they are sent. Until then they do not leave
 * the phone, and what is not sent after all is deleted.
 */
class Prepared(private val app: OrbitApp) {
    private inner class One(val uri: Uri) {
        @Volatile
        var wanted = true
        val file: Deferred<File?> = app.scope.async(two) { if (wanted) make(app, uri) else null }

        fun drop() {
            wanted = false
            app.scope.launch(Dispatchers.IO) { file.await()?.delete() }
        }
    }

    private val chosen = HashMap<String, HashMap<Uri, One>>() // by the chat

    /** These are chosen in the chat of this [key] now, and no others. */
    @Synchronized
    fun keep(key: String, now: List<Uri>) {
        val those = chosen.getOrPut(key) { HashMap() }
        for (gone in those.keys - now.toSet()) those.remove(gone)?.drop()
        for (one in now) those.getOrPut(one) { One(one) }
        if (those.isEmpty()) chosen.remove(key)
    }

    /** The picture as it is sent, now or in a moment, or null if it can't be opened. Whoever takes it deletes it. */
    @Synchronized
    fun take(key: String, one: Uri): Deferred<File?> = (chosen[key]?.remove(one) ?: One(one)).file

    companion object {
        /** More at a time would need too much memory: a photo of a phone takes some 50 MB while it is open. */
        private val two = Dispatchers.IO.limitedParallelism(2)
        private const val LONGEST = 4096
        private const val QUALITY = 90 // a third smaller than 95, and nobody can tell them apart

        private fun make(app: OrbitApp, uri: Uri): File? = runCatching { ready(app, uri) }.onFailure { app.note("A picture could not be opened: ${it.javaClass.simpleName}") }.getOrNull()

        /** Upright, not larger than anybody needs, and as a new file: where and with what it was taken stays on the phone. */
        private fun ready(context: Context, uri: Uri): File {
            val opened = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > LONGEST) decoder.setTargetSize(max(1, (info.size.width * (LONGEST / longest.toFloat())).roundToInt()), max(1, (info.size.height * (LONGEST / longest.toFloat())).roundToInt()))
            }
            // A JPEG can't be seen through, and what was clear would turn black.
            val solid = if (!opened.hasAlpha()) opened else Bitmap.createBitmap(opened.width, opened.height, Bitmap.Config.ARGB_8888).also { Canvas(it).run { drawColor(Color.WHITE); drawBitmap(opened, 0f, 0f, null) } }
            return File(context.cacheDir, "outgoing-${System.nanoTime()}.jpg").also { file -> file.outputStream().use { solid.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) } }
        }
    }
}
