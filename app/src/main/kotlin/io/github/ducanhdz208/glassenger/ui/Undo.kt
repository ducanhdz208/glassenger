package io.github.ducanhdz208.glassenger.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A chat that was put away a moment ago, and can still be fetched back. */
private class Undoable(val messenger: Messenger, val back: () -> Unit)

private var undoable by mutableStateOf<Undoable?>(null)

/** Puts a chat away, and offers the way back for a few seconds. */
internal fun archive(app: GlassengerApp, chat: Chat) {
    val messenger = app.messenger // of this account, even if another one is shown by then
    fun tell(problem: String?) = problem?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() }
    val done = app.scope.async(Dispatchers.Main) { messenger.archive(chat.id, true) }
    val one = Undoable(messenger) {
        app.scope.launch(Dispatchers.Main) {
            done.await() // not before it is put away
            tell(messenger.archive(chat.id, false))
        }
    }
    undoable = one
    app.scope.launch(Dispatchers.Main) {
        val problem = done.await() ?: return@launch
        tell(problem)
        // It stayed where it was, or came back, so there is nothing to take back.
        if (undoable === one && messenger.chats.value.orEmpty().any { it.id == chat.id }) undoable = null
    }
}

/** The way back, floating above the bar at the bottom. It goes by itself. */
@Composable
internal fun UndoBar(backdrop: Backdrop, modifier: Modifier = Modifier) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val reads = LocalAccessibilityManager.current
    val now = undoable?.takeIf { it.messenger === app.messenger }
    // Stays what it was while it goes.
    val last = remember { mutableStateOf(now) }.apply { if (now != null) value = now }.value
    LaunchedEffect(now) {
        if (now == null) return@LaunchedEffect
        // Longer for whoever needs more time to get to a button.
        delay(reads?.calculateRecommendedTimeoutMillis(5_000, containsText = true, containsControls = true) ?: 5_000)
        if (undoable === now) undoable = null
    }
    AnimatedVisibility(now != null, modifier, enter = slideInVertically(spring(0.8f, 500f)) { it / 2 } + fadeIn(tween(160)), exit = slideOutVertically(spring(1f, 700f)) { it / 2 } + fadeOut(tween(140))) {
        Box(Modifier.padding(horizontal = 20.dp)) {
            GlassBar(backdrop, Modifier.widthIn(max = 420.dp).heightIn(min = 52.dp)) {
                Row(Modifier.padding(start = 20.dp, end = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Text("Chat archived", Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite }, Type.subhead)
                    Box(
                        Modifier.heightIn(min = 48.dp).clip(Capsule()).clickable(role = Role.Button) {
                            undoable = null
                            last?.back?.invoke()
                        }.padding(horizontal = 16.dp),
                        Alignment.Center,
                    ) { Text("Undo", style = Type.subheadStrong, color = palette.control) }
                }
            }
        }
    }
}
