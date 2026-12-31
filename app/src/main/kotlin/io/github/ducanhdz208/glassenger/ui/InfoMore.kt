package io.github.ducanhdz208.glassenger.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.Sought
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.ChatInfo
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.MessageHit
import io.github.ducanhdz208.glassenger.core.Shared
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.core.Timers
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Chips
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.SmallButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What was said in one chat. A tap goes there. */
@Composable
internal fun FindSheet(chat: Chat, shown: Boolean, onClose: () -> Unit, onGo: () -> Unit) = SheetOver(shown, onClose, stretches = true) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val words = remember { TextFieldState() }
    val focus = remember { FocusRequester() }
    val zone = remember { ZoneId.systemDefault() }
    LaunchedEffect(shown) { if (shown) { delay(260); runCatching { focus.requestFocus() } } else keyboard?.hide() }
    val sought = words.text.toString().trim()
    val filtering = remember { Filtering() }
    val me by app.messenger.me.collectAsStateWithLifecycle()
    // Who has written here: oneself, and in a group everybody who is in it.
    val info by remember(chat.id) { app.messenger.info(chat.id) }.collectAsStateWithLifecycle(ChatInfo())
    val authors = remember(me, info.members, chat) {
        val others = if (chat.group) info.members.filter { !it.me && it.id != me.id }.map { Author(it.id, it.nick.ifEmpty { it.name.substringBefore(' ') }.ifEmpty { "Somebody" }) } else listOf(Author(chat.id, chat.short))
        listOf(Author(me.id, "You")) + others
    }
    val hits by produceState<List<MessageHit>?>(null, sought, filtering.author, filtering.kind, filtering.since) {
        if (sought.length < 2) value = null else {
            delay(200)
            value = filtering.search(app.messenger, sought, chat.id, 80)
        }
    }
    Column(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedRectangle(18.dp)).background(palette.fill).padding(horizontal = 13.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            Icon(Icons.Search, null, size = 17.dp, color = palette.secondary)
            OneLine(words, "Search in this chat", Modifier.focusRequester(focus), options = KeyboardOptions(imeAction = ImeAction.Search)) { keyboard?.hide() }
        }
        FilterRow(filtering, authors, Modifier.padding(top = 4.dp))
        val found = hits
        if (found == null || found.isEmpty()) Nothing(if (found == null) "Searches the messages on this phone" else "Nothing found")
        else LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(found, { it.id }) { hit ->
                Column(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        keyboard?.hide()
                        app.sought.value = Sought(hit.chat, hit.id)
                        onGo()
                    }.padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(2.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                        Text(hit.sender.ifEmpty { chat.short }, Modifier.weight(1f), Type.footnoteStrong, palette.secondary, maxLines = 1)
                        Text(Talk.shortTime(hit.ts, zone, LocalDate.now(zone)), style = Type.caption, color = palette.secondary)
                    }
                    Marked(hit.text, sought, Type.subhead, maxLines = 3)
                }
            }
        }
    }
}

@Composable
private fun Nothing(words: String) = Text(words, Modifier.fillMaxWidth().padding(32.dp), Type.subhead, LocalPalette.current.secondary, TextAlign.Center)

private const val MOST_SHARED = 300

