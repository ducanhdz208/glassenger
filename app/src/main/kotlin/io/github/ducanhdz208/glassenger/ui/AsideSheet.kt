package io.github.ducanhdz208.glassenger.ui

import android.widget.Toast
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Chips
import io.github.ducanhdz208.glassenger.ui.parts.SmallButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What lies beside the chats. [key] is the folder of a chat there. */
private enum class AsideTab(val key: String, val label: String, val about: String) {
    REQUESTS("requests", "Requests", "They don't know that you have read their request until you accept it."),
    ARCHIVED("archived", "Archived", ""),
    SPAM("spam", "Spam", "Messages that Messenger takes for spam."),
    RESTRICTED("restricted", "Restricted", "People you restricted. Only Messenger can change that."),
}

/** How a folder is called where a chat from it stands among others. */
internal fun folderName(folder: String): String = when (folder) {
    "requests" -> "Message request"
    "spam" -> "Spam"
    "restricted" -> "Restricted"
    else -> "Archived"
}

/** So often a list asks for more by itself. After that it takes a tap. */
private const val BY_ITSELF = 3

/** Message requests, spam, and archived chats. */
@Composable
internal fun AsideSheet(shown: Boolean, onClose: () -> Unit, onOpen: (Chat) -> Unit) {
    val context = LocalContext.current
    val app = context.glassenger
    val messenger = app.messenger
    val palette = LocalPalette.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(AsideTab.REQUESTS) }
    var items by remember { mutableStateOf<List<Chat>>(emptyList()) }
    var loading by remember { mutableStateOf(true) } // until it was looked, nobody knows that there is nothing
    var problem by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableStateOf(0) }
    var fetching by remember { mutableStateOf(false) }
    val ended = remember { mutableStateMapOf<AsideTab, Boolean>() }
    val asked = remember { mutableStateMapOf<AsideTab, Int>() }
    val busy = remember { mutableStateListOf<String>() }

    LaunchedEffect(shown, tab, tries) {
        if (!shown) {
            ended.clear()
            asked.clear()
            loading = true
            return@LaunchedEffect
        }
        loading = true
        problem = null
        items = messenger.aside()
        owner.lifecycle.withResumed {}
        // There is no list of the restricted ones to ask for.
        if (tab != AsideTab.RESTRICTED) problem = messenger.fetchAside(tab.key, more = false)
        items = messenger.aside()
        loading = false
    }
    // Something may be accepted from the menu of a line, and some of what was asked for comes a moment later.
    LaunchedEffect(shown) { if (shown) messenger.arrivals.collect { items = messenger.aside() } }

    val visible = remember(items, tab) { items.filter { it.folder == tab.key } }

    suspend fun more() {
        if (fetching || loading) return
        fetching = true
        try {
            val of = tab
            val before = items.count { it.folder == of.key }
            val refused = messenger.fetchAside(of.key, more = true)
            items = messenger.aside()
            if (refused != null) {
                Toast.makeText(context, refused, Toast.LENGTH_SHORT).show()
                asked[of] = BY_ITSELF
                return
            }
            if (items.count { it.folder == of.key } == before) {
                delay(1_500)
                items = messenger.aside()
                if (items.count { it.folder == of.key } == before) ended[of] = true
            }
        } finally {
            fetching = false
        }
    }

    // It goes on when the sheet is closed, and one tap is enough.
    fun settle(chat: Chat, how: suspend Messenger.(String) -> String?) {
        if (chat.id in busy) return
        busy += chat.id
        app.scope.launch(Dispatchers.Main) {
            messenger.how(chat.id)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
            items = messenger.aside()
            busy -= chat.id
        }
    }

    SheetOver(shown, onClose, stretches = true) {
        val list = rememberLazyListState()
        val atEnd by remember { derivedStateOf { list.layoutInfo.let { it.totalItemsCount > 0 && (it.visibleItemsInfo.lastOrNull()?.index ?: -1) >= it.totalItemsCount - 2 } } }
        val may = tab != AsideTab.RESTRICTED && ended[tab] != true && problem == null
        // The next page is fetched when the end is reached, a few times. Facebook is not asked without end.
        LaunchedEffect(atEnd, tab, loading, visible.size) {
            if (shown && atEnd && may && !loading && visible.isNotEmpty() && (asked[tab] ?: 0) < BY_ITSELF) {
                asked[tab] = (asked[tab] ?: 0) + 1
                owner.lifecycle.withResumed {}
                // Its own job: the list grows while it works, which would end this one.
                scope.launch { more() }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp)) {
            Text("Other chats", Modifier.padding(horizontal = 20.dp).semantics { heading() }, Type.headline)
            val tabs = AsideTab.entries.filter { it != AsideTab.RESTRICTED || items.any { chat -> chat.folder == it.key } || tab == it }
            Chips(tabs, tab, { one -> items.count { it.folder == one.key }.let { if (it > 0) "${one.label} $it" else one.label } }, Modifier.padding(top = 4.dp)) { tab = it }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), list, PaddingValues(bottom = 16.dp)) {
                if (tab.about.isNotEmpty() && visible.isNotEmpty()) item("about ${tab.key}") {
                    Text(tab.about, Modifier.animateItem().padding(horizontal = 20.dp, vertical = 6.dp), Type.footnote, palette.secondary)
                }
                if (visible.isEmpty()) item("empty ${tab.key}") {
                    val words = if (loading) "Loading…" else if (problem != null) "This could not be loaded. Tap to try again." else "Nothing in ${tab.label.lowercase()}"
                    Text(
                        words,
                        Modifier.animateItem().fillMaxWidth().then(if (!loading && problem != null) Modifier.clickable(role = Role.Button) { tries++ } else Modifier).padding(28.dp),
                        Type.subhead, palette.secondary, TextAlign.Center,
                    )
                }
                items(visible, { it.id }) { chat ->
                    Column(Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 420f), fadeOutSpec = tween(120))) {
                        AsideLine(chat) { onOpen(chat) }
                        FlowRow(Modifier.padding(start = 92.dp, end = 16.dp, bottom = 2.dp), Arrangement.spacedBy(8.dp)) {
                            Ways(chat, chat.id !in busy) { how -> settle(chat, how) }
                        }
                    }
                }
                // Also where nothing is shown yet: what is looked for may be further back.
                if (may && !loading && tab != AsideTab.RESTRICTED) item("more ${tab.key}") {
                    Text(
                        if (fetching) "Loading…" else "Show older",
                        Modifier.animateItem().fillMaxWidth().clickable(role = Role.Button) { scope.launch { more() } }.heightIn(min = 48.dp).padding(14.dp),
                        Type.subheadStrong, palette.control, TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** What can be done with a chat of this list at once. */
@Composable
private fun Ways(chat: Chat, free: Boolean, settle: (suspend Messenger.(String) -> String?) -> Unit) {
    val palette = LocalPalette.current
    var sure by remember(chat.id) { mutableStateOf("") } // the first tap on what can't be taken back only asks
    // Looks 40 high and can be hit on 48.
    @Composable
    fun Way(name: String, lit: Boolean = false, danger: Boolean = false, tap: () -> Unit) =
        Box(Modifier.heightIn(min = 48.dp).clickable(null, null, free, role = Role.Button, onClick = tap).semantics { contentDescription = "$name, ${chat.title}" }, Alignment.Center) {
            SmallButton(tap, Modifier.clearAndSetSemantics {}, enabled = free, lit = lit, height = 40.dp) {
                Text(name, style = Type.footnoteStrong, color = if (lit) palette.onAccent else if (danger) palette.danger else palette.ink)
            }
        }
    fun careful(what: String, deed: suspend Messenger.(String) -> String?) = if (sure == what) {
        sure = ""
        settle(deed)
    } else sure = what
    when (chat.folder) {
        "archived" -> Way("Unarchive") { settle { archive(it, false) } }
        else -> {
            val asking = chat.folder != "restricted"
            if (asking && !chat.blocked) Way("Accept", lit = true) { settle { acceptRequest(it) } }
            Way(if (sure == "delete") "Tap to delete" else "Delete", danger = true) { careful("delete") { deleteChat(it) } }
            if (!chat.group) {
                if (chat.blocked) Way("Unblock") { settle { block(it, false) } }
                else Way(if (sure == "block") "Tap to block" else "Block", danger = true) { careful("block") { block(it, true) } }
            }
        }
    }
}

/** A line as in the list of chats, which can be held like one. */
@Composable
private fun AsideLine(chat: Chat, onOpen: () -> Unit) {
    val palette = LocalPalette.current
    val hold = LocalHold.current
    val lift = LocalHeldLine.current
    val zone = remember { ZoneId.systemDefault() }
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val place = remember { arrayOfNulls<Rect>(1) }
    val time = Talk.shortTime(chat.activity, zone, LocalDate.now(zone))
    val label = listOfNotNull("Blocked".takeIf { chat.blocked }, "Restricted".takeIf { chat.folder == "restricted" }).joinToString(" · ")
    val line = if (label.isEmpty()) chat else chat.copy(snippet = label, mine = false, sender = "", mark = "")
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).onGloballyPositioned { place[0] = Rect(it.positionInRoot(), it.size.toSize()) }.clip(RoundedRectangle(22.dp))
            .background(if (pressed) palette.fill else Color.Transparent)
            .combinedClickable(touch, null, role = Role.Button, onLongClickLabel = "More", onLongClick = { place[0]?.let { hold(Held(line, time, it) { place[0] ?: it }) } }, onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        Alignment.CenterStart,
    ) { Box(Modifier.graphicsLayer { alpha = if (lift.hides(chat.id)) 0f else 1f }) { ChatLine(line, time) } }
}
