package io.github.ducanhdz208.glassenger.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import io.github.ducanhdz208.glassenger.core.ChatLook
import io.github.ducanhdz208.glassenger.core.Scene
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import kotlin.math.max

/** The colours, grounds and emoji that somebody has chosen for their chats. */
class Looks(private val context: Context, scope: CoroutineScope) {

    private val store = JsonStore(File(context.filesDir, "looks.json"), MapSerializer(String.serializer(), ChatLook.serializer()), emptyMap(), scope)
    private val folder = File(context.filesDir, "grounds")

    /** By account and chat, see [key]. */
    val all: StateFlow<Map<String, ChatLook>> = store.state

    fun key(account: String, chat: String) = "$account/$chat"

    fun change(key: String, change: (ChatLook) -> ChatLook) = store.update { all ->
        val look = change(all[key] ?: ChatLook())
        if (look == ChatLook()) all - key else all + (key to look)
    }

    /** Puts a picture of the person's own behind a chat. It is copied, so the original may be deleted or changed. */
    suspend fun usePhoto(key: String, from: Uri) = withContext(Dispatchers.IO) {
        try {
            val picture = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, from)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > LONGEST) decoder.setTargetSize(max(1, info.size.width * LONGEST / longest), max(1, info.size.height * LONGEST / longest))
            }
            folder.mkdirs()
            val file = File(folder, "${key.hashCode().toUInt()}-${System.currentTimeMillis()}.jpg")
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            val before = all.value[key]?.photo
            change(key) { it.copy(scene = Scene.PHOTO, photo = file.path) }
            if (!before.isNullOrEmpty()) File(before).delete()
        } catch (e: Exception) { // there are many ways for a picture to be unreadable
            Log.w("Glassenger", "Could not use that picture", e)
        }
    }

    /** Leaves nothing of an account that was logged out. */
    fun forget(account: String) {
        val gone = all.value.filterKeys { it.startsWith("$account/") }
        gone.values.forEach { if (it.photo.isNotEmpty()) File(it.photo).delete() }
        store.update { it - gone.keys }
    }

    private companion object {
        const val LONGEST = 2000
    }
}
