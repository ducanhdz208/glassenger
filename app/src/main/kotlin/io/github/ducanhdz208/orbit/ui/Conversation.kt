package io.github.ducanhdz208.orbit.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.call.CallBar
import io.github.ducanhdz208.orbit.call.CallButton
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.ChatInfo
import io.github.ducanhdz208.orbit.core.Line
import io.github.ducanhdz208.orbit.core.Links
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.Member
import io.github.ducanhdz208.orbit.core.Mention
import io.github.ducanhdz208.orbit.core.Mentions
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Picked
import io.github.ducanhdz208.orbit.core.Reader
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.core.Timers
import io.github.ducanhdz208.orbit.core.Typist
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.media.Carried
import io.github.ducanhdz208.orbit.ui.media.Carry
import io.github.ducanhdz208.orbit.ui.parts.GlassBar
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Lift
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
import io.github.ducanhdz208.orbit.ui.parts.LocalPage
import io.github.ducanhdz208.orbit.ui.parts.LocalUnder
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.TopEdge
import io.github.ducanhdz208.orbit.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.orbit.ui.parts.rememberFromWindow
import io.github.ducanhdz208.orbit.ui.parts.rememberNow
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.parts.rememberToday
import io.github.ducanhdz208.orbit.ui.theme.InBubble
import io.github.ducanhdz208.orbit.ui.theme.LocalDress
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.LocalTint
import io.github.ducanhdz208.orbit.ui.theme.Type
import io.github.ducanhdz208.orbit.ui.theme.ownBubble
import io.github.ducanhdz208.orbit.ui.theme.ownWords
import io.github.ducanhdz208.orbit.ui.theme.spoken
import io.github.ducanhdz208.orbit.ui.theme.theirBubble
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What was typed but not sent, for as long as the app lives. */
private val drafts = HashMap<String, TextFieldState>()
private val chosenPictures = HashMap<String, SnapshotStateList<Uri>>()
private val namedPeople = HashMap<String, SnapshotStateList<Mention>>()

/** What was half written for an account that has logged out goes with it. Gives back the files that others still wait to send. */
internal fun forgetTyped(app: OrbitApp, account: String): Set<String> {
    val gone = { key: String -> key.startsWith("$account/") }
    chosenPictures.keys.filter(gone).forEach { app.prepared.keep(it, emptyList()) }
    drafts.keys.removeAll(gone)
    chosenPictures.keys.removeAll(gone)
    namedPeople.keys.removeAll(gone)
    return chosenPictures.values.flatten().mapNotNullTo(HashSet()) { it.path }
}

private const val PAGE = 60

/** How high the keyboard of this phone is, in pixels, once it was seen. */
private var lastKeyboard = 0

