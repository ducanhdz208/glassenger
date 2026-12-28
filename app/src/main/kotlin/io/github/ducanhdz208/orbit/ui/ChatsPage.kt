package io.github.ducanhdz208.orbit.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import android.widget.Toast
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
import io.github.ducanhdz208.orbit.ui.parts.PullToRefresh
import io.github.ducanhdz208.orbit.ui.parts.rememberNow
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

private enum class Filter(val label: String) { ALL("All"), UNREAD("Unread"), GROUPS("Groups") }

/** The way in: people to write to, what is new, and every chat below. */
@Composable
fun ChatsPage(chats: List<Chat>?, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.orbit
    val palette = LocalPalette.current
    val link by app.messenger.link.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val account = app.accounts.seat.collectAsStateWithLifecycle().value.key
    val list = rememberLazyListState()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val now = rememberNow()
    val unread = remember(chats) { chats.orEmpty().count { it.unread } }
    val shown = remember(chats, filter) {
        chats.orEmpty().filter { filter == Filter.ALL || filter == Filter.UNREAD && it.unread || filter == Filter.GROUPS && it.group }
    }
    LaunchedEffect(list, chats?.size) {
        // The next page is fetched a little before the end is reached.
        snapshotFlow { list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) > it.totalItemsCount - 6 && it.totalItemsCount > 16 } }
            .distinctUntilChanged().filter { it }.collect { app.messenger.more() }
    }
    val context = LocalContext.current
    PullToRefresh(topRoom() + 8.dp, { app.messenger.refresh()?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }) {
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), list, PaddingValues(top = topRoom(), bottom = bottomRoom())) {
        item("title") {
            Row(Modifier.padding(start = 20.dp, end = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                PageTitle("Chats")
                val state = when (link.state) {
                    Link.CONNECTING -> "Connecting…"
                    Link.OFFLINE -> "Offline"
                    else -> ""
                }
                Crossfade(state, Modifier.weight(1f).padding(top = 9.dp), tween(220), "state") { Text(it, Modifier.fillMaxWidth(), Type.subhead, palette.secondary, maxLines = 1) }
                AccountButton()
            }
        }
        item("trouble") { Trouble(Modifier.animateItem().padding(horizontal = 16.dp).padding(top = 14.dp)) }
        if (!chats.isNullOrEmpty()) item("people") { PeopleRow(chats, now, onOpen) }
        if (link.history == Link.LOCKED && account !in settings.pinLater) item("locked") {
            LockedCard(Modifier.animateItem().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 4.dp)) { app.settings.update { it.copy(pinLater = it.pinLater + account) } }
        }
        if (!chats.isNullOrEmpty()) item("filters") {
            Row(Modifier.animateItem().selectableGroup().padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                for (one in Filter.entries) Chip(if (one == Filter.UNREAD && unread > 0) "Unread $unread" else one.label, one == filter) { filter = one }
            }
        }
        if (chats != null && shown.isEmpty()) item("empty") {
            Text(
                when {
                    link.state == Link.CONNECTING && chats.isEmpty() -> "Fetching your chats…"
                    filter == Filter.UNREAD -> "You're all caught up"
                    filter == Filter.GROUPS -> "No groups yet"
                    else -> "No chats yet. They appear here as soon as somebody writes."
                },
                Modifier.animateItem().fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp), Type.subhead, palette.secondary, TextAlign.Center,
            )
        }
        rows(shown, onOpen)
    }
    }
}

/** What a search has found. */
@Composable
fun SearchPage(found: List<Chat>, modifier: Modifier = Modifier, onOpen: (Chat) -> Unit) {
    LazyColumn(modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = PaddingValues(top = topRoom(), bottom = bottomRoom())) {
        item("title") { PageTitle("Search", Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp)) }
        if (found.isEmpty()) item("empty") { Text("Nobody by that name", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = LocalPalette.current.secondary) }
        rows(found, onOpen)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.rows(chats: List<Chat>, onOpen: (Chat) -> Unit) =
    items(chats, { it.id }, { "chat" }) { chat ->
        val zone = remember { ZoneId.systemDefault() }
        Box(Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 420f), fadeOutSpec = tween(120))) { ChatRow(chat, Talk.shortTime(chat.activity, zone, LocalDate.now(zone)), onOpen) }
    }

