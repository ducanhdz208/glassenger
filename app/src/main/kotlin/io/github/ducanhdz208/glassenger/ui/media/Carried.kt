package io.github.ducanhdz208.glassenger.ui.media

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Carrier
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.ui.PollDeed
import io.github.ducanhdz208.glassenger.core.voiceAfter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What happens in one chat with what its messages carry. */
@Stable
class Carry(
    private val app: GlassengerApp,
    private val chat: Chat,
    private val messages: () -> List<Message>,
    /** Where the videos of this chat stand on the screen, by the key of the message: they open out of there, and go back. */
    val places: MutableMap<String, Rect> = HashMap(),
    private val onPlayVideo: (Message) -> Unit = {},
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
        // What is still on its way out can only be stopped.
        if (message.state == Message.SENDING && message.id in app.messenger.progress.value) return app.messenger.cancel(chat.id, message.id)
        if (message.isGif) return
        when (message.kind) {
            Message.VOICE -> app.voices.toggle(chat.id, message) { voiceAfter(messages(), it) }
            // The viewer fetches it.
            Message.VIDEO -> onPlayVideo(message)
            Message.FILE -> openCarried(message)
        }
    }

    fun from(message: Message, share: Float) = app.voices.playFrom(chat.id, message, { voiceAfter(messages(), it) }, share)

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
                openDownloadedFile(app, message, path)
            }
        }
    }
}

/** Over a picture that is still on its way: a ring, and a tap stops it. */
@Composable
fun SendingStop(chat: String, message: Message) {
    val messenger = LocalContext.current.glassenger.messenger
    val progress by messenger.progress.collectAsStateWithLifecycle()
    val share = if (message.mine && message.state == Message.SENDING) progress[message.id] else null
    // Most are gone within a moment, and would only flash.
    val slow by produceState(false, share != null) {
        value = false
        if (share != null) {
            delay(600)
            value = true
        }
    }
    val last = remember { mutableIntStateOf(-1) }.apply { if (share != null) intValue = share }.intValue
    AnimatedVisibility(share != null && slow, enter = fadeIn(tween(160)) + scaleIn(spring(0.6f, 600f), 0.6f), exit = fadeOut(tween(140)) + scaleOut(tween(160), 0.7f)) {
        Box(Modifier.size(52.dp).clip(CircleShape).clickable(role = Role.Button) { messenger.cancel(chat, message.id) }.semantics { contentDescription = "Stop sending" }, Alignment.Center) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.56f)), Alignment.Center) { Icon(Icons.Cross, null, size = 13.dp, color = Color.White) }
            Ring(last, Color.White, Modifier.size(42.dp))
        }
    }
}

@Composable
fun Stoppable(chat: String, message: Message, content: @Composable () -> Unit) = Box(contentAlignment = Alignment.Center) {
    content()
    SendingStop(chat, message)
}

@Composable
fun Carried(carry: Carry, chat: Chat, message: Message, shape: Shape, hidden: Boolean = false, onBounds: (Rect) -> Unit = {}, onTwice: (() -> Unit)? = null, onMenu: () -> Unit) {
    when {
        message.isGif -> Stoppable(chat.id, message) { GifBubble(chat, message, shape, onMenu, onTwice) { carry.tap(message) } }
        message.kind == Message.VOICE -> VoiceBubble(message, shape, onMenu, { carry.from(message, it) }) { carry.tap(message) }
        message.kind == Message.VIDEO -> VideoBubble(chat, message, shape, hidden, onBounds, onMenu, onTwice) { carry.tap(message) }
        message.kind == Message.FILE -> FileBubble(chat, message, shape, onMenu) { carry.tap(message) }
    }
}
