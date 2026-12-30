package io.github.ducanhdz208.orbit.ui

import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.Sought
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.MessageHit
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
import io.github.ducanhdz208.orbit.ui.parts.PullToRefresh
import io.github.ducanhdz208.orbit.ui.parts.SmallButton
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.orbit.ui.parts.rememberNow
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private enum class Filter(val label: String) { ALL("All"), UNREAD("Unread"), GROUPS("Groups") }

/** The way in: people to write to, what is new, and every chat below. */
@Composable
fun ChatsPage(chats: List<Chat>?, list: LazyListState, onShowAside: () -> Unit, onNew: () -> Unit, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.orbit
    val palette = LocalPalette.current
    val link by app.messenger.link.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val account = app.accounts.seat.collectAsStateWithLifecycle().value.key
    val plain = rememberCardBackdrop(palette.ground)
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
                LiquidButton(onNew, plain, Modifier.semantics { contentDescription = "New chat" }, height = 38.dp, padding = 9.dp, floats = false, surfaceColor = palette.fill) { Icon(Icons.Write, null, size = 20.dp) }
                AccountButton()
            }
        }
        item("trouble") { Trouble(Modifier.animateItem().padding(horizontal = 16.dp).padding(top = 14.dp)) }
        if (!chats.isNullOrEmpty()) item("people") { PeopleRow(chats, now, onOpen) }
        if (link.history == Link.LOCKED && account !in settings.pinLater) item("locked") {
            LockedCard(Modifier.animateItem().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 4.dp)) { app.settings.update { it.copy(pinLater = it.pinLater + account) } }
        }
        if (!chats.isNullOrEmpty()) item("filters") {
            // What was put away has its place at the end, however narrow the phone is.
            Row(Modifier.animateItem().fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                for (one in Filter.entries) Chip(if (one == Filter.UNREAD && unread > 0) "Unread $unread" else one.label, one == filter) { filter = one }
            }
            Box(Modifier.padding(end = 14.dp).size(48.dp).clickable(null, null, role = Role.Button, onClick = onShowAside).semantics { contentDescription = "Archived chats and requests" }, Alignment.Center) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(palette.fill), Alignment.Center) { Icon(Icons.Archive, null, size = 18.dp) }
            }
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

private enum class AsideTab(val key: String, val label: String) { REQUESTS("requests", "Requests"), ARCHIVED("archived", "Archived"), SPAM("spam", "Spam") }

/** Message requests, spam, and archived chats. */
@Composable
internal fun AsideSheet(shown: Boolean, onClose: () -> Unit, onOpen: (Chat) -> Unit) {
    val context = LocalContext.current
    val app = context.orbit
    val messenger = app.messenger
    val palette = LocalPalette.current
    var tab by remember { mutableStateOf(AsideTab.REQUESTS) }
    var items by remember { mutableStateOf<List<Chat>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val busy = remember { mutableStateListOf<String>() }
    val zone = remember { ZoneId.systemDefault() }

    LaunchedEffect(shown, tab) {
        if (!shown) return@LaunchedEffect
        loading = true
        problem = null
        items = messenger.aside()
        problem = messenger.fetchAside(tab.key, more = false)
        items = messenger.aside()
        loading = false
    }

    // It goes on when the sheet is closed, and one tap is enough.
    fun settle(chat: Chat, how: suspend (String) -> String?) {
        if (chat.id in busy) return
        busy += chat.id
        app.scope.launch(Dispatchers.Main) {
            how(chat.id)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
            items = messenger.aside()
            busy -= chat.id
        }
    }

    SheetOver(shown, onClose, stretches = true) {
        val visible = remember(items, tab) { items.filter { it.folder == tab.key } }
        Column(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp), Arrangement.spacedBy(10.dp)) {
            Text("Other chats", Modifier.padding(horizontal = 20.dp), Type.headline)
            Row(Modifier.padding(horizontal = 16.dp).selectableGroup(), Arrangement.spacedBy(8.dp)) {
                for (t in AsideTab.entries) {
                    val count = items.count { it.folder == t.key }
                    Chip(if (count > 0) "${t.label} $count" else t.label, t == tab) { tab = t }
                }
            }
            if (loading && visible.isEmpty()) {
                Text("Loading…", Modifier.fillMaxWidth().padding(28.dp), Type.subhead, palette.secondary, TextAlign.Center)
            } else if (visible.isEmpty()) {
                Text(if (problem == null) "Nothing in ${tab.label.lowercase()}" else "This could not be loaded. Try again later.", Modifier.fillMaxWidth().padding(28.dp), Type.subhead, palette.secondary, TextAlign.Center)
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(visible, { it.id }) { chat ->
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(chat) }.padding(horizontal = 18.dp, vertical = 10.dp),
                            Arrangement.spacedBy(12.dp),
                            Alignment.CenterVertically,
                        ) {
                            LiveOrb(chat, 46.dp, rememberNow())
                            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                                Text(chat.title, style = Type.subheadStrong, maxLines = 1)
                                if (chat.line.isNotEmpty()) Text(chat.line, style = Type.footnote, color = palette.secondary, maxLines = 1)
                                else Text(Talk.shortTime(chat.activity, zone, LocalDate.now(zone)), style = Type.footnote, color = palette.secondary)
                            }
                            if (tab == AsideTab.REQUESTS || tab == AsideTab.SPAM) {
                                SmallButton({ settle(chat, messenger::acceptRequest) }, lit = true) { Text("Accept", style = Type.footnoteStrong, color = palette.onAccent) }
                            } else if (tab == AsideTab.ARCHIVED) {
                                SmallButton({ settle(chat) { messenger.archive(it, false) } }) { Text("Unarchive", style = Type.footnoteStrong) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What a search has found: matching chats and matching messages. */
@Composable
fun SearchPage(found: List<Chat>, query: String, allChats: List<Chat>, modifier: Modifier = Modifier, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.orbit
    val messenger = app.messenger
    val palette = LocalPalette.current
    var hits by remember { mutableStateOf<List<MessageHit>>(emptyList()) }
    var sought by remember { mutableStateOf("") } // the words that they belong to
    val trimmed = query.trim()
    LaunchedEffect(trimmed) {
        if (trimmed.length < 2) {
            hits = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        hits = messenger.searchMessages(trimmed, limit = 30)
        sought = trimmed
    }
    // Something may have been said in a chat that was put away.
    val away by produceState(emptyList<Chat>()) { value = messenger.aside() }
    val byId = remember(allChats, away) { (away + allChats).associateBy { it.id } }
    val zone = remember { ZoneId.systemDefault() }
    LazyColumn(modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = PaddingValues(top = topRoom(), bottom = bottomRoom())) {
        item("title") { PageTitle("Search", Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp)) }
        if (found.isEmpty() && hits.isEmpty()) item("empty") {
            Text(if (trimmed.length < 2) "Nobody by that name" else if (sought != trimmed) "Searching…" else "Nothing found", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = palette.secondary)
        }
        rows(found, onOpen)
        if (hits.isNotEmpty()) {
            item("msg-head") {
                Text("Messages", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), Type.title3)
            }
            items(hits, { "${it.chat}:${it.id}" }) { hit ->
                val target = byId[hit.chat] ?: Chat(hit.chat)
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        app.sought.value = Sought(hit.chat, hit.id)
                        onOpen(target)
                    }.padding(horizontal = 20.dp, vertical = 10.dp),
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    LiveOrb(target, 42.dp, rememberNow())
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(target.title, Modifier.weight(1f, fill = false), Type.subheadStrong, maxLines = 1)
                            Text(Talk.shortTime(hit.ts, zone, LocalDate.now(zone)), style = Type.caption, color = palette.secondary)
                        }
                        val line = if (hit.sender.isNotEmpty() && target.group) "${hit.sender}: ${hit.text}" else hit.text
                        Text(line, style = Type.footnote, color = palette.secondary, maxLines = 2)
                    }
                }
            }
        }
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
        SmallButton(tap, Modifier.clearAndSetSemantics {}, height = 37.dp, padding = 16.dp, color = ground) { Text(label, style = Type.subheadStrong, color = words, maxLines = 1) }
    }
}

