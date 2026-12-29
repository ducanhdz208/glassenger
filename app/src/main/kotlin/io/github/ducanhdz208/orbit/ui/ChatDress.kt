package io.github.ducanhdz208.orbit.ui

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.MessengerTheme
import io.github.ducanhdz208.orbit.core.Scene
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.LocalRepaint
import io.github.ducanhdz208.orbit.ui.theme.DressedTheme
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Tint
import io.github.ducanhdz208.orbit.ui.theme.dressOf

/** Everything that a dress is made of. */
private data class Wear(val theme: MessengerTheme?, val color: Long, val tint: Tint?, val scene: Scene)

/** The theme of a chat, null while nobody has told how it looks. */
@Composable
fun themeOf(chat: Chat): MessengerTheme? {
    val themes by LocalContext.current.orbit.messenger.themes.collectAsStateWithLifecycle()
    return themes[chat.theme.ifEmpty { MessengerTheme.USUAL }]
}

/**
 * Shows a chat in what it wears. When that changes, because somebody has chosen something here or in Messenger, or because it only
 * now became known, the old picture fades into the new one. [covered] says that the page about the chat lies above it.
 */
@Composable
fun ChatDress(chat: Chat, covered: Boolean, content: @Composable () -> Unit) {
    val messenger = LocalContext.current.orbit.messenger
    val link by messenger.link.collectAsStateWithLifecycle()
    LaunchedEffect(chat.id, chat.theme, link.state) { if (link.state == Link.ONLINE) messenger.lookAtTheme(chat.id) }
    val dress = rememberDress(chat, gently = !covered)
    // A theme can be dark although the app is not. The clock has to be read on it all the same.
    val dark = LocalPalette.current.dark
    val view = LocalView.current
    val clock = { night: Boolean -> (view.context as? Activity)?.window?.let { window -> WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !night; isAppearanceLightNavigationBars = !night } } }
    SideEffect { clock(if (covered) dark else dress.night) }
    DisposableEffect(dark) { onDispose { clock(dark) } }
    DressedTheme(dress, content = content)
}

@Composable
fun rememberDress(chat: Chat, gently: Boolean) = run {
    val look = lookOf(chat.id)
    val now = Wear(themeOf(chat), chat.themeColor, look.tint, look.scene)
    var shown by remember(chat.id) { mutableStateOf(now) }
    val repaint = LocalRepaint.current
    LaunchedEffect(now, gently) { if (now != shown) if (gently) repaint { shown = now } else shown = now }
    val around = LocalPalette.current
    remember(shown, around) { dressOf(shown.theme, shown.color, shown.tint, shown.scene, around) }
}
