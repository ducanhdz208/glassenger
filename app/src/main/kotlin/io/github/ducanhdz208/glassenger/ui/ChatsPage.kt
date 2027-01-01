package io.github.ducanhdz208.glassenger.ui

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.LiveOrb
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.PullToRefresh
import io.github.ducanhdz208.glassenger.ui.parts.SmallButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.parts.rememberNow
import io.github.ducanhdz208.glassenger.ui.parts.rememberToday
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private enum class Filter(val label: String) { ALL("All"), UNREAD("Unread"), GROUPS("Groups") }

/** The way in: people to write to, what is new, and every chat below. */
@Composable
fun ChatsPage(chats: List<Chat>?, list: LazyListState, landscape: Boolean, onShowAside: () -> Unit, onNew: () -> Unit, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val link by app.messenger.link.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val account = app.accounts.seat.collectAsStateWithLifecycle().value.key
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
    val knocks by app.messenger.knocks.collectAsStateWithLifecycle()
    val typing by app.messenger.typing.collectAsStateWithLifecycle()
    val drafts by app.drafts.state.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val today = rememberToday(zone)
    val swiping = remember { Swiping() }
    // A line that stands aside goes back as soon as the list moves on.
    LaunchedEffect(list, filter) {
        swiping.open = null
        snapshotFlow { list.isScrollInProgress }.filter { it }.collect { swiping.open = null }
    }
    val top = topRoom()
    val bottom = bottomRoom()
    val people = rememberLazyListState()
    // The title and the people leave the list when the phone is turned. Whoever was at its top is there again in the first picture.
    val turned = remember { booleanArrayOf(landscape) }
    SideEffect {
        if (turned[0] != landscape) {
            turned[0] = landscape
            if (Snapshot.withoutReadObservation { list.firstVisibleItemIndex } <= 2) list.requestScrollToItem(0)
        }
    }
    val entries: LazyListScope.() -> Unit = {
        // Something has to be first that is never empty: above a row without any height the list thinks that it can go on up, takes the whole
        // pull for itself, and its rows fly out of the picture.
        if (landscape) item("edge") { Spacer(Modifier.height(1.dp)) } else item("title") { Header(link.state, onNew) }
        item("trouble") { Trouble(Modifier.animateItem().padding(horizontal = 16.dp).padding(top = 14.dp)) }
        if (!landscape && !chats.isNullOrEmpty()) item("people") { PeopleTray(chats, now, people, false, onOpen = onOpen) }
        if (link.history == Link.LOCKED && account !in settings.pinLater) item("locked") {
            LockedCard(Modifier.animateItem().padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 4.dp)) { app.settings.update { it.copy(pinLater = it.pinLater + account) } }
        }
        if (!chats.isNullOrEmpty()) item("filters") {
            // What was put away has its place at the end, however narrow the phone is.
            Row(Modifier.animateItem().fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                    for (one in Filter.entries) Chip(if (one == Filter.UNREAD && unread > 0) "Unread $unread" else one.label, one == filter) { filter = one }
                }
                val waiting = when (knocks) {
                    0 -> "Archived chats and requests"
                    1 -> "Archived chats and requests, 1 new request"
                    else -> "Archived chats and requests, $knocks new requests"
                }
                Round(Icons.Archive, waiting, Modifier.padding(end = 14.dp), knocks, onShowAside)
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
        items(shown, { it.id }, { "chat" }) { chat ->
            Box(Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 420f), fadeOutSpec = tween(120))) {
                SwipedRow(
                    chat,
                    Talk.shortTime(chat.activity, zone, today),
                    swiping,
                    isTyping = chat.id in typing,
                    draft = drafts["$account/${chat.id}"].orEmpty(),
                ) {
                    swiping.open = null
                    onOpen(it)
                }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (landscape) Box(Modifier.padding(top = top, bottom = 8.dp)) { Header(link.state, onNew) }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (landscape && !chats.isNullOrEmpty()) {
                Box(Modifier.width(88.dp).fillMaxHeight().fadesAbove(people), Alignment.TopCenter) { PeopleTray(chats, now, people, true, bottom, onOpen) }
            }
            // Always in this place, so that it stays the same list however the phone is held.
            Box(Modifier.weight(1f).fillMaxHeight().then(if (landscape) Modifier.fadesAbove(list) else Modifier)) {
                PullToRefresh(if (landscape) 0.dp else top + 8.dp, { app.messenger.refresh()?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }) {
                    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = if (landscape) 0.dp else top, bottom = bottom), content = entries)
                }
            }
        }
    }
}