/** One chat: their words on the left beside their picture, one's own on the right in the colour of the chat. Without [onBack] it stands in a bubble. */
@Composable
fun Conversation(chat: Chat, onInfo: () -> Unit, onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val app = context.orbit
    val messenger = app.messenger
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val clipboard = LocalClipboard.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val page = rememberLayerBackdrop()
    val list = rememberLazyListState()
    val zone = remember { ZoneId.systemDefault() }
    val today = rememberToday(zone)
    // What of the chat a message needs. The rest changes with every word that is said.
    val still = chat.copy(snippet = "", sender = "", mine = false, activity = 0, unread = false, seen = 0, close = 0.0, mutedUntil = 0).let { remember(it) { it } }

    var limit by rememberSaveable { mutableIntStateOf(PAGE) }
    val initialMessages = remember(chat.id) { messenger.cachedMessages(chat.id) }
    // Only while the page is on the screen. Compose goes on without one, and there would be nobody to read what comes.
    val messages by remember(chat.id, limit) { messenger.messages(chat.id, limit) }.collectAsStateWithLifecycle(initialMessages)
    // The list grows from the bottom up, so the latest line comes first.
    var shown by remember(chat.id) { mutableStateOf(initialMessages?.let { Talk.lines(Talk.once(it), zone, today).asReversed() }.orEmpty()) }
    messages?.let { now -> shown = remember(now, today) { Talk.lines(Talk.once(now), zone, today).asReversed() } }
    // Avoid animating 20 bubbles in mid-transition when a chat first loads; only animate subsequent arrivals.
    var animateRows by remember(chat.id) { mutableStateOf(false) }
    LaunchedEffect(chat.id, messages != null) {
        if (messages != null && !animateRows) {
            delay(260)
            animateRows = true
        }
    }
    val readers by remember(chat.id) { messenger.readers(chat.id) }.collectAsStateWithLifecycle(remember(chat.id) { messenger.cachedReaders(chat.id) })
    val info by remember(chat.id) { messenger.info(chat.id) }.collectAsState(ChatInfo())
    val typing by messenger.typing.collectAsStateWithLifecycle()
    val typists by messenger.typists.collectAsStateWithLifecycle()
    val isOtherTyping = chat.id in typing
    val leaving = app.leaving.collectAsStateWithLifecycle().value.filter { it.chat == chat.id }.asReversed()
    LaunchedEffect(leaving.firstOrNull()?.key) { if (leaving.isNotEmpty()) list.animateScrollToItem(0) }
    val heads = remember(messages, readers) { Talk.heads(messages.orEmpty(), readers) }
    // How far the latest message has come, if it is an own one that nobody has read yet.
    val mark = remember(messages, readers) { messages?.lastOrNull { it.kind != Message.INFO }?.let { last -> Talk.mark(last, readers).takeIf { it == "sending" || it == "sent" || it == "delivered" }?.let { last.id to it } } }
    val pins by remember(chat.id) { messenger.pinned(chat.id) }.collectAsState(emptyList())
    var choosing by rememberSaveable { mutableStateOf(false) } // stickers and GIFs
    var deed by remember { mutableStateOf<PollDeed?>(null) }
    var beginning by remember { mutableStateOf<String?>(null) }
    var bottom by remember { mutableIntStateOf(0) }
    val showGallery = LocalGallery.current
    var cameraOpen by remember { mutableStateOf(false) }
    var menuTarget by remember { mutableStateOf<HeldMessage?>(null) }
    val lifted = remember { Lift() }
    var forwarding by remember { mutableStateOf<Message?>(null) }
    var replying by remember { mutableStateOf<Message?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    val hearts = remember(chat.id) { Hearts(scope, CoroutineScope(app.scope.coroutineContext + Dispatchers.Main), { id, emoji -> messenger.react(chat.id, id, emoji) }) { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    LaunchedEffect(hearts, messages) { hearts.chat = messages.orEmpty() }
    val rewriting = remember { TextFieldState() } // apart from the draft, which would otherwise go out as a new message
    val composerFocus = remember { FocusRequester() }
    val look = lookOf(chat.id)
    val busy = LocalDress.current.busy
    // A bubble has no clock above its header, which is as far from its upper edge there as from those at its sides.
    val lower = if (onBack == null) 6.dp else 0.dp

    val account = app.accounts.seat.value.key
    val draftKey = "$account/${chat.id}"
    val draft = remember(chat.id) { drafts.getOrPut(draftKey) { TextFieldState(app.drafts.value[draftKey].orEmpty()) } }
    LaunchedEffect(draftKey) {
        snapshotFlow { draft.text.toString() }.drop(1).collectLatest {
            delay(500)
            app.keepDraft(draftKey, it)
        }
    }
    DisposableEffect(draftKey) { onDispose { app.keepDraft(draftKey, draft.text.toString()) } }
    val pickedMentions = remember(chat.id) { namedPeople.getOrPut(draftKey) { mutableStateListOf() } }
    val pictures = remember(chat.id) { chosenPictures.getOrPut(draftKey) { mutableStateListOf() } }
    LaunchedEffect(draftKey) {
        snapshotFlow { pictures.toList() }.collect {
            app.prepared.keep(draftKey, it)
            if (it.isNotEmpty()) messenger.warm(chat.id)
        }
    }
    val panel = remember(chat.id) { PhotoPanel(scope) }
    val photoEditing = remember(chat.id) { PhotoEditing() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val ime = WindowInsets.ime
    val bars = WindowInsets.navigationBars
    val status = WindowInsets.statusBars
    // The keyboard and the photos share one place, and the higher one counts.
    val lift = { maxOf(ime.getBottom(density), panel.lift) }
    val barsBottom = { bars.getBottom(density) }
    val extraLift = { (lift() - barsBottom()).coerceAtLeast(0) }
    val keyboardSettled by remember(density) { derivedStateOf { ime.getBottom(density) > 0 || panel.open } }
    var writing by remember { mutableStateOf(false) }
    // A step back leaves the message as it was, and not the chat.
    BackHandler(editing != null) {
        focus.clearFocus() // the keyboard is down by then, and would come up again for the draft
        editing = null
    }

    val mentionMembers = remember(info.members, chat) {
        if (info.members.isNotEmpty()) info.members
        else if (!chat.group) listOf(Member(chat.id, chat.title, picture = chat.picture.ifEmpty { chat.spare }))
        else emptyList()
    }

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
        messenger.warm(chat.id)
        keyboard?.hide()
        focus.clearFocus()
    }
    val send: (String) -> Unit = { text ->
        val editTarget = editing
        if (editTarget != null) {
            editing = null
            if (text.trim() != editTarget.text.trim()) app.scope.launch(Dispatchers.Main) {
                messenger.edit(chat.id, editTarget.id, text)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
            }
        } else {
            val replyId = replying?.id.orEmpty()
            val mentions = Mentions.collect(text, pickedMentions)
            replying = null
            pickedMentions.clear()
            // Not in the scope of this page: whoever leaves it at once has still said it.
            if (pictures.isEmpty()) app.scope.launch { messenger.send(chat.id, text, replyId, mentions) }
            else sendPictures(app, chat.id, pictures.toList(), text, replyId, mentions, draftKey)
            pictures.clear()
            if (panel.open) panel.close()
        }
    }

    val now by rememberUpdatedState(messages.orEmpty())
    val read by rememberUpdatedState(readers)
    val places = remember(chat.id) { HashMap<String, Rect>() }
    val carry = remember(still) { Carry(app, still, { now }, places, { msg ->
        var last = Rect.Zero // it may leave the list while it is looked at
        // Its still opens by itself in the viewer where it is encrypted.
        showGallery(galleryOf(chat.id, now, msg, msg.url.takeUnless { msg.isSecret }.orEmpty(), { places[msg.key]?.also { last = it } ?: last }))
    }) { focus.clearFocus(); deed = it } }
    DisposableEffect(carry) { onDispose { carry.left = true } }
    DisposableEffect(chat.id) {
        onDispose {
            app.voices.stop()
            messenger.sendTyping(chat.id, false)
        }
    }
    LaunchedEffect(chat.id, editing) {
        if (editing != null) {
            messenger.sendTyping(chat.id, false)
            return@LaunchedEffect
        }
        // Only while somebody really writes: an old draft is not typing. The others forget it by themselves after some seconds.
        var told = 0L
        snapshotFlow { draft.text.toString() }.drop(1).collectLatest { words ->
            val at = SystemClock.elapsedRealtime()
            if (words.isNotBlank()) {
                if (at - told > 4_000) {
                    told = at
                    messenger.sendTyping(chat.id, true)
                }
                delay(5_000)
            }
            if (told > 0) messenger.sendTyping(chat.id, false)
            told = 0
        }
    }

    val openPhoto = { clicked: Message, resolved: String, origin: () -> Rect -> showGallery(galleryOf(chat.id, messages.orEmpty(), clicked, resolved, origin,
        originCropped = clicked.width > 0 && clicked.height > 0)) }

    // A message that somebody wants to see: one that the search has found, or what an answer is about. It may lie far up.
    var goal by remember(chat.id) { mutableStateOf<String?>(null) }
    var lit by remember(chat.id) { mutableStateOf<String?>(null) }
    val sought by app.sought.collectAsStateWithLifecycle()
    LaunchedEffect(sought) { sought?.takeIf { it.chat == chat.id }?.let { goal = it.message; app.sought.value = null } }
    LaunchedEffect(goal) {
        val id = goal ?: return@LaunchedEffect
        fun place() = shown.indexOfFirst { line -> line is Line.Said && line.all.any { it.id == id } }
        if (place() < 0) {
            val depth = messenger.depth(chat.id, id)
            if (depth > limit) limit = depth + PAGE / 2
            if (depth > 0) withTimeoutOrNull(5_000) { snapshotFlow { place() }.first { it >= 0 } }
        }
        val at = place()
        if (at < 0) Toast.makeText(context, "That message is not on this phone", Toast.LENGTH_SHORT).show() else {
            val index = at + leaving.size + if (isOtherTyping) 1 else 0
            // The last bit of the way is shown, so that one sees where it goes. All of it would take too long.
            val from = list.firstVisibleItemIndex
            if (abs(index - from) > 12) list.scrollToItem((index + if (index > from) -6 else 6).coerceAtLeast(0))
            lit = id
            list.animateScrollToItem(index, -(list.layoutInfo.viewportSize.height * 0.3f).toInt())
        }
        goal = null
    }
    LaunchedEffect(lit) {
        if (lit != null) {
            delay(1_600)
            lit = null
        }
    }
    // What was read further up is let go again at the bottom: with every new message all of it would be read once more.
    LaunchedEffect(chat.id) {
        snapshotFlow { list.firstVisibleItemIndex == 0 && !list.isScrollInProgress }.distinctUntilChanged().collect { if (it && goal == null && limit > PAGE * 3) limit = PAGE }
    }

    val latest = messages?.lastOrNull()
    // Read is only what somebody looks at. This page outlives that: the app may have been left with the chat open, or be locked. Coming back
    // asks once more, which also brings what was sent from another device meanwhile.
    val stage by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val looked = stage.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(latest?.id, chat.unread, looked) { if (looked) messenger.seen(chat.id) }
    ComeBack(list, latest?.id) { goal == null && lit == null }
    LaunchedEffect(latest?.id, isOtherTyping) {
        // Follows new words or typing bubble, unless somebody is reading further up.
        if (goal != null || lit != null) return@LaunchedEffect
        if ((latest != null && (latest.mine || list.firstVisibleItemIndex <= 3)) || (isOtherTyping && list.firstVisibleItemIndex <= 2)) {
            list.animateScrollToItem(0)
        }
    }
    val link by messenger.link.collectAsStateWithLifecycle()
    val stored by rememberUpdatedState(messages?.size)
    var pages by remember { mutableIntStateOf(0) }
    var looking by remember { mutableStateOf(false) }
    LaunchedEffect(chat.id, link.history, link.state) {
        beginning = null
        var vain = 0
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
                delay(120)
                // Facebook does not always say that this was all. Asking on and on is what gets accounts locked.
                vain = if (stored == count) vain + 1 else 0
                if (beginning == null && vain >= 2) beginning = ""
                delay(200)
                pages++
            }
        }
    }

    CompositionLocalProvider(LocalPhotoEditing provides photoEditing, LocalBusy provides busy, LocalHearts provides hearts, LocalPage provides rememberFromWindow(page)) { Box(Modifier.fillMaxSize().pointerInput(Unit) {}.onSizeChanged { panel.full = (it.height - status.getTop(density) - with(density) { 8.dp.toPx() }).coerceAtLeast(1f) }) {
        val navDp = with(density) { bars.getBottom(this).toDp() }
        val topRoomExtra = if (keyboardSettled) with(density) { (lastKeyboard - bars.getBottom(this)).coerceAtLeast(0).toDp() } else 0.dp
        Box(Modifier.fillMaxSize().layerBackdrop(page), Alignment.TopCenter) {
            ChatGround(look)
            LazyColumn(
                Modifier.widthIn(max = 640.dp).fillMaxSize().offset { IntOffset(0, -extraLift()) }, list,
                PaddingValues(start = 10.dp, end = 12.dp, top = topRoom() + lower + (if (pins.isEmpty()) 66.dp else 118.dp) + topRoomExtra, bottom = with(density) { bottom.toDp() } + navDp + 22.dp),
                reverseLayout = true,
            ) {
                for (batch in leaving) item("leaving ${batch.key}") { OnTheWay(batch, Modifier.animateItem(fadeInSpec = tween(140), placementSpec = spring(0.86f, 480f), fadeOutSpec = tween(120))) }
                if (isOtherTyping) {
                    item("typing-bubble") {
                        Box(Modifier.animateItem(fadeInSpec = tween(180), placementSpec = spring(0.84f, 460f), fadeOutSpec = tween(140))) {
                            TypingBubble(chat, typists[chat.id])
                        }
                    }
                }
                items(shown, { it.key }, { it::class }) { line ->
                    val itemAnim = if (animateRows) Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 480f), fadeOutSpec = tween(120)) else Modifier
                    when (line) {
                        is Line.Pause -> Box(itemAnim.fillMaxWidth().padding(top = line.gap.dp), Alignment.Center) { Aside(line.label) }
                        is Line.Said -> Box(Modifier.liftedBy(hearts, line.key).then(itemAnim).lit(line.all.any { it.id == lit })) {
                            Said(
                                chat = still,
                                line = line,
                                parent = { id -> now.firstOrNull { it.id == id } },
                                zone = zone,
                                today = today,
                                heads = line.all.flatMap { heads[it.id].orEmpty() },
                                mark = mark?.takeIf { (id, _) -> line.all.last().id == id }?.second.orEmpty(),
                                readers = { read },
                                hides = lifted::hides,
                                onPicture = openPhoto,
                                onAgain = { app.scope.launch { messenger.again(chat.id, line.message.id) } },
                                onReply = { msg ->
                                    editing = null
                                    replying = msg
                                    runCatching { composerFocus.requestFocus() }
                                    keyboard?.show()
                                },
                                onMenu = { held -> menuTarget = held },
                                onJumpReply = { goal = it },
                                carry = carry,
                            )
                        }
                    }
                }
                if (shown.isNotEmpty()) item("beginning") { Past(beginning, looking) }
            }
            if (messages?.isEmpty() == true) Box(Modifier.align(Alignment.Center).widthIn(max = 300.dp)) {
                Past(if (beginning == Link.BEGINNING) "Nothing here yet" else beginning, looking)
            }
        }
        TopEdge(page, below = 88, full = 0.72f, tint = if (busy) 0.35f else 0.97f)
        Header(chat, page, lower, onBack?.let { { if (panel.open) panel.close(); it() } }, {
            if (panel.open) panel.close()
            keyboard?.hide() // it would stay up over the page about the chat
            focus.clearFocus()
            onInfo()
        })
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 66.dp + lower), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            CallBar(page)
            PinnedBar(pins, page) { goal = it }
        }
        Composer(
            chat = chat,
            page = page,
            panel = panel,
            draft = if (editing != null) rewriting else draft,
            focusRequester = composerFocus,
            pictures = pictures,
            mentionMembers = mentionMembers,
            pickedMentions = pickedMentions,
            replying = replying,
            editing = editing,
            onClearReply = { replying = null },
            onCancelEdit = { editing = null },
            onPhotos = openPhotos,
            onCameraFallback = { cameraOpen = true },
            onStickers = {
                if (panel.open) panel.close()
                keyboard?.hide()
                focus.clearFocus()
                choosing = true
            },
            onMedia = { uri ->
                val replyId = replying?.id.orEmpty()
                replying = null
                sendPickedMedia(app, chat.id, uri, replyId)
            },
            onWriting = { writing = it },
            emoji = look.emoji.ifEmpty { chat.emoji.ifEmpty { LIKE } },
            modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).navigationBarsPadding().offset { IntOffset(0, -extraLift()) }.padding(horizontal = 12.dp).padding(bottom = 8.dp)
                .onSizeChanged { bottom = it.height },
            onEmoji = { emoji, size ->
                val replyId = replying?.id.orEmpty()
                replying = null
                app.scope.launch { if (size == 0) messenger.send(chat.id, emoji, replyId) else messenger.sendEmoji(chat.id, emoji, size, replyId) }
            },
            onVoice = { piece ->
                val replyId = replying?.id.orEmpty()
                replying = null
                app.scope.launch(Dispatchers.Main) {
                    val err = messenger.sendMedia(chat.id, listOf(piece), replyTo = replyId)
                    java.io.File(piece.file).delete()
                    if (err != null) Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                }
            },
            onSend = send,
        )
        ToLatest(list, latest, page, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().offset { IntOffset(0, -extraLift()) }.padding(end = 14.dp, bottom = with(density) { bottom.toDp() } + 20.dp))
        PhotoPanelView(
            panel,
            pictures,
            { showGallery(Gallery(listOf(GalleryItem(Message("", kind = Message.PHOTO, url = it.toString()), "", it.toString())))) },
            { send("") },
            { uri ->
                val replyId = replying?.id.orEmpty()
                replying = null
                sendPickedMedia(app, chat.id, uri, replyId)
                if (panel.open) panel.close()
            },
            Modifier.align(Alignment.BottomCenter),
            behind = page,
            onPoll = if (chat.group && !chat.encrypted && !chat.left) ({ panel.close(); deed = PollDeed.New }) else null,
        )
        CompositionLocalProvider(LocalUnder provides page) {
        MessageMenu(
            target = menuTarget,
            lift = lifted,
            onReact = { msg, emoji -> hearts.react(msg, emoji) },
            onReply = { msg ->
                editing = null
                replying = msg
                runCatching { composerFocus.requestFocus() }
                keyboard?.show()
            },
            onCopy = { msg ->
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Message", msg.text))) }
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            },
            onForward = { msg -> forwarding = msg },
            pinned = { msg -> pins.any { it.id == msg.id } },
            onPin = { msg, on ->
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                app.scope.launch(Dispatchers.Main) { messenger.pinMessage(chat.id, msg.id, on)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
            },
            onHand = { msg, share -> carry.hand(context, msg, share) },
            onEdit = { msg ->
                replying = null
                editing = msg
                rewriting.setTextAndPlaceCursorAtEnd(msg.text)
                runCatching { composerFocus.requestFocus() }
                keyboard?.show()
            },
            onUnsend = { msg ->
                app.scope.launch(Dispatchers.Main) { messenger.unsend(chat.id, msg.id)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
            },
            onDeleteForMe = { msg ->
                app.scope.launch(Dispatchers.Main) { messenger.deleteForMe(chat.id, msg.id)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
            },
            onClose = { menuTarget = null },
            bubble = { held ->
                // As it is now: somebody may edit it or react to it meanwhile, and it has to land as what lies below.
                val message = messages?.firstOrNull { it.key == held.message.key } ?: held.message
                if (held.cut) AsyncImage(
                    rememberPicture(held.address.orEmpty()), message.kind, with(density) { Modifier.size(held.bounds.width.toDp(), held.bounds.height.toDp()) }.clip(held.shape).background(palette.fill), contentScale = ContentScale.Crop,
                ) else Box {
                    Column(
                        Modifier.above(held.room),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start,
                    ) {
                        InBubble {
                            MessageBubbleContent(chat, message, held.shape, held.address, carry) {}
                        }
                    }
                    Reacted(message, hearts[message.key], held.room, Modifier.matchParentSize()) {}
                }
            },
        )
        ForwardSheet(chat.id, forwarding) { forwarding = null }
        PollSheets(chat, deed, messages.orEmpty()) { deed = null }
        fun give(one: Picked, how: suspend (String, Picked, String) -> String?) {
            val replyId = replying?.id.orEmpty()
            replying = null
            app.scope.launch(Dispatchers.Main) { how(chat.id, one, replyId)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
        }
        StickerSheet(choosing, { choosing = false }, { give(it, messenger::sendSticker) }, { give(it, messenger::sendGif) })
        }
        CameraSheet(
            open = cameraOpen,
            onAdd = { uri -> if (pictures.size < MOST_PICTURES) pictures += uri },
            onSendNow = { uri -> sendPictures(app, chat.id, listOf(uri), "", replying?.id.orEmpty()); replying = null },
            onClose = { cameraOpen = false },
        )
        PhotoEditorOver(photoEditing, pictures)
    } }
}

/** Back to where the chat goes on, for somebody who reads further up. A dot says that something was said meanwhile. */
@Composable
private fun ToLatest(list: LazyListState, latest: Message?, page: com.kyant.backdrop.Backdrop, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val far by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 2 } }
    var known by remember { mutableStateOf(latest?.key) }
    LaunchedEffect(far, latest?.key) { if (!far) known = latest?.key }
    AnimatedVisibility(far, modifier, enter = fadeIn(tween(140)) + scaleIn(spring(0.7f, 600f), 0.6f), exit = fadeOut(tween(120)) + scaleOut(tween(140), 0.7f)) {
        Box {
            LiquidButton(
                {
                    scope.launch {
                        if (list.firstVisibleItemIndex > 14) list.scrollToItem(8) // the last bit is enough to see where it goes
                        list.animateScrollToItem(0)
                    }
                }, page, Modifier.semantics { contentDescription = "To the latest message" }, height = 46.dp, padding = 13.dp,
            ) { Icon(Icons.Back, null, Modifier.graphicsLayer { rotationZ = -90f }, size = 18.dp) }
            if (latest != null && !latest.mine && latest.key != known) Box(Modifier.align(Alignment.TopEnd).size(12.dp).clip(CircleShape).background(LocalPalette.current.accentBrush))
        }
    }
}

