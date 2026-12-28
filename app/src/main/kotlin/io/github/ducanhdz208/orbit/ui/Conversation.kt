package io.github.ducanhdz208.orbit.ui

import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import io.github.ducanhdz208.orbit.call.CallButton
import io.github.ducanhdz208.orbit.ui.theme.ownWords
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Patterns
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Line
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Reader
import io.github.ducanhdz208.orbit.core.Scene
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.GlassBar
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.rememberNow
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.TopEdge
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.LocalTint
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** What was typed but not sent, for as long as the app lives. */
private val drafts = HashMap<String, TextFieldState>()
private val chosenPictures = HashMap<String, SnapshotStateList<Uri>>()

private const val PAGE = 60

/** How high the keyboard of this phone is, in pixels, once it was seen. */
private var lastKeyboard = 0

/** One chat: their words on the left beside their picture, one's own on the right in the colour of the chat. */
@Composable
fun Conversation(chat: Chat, onInfo: () -> Unit, onBack: () -> Unit) {
    val app = LocalContext.current.orbit
    val messenger = app.messenger
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val page = rememberLayerBackdrop()
    val list = rememberLazyListState()
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)

    var limit by rememberSaveable { mutableIntStateOf(PAGE) }
    val messages by remember(chat.id, limit) { messenger.messages(chat.id, limit) }.collectAsState(null)
    // The list grows from the bottom up, so the latest line comes first.
    var shown by remember { mutableStateOf<List<Line>>(emptyList()) }
    messages?.let { now -> shown = remember(now, today) { Talk.lines(now, zone, today).asReversed() } }
    val readers by remember(chat.id) { messenger.readers(chat.id) }.collectAsState(emptyList())
    val heads = remember(messages, readers) { Talk.heads(messages.orEmpty(), readers) }
    var beginning by remember { mutableStateOf<String?>(null) }
    var bottom by remember { mutableIntStateOf(0) }
    var picture by remember { mutableStateOf<String?>(null) }
    val look = lookOf(chat.id)
    val busy = look.scene != Scene.PLAIN

    val account = app.accounts.seat.value.key
    val pictures = remember(chat.id) { chosenPictures.getOrPut("$account/${chat.id}") { mutableStateListOf() } }
    val panel = remember(chat.id) { PhotoPanel(scope) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val ime = WindowInsets.ime
    val bars = WindowInsets.navigationBars
    val status = WindowInsets.statusBars
    // The keyboard and the photos share one place, and the higher one counts.
    val lift = { maxOf(ime.getBottom(density), panel.lift) }
    val navigation by remember(density) { derivedStateOf { with(density) { (bars.getBottom(this) - lift()).coerceAtLeast(0).toDp() } } }
    var writing by remember { mutableStateOf(false) }
    LaunchedEffect(panel) {
        var highest = 0
        snapshotFlow { ime.getBottom(density) }.collect { now ->
            if (now == 0) highest = 0 else if (now > highest) { highest = now; if (!panel.open) lastKeyboard = now }
            if (writing && panel.open && now >= panel.lift) panel.vanish()
        }
    }
    LaunchedEffect(writing) {
        if (!writing || !panel.open) return@LaunchedEffect
        delay(700) // a keyboard with a cable never comes up
        if (panel.open) panel.close()
    }
    val openPhotos = {
        val now = ime.getBottom(density)
        panel.base = with(density) { maxOf(lastKeyboard.toFloat(), 300.dp.toPx() + bars.getBottom(this)) }.coerceAtMost(panel.full * 0.6f)
        writing = false
        panel.show(now)
        keyboard?.hide()
        focus.clearFocus()
    }
    val send = { text: String ->
        if (pictures.isEmpty()) scope.launch { messenger.send(chat.id, text) } else sendPictures(app, chat.id, pictures.toList(), text)
        pictures.clear()
        if (panel.open) panel.close()
    }

    val latest = messages?.lastOrNull()
    LaunchedEffect(latest?.id, chat.unread) { if (latest != null || chat.unread) messenger.seen(chat.id) }
    LaunchedEffect(latest?.id) {
        // Follows new words, unless somebody is reading further up.
        if (latest != null && (latest.mine || list.firstVisibleItemIndex <= 3)) list.animateScrollToItem(0)
    }
    val link by messenger.link.collectAsStateWithLifecycle()
    val stored by rememberUpdatedState(messages?.size)
    var pages by remember { mutableIntStateOf(0) }
    var looking by remember { mutableStateOf(false) }
    LaunchedEffect(chat.id, link.history, link.state) {
        beginning = null
        // Goes on until the screen is full, and again whenever somebody scrolls close to the oldest line.
        snapshotFlow {
            val near = list.layoutInfo.let { it.totalItemsCount == 0 || (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 8 }
            Triple(near, stored, pages)
        }.distinctUntilChanged().collect { (near, count) ->
            if (!near || count == null || beginning != null) return@collect
            if (count >= limit) limit += PAGE else {
                looking = true
                beginning = messenger.older(chat.id)
                looking = false
                delay(200)
                pages++
            }
        }
    }

    CompositionLocalProvider(LocalBusy provides busy) { Box(Modifier.fillMaxSize().onSizeChanged { panel.full = (it.height - status.getTop(density) - with(density) { 8.dp.toPx() }).coerceAtLeast(1f) }) {
        Box(Modifier.fillMaxSize().layerBackdrop(page), Alignment.TopCenter) {
            ChatGround(look)
            LazyColumn(
                Modifier.widthIn(max = 640.dp).fillMaxSize().above(lift), list,
                PaddingValues(start = 10.dp, end = 12.dp, top = topRoom() + 66.dp, bottom = with(density) { bottom.toDp() } + navigation + 22.dp),
                reverseLayout = true,
            ) {
                items(shown, { it.key }, { it::class }) { line ->
                    when (line) {
                        is Line.Pause -> Box(Modifier.animateItem().fillMaxWidth().padding(top = line.gap.dp), Alignment.Center) { Aside(line.label) }
                        is Line.Said -> Box(Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 480f), fadeOutSpec = tween(120))) { Said(chat, line, zone, heads[line.message.id].orEmpty(), readers, { picture = it }) { scope.launch { messenger.again(chat.id, line.message.id) } } }
                    }
                }
                if (shown.isNotEmpty()) item("beginning") { Past(beginning, looking) }
            }
            if (messages?.isEmpty() == true) Box(Modifier.align(Alignment.Center).widthIn(max = 300.dp)) {
                Past(if (beginning == Link.BEGINNING) "Nothing here yet" else beginning, looking)
            }
        }
        TopEdge(page, below = 88, full = 0.72f, tint = if (busy) 0.35f else 0.97f)
        Header(chat, page, { if (panel.open) panel.close(); onBack() }, { if (panel.open) panel.close(); onInfo() })
        Composer(
            chat, page, panel, pictures, openPhotos, { writing = it }, look.emoji.ifEmpty { chat.emoji.ifEmpty { LIKE } },
            Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).above { maxOf(lift(), bars.getBottom(density)) }.padding(horizontal = 12.dp).padding(bottom = 8.dp)
                .onSizeChanged { bottom = it.height },
            { emoji -> scope.launch { messenger.send(chat.id, emoji) } }, send,
        )
        PhotoPanelView(panel, pictures, { picture = it.toString() }, { send("") }, Modifier.align(Alignment.BottomCenter))
    } }
    Viewer(picture) { picture = null }
}