/** Pictures, files and links of a chat, the latest first. */
@Composable
internal fun SharedSheet(chat: Chat, shown: Boolean, onClose: () -> Unit, onGo: () -> Unit) = SheetOver(shown, onClose, stretches = true) {
    val context = LocalContext.current
    val app = context.glassenger
    val palette = LocalPalette.current
    val zone = remember { ZoneId.systemDefault() }
    val showGallery = LocalGallery.current
    val unlock = LocalUnlock.current
    val link by app.messenger.link.collectAsStateWithLifecycle()
    var which by remember { mutableStateOf(Shared.MEDIA) }
    val lists = remember(chat.id) { mutableStateMapOf<Shared, List<Message>>() }
    var loading by remember(chat.id) { mutableStateOf(false) }
    var beginning by remember(chat.id) { mutableStateOf(false) }
    var locked by remember(chat.id) { mutableStateOf(false) }
    var problem by remember(chat.id) { mutableStateOf<String?>(null) }
    var moreSignal by remember(chat.id) { mutableIntStateOf(0) }
    var lastChatCount by remember(chat.id) { mutableIntStateOf(0) }
    fun go(message: Message) {
        app.sought.value = Sought(chat.id, message.id)
        onGo()
    }
    LaunchedEffect(shown, chat.id) {
        if (!shown) return@LaunchedEffect
        app.messenger.arrivals.collect {
            lists[which] = app.messenger.shared(chat.id, which, MOST_SHARED)
        }
    }
    LaunchedEffect(shown, chat.id, which, moreSignal, link.history) {
        if (!shown) return@LaunchedEffect
        if (link.history == Link.OPEN) locked = false
        val current = app.messenger.shared(chat.id, which, MOST_SHARED)
        lists[which] = current
        if (beginning || locked) return@LaunchedEffect
        val target = if (moreSignal == 0) {
            if (which == Shared.MEDIA) 24 else 15
        } else {
            current.size + if (which == Shared.MEDIA) 18 else 10
        }
        if (current.size >= target && moreSignal == 0) return@LaunchedEffect
        val pages = if (moreSignal == 0) 12 else 10
        loading = true
        problem = null
        try {
            var vain = 0
            var beforeTotal = if (lastChatCount > 0) lastChatCount else app.messenger.messages(chat.id, 200).first().size
            lastChatCount = beforeTotal
            repeat(pages) {
                val answer = app.messenger.older(chat.id)
                val updated = app.messenger.shared(chat.id, which, MOST_SHARED)
                lists[which] = updated
                when (answer) {
                    null -> Unit
                    Link.BEGINNING -> { beginning = true; return@LaunchedEffect }
                    Link.LOCKED -> { locked = true; return@LaunchedEffect }
                    else -> { problem = answer; return@LaunchedEffect }
                }
                if (updated.size >= target) return@LaunchedEffect
                val totalNow = app.messenger.messages(chat.id, beforeTotal + 100).first().size
                vain = if (totalNow <= beforeTotal) vain + 1 else 0
                beforeTotal = totalNow
                lastChatCount = totalNow
                if (vain >= 2) { beginning = true; return@LaunchedEffect }
                delay(180)
            }
        } finally {
            loading = false
        }
    }
    fun loadMore() {
        problem = null
        moreSignal++
    }
    Column(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp)) {
        Chips(Shared.entries, which, { it.title }) { which = it }
        AnimatedContent(which, Modifier.fillMaxWidth().weight(1f), transitionSpec = { fadeIn(tween(200, 60)) togetherWith fadeOut(tween(100)) }, label = "shared") { what ->
            val list = lists[what]
            when {
                list == null -> Box(Modifier.fillMaxSize())
                list.isEmpty() -> Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    when {
                        loading -> Text("Loading older messages…", style = Type.subhead, color = palette.secondary, align = TextAlign.Center)
                        locked -> {
                            Text("Older messages are locked with your Messenger PIN", Modifier.padding(bottom = 14.dp), Type.subhead, palette.secondary, TextAlign.Center)
                            LiquidButton(unlock, rememberCardBackdrop(palette.sheet), height = 46.dp, floats = false, lit = true) { Text("Unlock", style = Type.subheadStrong, color = palette.onAccent) }
                        }
                        beginning -> Text(
                            when (what) { Shared.MEDIA -> "No photos or videos in this chat"; Shared.FILES -> "No files in this chat"; Shared.LINKS -> "No links in this chat" },
                            style = Type.subhead, color = palette.secondary, align = TextAlign.Center,
                        )
                        else -> {
                            Text(problem ?: "Nothing found in recent messages", Modifier.padding(bottom = 14.dp), Type.subhead, palette.secondary, TextAlign.Center)
                            SmallButton(::loadMore) { Text("Load older messages", style = Type.footnoteStrong, color = palette.control) }
                        }
                    }
                }
                what == Shared.MEDIA -> {
                    val gridState = rememberLazyGridState()
                    LaunchedEffect(gridState, list.size, loading, beginning, locked, problem) {
                        snapshotFlow {
                            val info = gridState.layoutInfo
                            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                            (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0) &&
                                info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
                        }.collect { nearEnd ->
                            if (nearEnd && !loading && !beginning && !locked && problem == null) loadMore()
                        }
                    }
                    LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), state = gridState, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        items(list, { it.id }) { one ->
                            val address = rememberAddress(chat, one)
                            val at = address.value
                            var bounds by remember { mutableStateOf(Rect.Zero) }
                            val open = LocalOpenPhotoKey.current == one.key
                            Box(
                                Modifier.aspectRatio(1f).clip(RoundedRectangle(8.dp)).background(palette.fill).onGloballyPositioned { bounds = it.boundsInRoot() }.graphicsLayer { alpha = if (open) 0f else 1f }.clickable(role = Role.Image) {
                                    if (one.kind != Message.PHOTO && one.kind != Message.VIDEO) go(one) else if (!at.isNullOrEmpty() || one.kind == Message.VIDEO) showGallery(galleryOf(chat.id, list, one, at.orEmpty(), { bounds }, originCornerDp = 8f)) else if (at != null) address.again()
                                }, Alignment.Center,
                            ) {
                                if (!at.isNullOrEmpty()) AsyncImage(rememberPicture(at), one.kind, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                if (one.kind == Message.VIDEO) Box(Modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), Alignment.Center) { Icon(Icons.Play, "Video", size = 14.dp, color = Color.White) }
                            }
                        }
                        if (loading || locked || !beginning) item("footer", span = { GridItemSpan(maxLineSpan) }) {
                            SharedFooter(loading, locked, problem, unlock, ::loadMore)
                        }
                    }
                }
                else -> {
                    val listState = rememberLazyListState()
                    LaunchedEffect(listState, list.size, loading, beginning, locked, problem) {
                        snapshotFlow {
                            val info = listState.layoutInfo
                            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                            (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) &&
                                info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
                        }.collect { nearEnd ->
                            if (nearEnd && !loading && !beginning && !locked && problem == null) loadMore()
                        }
                    }
                    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(list, { it.id }) { one ->
                            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Show in the chat") { go(one) }.heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                                Box(Modifier.size(42.dp).clip(CircleShape).background(palette.fill), Alignment.Center) { Icon(if (what == Shared.FILES) Icons.File else Icons.LinkSign, null, size = 19.dp, color = palette.control) }
                                Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                                    Text(one.name.ifEmpty { one.text.substringBefore('\n') }.ifEmpty { one.link }.ifEmpty { one.kind }, maxLines = 2)
                                    val about = listOf(if (one.mine) "You" else one.sender, if (what == Shared.FILES) Measure.size(one.size) else Uri.parse(one.link).host.orEmpty().removePrefix("www."), Talk.shortTime(one.ts, zone, LocalDate.now(zone)))
                                    Text(about.filter { it.isNotEmpty() }.joinToString(" · "), style = Type.footnote, color = palette.secondary, maxLines = 1)
                                }
                            }
                        }
                        if (loading || locked || !beginning) item("footer") {
                            SharedFooter(loading, locked, problem, unlock, ::loadMore)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedFooter(loading: Boolean, locked: Boolean, problem: String?, onUnlock: () -> Unit, onMore: () -> Unit) {
    val palette = LocalPalette.current
    Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.Center) {
        when {
            loading -> Text("Loading older…", style = Type.footnote, color = palette.secondary)
            locked -> SmallButton(onUnlock) { Text("Unlock old messages with PIN", style = Type.footnoteStrong, color = palette.control) }
            else -> SmallButton(onMore) { Text(if (problem != null) "$problem · Tap to try again" else "Load older messages", style = Type.footnoteStrong, color = palette.control) }
        }
    }
}

