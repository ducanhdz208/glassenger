package io.github.ducanhdz208.orbit.ui.media

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Shape
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.core.Carrier
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.ui.PollDeed
import io.github.ducanhdz208.orbit.core.voiceAfter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What happens in one chat with what its messages carry. */
@Stable
class Carry(
    private val app: OrbitApp,
    private val chat: Chat,
    private val messages: () -> List<Message>,
    private val onPlayVideo: (Message, String) -> Unit = { _, _ -> },
    private val onPoll: (PollDeed) -> Unit = {},
) {
    fun poll(deed: PollDeed) = onPoll(deed)

    /** The chat was left. What it still fetches is kept, but nothing opens by itself any more. */
    var left = false

    /** Votes for exactly these. */
    fun vote(message: Message, options: Set<String>) {
        app.scope.launch(Dispatchers.Main) { app.messenger.vote(chat.id, message.poll, options)?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() } }
    }

    /** Saves or shares what a message carries, which is fetched first if it is not here yet. */
    fun hand(context: android.content.Context, message: Message, share: Boolean) {
        app.scope.launch(Dispatchers.Main) {
            // A photo as it was sent, if Messenger gives it out: what stands in the chat may be smaller.
            val whole = if (message.kind == Message.PHOTO) app.messenger.file(chat.id, message.id).path?.let { "file://$it" } else null
            val kept = whole ?: if (message.kind == Message.PHOTO || message.kind == Message.STICKER || message.isGif && message.url.isNotEmpty() && !message.mime.startsWith("video/")) {
                if (message.isSecret) app.messenger.media(chat.id, message.id)?.let { "file://$it" } else message.url
            } else app.messenger.file(chat.id, message.id).let { found ->
                if (found.path == null && found.problem.isNotEmpty() && found.problem != Carrier.STOPPED) Toast.makeText(app, found.problem, Toast.LENGTH_SHORT).show()
                found.path ?: return@launch
            }
            if (kept.isNullOrEmpty()) {
                Toast.makeText(app, "Could not load it. Try again.", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val mime = message.mime.ifBlank { when { message.isGif -> "image/gif"; message.kind == Message.VOICE -> "audio/mp4"; message.kind == Message.VIDEO -> "video/mp4"; else -> "" } }
            if (share) shareMedia(context, kept, mime, message.name) else saveMediaToDevice(app, kept, mime, message.name)
        }
    }

    fun tap(message: Message) {
        if (message.state == Message.FAILED) {
            app.scope.launch { app.messenger.again(chat.id, message.id) }
            return
        }
        if (message.isGif) return
        when (message.kind) {
            Message.VOICE -> app.voices.toggle(chat.id, message) { voiceAfter(messages(), it) }
            Message.VIDEO, Message.FILE -> openCarried(message)
        }
    }

    private fun openCarried(message: Message) {
        if (message.id in app.messenger.progress.value) {
            app.messenger.cancel(chat.id, message.id)
            return
        }
        app.scope.launch {
            val found = app.messenger.file(chat.id, message.id)
            val path = found.path
            withContext(Dispatchers.Main) {
                if (path == null) {
                    if (found.problem != Carrier.STOPPED && found.problem.isNotEmpty()) {
                        Toast.makeText(app, found.problem, Toast.LENGTH_SHORT).show()
                    }
                    return@withContext
                }
                if (left || !app.inView) return@withContext
                if (message.kind == Message.VIDEO) onPlayVideo(message, path)
                else openDownloadedFile(app, message, path)
            }
        }
    }
}

@Composable
fun Carried(carry: Carry, chat: Chat, message: Message, shape: Shape, onMenu: () -> Unit) {
    when {
        message.isGif -> GifBubble(chat, message, shape, onMenu) { carry.tap(message) }
        message.kind == Message.VOICE -> VoiceBubble(message, shape, onMenu) { carry.tap(message) }
        message.kind == Message.VIDEO -> VideoBubble(chat, message, shape, onMenu) { carry.tap(message) }
        message.kind == Message.FILE -> FileBubble(chat, message, shape, onMenu) { carry.tap(message) }
    }
}