/** Pictures that are just being made ready. */
@Composable
private fun OnTheWay(batch: Leaving, modifier: Modifier) = Row(modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(6.dp, Alignment.End)) {
    val breath = rememberInfiniteTransition("leaving").animateFloat(0.55f, 0.85f, infiniteRepeatable(tween(700), RepeatMode.Reverse), "breath")
    for (one in batch.pictures.take(4)) Box(Modifier.size(if (batch.count == 1) 150.dp else 76.dp), Alignment.Center) {
        AsyncImage(
            one, "On its way", Modifier.fillMaxSize().graphicsLayer { alpha = breath.value }.clip(RoundedCornerShape(18.dp)).background(LocalPalette.current.fill), contentScale = ContentScale.Crop,
        )
        batch.share?.let { Text("$it%", Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.56f)).padding(horizontal = 10.dp, vertical = 5.dp), Type.caption, Color.White) }
    }
}

/** Messenger-style animated 3-dot typing indicator bubble beside the typist's avatar. */
@Composable
private fun TypingBubble(chat: Chat, typist: Typist?) {
    val palette = LocalPalette.current
    val transition = rememberInfiniteTransition("typing-dots")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "phase",
    )
    val speaker = remember(chat, typist) {
        if (!chat.group || typist == null || typist.id.isEmpty()) chat
        else Chat(typist.id, typist.name.ifEmpty { "Somebody" }, typist.picture)
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
        Orb(speaker, FACE)
        Row(
            Modifier.clip(RoundedCornerShape(20.dp)).background(palette.bubble).padding(horizontal = 14.dp, vertical = 12.dp),
            Arrangement.spacedBy(5.dp),
            Alignment.CenterVertically,
        ) {
            for (i in 0..2) {
                Box(
                    Modifier.size(7.dp)
                        .graphicsLayer {
                            val wave = sin(phase.value - i * 0.85f).coerceAtLeast(0f)
                            translationY = -wave * 3.5.dp.toPx()
                            alpha = 0.42f + 0.58f * wave
                            val sc = 0.88f + 0.22f * wave
                            scaleX = sc
                            scaleY = sc
                        }
                        .clip(CircleShape)
                        .background(palette.inBubble.secondary),
                )
            }
        }
    }
}

