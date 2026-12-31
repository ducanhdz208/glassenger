package io.github.ducanhdz208.glassenger.ui.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import io.github.ducanhdz208.glassenger.Sought
import io.github.ducanhdz208.glassenger.Wanted
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.StaysLit
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type

/**
 * The voice message that goes on after its chat was left, above whatever page is there: below the header over a chat, above the bar of the tabs
 * otherwise. [open] is the chat on the screen.
 */
@Composable
fun BoxScope.VoiceBar(open: String?, behind: Backdrop) {
    val app = LocalContext.current.glassenger
    val voices = app.voices
    val account = remember { app.accounts.seat.value.key }
    // Another account, or none at all, has nothing to do with it.
    DisposableEffect(Unit) { onDispose { if (app.accounts.seat.value.key != account || app.messenger.loggedIn.value != true) voices.stop() } }
    val playing = voices.said
    val shown = playing != null && playing.account == account && playing.chat != open
    // Stays what it was while it goes.
    val last = remember { mutableStateOf(playing) }.apply { if (shown) value = playing }.value
    StaysLit { voices.playing }
    val below = open != null
    AnimatedVisibility(
        shown, Modifier.align(if (below) Alignment.TopCenter else Alignment.BottomCenter).then(if (below) Modifier.statusBarsPadding().padding(top = 70.dp) else Modifier.navigationBarsPadding().padding(bottom = 92.dp)).padding(horizontal = 14.dp),
        enter = fadeIn(tween(180)) + slideInVertically(spring(0.86f, 460f)) { if (below) -it / 2 else it / 2 } + scaleIn(spring(0.8f, 500f), 0.9f),
        exit = fadeOut(tween(140)) + slideOutVertically(spring(1f, 600f)) { if (below) -it / 2 else it / 2 } + scaleOut(tween(140), 0.92f),
    ) {
        val one = last ?: return@AnimatedVisibility
        val palette = LocalPalette.current
        val chat = app.messenger.chats.value?.firstOrNull { it.id == one.chat }
        val title = if (one.message.mine) "You" else one.message.sender.ifEmpty { chat?.title ?: "Voice message" }
        GlassBar(behind, Modifier.widthIn(max = 480.dp).heightIn(min = 52.dp)) {
            PlayButton(voices.playing, null, palette.fill, palette.ink, 38.dp, if (voices.playing) "Pause the voice message" else "Play the voice message", null) { voices.toggle() }
            Column(
                Modifier.weight(1f).clickable(null, null, role = Role.Button, onClickLabel = "Go to the message") {
                    app.sought.value = Sought(one.chat, one.message.id)
                    app.wanted.value = Wanted(one.account, one.chat)
                }.padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Text(title, style = Type.subheadStrong, maxLines = 1)
                val where = chat?.takeIf { it.group }?.title?.plus(" · ").orEmpty()
                Text(where + if (voices.length > 0) "${Measure.clock(voices.at)} / ${Measure.clock(voices.length)}" else "Loading…", style = Type.caption.copy(fontFeatureSettings = "tnum"), color = palette.secondary, maxLines = 1)
            }
            Speed(voices, palette.ink)
            Box(Modifier.size(48.dp).clickable(null, null, role = Role.Button) { voices.stop() }.semantics { contentDescription = "Stop" }, Alignment.Center) {
                Icon(Icons.Cross, null, size = 14.dp, color = palette.secondary)
            }
        }
    }
}
