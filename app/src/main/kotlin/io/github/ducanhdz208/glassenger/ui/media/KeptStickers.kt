package io.github.ducanhdz208.glassenger.ui.media

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Picked
import io.github.ducanhdz208.glassenger.core.Piece
import io.github.ducanhdz208.glassenger.core.Shelved
import io.github.ducanhdz208.glassenger.data.JsonStore
import io.github.ducanhdz208.glassenger.glassenger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The stickers of one account that were sent of late or marked as favourites, with their pictures. Facebook's addresses stop working after a
 * while, so a sticker of which the picture lies here is sent from the phone.
 */
class KeptStickers private constructor(private val app: GlassengerApp, private val folder: File) {
    private val store = JsonStore(File(folder, "shelf.json"), Shelved.serializer(), Shelved(), app.scope)
    val shelf: StateFlow<Shelved> = store.state

    /** The picture of one, or null if it is not here. */
    fun picture(id: String): File? = fileOf(id).takeIf { it.length() > 0 }

    /** What is shown to choose it from. */
    fun look(one: Picked): String = picture(one.id)?.let { "file://${it.path}" } ?: one.look

    suspend fun used(one: Picked) {
        fetch(one)
        store.update { it.used(one) }
        tidy()
    }

    suspend fun favour(one: Picked, on: Boolean) {
        if (on) fetch(one)
        store.update { it.favoured(one, on) }
        tidy()
    }

    private fun fileOf(id: String) = File(folder, id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(60) + "-" + id.hashCode() + ".img")

    /** Brings its picture here. Without it the sticker is still sent by its address, as long as that works. */
    private suspend fun fetch(one: Picked) = withContext(Dispatchers.IO) {
        if (picture(one.id) != null) return@withContext
        runCatching {
            folder.mkdirs()
            val from = if (one.url.startsWith("file://")) File(one.url.removePrefix("file://")) else {
                val loader = SingletonImageLoader.get(app)
                // Coil keeps what it loads from the net as it came.
                loader.execute(ImageRequest.Builder(app).data(one.url).memoryCachePolicy(CachePolicy.DISABLED).build())
                loader.diskCache?.openSnapshot(one.url)?.use { it.data.toFile().copyTo(fileOf(one.id), overwrite = true) }
                null
            }
            from?.copyTo(fileOf(one.id), overwrite = true)
        }
        Unit
    }

    /** Pictures of stickers that are on neither shelf any more. */
    private suspend fun tidy() = withContext(Dispatchers.IO) {
        val kept = store.value.all.mapTo(HashSet()) { fileOf(it.id).name }
        folder.listFiles { file -> file.name.endsWith(".img") && file.name !in kept }?.forEach { it.delete() }
        Unit
    }

    companion object {
        private val open = HashMap<String, KeptStickers>()

        fun folderOf(context: Context, account: String) = File(context.filesDir, "stickers/a$account")

        /** Those of the account that is shown. */
        @Synchronized
        fun of(context: Context): KeptStickers {
            val app = context.glassenger
            val account = app.accounts.seat.value.key
            return open.getOrPut(account) { KeptStickers(app, folderOf(app, account)) }
        }

        /** An account that has logged out leaves nothing behind. */
        @Synchronized
        fun forget(context: Context, account: String) {
            open.remove(account)
            folderOf(context, account).deleteRecursively()
        }
    }
}

/** Sends a sticker: from the phone if its picture is kept here, otherwise by its address. */
fun stickerSender(context: Context): suspend (String, Picked, String) -> String? = { chat, one, replyTo ->
    val messenger = context.glassenger.messenger
    val file = KeptStickers.of(context).picture(one.id)
    if (file == null) messenger.sendSticker(chat, one, replyTo)
    else messenger.sendMedia(chat, listOf(Piece(Message.STICKER, file.path, name = one.id, width = one.width, height = one.height)), replyTo = replyTo)
}