/** What stands before the oldest line: a look further back, the lock, or the beginning. */
@Composable
private fun Past(state: String?, looking: Boolean) {
    val palette = LocalPalette.current
    val unlock = LocalUnlock.current
    val plain = rememberCardBackdrop(palette.ground)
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
private fun Header(chat: Chat, page: com.kyant.backdrop.Backdrop, lower: Dp, onBack: (() -> Unit)?, onInfo: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp).padding(top = 6.dp + lower),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        // A bubble is folded by a tap beside it, or with a step back.
        if (onBack != null) LiquidButton(onBack, page, Modifier.semantics { contentDescription = "Back" }, height = 52.dp, padding = 15.dp) { Icon(Icons.Back, null) }
        Box(Modifier.weight(1f), if (onBack == null) Alignment.CenterStart else Alignment.Center) {
            GlassBar(page, Modifier.heightIn(min = 52.dp).clickable(null, null, role = Role.Button, onClickLabel = "Chat info", onClick = onInfo)) {
                val now = rememberNow()
                val typing by context.orbit.messenger.typing.collectAsStateWithLifecycle()
                val typists by context.orbit.messenger.typists.collectAsStateWithLifecycle()
                Box(Modifier.padding(6.dp)) { LiveOrb(chat, 40.dp, now, around = Modifier.heroPlace(large = false).flies(chat.id)) }
                Column(Modifier.padding(start = 4.dp, end = 18.dp).padding(vertical = 5.dp)) {
                    Text(chat.title, style = Type.subheadStrong, maxLines = 1)
                    val typingLabel = if (chat.id in typing) {
                        val who = typists[chat.id]?.name.orEmpty()
                        if (chat.group && who.isNotEmpty()) "$who is typing…" else "typing…"
                    } else null
                    val state = typingLabel ?: Talk.active(chat.seen, now)
                    if (state != null) Text(state, style = Type.caption, color = if (typingLabel != null) spoken else palette.secondary, maxLines = 1)
                    else if (chat.encrypted) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Lock, null, size = 10.dp, color = palette.secondary)
                        Text(if (chat.timer > 0) "Encrypted · ${Timers.short(chat.timer)}" else "Encrypted", style = Type.caption, color = palette.secondary, maxLines = 1)
                        if (chat.timer > 0) Icon(Icons.Timer, "Messages disappear", size = 12.dp, color = palette.secondary)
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

/**
 * Whoever comes back to a chat in which something was said meanwhile wants to see that, however far up they had read before. [latest] is the
 * latest message, and [free] whether the list has no other way to go.
 */
@Composable
private fun ComeBack(list: LazyListState, latest: String?, free: () -> Boolean) {
    val newest by rememberUpdatedState(latest)
    val activity by rememberUpdatedState(LocalActivity.current)
    var left by rememberSaveable { mutableStateOf<String?>(null) } // the latest one when the page went out of sight
    var here by remember { mutableStateOf(false) }
    LifecycleStartEffect(list) {
        here = true
        onStopOrDispose {
            here = false
            if (activity?.isChangingConfigurations != true) left = newest
        }
    }
    LaunchedEffect(here) {
        val was = left
        if (!here || was == null) return@LaunchedEffect
        // The connection may need a moment to bring it. Whoever moves the list before that has chosen their place.
        val came = withTimeoutOrNull(COMING) {
            merge(
                snapshotFlow { newest }.filter { it != null && it != was }.map { true },
                list.interactionSource.interactions.filterIsInstance<DragInteraction.Start>().map { false },
            ).first()
        }
        left = null
        if (came == true && free()) list.scrollToItem(0)
    }
}

private const val COMING = 10_000L

/** A glow behind the message that somebody was looking for. */
@Composable
private fun Modifier.lit(on: Boolean): Modifier {
    val glow = animateFloatAsState(if (on) 1f else 0f, if (on) spring(1f, 500f) else tween(900), label = "lit")
    val color = LocalTint.current.voice(LocalPalette.current.dark)
    return drawBehind {
        if (glow.value > 0f) drawRoundRect(color.copy(alpha = 0.24f * glow.value), Offset(-6.dp.toPx(), 0f), size.copy(width = size.width + 12.dp.toPx(), height = size.height + 4.dp.toPx()), CornerRadius(22.dp.toPx()))
    }
}

@Composable
private fun Said(
    chat: Chat,
    line: Line.Said,
    parent: (String) -> Message?,
    zone: ZoneId,
    today: LocalDate,
    heads: List<Reader>,
    mark: String,
    readers: () -> List<Reader>,
    hides: (String) -> Boolean,
    onPicture: (Message, String, () -> Rect) -> Unit,
    onAgain: () -> Unit,
    onReply: (Message) -> Unit,
    onMenu: (HeldMessage) -> Unit,
    onJumpReply: (String) -> Unit,
    carry: Carry,
) {
    val message = line.message
    val palette = LocalPalette.current
    if (message.kind == Message.INFO) {
        Box(Modifier.fillMaxWidth().padding(top = line.gap.dp).padding(horizontal = 24.dp), Alignment.Center) { Aside(message.text) }
        return
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var timeShown by remember { mutableStateOf(false) }
    val failed = message.state == Message.FAILED
    // Nearly always it is there within a moment. Only what takes longer looks as if it were on its way.
    val sending by produceState(false, message.state) {
        value = false
        if (message.state == Message.SENDING) {
            delay(1_500)
            value = true
        }
    }
    val paleness = animateFloatAsState(if (sending) 0.55f else 1f, tween(220), label = "sending")
    val canReact = message.state == Message.SENT && message.kind != Message.UNSENT
    var asking by remember { mutableStateOf(false) }
    val hearts = LocalHearts.current
    val wish = hearts?.get(message.key)
    val room = roomForPill(message, wish)
    val finger = remember { arrayOf(Offset.Zero) }
    var bubbleBounds by remember(message.key) { mutableStateOf(Rect.Zero) }
    var photoBounds by remember(message.key) { mutableStateOf(Rect.Zero) }
    val heroHidden = LocalOpenPhotoKey.current == message.key
    if (message.kind == Message.VIDEO) DisposableEffect(message.key, carry) { onDispose { carry.places -= message.key } }
    val address = rememberAddress(chat, message)
    val shape = remember(message.mine, line.first, line.last) { bubble(message.mine, line.first, line.last) }

    // Swipe-to-reply inward drag state (right on theirs, left on mine — never conflicts with left-edge back gesture).
    val swipeX = remember(message.key) { Animatable(0f) }
    val thresholdPx = with(density) { 46.dp.toPx() }
    val maxDragPx = with(density) { 68.dp.toPx() }
    val swipeProgress = (abs(swipeX.value) / thresholdPx).coerceIn(0f, 1f)

    val swipeModifier = if (!canReact) Modifier else Modifier.pointerInput(message.id) {
        var armed = false
        detectHorizontalDragGestures(
            onDragStart = { armed = false },
            onHorizontalDrag = { _, dragAmount ->
                val raw = swipeX.value + dragAmount * 0.65f
                val clamped = if (message.mine) raw.coerceIn(-maxDragPx, 0f) else raw.coerceIn(0f, maxDragPx)
                scope.launch { swipeX.snapTo(clamped) }
                if (!armed && abs(clamped) >= thresholdPx) {
                    armed = true
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                }
            },
            onDragEnd = {
                val triggered = abs(swipeX.value) >= thresholdPx
                scope.launch { swipeX.animateTo(0f, spring(0.68f, 650f)) }
                if (triggered) onReply(message)
            },
            onDragCancel = {
                scope.launch { swipeX.animateTo(0f, spring(0.75f, 650f)) }
            },
        )
    }

    val held = { HeldMessage(message, bubbleBounds, shape, address.value, room) { bubbleBounds } }
    val touch = Modifier.finger { finger[0] = it }.combinedClickable(
        null, null,
        onLongClickLabel = "Message options",
        onDoubleClick = if (!canReact) null else ({
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            hearts?.react(message, if (sameEmoji(hearts.chosen(message), "❤️")) "" else "❤️", finger[0])
        }),
        onLongClick = { onMenu(held()) },
        onClick = {
            when {
                failed -> onAgain()
                message.carries -> carry.tap(message)
                message.kind == Message.VIDEO && !address.value.isNullOrEmpty() -> openInMessenger(context, chat) // only its picture is here
                message.link.isNotEmpty() && message.about.isEmpty() -> openLink(context, message.link)
                message.url.isNotEmpty() -> address.value.let { if (it == null) Unit else if (it.isEmpty()) address.again() else onPicture(message, it) { photoBounds.takeUnless { r -> r.isEmpty } ?: bubbleBounds } }
                message.kind == Message.CALL -> timeShown = !timeShown
                message.kind != Message.TEXT && message.kind != Message.UNSENT -> openInMessenger(context, chat)
                else -> timeShown = !timeShown
            }
        },
    )

    Column(Modifier.fillMaxWidth().padding(top = line.gap.dp).then(swipeModifier)) {
        // Tapped timestamp appears centered above the bubble row.
        AnimatedVisibility(timeShown, modifier = Modifier.fillMaxWidth()) {
            val day = remember(message.ts, zone) { java.time.Instant.ofEpochMilli(message.ts).atZone(zone).toLocalDate() }
            val stamp = (if (day == today) Talk.clock(message.ts, zone) else "${Talk.dayName(day, today)}, ${Talk.clock(message.ts, zone)}") +
                if (message.expires > 0) " · disappears in ${Timers.short((message.expires - System.currentTimeMillis()).coerceAtLeast(1_000) / 1_000)}" else ""
            Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp), Alignment.Center) {
                Aside(stamp, style = Type.caption)
            }
        }
        Box(Modifier.fillMaxWidth()) {
            if (swipeProgress > 0.05f) {
                Box(
                    Modifier.align(if (message.mine) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 8.dp)
                        .size(34.dp)
                        .graphicsLayer {
                            alpha = swipeProgress
                            val sc = 0.6f + 0.4f * swipeProgress
                            scaleX = sc
                            scaleY = sc
                        }
                        .clip(CircleShape)
                        .background(palette.fill),
                    Alignment.Center,
                ) {
                    Icon(Icons.Reply, null, size = 16.dp, color = palette.control)
                }
            }
            // Bubble row holds ONLY avatar + bubble so the avatar always bottom-aligns with the bubble. What reactions need below the bubble is
            // kept free below the avatar too, or it would sink with them.
            Row(
                Modifier.fillMaxWidth().offset { IntOffset(swipeX.value.roundToInt(), 0) },
                Arrangement.spacedBy(8.dp),
                Alignment.Bottom,
            ) {
                if (!message.mine) Box((if (line.more.isEmpty()) Modifier.above(room) else Modifier).size(FACE)) {
                    if (line.last) Orb(remember(message.from, message.sender, message.face, chat) { message.speaker(chat) }, FACE)
                }
                Column(
                    Modifier.weight(1f).padding(start = if (message.mine) 56.dp else 0.dp, end = if (message.mine) 0.dp else 40.dp),
                    horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start,
                ) {
                    if (chat.group && line.first && !message.mine) {
                        Whisper(
                            message.sender.ifEmpty { "Somebody" },
                            Modifier.padding(start = 12.dp, bottom = 3.dp),
                            align = TextAlign.Start,
                        )
                    }
                    if ((message.forwarded || message.edited) && message.kind != Message.UNSENT) Row(Modifier.padding(horizontal = 12.dp).padding(bottom = 3.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                        if (message.forwarded) Icon(Icons.Share, null, size = 12.dp, color = if (LocalBusy.current) palette.ink else palette.secondary)
                        Whisper(listOfNotNull("Forwarded".takeIf { message.forwarded }, "Edited".takeIf { message.edited }).joinToString(" · "))
                    }
                    if (message.replyId.isNotEmpty() || message.replyText.isNotEmpty() || message.replyUrl.isNotEmpty()) {
                        val fallbackParent = remember(message) { if (message.replyUrl.isEmpty() && message.replyId.isNotEmpty()) parent(message.replyId) else null }
                        val replyUrl = message.replyUrl.ifEmpty { fallbackParent?.url.orEmpty() }
                        val replyKind = message.replyKind.ifEmpty { fallbackParent?.kind.orEmpty() }
                        val label = Talk.replied(message, chat.short)
                        val isMediaOnly = replyUrl.isNotEmpty() && (message.replyText.isBlank() || message.replyText == replyKind || message.replyText in MEDIA_KIND_NAMES)
                        Column(
                            Modifier.tucked(replyUrl.isNotEmpty() || message.replyText.isNotEmpty())
                                .clickable(null, null, enabled = message.replyId.isNotEmpty()) { onJumpReply(message.replyId) },
                            horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Replied(label)
                            if (replyUrl.isNotEmpty()) {
                                val replyTarget = remember(message.replyId, message.id, replyUrl) {
                                    Message(id = message.replyId.ifEmpty { "${message.id}#reply" }, url = replyUrl, kind = replyKind.ifEmpty { Message.PHOTO })
                                }
                                val replyAddr = rememberAddress(chat, replyTarget)
                                val resolved = replyAddr.value
                                Box(
                                    Modifier.size(58.dp, 74.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(palette.fill)
                                        .graphicsLayer { alpha = 0.86f },
                                    Alignment.Center,
                                ) {
                                    if (!resolved.isNullOrEmpty()) {
                                        AsyncImage(
                                            rememberPicture(resolved), "Replied photo",
                                            Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop,
                                        )
                                    } else {
                                        Icon(Icons.Picture, null, size = 18.dp, color = palette.secondary)
                                    }
                                }
                            }
                            if (message.replyText.isNotEmpty() && !isMediaOnly) {
                                Quoted(message.replyText)
                            }
                        }
                    }
                    if (line.more.isNotEmpty()) Box(Modifier.graphicsLayer { alpha = paleness.value }) { InBubble { Album(chat, line.all, shape, hides, onPicture, onMenu) } }
                    else Box(
                        Modifier.graphicsLayer { alpha = if (hides(message.key)) 0f else 1f },
                    ) {
                        Column(
                            Modifier.above(room).graphicsLayer { alpha = paleness.value }.then(touch),
                            Arrangement.spacedBy(2.dp), if (message.mine) Alignment.End else Alignment.Start,
                        ) {
                            Column(
                                Modifier.onGloballyPositioned { bubbleBounds = Rect(it.positionInRoot(), it.size.toSize()) }, // all of it, also what is beyond the screen
                                Arrangement.spacedBy(2.dp),
                                if (message.mine) Alignment.End else Alignment.Start,
                            ) {
                                InBubble {
                                    MessageBubbleContent(
                                        chat, message, shape, address.value, carry,
                                        photoHidden = heroHidden,
                                        onPhotoBounds = { if (message.kind == Message.VIDEO) carry.places[message.key] = it else photoBounds = it },
                                    ) { onMenu(held()) }
                                }
                            }
                        }
                        Reacted(message, wish, room, Modifier.matchParentSize()) { asking = true }
                        WhoReacted(asking, message.mine, message.reactions) { asking = false }
                    }
                }
            }
        }
        // Footer lives outside the avatar Row so read receipts and status never push the sender's avatar up.
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start,
        ) {
            if (failed) {
                Text("Not sent. Tap to try again.", Modifier.clickable(null, null, role = Role.Button, onClick = onAgain).padding(top = 3.dp, end = 4.dp, bottom = 6.dp), Type.footnoteStrong, palette.danger)
            }
            AnimatedVisibility(!failed && (timeShown || sending)) {
                val by = Talk.seenBy(message, readers())
                val statusLabel = when {
                    message.state == Message.SENDING -> "Sending…"
                    by.isNotEmpty() -> if (chat.group) "Seen by " + by.joinToString(", ") { it.name.ifEmpty { "Somebody" } } else "Seen"
                    message.mine && message.state == Message.SENT -> if (Talk.mark(message, readers()) == "delivered") "Delivered" else "Sent"
                    else -> ""
                }
                if (statusLabel.isNotEmpty()) {
                    Whisper(
                        statusLabel,
                        Modifier.padding(top = 2.dp, start = if (message.mine) 56.dp else 44.dp, end = 4.dp),
                        bold = by.isNotEmpty(),
                    )
                }
            }
            // It stays what it was while it goes.
            val stood = remember { mutableStateOf(mark) }.apply { if (mark.isNotEmpty()) value = mark }.value
            AnimatedVisibility(mark.isNotEmpty() && heads.isEmpty() && !failed, enter = expandVertically(spring(1f, 600f)) + fadeIn(tween(180)), exit = shrinkVertically(spring(1f, 600f)) + fadeOut(tween(100))) {
                MarkSign(stood, Modifier.padding(top = 4.dp, end = 3.dp))
            }
            if (heads.isNotEmpty()) Heads(chat, heads, Modifier.align(Alignment.End).padding(end = 2.dp))
        }
    }
}

private val MEDIA_KIND_NAMES = setOf(Message.PHOTO, Message.GIF, Message.VIDEO, Message.STICKER)

@Composable
private fun MessageBubbleContent(
    chat: Chat,
    message: Message,
    shape: Shape,
    address: String?,
    carry: Carry,
    photoHidden: Boolean = false,
    onPhotoBounds: (Rect) -> Unit = {},
    onMenu: () -> Unit,
) {
    val palette = LocalPalette.current
    if (message.about.isNotEmpty()) Answered(chat, message)
    if (message.ballot != null && message.kind == Message.POLL) PollCard(message, shape, carry, onMenu)
    else if (message.kind == Message.LINK || message.kind == Message.CALL || message.kind == Message.PLACE || message.kind == Message.CONTACT) Shared(message, address, shape) else {
        if (message.carries) Carried(carry, chat, message, shape, photoHidden, onPhotoBounds, onMenu)
        else if (message.url.isNotEmpty()) Photo(message, address, shape, photoHidden, onPhotoBounds)
        if (message.text.isNotEmpty() && !((message.kind == Message.FILE || message.isGif) && message.text == message.name)) Words(message, shape, onMenu)
        else if (message.url.isEmpty() && !message.carries) Text(
            message.kind, Modifier.clip(shape).background(if (LocalBusy.current) palette.bubble else palette.fill).padding(horizontal = 14.dp, vertical = 9.dp), Type.subhead, LocalPalette.current.secondary,
        )
    }
}

private val TUCK = 13.dp

/** What is answered lies a little below the answer, which covers its lower edge. */
private fun Modifier.tucked(covers: Boolean) = if (!covers) padding(bottom = 3.dp) else layout { measurable, limits ->
    val placed = measurable.measure(limits)
    layout(placed.width, (placed.height - TUCK.roundToPx()).coerceAtLeast(0)) { placed.place(0, 0) }
}

/** Who answered whom, above it. */
@Composable
private fun Replied(words: String) = Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
    Icon(Icons.Reply, null, size = 13.dp, color = if (LocalBusy.current) LocalPalette.current.ink else LocalPalette.current.secondary)
    Whisper(words)
}

/** The words that are answered: a bubble as large as any, but pale. Its lower edge is empty, since the answer lies on it. */
@Composable
private fun Quoted(words: String) {
    val palette = LocalPalette.current
    Box(Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(20.dp)).background(palette.bubble.copy(alpha = 0.58f)).padding(start = 14.dp, end = 14.dp, top = 9.dp, bottom = 9.dp + TUCK)) {
        Text(words, style = Type.message, color = palette.inBubble.secondary, maxLines = 3)
    }
}

/** The note or the story that a message answers. A story that is over has no picture any more. */
@Composable
private fun Answered(chat: Chat, message: Message) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val open = if (message.link.isEmpty()) Modifier else Modifier.clickable(onClickLabel = "Open the ${message.about}") { openLink(context, message.link) }
    val picture = if (message.thumb.isEmpty()) null else rememberAddress(chat, remember(message.id, message.thumb) { message.copy(id = "${message.id}#story", url = message.thumb) })
    Column(open.tucked(message.quote.isNotEmpty() || message.thumb.isNotEmpty() && !picture?.value.isNullOrEmpty()), Arrangement.spacedBy(4.dp), if (message.mine) Alignment.End else Alignment.Start) {
        Replied(message.answered)
        if (message.quote.isNotEmpty()) Quoted(message.quote)
        if (message.thumb.isNotEmpty()) {
            AnimatedVisibility(!picture?.value.isNullOrEmpty()) {
                AsyncImage(
                    rememberPicture(picture?.value.orEmpty()), "The ${message.about}", Modifier.size(72.dp, 112.dp).clip(RoundedCornerShape(14.dp)).background(palette.fill),
                    onError = { picture?.value = "" }, contentScale = ContentScale.Crop,
                )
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
    val sign = when (message.kind) { Message.PLACE -> Icons.Place; Message.CONTACT -> Icons.You; else -> null }
    val title = message.text.substringBefore('\n').ifEmpty { if (call) "Call" else if (sign != null) message.kind else "Shared something" }
    val below = message.text.substringAfter('\n', "").ifEmpty { if (message.link.isEmpty() || sign != null) "" else Uri.parse(message.link).host.orEmpty().removePrefix("www.") }
    Column(Modifier.width(if (call) 200.dp else 256.dp).clip(shape).background(palette.bubble)) {
        if (message.url.isNotEmpty() && !address.isNullOrEmpty()) {
            val ratio = if (message.width > 0 && message.height > 0) (message.width / message.height.toFloat()).coerceIn(0.8f, 2f) else 1.7f
            AsyncImage(rememberPicture(address), null, Modifier.fillMaxWidth().aspectRatio(ratio).background(palette.fill), contentScale = ContentScale.Crop)
        }
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            if (call) Icon(if (title.contains("video", true)) Icons.Video else Icons.Call, null, size = 19.dp, color = if (missed) palette.danger else palette.ink)
            if (sign != null) Box(Modifier.size(36.dp).clip(CircleShape).background(palette.fill), Alignment.Center) { Icon(sign, null, size = 19.dp, color = palette.control) }
            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                Text(title, style = Type.subheadStrong, color = if (missed) palette.danger else palette.ink, maxLines = 3)
                if (below.isNotEmpty()) Text(below, style = Type.footnote, color = palette.secondary, maxLines = 2)
            }
            if (message.link.isNotEmpty()) Icon(if (message.kind == Message.CONTACT) Icons.Call else Icons.Open, null, size = 17.dp, color = palette.control)
        }
    }
}

private fun openLink(context: Context, link: String) {
    if (!Links.mayOpen(link)) return Toast.makeText(context, "Orbit does not open links like this", Toast.LENGTH_SHORT).show()
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link).normalizeScheme())) }.onFailure { Toast.makeText(context, "Nothing on this phone opens that", Toast.LENGTH_SHORT).show() }
}