@Composable
private fun Chip(label: String, on: Boolean, tap: () -> Unit) {
    val palette = LocalPalette.current
    val ground by animateColorAsState(if (on) palette.ink else palette.fill, tween(200), label = "chip")
    val words by animateColorAsState(if (on) palette.ground else palette.ink, tween(200), label = "chip words")
    // Looks 36 high and can be hit on 48.
    Box(Modifier.height(48.dp).selectable(on, null, null, role = Role.Tab, onClick = tap), Alignment.Center) {
        Text(
            label, Modifier.clip(Capsule()).background(ground).padding(horizontal = 16.dp, vertical = 8.dp),
            Type.subheadStrong, words, maxLines = 1,
        )
    }
}

/** Says that there is more to see, and can be put away: the PIN can also be entered in a chat and under "You". */
@Composable
private fun LockedCard(modifier: Modifier, onLater: () -> Unit) {
    val palette = LocalPalette.current
    val card = rememberCanvasBackdrop { drawRect(palette.cardSolid) }
    val unlock = LocalUnlock.current
    Row(
        modifier.fillMaxWidth().clip(RoundedRectangle(24.dp)).background(palette.card).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.Lock, null, size = 20.dp)
        Column(Modifier.weight(1f)) {
            Text("Old messages are locked", style = Type.subheadStrong)
            Text("Use your Messenger PIN", style = Type.footnote, color = palette.secondary)
        }
        LiquidButton(unlock, card, height = 40.dp, padding = 15.dp, floats = false, lit = true) { Text("Unlock", style = Type.subheadStrong, color = palette.onAccent) }
        Box(Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onLater).semantics { contentDescription = "Later" }, Alignment.Center) {
            Icon(Icons.Cross, null, size = 14.dp, color = palette.secondary)
        }
    }
}

@Composable
private fun ChatRow(chat: Chat, time: String, onOpen: (Chat) -> Unit) {
    val palette = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    val hold = LocalHold.current
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val place = remember { arrayOfNulls<Rect>(1) } // only looked up when it is held, so nothing is drawn again for it
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).onGloballyPositioned { place[0] = it.boundsInRoot() }.clip(RoundedRectangle(22.dp)).background(if (pressed) palette.fill else Color.Transparent)
            .combinedClickable(
                touch, null, role = Role.Button, onLongClickLabel = "More",
                onLongClick = { place[0]?.let { haptics.performHapticFeedback(HapticFeedbackType.LongPress); hold(Held(chat, time, it)) } },
            ) { onOpen(chat) }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) { ChatLine(chat, time, Modifier.flies(chat.id)) }
}

/** What a line of the list says about a chat. */
@Composable
fun ChatLine(chat: Chat, time: String, orb: Modifier = Modifier) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        LiveOrb(chat, 58.dp, rememberNow(), orb, ago = true)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title, Modifier.weight(1f, fill = false), if (chat.unread) Type.headline else Type.body, maxLines = 1)
                if (chat.pinned) Icon(Icons.Pin, "pinned", size = 14.dp, color = palette.secondary)
                if (chat.muted) Icon(Icons.Muted, "muted", size = 14.dp, color = palette.secondary)
            }
            val typing by LocalContext.current.orbit.messenger.typing.collectAsStateWithLifecycle()
            if (chat.id in typing) Text("typing…", style = Type.subheadStrong, color = palette.control, maxLines = 1) else Text(
                chat.line, style = if (chat.unread) Type.subheadStrong else Type.subhead,
                color = if (chat.unread) palette.ink else palette.secondary, maxLines = 1,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(time, style = Type.footnote, color = palette.secondary)
            Box(
                Modifier.size(11.dp).then(
                    if (chat.unread) Modifier.clip(CircleShape).background(palette.markBrush).semantics { contentDescription = "new" } else Modifier,
                ),
            )
        }
    }
}