@Composable
private fun Header(link: String, onNew: () -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.padding(start = 20.dp, end = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        BrandTitle("Glassenger")
        val state = when (link) {
            Link.CONNECTING -> "Connecting…"
            Link.OFFLINE -> "Offline"
            else -> ""
        }
        Crossfade(state, Modifier.weight(1f).padding(top = 5.dp), tween(220), "state") { Text(it, Modifier.fillMaxWidth(), Type.subhead, palette.secondary, maxLines = 1) }
        LiquidButton(onNew, rememberCardBackdrop(palette.ground), Modifier.semantics { contentDescription = "New chat" }, height = 38.dp, padding = 9.dp, floats = false, surfaceColor = palette.fill) { Icon(Icons.Write, null, size = 20.dp) }
        AccountButton()
    }
}

/** What scrolls up under a title that stays fades away there. Only in the picture, and only once something is up there. */
private fun Modifier.fadesAbove(list: LazyListState): Modifier {
    fun gone(high: Float) = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / high).coerceIn(0f, 1f)
    return graphicsLayer { compositingStrategy = if (list.canScrollBackward) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent {
        drawContent()
        val high = 14.dp.toPx()
        val share = gone(high)
        if (share > 0f) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - share), Color.Black), 0f, high), size = Size(size.width, high), blendMode = BlendMode.DstIn)
    }
}

/** The brand title styled with the violet-to-pink gradient of the app icon. */
@Composable
private fun BrandTitle(text: String) {
    val dark = LocalPalette.current.dark
    val brush = remember(dark) {
        if (dark) Brush.linearGradient(0f to Color(0xFFA660FF), 0.55f to Color(0xFFD95BFF), 1f to Color(0xFFFF6EB2))
        else Brush.linearGradient(0f to Color(0xFF8B2CF5), 0.55f to Color(0xFFC63BE0), 1f to Color(0xFFFF4D9D))
    }
    BasicText(
        text,
        Modifier.semantics { heading() },
        style = Type.title.copy(brush = brush),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** One of the small round ways at the end of the filters, with the number of what waits there. */
@Composable
private fun Round(icon: ImageVector, name: String, modifier: Modifier = Modifier, waiting: Int = 0, onClick: () -> Unit) =
    Box(modifier.size(48.dp).clickable(null, null, role = Role.Button, onClick = onClick).semantics { contentDescription = name }, Alignment.Center) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(LocalPalette.current.fill), Alignment.Center) { Icon(icon, null, size = 18.dp) }
        Badge(waiting, Modifier.align(Alignment.TopEnd))
    }

