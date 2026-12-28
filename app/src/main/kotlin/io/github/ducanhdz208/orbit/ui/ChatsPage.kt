package io.github.ducanhdz208.orbit.ui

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
import androidx.compose.ui.graphics.Color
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
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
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
    // Who is there comes first, as in Messenger.
    val people = remember(chats, now) { chats.orEmpty().filter { !it.group }.sortedByDescending { Talk.isHere(it.seen, now) }.take(12) }
    val unread = remember(chats) { chats.orEmpty().count { it.unread } }
    val shown = remember(chats, filter) {
        chats.orEmpty().filter { filter == Filter.ALL || filter == Filter.UNREAD && it.unread || filter == Filter.GROUPS && it.group }
    }
    LaunchedEffect(list, chats?.size) {
        // The next page is fetched a little before the end is reached.
        snapshotFlow { list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) > it.totalItemsCount - 6 && it.totalItemsCount > 16 } }
            .distinctUntilChanged().filter { it }.collect { app.messenger.more() }
    }
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), list, PaddingValues(top = topRoom(), bottom = bottomRoom())) {
        item("title") {
            Row(Modifier.padding(start = 20.dp, end = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                PageTitle("Chats")
                val state = when (link.state) {
                    Link.CONNECTING -> "Connecting…"
                    Link.OFFLINE -> "Offline"
                    else -> ""
                }
                Text(state, Modifier.weight(1f).padding(top = 9.dp), Type.subhead, palette.secondary, maxLines = 1)
                AccountButton()
            }
        }
        item("trouble") { Trouble(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp)) }
        if (people.isNotEmpty()) item("people") {
            LazyRow(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 6.dp)) {
                items(people, { it.id }) { Person(it, onOpen) }
            }
        }
        if (link.history == Link.LOCKED && account !in settings.pinLater) item("locked") {
            LockedCard(Modifier.padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 4.dp)) { app.settings.update { it.copy(pinLater = it.pinLater + account) } }
        }
        if (!chats.isNullOrEmpty()) item("filters") {
            Row(Modifier.selectableGroup().padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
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
                Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp), Type.subhead, palette.secondary, TextAlign.Center,
            )
        }
        rows(shown, onOpen)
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
        ChatRow(chat, Talk.shortTime(chat.activity, zone, LocalDate.now(zone)), onOpen)
    }

@Composable
private fun Person(chat: Chat, onOpen: (Chat) -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier.width(82.dp).clip(RoundedRectangle(20.dp)).clickable(null, null, role = Role.Button) { onOpen(chat) }.padding(vertical = 8.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally,
    ) {
        LiveOrb(chat, 62.dp, rememberNow())
        Text(
            chat.short, Modifier.padding(horizontal = 4.dp), if (chat.unread) Type.footnoteStrong else Type.footnote,
            if (chat.unread) palette.ink else palette.secondary, TextAlign.Center, maxLines = 1,
        )
    }
}

@Composable
private fun Chip(label: String, on: Boolean, tap: () -> Unit) {
    val palette = LocalPalette.current
    // Looks 36 high and can be hit on 48.
    Box(Modifier.height(48.dp).selectable(on, null, null, role = Role.Tab, onClick = tap), Alignment.Center) {
        Text(
            label, Modifier.clip(Capsule()).background(if (on) palette.ink else palette.fill).padding(horizontal = 16.dp, vertical = 8.dp),
            Type.subheadStrong, if (on) palette.ground else palette.ink, maxLines = 1,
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
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedRectangle(22.dp)).background(if (pressed || menu) palette.fill else Color.Transparent)
                .combinedClickable(
                    touch, null, role = Role.Button, onLongClickLabel = "More",
                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                ) { onOpen(chat) }
                .heightIn(min = 78.dp).padding(horizontal = 12.dp, vertical = 9.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            LiveOrb(chat, 58.dp, rememberNow(), Modifier.flies(chat.id))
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
        if (menu) RowMenu(chat) { menu = false }
    }
}

@Composable
private fun RowMenu(chat: Chat, onClose: () -> Unit) {
    val palette = LocalPalette.current
    val messenger = LocalContext.current.orbit.messenger
    val scope = LocalContext.current.orbit.scope
    val drop = with(LocalDensity.current) { 62.dp.roundToPx() }
    Popup(Alignment.TopCenter, IntOffset(0, drop), onClose, PopupProperties(focusable = true)) {
        Column(
            Modifier.padding(16.dp).shadow(18.dp, RoundedRectangle(20.dp)).clip(RoundedRectangle(20.dp)).background(if (palette.dark) palette.pressed else palette.ground).width(230.dp),
        ) {
            @Composable
            fun entry(name: String, work: suspend () -> Unit) = Text(
                name, Modifier.fillMaxWidth().clickable(role = Role.Button) { onClose(); scope.launch { work() } }.padding(horizontal = 18.dp, vertical = 14.dp),
            )
            entry(if (chat.pinned) "Unpin" else "Pin to top") { messenger.pin(chat.id, !chat.pinned) }
            Box(Modifier.fillMaxWidth().height(0.7.dp).background(palette.rule))
            entry(if (chat.muted) "Unmute" else "Mute") { messenger.mute(chat.id, !chat.muted) }
            if (chat.unread) {
                Box(Modifier.fillMaxWidth().height(0.7.dp).background(palette.rule))
                entry("Mark as read") { messenger.seen(chat.id) }
            }
        }
    }
}
