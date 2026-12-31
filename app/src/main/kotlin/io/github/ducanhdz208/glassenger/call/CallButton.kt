package io.github.ducanhdz208.glassenger.call

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.RoundedRectangle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.lifecycleScope
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.openInMessenger
import io.github.ducanhdz208.glassenger.ui.parts.Corner
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Pop
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.parts.LocalPage
import io.github.ducanhdz208.glassenger.ui.parts.pane
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** For a call that Glassenger can't make: says why, before Messenger opens. */
fun callElsewhere(context: Context, chat: Chat) {
    Toast.makeText(context, "Glassenger can only call one person in an encrypted chat. Opening Messenger…", Toast.LENGTH_SHORT).show()
    openInMessenger(context, chat)
}

/** Calls from the top of a chat. What Glassenger can't do itself goes to Messenger. */
@Composable
fun CallButton(chat: Chat, page: Backdrop) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    val own = CallActivity.canCall(context, chat)
    if (own) LifecycleResumeEffect(chat.id) {
        val waits = lifecycleScope.launch {
            delay(1_200) // whoever only looks in calls nobody
            context.glassenger.headStart.guess(chat)
        }
        onPauseOrDispose {
            waits.cancel()
            context.glassenger.headStart.leave()
        }
    }
    Box {
        LiquidButton(
            {
                if (own) {
                    open = true
                    context.glassenger.headStart.begin(chat)
                } else callElsewhere(context, chat)
            },
            page, Modifier.semantics { contentDescription = if (own) "Call" else "Call in Messenger" }, height = 52.dp, padding = 15.dp,
        ) { Icon(Icons.Call, null) }
        val place = with(LocalDensity.current) { remember { Corner(right = true, below = true, gap = -(4.dp.roundToPx())) } }
        val close = {
            open = false
            context.glassenger.headStart.end(after = 60_000) // it is there now, and may be wanted after all
        }
        Pop(open, close, place, TransformOrigin(0.92f, 0f)) {
            Column(
                Modifier.pane(LocalPage.current, RoundedRectangle(24.dp)).width(228.dp).padding(vertical = 6.dp),
            ) {
                @Composable
                fun way(icon: ImageVector, name: String, go: () -> Unit) = Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { open = false; go() }.heightIn(min = 50.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                ) {
                    Icon(icon, null, size = 21.dp, color = palette.control)
                    Text(name)
                }
                way(Icons.Call, "Voice call") { CallActivity.call(context, chat, video = false) }
                way(Icons.Video, "Video call") { CallActivity.call(context, chat, video = true) }
                way(Icons.Open, "Open in Messenger") {
                    context.glassenger.headStart.end()
                    openInMessenger(context, chat)
                }
            }
        }
    }
}