/** What stands before the oldest line: a look further back, the lock, or the beginning. */
@Composable
private fun Past(state: String?, looking: Boolean) {
    val palette = LocalPalette.current
    val unlock = LocalUnlock.current
    val plain = rememberCanvasBackdrop { drawRect(palette.ground) }
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        if (state == Link.LOCKED) {
            Icon(Icons.Lock, null, size = 24.dp, color = palette.secondary)
            Aside("Older messages are locked with your Messenger PIN", Modifier.widthIn(max = 280.dp), Type.subhead)
            LiquidButton(unlock, plain, height = 46.dp, floats = false, lit = true) { Text("Enter PIN", style = Type.subheadStrong, color = palette.onAccent) }
        } else {
            val words = if (looking) "Looking further back…" else if (state == Link.BEGINNING) "This is where it began" else state.orEmpty()
            if (words.isNotEmpty()) Aside(words)
        }
    }
}

@Composable
private fun Header(chat: Chat, page: com.kyant.backdrop.Backdrop, onBack: () -> Unit, onInfo: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp).padding(top = 6.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        LiquidButton(onBack, page, Modifier.semantics { contentDescription = "Back" }, height = 52.dp, padding = 15.dp) { Icon(Icons.Back, null) }
        Box(Modifier.weight(1f), Alignment.Center) {
            GlassBar(page, Modifier.heightIn(min = 52.dp).clickable(null, null, role = Role.Button, onClickLabel = "Chat info", onClick = onInfo)) {
                val now = rememberNow()
                val typing by context.orbit.messenger.typing.collectAsStateWithLifecycle()
                Box(Modifier.padding(6.dp)) { LiveOrb(chat, 40.dp, now, Modifier.flies(chat.id), around = Modifier.heroPlace(large = false)) }
                Column(Modifier.padding(start = 4.dp, end = 18.dp).padding(vertical = 5.dp)) {
                    Text(chat.title, style = Type.subheadStrong, maxLines = 1)
                    val state = if (chat.id in typing) "typing…" else Talk.active(chat.seen, now)
                    if (state != null) Text(state, style = Type.caption, color = palette.secondary, maxLines = 1)
                    else if (chat.encrypted) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Lock, null, size = 10.dp, color = palette.secondary)
                        Text("Encrypted", style = Type.caption, color = palette.secondary, maxLines = 1)
                    }
                }
            }
        }
        CallButton(chat, page)
    }
}

