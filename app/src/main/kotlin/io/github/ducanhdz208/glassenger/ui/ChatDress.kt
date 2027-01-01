package io.github.ducanhdz208.glassenger.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.MessengerTheme
import io.github.ducanhdz208.glassenger.core.Scene
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Clock
import io.github.ducanhdz208.glassenger.ui.parts.LocalRepaint
import io.github.ducanhdz208.glassenger.ui.theme.DressedTheme
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Palette
import io.github.ducanhdz208.glassenger.ui.theme.Tint
import io.github.ducanhdz208.glassenger.ui.theme.dressOf
import kotlinx.coroutines.delay

/** A theme that is tried on in the open chat. Only this phone shows it, until it is chosen. */
val LocalTrying = staticCompositionLocalOf<MutableState<MessengerTheme?>> { mutableStateOf(null) }

/** The colours of the app around a chat, whatever the chat wears. Null where nothing is dressed. */
val LocalAround = staticCompositionLocalOf<Palette?> { null }

/** Everything that a dress is made of. */
private data class Wear(val theme: MessengerTheme?, val color: Long, val tint: Tint?, val scene: Scene)

/** The theme of a chat, null while nobody has told how it looks. */
@Composable
fun themeOf(chat: Chat): MessengerTheme? {
    val themes by LocalContext.current.glassenger.messenger.themes.collectAsStateWithLifecycle()
    return themes[chat.theme.ifEmpty { MessengerTheme.USUAL }]
}

/**
 * Shows a chat in what it wears. When that changes, because somebody has chosen something here or in Messenger, or because it only
 * now became known, the old picture fades into the new one. [covered] says that the page about the chat lies above it.
 */
@Composable
fun ChatDress(chat: Chat, covered: Boolean, content: @Composable () -> Unit) {
    val messenger = LocalContext.current.glassenger.messenger
    val link by messenger.link.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    // The others may choose another theme at any time, and that is not always pushed: so it is looked up again and again as long as
    // the chat is on the screen. The engine stops that for a while when Facebook does not want it.
    LaunchedEffect(chat.id, chat.theme, chat.activity, link.state) {
        if (link.state == Link.ONLINE) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay(300)
            while (true) {
                messenger.lookAtTheme(chat.id)
                delay(THEME_AGAIN)
            }
        }
    }
    val trying = remember(chat.id) { mutableStateOf<MessengerTheme?>(null) }
    val dress = rememberDress(chat, gently = !covered, trying.value)
    // A theme can be dark although the app is not. The clock has to be read on it all the same.
    val dark = LocalPalette.current.dark
    Clock(if (covered) dark else dress.night)
    CompositionLocalProvider(LocalTrying provides trying, LocalAround provides LocalPalette.current) { DressedTheme(dress, content = content) }
}

/** So often an open chat is asked for its theme, see `themeLook` in themes.go. */
private const val THEME_AGAIN = 30_000L

/** So long after a chat was opened it is still on its way in. */
private const val SETTLES = 700L

/**
 * What the chat wears. With [gently] a change fades in as a whole, once the chat stands still: before that the picture that the fade
 * starts from would be of a chat that is still sliding in.
 */
@Composable
fun rememberDress(chat: Chat, gently: Boolean, trying: MessengerTheme? = null) = run {
    val look = lookOf(chat.id)
    val now = if (trying != null) Wear(trying, 0, null, Scene.THEME) else Wear(themeOf(chat), chat.themeColor, look.tint, look.scene)
    var shown by remember(chat.id) { mutableStateOf(now) }
    var still by remember(chat.id) { mutableStateOf(false) }
    LaunchedEffect(chat.id) {
        delay(SETTLES)
        still = true
    }
    val fades = gently && still
    val repaint = LocalRepaint.current
    LaunchedEffect(now, fades) { if (now != shown) if (fades) repaint { shown = now } else shown = now }
    val worn = if (fades) shown else now
    val around = LocalPalette.current
    remember(worn, around) { dressOf(worn.theme, worn.color, worn.tint, worn.scene, around) }
}