/** A few answers to one question. The one that holds has a check. */
@Composable
internal fun <T> ColumnScope.Choose(title: String, text: String, all: List<Pair<T, String>>, chosen: T?, onChoose: (T) -> Unit) {
    val palette = LocalPalette.current
    Text(title, Modifier.semantics { heading() }, Type.headline, align = TextAlign.Center)
    if (text.isNotEmpty()) Text(text, style = Type.subhead, color = palette.secondary, align = TextAlign.Center)
    Column(Modifier.fillMaxWidth().clip(RoundedRectangle(24.dp)).background(palette.fill)) {
        all.forEachIndexed { index, (value, name) ->
            if (index > 0) Rule()
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoose(value) }.heightIn(min = 52.dp).padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(name)
                if (value == chosen) Icon(Icons.Check, "chosen", size = 17.dp, color = palette.control)
            }
        }
    }
}

internal val MUTES = listOf(15 to "For 15 minutes", 60 to "For 1 hour", 8 * 60 to "For 8 hours", 24 * 60 to "For 24 hours", -1 to "Until I turn it back on")
internal val TIMERS = Timers.choices.map { it to if (it == 0L) "Off" else "After ${Timers.name(it)}" }

/** The groups that one is in together with somebody. */
@Composable
internal fun rememberTogether(chat: Chat): List<Chat> {
    val messenger = LocalContext.current.glassenger.messenger
    return produceState(emptyList<Chat>(), chat.id) { if (!chat.group) value = messenger.together(chat.id) }.value
}