/** Rounder on the outside, tighter where the next bubble of the same person follows. */
private fun bubble(mine: Boolean, first: Boolean, last: Boolean): Shape {
    val above = if (first) 20.dp else 6.dp
    val below = if (last) 20.dp else 6.dp
    return if (mine) RoundedCornerShape(20.dp, above, below, 20.dp) else RoundedCornerShape(above, 20.dp, 20.dp, below)
}

private val FACE = 30.dp

@Composable
private fun Said(chat: Chat, line: Line.Said, zone: ZoneId, heads: List<Reader>, readers: List<Reader>, onPicture: (String) -> Unit, onAgain: () -> Unit) {
    val message = line.message
    val palette = LocalPalette.current
    if (message.kind == Message.INFO) {
        Box(Modifier.fillMaxWidth().padding(top = line.gap.dp).padding(horizontal = 24.dp), Alignment.Center) { Aside(message.text) }
        return
    }
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var timeShown by remember { mutableStateOf(false) }
    val failed = message.state == Message.FAILED
    val sending = message.state == Message.SENDING
    val canReact = message.state == Message.SENT && message.kind != Message.UNSENT
    var choosing by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val reacted = remember { message.reactions.isNotEmpty() } // was there when the line came into view
    val address = rememberAddress(chat, message)
    val touch = Modifier.combinedClickable(
        null, null,
        onLongClickLabel = "React",
        onDoubleClick = if (message.text.isEmpty()) null else ({
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Message", message.text))) }
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show() // not every phone says so by itself
        }),
        onLongClick = if (!canReact) null else ({ choosing = true }), // the phone answers with one short buzz by itself
        onClick = {
            when {
                failed -> onAgain()
                message.link.isNotEmpty() -> openLink(context, message.link)
                message.url.isNotEmpty() -> address.value.let { if (it == null) Unit else if (it.isEmpty()) address.again() else { timeShown = true; onPicture(it) } }
                message.kind == Message.CALL -> timeShown = !timeShown
                message.kind != Message.TEXT && message.kind != Message.UNSENT -> openInMessenger(context, chat)
                else -> timeShown = !timeShown
            }
        },
    )
    Row(Modifier.fillMaxWidth().padding(top = line.gap.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
        if (!message.mine) Box(Modifier.size(FACE)) {
            // The picture stands beside the last thing somebody says in one go.
            if (line.last) Orb(remember(message.from, message.sender, message.face, chat) { message.speaker(chat) }, FACE)
        }
        Column(
            Modifier.weight(1f).padding(start = if (message.mine) 56.dp else 0.dp, end = if (message.mine) 0.dp else 40.dp),
            horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start,
        ) {
            if (chat.group && line.first && !message.mine) {
                Aside(message.sender.ifEmpty { "Somebody" }, Modifier.padding(start = if (LocalBusy.current) 4.dp else 12.dp, bottom = 3.dp), Type.caption)
            }
            Box {
            Column(
                Modifier.padding(bottom = if (message.reactions.isEmpty()) 0.dp else 15.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)).graphicsLayer { alpha = if (sending) 0.55f else 1f }.then(touch),
                Arrangement.spacedBy(2.dp), if (message.mine) Alignment.End else Alignment.Start,
            ) {
                val shape = remember(message.mine, line.first, line.last) { bubble(message.mine, line.first, line.last) }
                if (message.quote.isNotEmpty()) Aside("↩ Note: ${message.quote}", Modifier.padding(horizontal = if (LocalBusy.current) 0.dp else 10.dp, vertical = 2.dp), Type.caption)
                if (message.kind == Message.LINK || message.kind == Message.CALL) Shared(message, address.value, shape) else {
                if (message.url.isNotEmpty()) Photo(message, address.value, shape)
                if (message.text.isNotEmpty()) Words(message, shape)
                else if (message.url.isEmpty()) Text(
                    message.kind, Modifier.clip(shape).background(if (LocalBusy.current) palette.bubble else palette.fill).padding(horizontal = 14.dp, vertical = 9.dp), Type.subhead, palette.secondary,
                )
                }
            }
            if (message.reactions.isNotEmpty()) ReactionPill(message.reactions, !reacted, Modifier.align(if (message.mine) Alignment.BottomStart else Alignment.BottomEnd).padding(horizontal = 6.dp)) { asking = true }
            ReactionBar(choosing, message.mine, message.reactions, { emoji ->
                scope.launch { context.orbit.messenger.react(chat.id, message.id, emoji)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
            }) { choosing = false }
            WhoReacted(asking, message.mine, message.reactions) { asking = false }
            }
            Column(Modifier.fillMaxWidth().animateContentSize(spring(0.9f, 600f)), horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start) {
            if (failed) {
                Text("Not sent. Tap it to try again.", Modifier.padding(top = 3.dp, end = 4.dp), Type.footnoteStrong, palette.danger)
            } else if (timeShown) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 2.dp), Arrangement.spacedBy(6.dp)) {
                    Whisper(Talk.clock(message.ts, zone))
                    val by = Talk.seenBy(message, readers)
                    if (by.isNotEmpty()) Whisper(
                        if (chat.group) "Seen by " + by.joinToString(", ") { it.name.ifEmpty { "Somebody" } } else "Seen",
                        Modifier.weight(1f, fill = false), bold = true,
                    )
                }
            }
            if (heads.isNotEmpty()) Heads(chat, heads, Modifier.align(Alignment.End).offset(x = if (message.mine) 0.dp else 40.dp)) // always at the edge
            }
        }
    }
}

