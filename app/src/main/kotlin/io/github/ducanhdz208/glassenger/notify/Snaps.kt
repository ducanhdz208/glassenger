package io.github.ducanhdz208.glassenger.notify

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.core.content.FileProvider
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.ducanhdz208.glassenger.BuildConfig
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.Trust
import java.io.File

/**
 * The pictures that stand in notifications. Android shows them from a file, which it is given the right to read one at a time. The
 * copies lie in a folder of their own, by account, and go after a few days.
 */
object Snaps {
    private const val FOLDER = "told"
    private const val SIDE = 1024
    private const val KEPT = 3 * 24 * 60 * 60_000L

    /** The made-up people of the trial builds have their pictures in files. */
    private val madeUp = BuildConfig.DEBUG || BuildConfig.APPLICATION_ID.endsWith(".demo")

    fun has(message: Message): Boolean = message.url.isNotEmpty() && (message.kind == Message.PHOTO || message.kind == Message.GIF || message.kind == Message.STICKER)

    /** Null when it can't be had now. */
    suspend fun of(context: Context, messenger: Messenger, account: String, chat: String, message: Message): Uri? = runCatching {
        val file = File(folder(context, account), "${"$chat/${message.key}".hashCode().toUInt()}.jpg")
        if (!file.exists()) {
            // What the engine fetched is a file of Glassenger's own. Any other address came from outside and may only lead there.
            val address = if (message.isSecret) "file://${messenger.media(chat, message.id) ?: return null}" else message.url.takeIf { Trust.mayShow(it, madeUp) } ?: return null
            val request = ImageRequest.Builder(context).data(address).size(SIDE).allowHardware(false).build()
            val whole = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap() ?: return null
            write(whole, file)
        }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file).also {
            // Android passes this on to who shows the notification by itself. Some systems still want to be told.
            runCatching { context.grantUriPermission("com.android.systemui", it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }.getOrNull()

    private fun write(whole: Bitmap, file: File) {
        val share = minOf(1f, SIDE.toFloat() / maxOf(whole.width, whole.height))
        val small = Bitmap.createScaledBitmap(whole, maxOf(1, (whole.width * share).toInt()), maxOf(1, (whole.height * share).toInt()), true)
        // A sticker has nothing behind it, which would turn black.
        val solid = if (!small.hasAlpha()) small else Bitmap.createBitmap(small.width, small.height, Bitmap.Config.ARGB_8888).also { Canvas(it).run { drawColor(Color.WHITE); drawBitmap(small, 0f, 0f, null) } }
        file.parentFile?.mkdirs()
        val half = File(file.path + ".part")
        half.outputStream().use { solid.compress(Bitmap.CompressFormat.JPEG, 86, it) }
        half.renameTo(file)
    }

    private fun folder(context: Context, account: String) = File(File(context.cacheDir, FOLDER), "a$account")

    /** Nothing is left of an account that has logged out, and nothing old of the others. */
    fun tidy(context: Context, accounts: List<String>) {
        val old = System.currentTimeMillis() - KEPT
        for (folder in File(context.cacheDir, FOLDER).listFiles().orEmpty()) {
            if (folder.name.removePrefix("a") !in accounts) folder.deleteRecursively()
            else folder.listFiles().orEmpty().filter { it.lastModified() < old }.forEach { it.delete() }
        }
    }
}
