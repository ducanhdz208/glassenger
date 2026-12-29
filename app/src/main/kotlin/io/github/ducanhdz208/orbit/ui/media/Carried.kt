package io.github.ducanhdz208.orbit.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Shape
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.voiceAfter

/** What happens in one chat with what its messages carry. */
@Stable
class Carry(private val app: OrbitApp, private val chat: Chat, private val messages: () -> List<Message>) {
    fun tap(message: Message) {
        if (message.kind == Message.VOICE) app.voices.toggle(chat.id, message) { voiceAfter(messages(), it) }
    }
}

@Composable
fun Carried(carry: Carry, message: Message, shape: Shape, onMenu: () -> Unit) {
    if (message.kind == Message.VOICE) VoiceBubble(message, shape, onMenu) { carry.tap(message) }
}