/** Something from elsewhere, or a call: its picture, what it is, and where it leads. */
@Composable
private fun Shared(message: Message, address: String?, shape: Shape) {
    val palette = LocalPalette.current
    val call = message.kind == Message.CALL
    val missed = call && message.text.startsWith("Missed")
    val title = message.text.substringBefore('\n').ifEmpty { if (call) "Call" else "Shared something" }
    val below = message.text.substringAfter('\n', "").ifEmpty { if (message.link.isEmpty()) "" else Uri.parse(message.link).host.orEmpty().removePrefix("www.") }
    Column(Modifier.width(if (call) 200.dp else 256.dp).clip(shape).background(palette.bubble)) {
        if (message.url.isNotEmpty() && !address.isNullOrEmpty()) {
            val ratio = if (message.width > 0 && message.height > 0) (message.width / message.height.toFloat()).coerceIn(0.8f, 2f) else 1.7f
            AsyncImage(rememberPicture(address), null, Modifier.fillMaxWidth().aspectRatio(ratio).background(palette.fill), contentScale = ContentScale.Crop)
        }
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            if (call) Icon(Icons.Call, null, size = 19.dp, color = if (missed) palette.danger else palette.ink)
            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                Text(title, style = Type.subheadStrong, color = if (missed) palette.danger else palette.ink, maxLines = 3)
                if (below.isNotEmpty()) Text(below, style = Type.footnote, color = palette.secondary, maxLines = 2)
            }
            if (message.link.isNotEmpty()) Icon(Icons.Open, null, size = 17.dp, color = palette.control)
        }
    }
}

private fun openLink(context: Context, link: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }.onFailure { Toast.makeText(context, "Nothing on this phone opens that", Toast.LENGTH_SHORT).show() }
}

