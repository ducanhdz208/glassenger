package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.Wanted
import io.github.ducanhdz208.glassenger.core.Setup
import io.github.ducanhdz208.glassenger.notify.Channels
import io.github.ducanhdz208.glassenger.notify.Fresh
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import io.github.ducanhdz208.glassenger.ui.parts.LocalUnder
import androidx.compose.runtime.CompositionLocalProvider

/** What comes in above everything else while Glassenger is open: a message from another chat, and once the set-up of notifications. */
@Composable
fun Announced(content: @Composable () -> Unit) {
    val app = LocalContext.current.glassenger
    val behind = rememberLayerBackdrop()
    var up by remember { mutableStateOf(false) }
    val seat by app.accounts.seat.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        // The whole page is only drawn into the glass while there is one.
        val setup by app.bell.setup.collectAsStateWithLifecycle()
        Box(if (up || lingering(setup)) Modifier.fillMaxSize().layerBackdrop(behind) else Modifier.fillMaxSize()) { content() }
        Banner(behind) { up = it }
        CompositionLocalProvider(LocalUnder provides behind) { NotificationSetup() }
    }
    LaunchedEffect(seat) {
        if (app.settings.value.tell.asked) return@LaunchedEffect
        seat.messenger.loggedIn.first { it == true }
        delay(1_100) // the chats come first
        app.bell.open.first { it == null }
        if (app.settings.value.tell.asked) return@LaunchedEffect
        app.settings.update { it.copy(tell = it.tell.copy(asked = true)) }
        if (Setup.next(Setup.of(Channels.phone(app, app.settings.value.notify), app.settings.value.tell.looked)) != null) app.bell.setup.value = true
    }
}

/** Somebody has written in a chat that is not open. A tap goes there, and a push upwards sends it away. */
@Composable
private fun BoxScope.Banner(behind: Backdrop, onUp: (Boolean) -> Unit) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val patience = LocalAccessibilityManager.current
    val fresh by app.bell.fresh.collectAsStateWithLifecycle()
    val open by app.bell.open.collectAsStateWithLifecycle()
    val book by app.accounts.book.collectAsStateWithLifecycle()
    val seat by app.accounts.seat.collectAsStateWithLifecycle()
    val last = remember { mutableStateOf<Fresh?>(null) }.apply { if (fresh != null) value = fresh }.value // stays what it was while it goes
    val down by animateFloatAsState(if (fresh != null) 1f else 0f, spring(0.74f, 320f), label = "banner")
    val pulled = remember { Animatable(0f) }
    fun away() { app.bell.fresh.value = null }
    LaunchedEffect(fresh) {
        if (fresh == null) return@LaunchedEffect
        onUp(true)
        pulled.animateTo(0f, spring(0.9f, 500f))
        delay(patience?.calculateRecommendedTimeoutMillis(4_600, containsIcons = false, containsText = true, containsControls = true) ?: 4_600)
        away()
    }
    LaunchedEffect(open, fresh) { if (open != null && fresh?.let { Wanted(it.account, it.chat.id) } == open) away() }
    val there = last != null && (fresh != null || down > 0.002f)
    LaunchedEffect(there) { if (!there) { onUp(false); pulled.snapTo(0f) } }
    if (last == null || !there) return
    val shape = RoundedRectangle(28.dp)
    GlassBar(
        behind,
        Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp).widthIn(max = 520.dp).fillMaxWidth()
            .graphicsLayer {
                translationY = (down - 1f) * (size.height + 72.dp.toPx()) + pulled.value
                val size = 0.94f + 0.06f * down
                scaleX = size
                scaleY = size
            }.shadow(18.dp, shape).clip(shape)
            .draggable(
                rememberDraggableState { by -> scope.launch { pulled.snapTo((pulled.value + if (pulled.value > 0) by / 4 else by).coerceAtMost(with(density) { 26.dp.toPx() })) } }, Orientation.Vertical,
                onDragStopped = { speed -> if (speed < -500f || pulled.value < with(density) { -22.dp.toPx() }) away() else pulled.animateTo(0f, spring(0.7f, 500f)) },
            )
            .clickable(role = Role.Button, onClickLabel = "Open the chat") {
                app.wanted.value = Wanted(last.account, last.chat.id)
                away()
            }
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                customActions = listOf(CustomAccessibilityAction("Close") { away(); true })
            },
        { shape },
    ) {
        AnimatedContent(
            last, Modifier.fillMaxWidth(),
            transitionSpec = { (fadeIn(tween(180)) + slideInVertically(spring(0.8f, 420f)) { -it / 3 }) togetherWith (fadeOut(tween(110)) + slideOutVertically(tween(160)) { it / 4 }) }, label = "message",
        ) { one ->
            Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(start = 12.dp, end = 18.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Orb(one.chat, 44.dp)
                Column(Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(one.chat.title, Modifier.weight(1f, fill = false), Type.headline, maxLines = 1)
                        // The other account is connected as well.
                        if (one.account != seat.key) Text("to ${book.list.firstOrNull { it.key == one.account }?.me?.name.orEmpty()}", style = Type.footnote, color = palette.secondary, maxLines = 1)
                    }
                    Text(one.words, style = Type.subhead, color = if (palette.dark) palette.ink.copy(alpha = 0.82f) else palette.ink.copy(alpha = 0.74f), maxLines = 2)
                }
            }
        }
    }
}
