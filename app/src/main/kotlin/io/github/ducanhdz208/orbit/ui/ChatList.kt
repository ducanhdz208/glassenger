package io.github.ducanhdz208.orbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import java.time.LocalDate
import java.time.ZoneId

/** Every chat, the latest first. Also shows what a search has found. */
@Composable
fun ChatList(title: String, chats: List<Chat>?, modifier: Modifier = Modifier, empty: String = "No chats yet", onOpen: (Chat) -> Unit) {
    val messenger = LocalContext.current.orbit.messenger
    val palette = LocalPalette.current
    val list = rememberLazyListState()
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    if (title == "Chats") LaunchedEffect(list, chats?.size) {
        // The next page is fetched a little before the end is reached.
        snapshotFlow { list.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) > it.totalItemsCount - 6 && it.totalItemsCount > 12 } }
            .distinctUntilChanged().filter { it }.collect { messenger.more() }
    }
    LazyColumn(
        modifier.widthIn(max = 640.dp).fillMaxSize(), list,
        PaddingValues(start = 8.dp, end = 8.dp, top = topRoom(), bottom = bottomRoom()),
    ) {
        item("title") { PageTitle(title, Modifier.padding(start = 12.dp, bottom = 10.dp)) }
        if (title == "Chats") item("trouble") { Trouble(Modifier.padding(horizontal = 8.dp).padding(bottom = 14.dp)) }
        if (chats?.isEmpty() == true) item("empty") { Text(empty, Modifier.padding(12.dp), color = palette.secondary) }
        items(chats.orEmpty(), { it.id }, { "chat" }) { chat -> ChatRow(chat, Talk.shortTime(chat.activity, zone, today), onOpen) }
    }
}

@Composable
private fun ChatRow(chat: Chat, time: String, onOpen: (Chat) -> Unit) {
    val palette = LocalPalette.current
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    Row(
        Modifier.fillMaxWidth().clip(RoundedRectangle(22.dp)).background(if (pressed) palette.fill else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(touch, null, role = Role.Button) { onOpen(chat) }
            .heightIn(min = 72.dp).padding(horizontal = 12.dp, vertical = 9.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Orb(chat, 54.dp, Modifier.flies(chat.id))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(chat.title, Modifier.weight(1f, fill = false), Type.headline, maxLines = 1)
                if (chat.encrypted) Icon(Icons.Lock, "encrypted", size = 12.dp, color = palette.secondary)
            }
            Text(chat.snippet, style = if (chat.unread) Type.subheadStrong else Type.subhead, color = if (chat.unread) palette.ink else palette.secondary, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(time, style = Type.footnote, color = palette.secondary)
            Box(
                Modifier.size(11.dp).then(
                    if (chat.unread) Modifier.clip(CircleShape).background(palette.markBrush).semantics { contentDescription = "new" } else Modifier,
                ),
            )
        }
    }
}