/** Small words below a message, without anything behind them. On a picture a soft light around them keeps them readable. */
@Composable
private fun Whisper(text: String, modifier: Modifier = Modifier, bold: Boolean = false) {
    val palette = LocalPalette.current
    val busy = LocalBusy.current
    val style = remember(palette, busy, bold) {
        Type.caption.copy(
            fontWeight = FontWeight(if (bold) 680 else if (busy) 500 else 400),
            shadow = if (busy) Shadow(palette.ground.copy(alpha = 0.75f), blurRadius = 7f) else null,
        )
    }
    Text(text, modifier, style, if (busy) palette.ink else palette.secondary, TextAlign.End)
}

/** Those who have read as far as here. */
@Composable
private fun Heads(chat: Chat, heads: List<Reader>, modifier: Modifier) = Row(
    modifier.padding(top = 4.dp).semantics(mergeDescendants = true) { contentDescription = "Seen by " + heads.joinToString(", ") { it.name } },
    Arrangement.spacedBy(3.dp), Alignment.CenterVertically,
) {
    for (one in heads.take(MOST_HEADS)) Orb(remember(one, chat) { if (chat.group) Chat(one.id, one.name, one.picture) else chat }, 18.dp)
    if (heads.size > MOST_HEADS) Aside("+${heads.size - MOST_HEADS}", style = Type.caption)
}

private const val MOST_HEADS = 7

/** Who said it, as a person of the chat list. Between two people it is the other one, picture and colour included. */
private fun Message.speaker(chat: Chat): Chat = if (!chat.group) chat else Chat(from.ifEmpty { sender }, sender, face)

/** Where a picture can be loaded from. [value] is null while an encrypted one is being opened, and empty if that failed. */
class Address(start: String?) {
    var value by mutableStateOf(start)
    var tries by mutableIntStateOf(0)

    fun again() {
        value = null
        tries++
    }
}

@Composable
fun rememberAddress(chat: Chat, message: Message): Address {
    val messenger = LocalContext.current.orbit.messenger
    val address = remember(message.id, message.url) { Address(message.url.takeUnless { message.isSecret }) }
    if (message.isSecret) {
        val link by messenger.link.collectAsStateWithLifecycle()
        // Tried once more by itself when the encrypted chats come online.
        LaunchedEffect(address, address.tries, link.encrypted) {
            if (address.value.isNullOrEmpty()) address.value = messenger.media(chat.id, message.id)?.let { "file://$it" } ?: if (link.encrypted) "" else null
        }
    }
    return address
}

/** A picture in its own shape. Its room is kept free while it loads, so that nothing jumps. */
@Composable
private fun Photo(message: Message, address: String?, shape: Shape) {
    val palette = LocalPalette.current
    val known = message.width > 0 && message.height > 0
    val sticker = message.kind == Message.STICKER
    // Very long or very wide ones are cut a little, or they would be lines.
    val ratio = if (known) (message.width / message.height.toFloat()).coerceIn(0.5f, 2.4f) else if (sticker) 1f else 0.8f
    val wide = if (sticker) 108.dp else if (ratio >= 1f) 250.dp else (320.dp * ratio).coerceIn(150.dp, 230.dp)
    val frame = Modifier.width(wide).aspectRatio(ratio)
    // An own picture gets another address once it is sent. The first one stays below until the other has loaded.
    val first = remember { mutableStateOf<String?>(null) }.apply { if (value == null && message.mine && !address.isNullOrEmpty()) value = address }.value
    Box(if (sticker) frame else frame.clip(shape).background(palette.fill).border(0.7.dp, palette.rule, shape), Alignment.Center) {
        if (first != null && first != address) AsyncImage(rememberPicture(first), null, Modifier.fillMaxSize(), contentScale = if (known && !sticker) ContentScale.Crop else ContentScale.Fit)
        when {
            address.isNullOrEmpty() && first != null -> Unit
            address == null -> Text("Opening…", style = Type.footnote, color = palette.secondary)
            address.isEmpty() -> Text("Can't open it now.\nTap to try again.", Modifier.padding(12.dp), Type.footnote, palette.secondary, TextAlign.Center)
            else -> AsyncImage(
                rememberPicture(address), message.kind, Modifier.fillMaxSize(), contentScale = if (known && !sticker) ContentScale.Crop else ContentScale.Fit,
            )
        }
    }
}

