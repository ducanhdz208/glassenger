package io.github.ducanhdz208.orbit.ui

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.GlassBar
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.TopEdge
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.theme.Ground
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

private const val PAGE = 60

/** One chat. No bubbles: their words stand on the left, one's own on the right and in the colour of the chat. */
@Composable
fun Conversation(chat: Chat, onBack: () -> Unit) {
    val messenger = LocalContext.current.orbit.messenger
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
    var beginning by remember { mutableStateOf<String?>(null) }
    var bottom by remember { mutableIntStateOf(0) }
    var picture by remember { mutableStateOf<String?>(null) }

    val navigation = with(density) { (WindowInsets.navigationBars.getBottom(this) - WindowInsets.ime.getBottom(this)).coerceAtLeast(0).toDp() }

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

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(page), Alignment.TopCenter) {
            Ground()
            LazyColumn(
                Modifier.widthIn(max = 640.dp).fillMaxSize().imePadding(), list,
                PaddingValues(start = 20.dp, end = 20.dp, top = topRoom() + 66.dp, bottom = with(density) { bottom.toDp() } + navigation + 22.dp),
                reverseLayout = true,
            ) {
                items(shown, { it.key }, { it::class }) { line ->
                    when (line) {
                        is Line.Pause -> Text(
                            line.label, Modifier.fillMaxWidth().padding(top = line.gap.dp), Type.footnote, palette.secondary, TextAlign.Center,
                        )
                        is Line.Said -> Said(chat, line, zone, { picture = it }) { scope.launch { messenger.again(chat.id, line.message.id) } }
                    }
                }
                if (shown.isNotEmpty()) item("beginning") { Past(beginning, looking) }
            }
            if (messages?.isEmpty() == true) Box(Modifier.align(Alignment.Center).widthIn(max = 300.dp)) {
                Past(if (beginning == Link.BEGINNING) "Nothing here yet" else beginning, looking)
            }
        }
        TopEdge(page, below = 92, full = 0.66f, tint = 0.9f)
        Header(chat, page, onBack)
        Composer(
            chat, page,
            Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).imePadding().navigationBarsPadding().padding(horizontal = 12.dp).padding(bottom = 8.dp)
                .onSizeChanged { bottom = it.height },
        ) { text -> scope.launch { messenger.send(chat.id, text) } }
    }
    picture?.let { url ->
        Dialog({ picture = null }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable(null, null, onClickLabel = "Close") { picture = null }, Alignment.Center) {
                AsyncImage(rememberPicture(url), "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
    }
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
            Text("Older messages are locked with your Messenger PIN", Modifier.widthIn(max = 260.dp), Type.subhead, palette.secondary, TextAlign.Center)
            LiquidButton(unlock, plain, height = 46.dp, floats = false, lit = true) { Text("Enter PIN", style = Type.subheadStrong, color = palette.onAccent) }
        } else {
            val words = if (looking) "Looking further back…" else if (state == Link.BEGINNING) "This is where it began" else state.orEmpty()
            Text(words, style = Type.footnote, color = palette.secondary, align = TextAlign.Center)
        }
    }
}

@Composable
private fun Header(chat: Chat, page: com.kyant.backdrop.Backdrop, onBack: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp).padding(top = 6.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        LiquidButton(onBack, page, Modifier.semantics { contentDescription = "Back" }, height = 52.dp, padding = 15.dp) { Icon(Icons.Back, null) }
        Box(Modifier.weight(1f), Alignment.Center) {
            GlassBar(page, Modifier.heightIn(min = 52.dp)) {
                Orb(chat, 40.dp, Modifier.padding(start = 0.dp).padding(6.dp).flies(chat.id))
                Column(Modifier.padding(start = 4.dp, end = 18.dp).padding(vertical = 5.dp)) {
                    Text(chat.title, style = Type.subheadStrong, maxLines = 1)
                    if (chat.encrypted) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Lock, null, size = 10.dp, color = palette.secondary)
                        Text("Encrypted", style = Type.caption, color = palette.secondary, maxLines = 1)
                    }
                }
            }
        }
        LiquidButton({ openInMessenger(context, chat) }, page, Modifier.semantics { contentDescription = "Call in Messenger" }, height = 52.dp, padding = 15.dp) {
            Icon(Icons.Call, null)
        }
    }
}

