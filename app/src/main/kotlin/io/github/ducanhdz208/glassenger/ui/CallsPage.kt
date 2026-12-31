package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.glassenger.call.CallActivity
import io.github.ducanhdz208.glassenger.call.callElsewhere
import io.github.ducanhdz208.glassenger.core.CallBook
import io.github.ducanhdz208.glassenger.core.Called
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.LiveOrb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberNow
import io.github.ducanhdz208.glassenger.ui.parts.rememberToday
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.time.ZoneId

private const val PAGE = 100

/** The calls of all chats, day by day. A tap goes to the chat, and the button at the end calls back. */
@Composable
internal fun CallsPage(list: LazyListState, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.glassenger
    val messenger = app.messenger
    val palette = LocalPalette.current
    val zone = remember { ZoneId.systemDefault() }
    val today = rememberToday(zone)
    val chats by messenger.chats.collectAsStateWithLifecycle()
    var limit by remember { mutableIntStateOf(PAGE) }
    var calls by remember { mutableStateOf<List<Called>?>(null) }
    var away by remember { mutableStateOf(emptyList<Chat>()) }
    LaunchedEffect(limit) {
        away = messenger.aside()
        calls = messenger.calls(limit)
    }
    // A call that ends now comes into the list.
    LaunchedEffect(limit) { messenger.arrivals.collect { calls = messenger.calls(limit) } }
    val byId = remember(chats, away) { (away + chats.orEmpty()).associateBy { it.id } }
    val days = remember(calls) { CallBook.days(calls.orEmpty(), zone) }
    val atEnd by remember { derivedStateOf { list.layoutInfo.let { it.totalItemsCount > 0 && (it.visibleItemsInfo.lastOrNull()?.index ?: -1) >= it.totalItemsCount - 3 } } }
    LaunchedEffect(atEnd) { if (atEnd && (calls?.size ?: 0) >= limit) limit += PAGE }

    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), list, PaddingValues(top = topRoom(), bottom = bottomRoom())) {
        item("title") { PageTitle("Calls", Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp)) }
        item("trouble") { Trouble(Modifier.animateItem().padding(horizontal = 16.dp).padding(bottom = 10.dp)) }
        if (calls?.isEmpty() == true) item("empty") {
            Text(
                "No calls yet. Those you make and get from now on appear here.",
                Modifier.animateItem().fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp), Type.subhead, palette.secondary, TextAlign.Center,
            )
        }
        for (day in days) {
            item("day ${day.day}") {
                Text(Talk.dayName(day.day, today), Modifier.animateItem().padding(horizontal = 20.dp, vertical = 10.dp).semantics { heading() }, Type.footnoteStrong, palette.secondary)
            }
            items(day.calls, { "call ${it.id}" }) { call ->
                CallRow(call, byId[call.chat] ?: Chat(call.chat), zone, Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 420f), fadeOutSpec = tween(120))) { onOpen(it) }
            }
        }
    }
}

@Composable
private fun CallRow(call: Called, chat: Chat, zone: ZoneId, modifier: Modifier, onOpen: (Chat) -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val lost = CallBook.lost(call)
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open the chat") { onOpen(chat) }.heightIn(min = 64.dp).padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        LiveOrb(chat, 46.dp, rememberNow())
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(chat.title, style = Type.subheadStrong, color = if (lost) palette.danger else palette.ink, maxLines = 1)
            val length = if (call.length > 0) " · ${Measure.clock(call.length)}" else ""
            Text("${CallBook.what(call)} · ${Talk.clock(call.ts, zone)}$length", style = Type.footnote, color = if (lost) palette.danger else palette.secondary, maxLines = 2)
        }
        val name = if (call.video) "Video call ${chat.title}" else "Call ${chat.title}"
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) {
                if (CallActivity.canCall(context, chat)) CallActivity.call(context, chat, call.video) else callElsewhere(context, chat)
            }.semantics { contentDescription = name },
            Alignment.Center,
        ) { Icon(if (call.video) Icons.Video else Icons.Call, null, size = 21.dp, color = palette.control) }
    }
}