@Composable
private fun Words(message: Message, shape: Shape) {
    val palette = LocalPalette.current
    val words = remember(message.text) { withLinks(message.text) }
    if (remember(message.text) { Talk.isEmojiOnly(message.text) }) {
        BasicText(words, Modifier.padding(horizontal = 4.dp), style = Type.body.copy(fontSize = 34.sp, lineHeight = 42.sp, color = palette.ink))
        return
    }
    BasicText(
        words,
        Modifier.clip(shape).background(if (message.mine) ownWords.first else palette.bubble).padding(horizontal = 14.dp, vertical = 9.dp),
        style = Type.body.copy(color = if (message.mine) ownWords.second else palette.ink),
    )
}

private val underlined = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))

private fun withLinks(text: String): AnnotatedString {
    if ('.' !in text) return AnnotatedString(text)
    val found = Patterns.WEB_URL.toRegex().findAll(text).filter { it.value.startsWith("http") || it.value.startsWith("www.") }.toList()
    if (found.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var from = 0
        for (link in found) {
            append(text, from, link.range.first)
            withLink(LinkAnnotation.Url(if (link.value.startsWith("http")) link.value else "https://${link.value}", underlined)) { append(link.value) }
            from = link.range.last + 1
        }
        append(text, from, text.length)
    }
}

@Composable
private fun Composer(
    chat: Chat, page: com.kyant.backdrop.Backdrop, panel: PhotoPanel, pictures: SnapshotStateList<Uri>, onPhotos: () -> Unit, onWriting: (Boolean) -> Unit, emoji: String, modifier: Modifier,
    onEmoji: (String) -> Unit, onSend: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val app = LocalContext.current.orbit
    val haptics = LocalHapticFeedback.current
    val account = LocalContext.current.orbit.accounts.seat.value.key
    val draft = remember(chat.id) { drafts.getOrPut("$account/${chat.id}") { TextFieldState() } }
    val ready by remember(draft, pictures) { derivedStateOf { draft.text.isNotBlank() || pictures.isNotEmpty() } }
    GlassBar(page, modifier.fillMaxWidth().heightIn(min = 54.dp), { RoundedRectangle(27.dp) }) { Column(Modifier.weight(1f)) { ChosenPictures(pictures, !panel.open); Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.align(Alignment.Bottom)) { PictureButton(panel, pictures, onPhotos) }
        BasicTextField(
            draft, Modifier.weight(1f).onFocusChanged { onWriting(it.isFocused) }.padding(start = 12.dp, end = 8.dp).padding(vertical = 14.dp),
            textStyle = Type.body.copy(color = palette.ink), cursorBrush = SolidColor(LocalTint.current.voice(palette.dark)),
            lineLimits = TextFieldLineLimits.MultiLine(1, 6),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
            decorator = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (draft.text.isEmpty()) Text("Message ${chat.short}", color = palette.secondary, maxLines = 1)
                    field()
                }
            },
        )
        Box(Modifier.align(Alignment.Bottom).size(54.dp), Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(!ready, enter = fadeIn(spring(1f, 1400f)), exit = fadeOut(spring(1f, 1400f))) {
                QuickEmoji(emoji, onEmoji) { other -> app.looks.change(app.looks.key(account, chat.id)) { it.copy(emoji = other) } }
            }
            androidx.compose.animation.AnimatedVisibility(
                ready, enter = fadeIn(spring(1f, 1400f)) + scaleIn(spring(0.6f, 900f), 0.5f), exit = fadeOut(spring(1f, 1400f)) + scaleOut(spring(1f, 1400f), 0.5f),
            ) {
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(palette.accentBrush)
                        .clickable(role = Role.Button) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onSend(draft.text.toString())
                            draft.clearText()
                        }
                        .semantics { contentDescription = "Send" },
                    Alignment.Center,
                ) { Icon(Icons.ArrowUp, null, color = palette.onAccent) }
            }
        }
    } } }
}

/** What Orbit can't do, such as calls, the official app can. */
fun openInMessenger(context: Context, chat: Chat) {
    val there = Intent(Intent.ACTION_VIEW, Uri.parse("fb-messenger://${if (chat.group) "groupthreadfbid" else "user-thread"}/${chat.id}")).setPackage(MESSENGER)
    val start = context.packageManager.getLaunchIntentForPackage(MESSENGER)
    if (runCatching { context.startActivity(there) }.isSuccess) return
    if (start != null && runCatching { context.startActivity(start) }.isSuccess) return
    Toast.makeText(context, "The Messenger app isn't installed", Toast.LENGTH_SHORT).show()
}

private const val MESSENGER = "com.facebook.orca"
