package io.github.ducanhdz208.glassenger.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Shut
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.SmallButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * What stands in place of the field where nothing can be written: why that is, and what can be done about it. A request is only
 * accepted by saying so. [onAccepted] comes when it was, [onGone] when the chat was deleted or its person blocked.
 */
@Composable
internal fun ClosedBar(chat: Chat, shut: Shut, page: Backdrop, modifier: Modifier = Modifier, onAccepted: () -> Unit, onGone: () -> Unit) {
    val context = LocalContext.current
    val app = context.glassenger
    val palette = LocalPalette.current
    val accepted by rememberUpdatedState(onAccepted)
    val gone by rememberUpdatedState(onGone)
    var busy by remember(chat.id) { mutableStateOf(false) }
    // What can't be taken back only asks at the first tap.
    var sure by remember(chat.id) { mutableStateOf("") }
    fun run(deed: suspend () -> String?, then: () -> Unit = {}) {
        if (busy) return
        busy = true
        app.scope.launch(Dispatchers.Main) {
            val problem = deed()
            busy = false
            if (problem == null) then() else Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
        }
    }
    val words = when (shut) {
        Shut.LEFT -> "You can't reply to this conversation"
        Shut.BLOCKED -> "You blocked ${chat.title}"
        Shut.REQUEST -> if (chat.group) "You're invited to the group ${chat.title}" else "${chat.title} wants to send you a message"
        Shut.SPAM -> "This chat with ${chat.title} was marked as spam"
    }
    val below = when (shut) {
        Shut.REQUEST, Shut.SPAM -> "Nobody sees that you've read it until you accept."
        else -> ""
    }
    GlassBar(page, modifier.fillMaxWidth().heightIn(min = 54.dp), { RoundedRectangle(27.dp) }) {
        Column(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Text(words, style = Type.subheadStrong, align = TextAlign.Center)
            if (below.isNotEmpty()) Text(below, style = Type.footnote, color = palette.secondary, align = TextAlign.Center)
            when (shut) {
                Shut.LEFT -> Unit
                Shut.BLOCKED -> SmallButton({ run({ app.messenger.block(chat.id, false) }) }, enabled = !busy, lit = true, height = 48.dp) {
                    Text("Unblock", style = Type.subheadStrong, color = palette.onAccent)
                }
                Shut.REQUEST, Shut.SPAM -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    @Composable
                    fun danger(name: String, tap: () -> Unit) = SmallButton({ if (sure == name) tap() else sure = name }, enabled = !busy, height = 48.dp) {
                        Text(if (sure == name) "Tap again" else name, style = Type.subheadStrong, color = palette.danger, maxLines = 1)
                    }
                    SmallButton({ run({ app.messenger.acceptRequest(chat.id) }) { accepted() } }, enabled = !busy, lit = true, height = 48.dp) {
                        Text("Accept", style = Type.subheadStrong, color = palette.onAccent, maxLines = 1)
                    }
                    danger("Delete") { run({ app.messenger.deleteChat(chat.id) }) { gone() } }
                    // A group is left by deleting it from here; there is no one person to block.
                    if (!chat.group) danger("Block") { run({ app.messenger.block(chat.id, true) }) { gone() } }
                }
            }
        }
    }
}