/** Small words below a message, without anything behind them. On a picture a soft light around them keeps them readable. */
@Composable
private fun Whisper(text: String, modifier: Modifier = Modifier, bold: Boolean = false, align: TextAlign = TextAlign.End) {
    val palette = LocalPalette.current
    val busy = LocalBusy.current
    val style = remember(palette, busy, bold) {
        Type.caption.copy(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal).let { if (busy) it.onPicture(palette) else it }
    }
    Text(text, modifier, style, if (busy) palette.ink else palette.secondary, align)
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
private fun Photo(
    message: Message,
    address: String?,
    shape: Shape,
    hidden: Boolean = false,
    onBounds: (Rect) -> Unit = {},
) {
    val palette = LocalPalette.current
    val known = message.width > 0 && message.height > 0
    val sticker = message.kind == Message.STICKER
    // Very long or very wide ones are cut a little, or they would be lines.
    val ratio = if (known) (message.width / message.height.toFloat()).coerceIn(0.5f, 2.4f) else if (sticker) 1f else 0.8f
    val wide = if (sticker) 108.dp else if (ratio >= 1f) 250.dp else (320.dp * ratio).coerceIn(150.dp, 230.dp)
    val frame = Modifier.width(wide).aspectRatio(ratio)
        .onGloballyPositioned { onBounds(it.boundsInRoot()) }
        .graphicsLayer { alpha = if (hidden) 0f else 1f }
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

/** A link takes the finger for itself, and a message may be nothing but one. Held, it is the message that is meant. */
@Composable
private fun Modifier.heldAt(links: Boolean, onHold: () -> Unit): Modifier {
    if (!links) return this
    val haptics = LocalHapticFeedback.current
    val hold by rememberUpdatedState(onHold)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!down.isConsumed) return@awaitEachGesture // beside the links, where the message feels it itself
            val over = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                do {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                } while (change != null && change.pressed && !change.isConsumed && (change.position - down.position).getDistance() < viewConfiguration.touchSlop)
            }
            if (over != null) return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            hold()
            // Letting go must not open the link then.
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

@Composable
private fun Words(message: Message, shape: Shape, onMenu: () -> Unit) {
    val palette = LocalPalette.current
    val words = remember(message.text) { withLinksAndMentions(message.text) }
    if (remember(message.text) { Talk.isEmojiOnly(message.text) }) {
        val size = when (message.big) { 0 -> 34.sp; 1 -> 48.sp; 2 -> 72.sp; else -> 104.sp }
        BasicText(words, Modifier.padding(horizontal = 4.dp), style = Type.body.copy(fontSize = size, lineHeight = size * 1.24f, color = palette.ink))
        return
    }
    val surface = if (message.mine) Modifier.clip(shape).ownBubble() else Modifier.clip(shape).theirBubble()
    BasicText(
        words,
        surface.heldAt(links = remember(words) { words.hasLinkAnnotations(0, words.length) }, onMenu).padding(horizontal = 14.dp, vertical = 9.dp),
        style = Type.message.copy(color = if (message.mine) ownWords.second else palette.ink),
    )
}

private val underlined = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))
private val mentionHighlight = Regex("(?<=^|\\s)@[\\p{L}\\p{N}_.-]+(?:\\s+[\\p{L}\\p{N}_.-]+)?")

private fun withLinksAndMentions(text: String): AnnotatedString {
    val hits = Links.find(text)
    val hasAt = '@' in text
    if (hits.isEmpty() && !hasAt) return AnnotatedString(text)
    return buildAnnotatedString {
        var from = 0
        for (link in hits) {
            append(text, from, link.range.first)
            withLink(LinkAnnotation.Url(link.target, underlined)) { append(text, link.range.first, link.range.last + 1) }
            from = link.range.last + 1
        }
        append(text, from, text.length)
        if (hasAt) {
            for (hit in mentionHighlight.findAll(text)) {
                val overlapsUrl = hits.any { hit.range.first <= it.range.last && hit.range.last >= it.range.first }
                if (!overlapsUrl) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), hit.range.first, hit.range.last + 1)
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
