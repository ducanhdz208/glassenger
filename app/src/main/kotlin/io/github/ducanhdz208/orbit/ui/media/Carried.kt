package io.github.ducanhdz208.orbit.ui.media

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Shape
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.core.Carrier
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Message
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
) {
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