@Composable
internal fun GroupRow(group: Chat, tap: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tap).heightIn(min = 54.dp).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Orb(group, 40.dp)
    Text(group.title, Modifier.weight(1f), Type.subhead, maxLines = 1)
    Icon(Icons.Forward, null, size = 13.dp, color = LocalPalette.current.faint)
}

/** Everybody who was blocked, and the way to let them write again. */
@Composable
internal fun BlockedSheet(shown: Boolean, onClose: () -> Unit) = SheetOver(shown, onClose, stretches = true) {
    val context = LocalContext.current
    val app = context.glassenger
    var tries by remember { mutableStateOf(0) }
    val list by produceState<List<Member>?>(null, shown, tries) { if (shown) value = app.messenger.blockedPeople() }
    var busy by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp)) {
        Text("Blocked people", Modifier.padding(horizontal = 20.dp).semantics { heading() }, Type.headline)
        // Messenger does not send its whole list, so this one may be short of some.
        Text("These are the ones this phone knows of. Messenger may have more in its own settings.", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), Type.footnote, LocalPalette.current.secondary)
        val all = list
        if (all?.isEmpty() == true) Nothing("This phone knows of nobody you blocked")
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(all.orEmpty(), { it.id }) { one ->
                val name = one.name.ifEmpty { "Somebody" }
                Row(Modifier.animateItem().fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Orb(remember(one) { Chat(one.id, name, one.picture) }, 44.dp)
                    Text(name, Modifier.weight(1f), maxLines = 1)
                    SmallButton({
                        busy = one.id
                        app.scope.launch(Dispatchers.Main) {
                            app.messenger.block(one.id, false)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                            busy = ""
                            tries++
                        }
                    }, enabled = busy != one.id) { Text(if (busy == one.id) "…" else "Unblock", style = Type.footnoteStrong) }
                }
            }
        }
    }
}

internal fun shareLink(context: android.content.Context, link: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
    runCatching { context.startActivity(Intent.createChooser(send, "Invite with a link")) }
}
