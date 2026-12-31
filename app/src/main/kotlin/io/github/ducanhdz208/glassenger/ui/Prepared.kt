package io.github.ducanhdz208.glassenger.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.ui.media.Choices
import io.github.ducanhdz208.glassenger.ui.media.moves
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Makes pictures ready as soon as somebody chooses them, so that nothing is left to be done for that when they are sent. Until then they do not leave
 * the phone, and what is not sent after all is deleted. Videos and GIFs are left alone: they are looked at when they are sent.
 */
class Prepared(private val app: GlassengerApp) {
    private inner class One(val uri: Uri, val saving: Boolean) {
        @Volatile
        var wanted = true
        val file: Deferred<File?> = app.scope.async(two) { if (wanted) make(app, uri, saving) else null }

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
        for (one in now) if (one !in those && !moves(app, one)) those[one] = One(one, Choices.saving(app))
        if (those.isEmpty()) chosen.remove(key)
    }

    /** The size that pictures are sent in was changed, so those that are ready are made once more. */
    @Synchronized
    fun again() {
        val saving = Choices.saving(app)
        for (those in chosen.values) for ((uri, one) in those.toList()) if (one.saving != saving) {
            one.drop()
            those[uri] = One(uri, saving)
        }
    }

    /** The picture as it is sent, now or in a moment, or null if it can't be opened. Whoever takes it deletes it. */
    @Synchronized
    fun take(key: String, one: Uri): Deferred<File?> = (chosen[key]?.remove(one) ?: One(one, Choices.saving(app))).file

    companion object {
        /** More at a time would need too much memory: a photo of a phone takes some 50 MB while it is open. */
        private val two = Dispatchers.IO.limitedParallelism(2)
        private const val LONGEST = 4096
        private const val QUALITY = 90 // a third smaller than 95, and nobody can tell them apart
        private const val SAVING_LONGEST = 1600
        private const val SAVING_QUALITY = 80
        private const val LONGEST_CLEAR = 2048 // a picture that can be seen through is kept without loss, which takes much more
        private const val MOST_CLEAR = 6L shl 20

        private fun make(app: GlassengerApp, uri: Uri, saving: Boolean): File? =
            runCatching { ready(app, uri, saving) }.onFailure { app.note("A picture could not be opened: ${it.javaClass.simpleName}") }.getOrNull()

        /** Upright, not larger than anybody needs, and as a new file: where and with what it was taken stays on the phone. */
        private fun ready(context: Context, uri: Uri, saving: Boolean): File {
            val most = if (saving) SAVING_LONGEST else LONGEST
            val opened = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > most) decoder.setTargetSize(max(1, (info.size.width * (most / longest.toFloat())).roundToInt()), max(1, (info.size.height * (most / longest.toFloat())).roundToInt()))
            }
            val name = "outgoing-${System.nanoTime()}"
            val clear = opened.hasAlpha() && seenThrough(opened)
            if (clear) {
                val longest = max(opened.width, opened.height)
                val small = if (longest <= LONGEST_CLEAR) opened else Bitmap.createScaledBitmap(opened, max(1, opened.width * LONGEST_CLEAR / longest), max(1, opened.height * LONGEST_CLEAR / longest), true)
                val file = File(context.cacheDir, "$name.png").also { file -> file.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                if (file.length() <= MOST_CLEAR) return file
                file.delete()
            }
            // A JPEG can't be seen through, and what was clear would turn black. So it gets a ground on which what is there can be seen.
            val solid = if (!clear) opened else Bitmap.createBitmap(opened.width, opened.height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).run { drawColor(if (light(opened)) Color.rgb(0x1C, 0x1C, 0x1E) else Color.WHITE); drawBitmap(opened, 0f, 0f, null) }
            }
            return File(context.cacheDir, "$name.jpg").also { file -> file.outputStream().use { solid.compress(Bitmap.CompressFormat.JPEG, if (saving) SAVING_QUALITY else QUALITY, it) } }
        }

        /** Whether what can be seen of it is mostly near white, which a white ground would swallow. */
        private fun light(picture: Bitmap): Boolean {
            val small = Bitmap.createScaledBitmap(picture, 32, 32, true)
            var seen = 0
            var bright = 0
            for (x in 0 until 32) for (y in 0 until 32) {
                val at = small.getPixel(x, y)
                if (Color.alpha(at) < 128) continue
                seen++
                if (0.299 * Color.red(at) + 0.587 * Color.green(at) + 0.114 * Color.blue(at) > 215) bright++
            }
            if (small !== picture) small.recycle()
            return seen > 0 && bright * 3 > seen * 2
        }
    }
}