@Composable
private fun Said(chat: Chat, line: Line.Said, zone: ZoneId, onPicture: (String) -> Unit, onAgain: () -> Unit) {
    val message = line.message
    val palette = LocalPalette.current
    if (message.kind == Message.INFO) {
        Text(message.text, Modifier.fillMaxWidth().padding(top = line.gap.dp), Type.footnote, palette.secondary, TextAlign.Center)
        return
    }
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var timeShown by remember { mutableStateOf(false) }
    val failed = message.state == Message.FAILED
    val sending = message.state == Message.SENDING
    Column(Modifier.fillMaxWidth().padding(top = line.gap.dp), horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start) {
        if (chat.group && line.first && !message.mine) {
            Text(message.sender.ifEmpty { "Somebody" }, Modifier.padding(bottom = 1.dp), Type.footnoteStrong, palette.secondary, maxLines = 1)
        }
        Column(
            Modifier.widthIn(max = 330.dp).graphicsLayer { alpha = if (sending) 0.55f else 1f }.combinedClickable(
                null, null,
                onLongClickLabel = "Copy",
                onLongClick = if (message.text.isEmpty()) null else ({
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Message", message.text))) }
                }),
                onClick = {
                    when {
                        failed -> onAgain()
                        message.url.isNotEmpty() -> onPicture(message.url)
                        message.kind != Message.TEXT && message.kind != Message.UNSENT -> openInMessenger(context, chat)
                        else -> timeShown = !timeShown
                    }
                },
            ),
            Arrangement.spacedBy(6.dp), if (message.mine) Alignment.End else Alignment.Start,
        ) {
            if (message.url.isNotEmpty()) AsyncImage(
                rememberPicture(message.url), message.kind,
                Modifier.widthIn(min = 120.dp, max = 260.dp).heightIn(min = 120.dp, max = 320.dp).clip(RoundedRectangle(22.dp)).background(palette.fill),
                contentScale = ContentScale.Crop,
            ) else if (message.kind != Message.TEXT) {
                Text(message.kind, Modifier.clip(RoundedRectangle(14.dp)).background(palette.fill).padding(horizontal = 12.dp, vertical = 7.dp), Type.subhead, palette.secondary)
            }
            if (message.text.isNotEmpty()) Words(message)
        }
        if (failed) {
            Text("Not sent. Tap it to try again.", Modifier.padding(top = 2.dp), Type.footnoteStrong, palette.danger)
        } else if (timeShown) {
            Text(Talk.clock(message.ts, zone), Modifier.padding(top = 1.dp), Type.footnote, palette.secondary)
        }
    }
}

@Composable
private fun Words(message: Message) {
    val palette = LocalPalette.current
    val large = remember(message.text) { Talk.isEmojiOnly(message.text) }
    val tint = LocalTint.current
    val color = if (message.mine) tint.voice(palette.dark) else palette.ink
    val words = remember(message.text) { withLinks(message.text) }
    BasicText(words, style = (if (large) Type.words.copy(fontSize = 46.sp, lineHeight = 54.sp) else Type.words).copy(color = color))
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
private fun Composer(chat: Chat, page: com.kyant.backdrop.Backdrop, modifier: Modifier, onSend: (String) -> Unit) {
    val palette = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    val account = LocalContext.current.orbit.accounts.seat.value.key
    val draft = remember(chat.id) { drafts.getOrPut("$account/${chat.id}") { TextFieldState() } }
    val ready by remember(draft) { derivedStateOf { draft.text.isNotBlank() } }
    GlassBar(page, modifier.fillMaxWidth().heightIn(min = 54.dp), { RoundedRectangle(27.dp) }) {
        BasicTextField(
            draft, Modifier.weight(1f).padding(start = 20.dp, end = 8.dp).padding(vertical = 14.dp),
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
    }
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
