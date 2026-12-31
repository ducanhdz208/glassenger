package io.github.ducanhdz208.glassenger.ui

import android.widget.Toast
import android.widget.VideoView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.ownBubble
import io.github.ducanhdz208.glassenger.ui.theme.ownWords
import io.github.ducanhdz208.glassenger.ui.theme.theirBubble
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What is said for a picture or video that may be looked at one time. */
private fun onceName(message: Message): String = if (message.once == Message.ONCE_SEEN) "Opened" else "${if (message.kind == Message.VIDEO) "Video" else "Photo"} · view once"

/** It shows nothing of itself in the chat. */
@Composable
internal fun OnceBubble(message: Message, shape: Shape) {
    val palette = LocalPalette.current
    val color = if (message.mine) ownWords.second else palette.ink
    val soft = if (message.once == Message.ONCE_SEEN) 0.6f else 1f
    val surface = if (message.mine) Modifier.clip(shape).ownBubble() else Modifier.clip(shape).theirBubble()
    Row(surface.heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 9.dp).graphicsLayer { alpha = soft }, Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        Icon(if (message.kind == Message.VIDEO) Icons.Video else Icons.Picture, null, size = 19.dp, color = color)
        Text(onceName(message), style = Type.subheadStrong, color = color, maxLines = 1)
    }
}

/**
 * The one look at it: over the whole screen, on black, where no picture of the screen can be taken and nothing can be saved or passed
 * on. It is over when this is closed, when the chat is left and when the app is.
 */
@Composable
internal fun ViewOnce(chat: Chat, message: Message?, onClose: () -> Unit) {
    if (message == null) return
    key(message.id) {
        val context = LocalContext.current
        val app = context.glassenger
        val close by rememberUpdatedState(onClose)
        var path by remember { mutableStateOf<String?>(null) }
        DisposableEffect(Unit) {
            val messenger = app.messenger
            var there = true
            // Not in the scope of this page: what was opened has to be given back, also when nobody waits for it any more.
            app.scope.launch(Dispatchers.Main) {
                val found = messenger.openOnce(chat.id, message.id)
                val at = found.path
                when {
                    at != null && there -> path = at
                    at != null -> messenger.closeOnce(chat.id, message.id)
                    else -> {
                        if (found.problem.isNotEmpty()) Toast.makeText(app, found.problem, Toast.LENGTH_SHORT).show()
                        if (there) close()
                    }
                }
            }
            onDispose {
                there = false
                if (path != null) app.scope.launch { messenger.closeOnce(chat.id, message.id) }
            }
        }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { close() }
        Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, securePolicy = SecureFlagPolicy.SecureOn)) {
            val come = remember { Animatable(0f) }
            LaunchedEffect(Unit) { come.animateTo(1f, tween(200)) }
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = come.value }.background(Color.Black), Alignment.Center) {
                val at = path
                if (at == null) Text("Opening…", style = Type.subhead, color = Color.White)
                else if (message.kind == Message.VIDEO) AndroidView(
                    { VideoView(it).apply { setVideoPath(at); setOnPreparedListener { player -> player.isLooping = true; start() } } },
                    Modifier.navigationBarsPadding(), onRelease = { it.stopPlayback() },
                ) else {
                    // Nothing of it is kept in any cache.
                    val request = remember(at) { ImageRequest.Builder(context).data(File(at)).memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build() }
                    AsyncImage(request, "Photo to look at once", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Box(
                    Modifier.align(Alignment.TopStart).statusBarsPadding().padding(10.dp).size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))
                        .clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Close" },
                    Alignment.Center,
                ) { Icon(Icons.Cross, null, size = 18.dp, color = Color.White) }
                Text("View once", Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 24.dp), Type.subheadStrong, Color.White)
            }
        }
    }
}