/** Says that there is more to see, and can be put away: the PIN can also be entered in a chat and under "You". */
@Composable
private fun LockedCard(modifier: Modifier, onLater: () -> Unit) {
    val palette = LocalPalette.current
    val card = rememberCardBackdrop(palette.cardSolid)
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
    val hold = LocalHold.current
    val lift = LocalHeldLine.current
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val place = remember { arrayOfNulls<Rect>(1) } // only looked up when it is held, so nothing is drawn again for it
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).onGloballyPositioned { place[0] = Rect(it.positionInRoot(), it.size.toSize()) }.clip(RoundedRectangle(22.dp)).background(if (pressed) palette.fill else Color.Transparent)
            .combinedClickable(
                touch, null, role = Role.Button, onLongClickLabel = "More",
                onLongClick = { place[0]?.let { hold(Held(chat, time, it) { place[0] ?: it }) } },
            ) { onOpen(chat) }
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) { Box(Modifier.graphicsLayer { alpha = if (lift.hides(chat.id)) 0f else 1f }) { ChatLine(chat, time, Modifier.flies(chat.id)) } }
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
            val app = LocalContext.current.orbit
            val drafts by app.drafts.state.collectAsStateWithLifecycle()
            val draft = drafts["${app.accounts.seat.value.key}/${chat.id}"].orEmpty()
            if (chat.id in typing) Text("typing…", style = Type.subheadStrong, color = palette.control, maxLines = 1)
            else if (draft.isNotBlank() && !chat.unread) Row {
                Text("Draft: ", style = Type.subheadStrong, color = palette.control, maxLines = 1)
                Text(draft.replace('\n', ' '), style = Type.subhead, color = palette.secondary, maxLines = 1)
            } else Text(
                chat.line, style = if (chat.unread) Type.subheadStrong else Type.subhead,
                color = if (chat.unread) palette.ink else palette.secondary, maxLines = 1,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(time, style = Type.footnote, color = palette.secondary)
            if (!chat.unread && chat.mine && chat.mark.isNotEmpty()) {
                // Between two people the picture of the other one says that it was seen, as in the chat.
                if (chat.mark == "seen" && !chat.group) Orb(chat, 15.dp) else MarkSign(chat.mark, size = 15.dp)
            } else Box(
                Modifier.size(11.dp).then(
                    if (chat.unread) Modifier.clip(CircleShape).background(palette.markBrush).semantics { contentDescription = "new" } else Modifier,
                ),
            )
        }
    }
}
