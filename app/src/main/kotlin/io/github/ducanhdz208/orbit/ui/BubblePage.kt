package io.github.ducanhdz208.orbit.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Crowd
import io.github.ducanhdz208.orbit.data.Seat
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.orbit.ui.theme.GlowTheme
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import io.github.ducanhdz208.orbit.ui.theme.ground
import io.github.ducanhdz208.orbit.ui.theme.isDark

/**
 * The root of a bubble: one chat of one account. [onBack] folds the bubble up, and [onFull] opens the chat in the whole app, where
 * the page about it, notes and the PIN are.
 */
@Composable
fun BubblePage(account: String, chat: String, onBack: () -> Unit, onFull: () -> Unit) {
    val app = LocalContext.current.orbit
    val settings by app.settings.state.collectAsStateWithLifecycle()
    GlowTheme(settings.look, settings.light.isDark()) {
        val seat by app.accounts.seat.collectAsStateWithLifecycle()
        Box(Modifier.fillMaxSize().ground(LocalPalette.current)) {
            // A bubble is no way around the app lock.
            BehindLock {
            // Every part of a chat asks for the account that is shown, so with another one nothing of this chat may be drawn. Asked for
            // directly as well: what was collected may be a moment old.
            if (seat.key == account && app.accounts.seat.value === seat) key(seat) { Alone(seat, chat, onBack, onFull) }
            else Elsewhere("This chat belongs to your other account.", "Show it") { app.accounts.show(account) }
            }
        }
    }
}

@Composable
private fun Alone(seat: Seat, id: String, onBack: () -> Unit, onFull: () -> Unit) {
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
            null -> Unit // a moment, after Android had ended Orbit
            false -> Elsewhere("You are signed out.", "Open Orbit", onFull)
            true -> {
                val chat = chats?.firstOrNull { it.id == id } ?: friends.firstOrNull { it.id == id }?.let(Crowd::asChat) ?: away ?: Chat(id)
                CompositionLocalProvider(LocalUnlock provides onFull, LocalNotes provides { _ -> onFull() }, LocalGallery provides showGallery, LocalOpenPhotoKey provides gallery.hiddenKey) {
                    ChatDress(chat, covered = false) { Conversation(chat, onFull, onBack) }
                }
            }
        }
    }
    PhotoGalleryViewer(gallery)
}

@Composable
private fun Elsewhere(words: String, deed: String, tap: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    val palette = LocalPalette.current
    Text(words, style = Type.subhead, color = palette.secondary, align = TextAlign.Center)
    LiquidButton(tap, rememberCardBackdrop(palette.ground), height = 48.dp, floats = false, surfaceColor = palette.fill) { Text(deed, style = Type.subheadStrong) }
}
