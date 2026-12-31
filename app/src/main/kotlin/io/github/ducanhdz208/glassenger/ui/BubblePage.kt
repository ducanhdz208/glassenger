package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Crowd
import io.github.ducanhdz208.glassenger.data.Seat
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.GlowTheme
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.ground
import io.github.ducanhdz208.glassenger.ui.theme.isDark
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The root of a bubble: one chat of one account. [onBack] folds the bubble up, and [onFull] opens the chat in the whole app, where
 * the page about it, notes and the PIN are.
 */
@Composable
fun BubblePage(account: String, chat: String, onFull: () -> Unit) {
    val app = LocalContext.current.glassenger
    val settings by app.settings.state.collectAsStateWithLifecycle()
    GlowTheme(settings.look, settings.light.isDark()) {
        val seat by app.accounts.seat.collectAsStateWithLifecycle()
        Box(Modifier.fillMaxSize().ground(LocalPalette.current)) {
            // A bubble is no way around the app lock.
            BehindLock {
            // Every part of a chat asks for the account that is shown, so with another one nothing of this chat may be drawn. Asked for
            // directly as well: what was collected may be a moment old.
            if (seat.key == account && app.accounts.seat.value === seat) key(seat) { Alone(seat, chat, onFull) }
            else Elsewhere("This chat belongs to your other account.", "Show it") { app.accounts.lend(account) }
            }
        }
    }
}

@Composable
private fun Alone(seat: Seat, id: String, onFull: () -> Unit) {
    val messenger = seat.messenger
    val loggedIn by messenger.loggedIn.collectAsStateWithLifecycle()
    val chats by messenger.chats.collectAsStateWithLifecycle()
    val friends by messenger.friends.collectAsStateWithLifecycle()
    // One that was put away is in no list, and somebody who was never written to has none.
    val away by produceState<Chat?>(null, id) { value = messenger.aside().firstOrNull { it.id == id } }
    val gallery = remember { GalleryMotion() }
    val showGallery = remember(gallery) { gallery::open }
    Crossfade(if (loggedIn == false) false else chats?.let { true }, Modifier.fillMaxSize(), tween(200), "bubble") { known ->
        when (known) {
            null -> Unit // a moment, after Android had ended Glassenger
            false -> Elsewhere("You are signed out.", "Open Glassenger", onFull)
            true -> {
                val chat = chats?.firstOrNull { it.id == id } ?: friends.firstOrNull { it.id == id }?.let(Crowd::asChat) ?: away ?: Chat(id)
                CompositionLocalProvider(LocalUnlock provides onFull, LocalNotes provides { _ -> onFull() }, LocalGallery provides showGallery, LocalOpenPhotoKey provides gallery.hiddenKey) {
                    ChatDress(chat, covered = false) { InOneGo(id) { Conversation(chat, onFull, null) } }
                }
            }
        }
    }
    PhotoGalleryViewer(gallery)
}

/**
 * Android lets the window of a bubble grow out of its little picture, and the systems of some makers change its size once more on the way. What is
 * in it would come piece by piece and jump aside with that. So all of it comes at once, as soon as the words are there and the window lies still.
 */
@Composable
private fun InOneGo(chat: String, content: @Composable () -> Unit) {
    val messenger = LocalContext.current.glassenger.messenger
    val size = LocalWindowInfo.current.containerSize
    val here = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.STARTED)
    val read by produceState(messenger.cachedMessages(chat) != null, chat) {
        if (!value) withTimeoutOrNull(600) { messenger.messages(chat, 60).first() }
        value = true
    }
    // A keyboard that was up when the bubble was folded would come back while the window still grows. Android then moves the window for both, and
    // it goes to the side and jumps back. So a bubble opens without one.
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(here) {
        if (!here) {
            focus.clearFocus(force = true)
            keyboard?.hide()
        }
    }
    var still by remember { mutableStateOf(false) }
    val come = remember { Animatable(0f) }
    LaunchedEffect(size, here) {
        if (!here) still = false else if (!still) {
            repeat(4) { withFrameNanos { } } // begins anew when the size changes
            still = true
        }
    }
    LaunchedEffect(still && read) { if (still && read) come.animateTo(1f, tween(160)) else come.snapTo(0f) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = come.value }) { if (read) content() }
}

@Composable
private fun Elsewhere(words: String, deed: String, tap: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    val palette = LocalPalette.current
    Text(words, style = Type.subhead, color = palette.secondary, align = TextAlign.Center)
    LiquidButton(tap, rememberCardBackdrop(palette.ground), height = 48.dp, floats = false, surfaceColor = palette.fill) { Text(deed, style = Type.subheadStrong) }
}