/** A line of the list that can be pushed aside: to the left it is put away, to the right it can be muted and marked. */
@Composable
private fun SwipedRow(chat: Chat, time: String, swiping: Swiping, isTyping: Boolean, draft: String, onOpen: (Chat) -> Unit) {
    val context = LocalContext.current
    val app = context.glassenger
    fun ask(deed: suspend Messenger.() -> String?) {
        val messenger = app.messenger
        app.scope.launch(Dispatchers.Main) { messenger.deed()?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() } }
    }
    val mute = SwipeDeed(Icons.Muted, if (chat.muted) "Unmute" else "Mute") { ask { mute(chat.id, !chat.muted) } }
    val mark = SwipeDeed(if (chat.unread) Icons.Check else Icons.MarkUnread, if (chat.unread) "Read" else "Unread") {
        ask { if (chat.unread) { seen(chat.id); null } else markUnread(chat.id) }
    }
    val away = SwipeDeed(Icons.Archive, "Archive") { archive(app, chat) }
    // A screen reader has them without swiping.
    val actions = listOf(away, mute, mark).map { deed -> CustomAccessibilityAction(if (deed === mark) "Mark as ${deed.name.lowercase()}" else deed.name) { deed.tap(); true } }
    SwipeRow(chat.id, swiping, listOf(mute, mark), away) {
        ChatRow(chat, time, onOpen, Modifier.semantics { customActions = actions }, isTyping = isTyping, draft = draft) {
            // Whoever touches a line that stands aside wants it back first.
            (swiping.open == chat.id).also { if (it) swiping.open = null }
        }
    }
}

internal fun androidx.compose.foundation.lazy.LazyListScope.rows(chats: List<Chat>, onOpen: (Chat) -> Unit) =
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
    Box(Modifier.height(48.dp).selectable(on, null, null, role = Role.Tab, onClick = tap).semantics { contentDescription = label }, Alignment.Center) {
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

/** [only] takes a touch for something else, and says so. */
@Composable
internal fun ChatRow(
    chat: Chat,
    time: String,
    onOpen: (Chat) -> Unit,
    modifier: Modifier = Modifier,
    isTyping: Boolean? = null,
    draft: String? = null,
    only: () -> Boolean = { false },
) {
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
                onLongClick = { if (!only()) place[0]?.let { hold(Held(chat, time, it) { place[0] ?: it }) } },
            ) { if (!only()) onOpen(chat) }.then(modifier)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Box(Modifier.graphicsLayer { alpha = if (lift.hides(chat.id)) 0f else 1f }) {
            if (isTyping != null && draft != null) ChatLineContent(chat, time, Modifier.flies(chat.id), isTyping, draft)
            else ChatLine(chat, time, Modifier.flies(chat.id))
        }
    }
}

/** What a line of the list says about a chat. */
@Composable
fun ChatLine(chat: Chat, time: String, orb: Modifier = Modifier) {
    val app = LocalContext.current.glassenger
    val typing by app.messenger.typing.collectAsStateWithLifecycle()
    val drafts by app.drafts.state.collectAsStateWithLifecycle()
    val draft = drafts["${app.accounts.seat.value.key}/${chat.id}"].orEmpty()
    ChatLineContent(chat, time, orb, chat.id in typing, draft)
}

@Composable
private fun ChatLineContent(chat: Chat, time: String, orb: Modifier, isTyping: Boolean, draft: String) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        // The orb in the chat has no "12m", so it fades in on the way back.
        val flight = LocalFlight.current
        LiveOrb(chat, 58.dp, rememberNow(), ago = flight == null || flight.chat != chat.id || flight.home, around = orb)
        Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title, Modifier.weight(1f, fill = false), if (chat.unread) Type.chatTitleUnread else Type.chatTitle, maxLines = 1)
                if (chat.pinned) Icon(Icons.Pin, "pinned", size = 14.dp, color = palette.secondary)
                if (chat.muted) Icon(Icons.Muted, "muted", size = 14.dp, color = palette.secondary)
            }
            if (isTyping) Text("typing…", style = Type.chatLineUnread, color = palette.control, maxLines = 1)
            else if (draft.isNotBlank() && !chat.unread) Row {
                Text("Draft: ", style = Type.chatLineUnread, color = palette.control, maxLines = 1)
                Text(draft.replace('\n', ' '), style = Type.chatLine, color = palette.secondary, maxLines = 1)
            } else Text(
                chat.line, style = if (chat.unread) Type.chatLineUnread else Type.chatLine,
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
