package io.github.ducanhdz208.glassenger.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.call.CallActivity
import io.github.ducanhdz208.glassenger.call.CallBar
import io.github.ducanhdz208.glassenger.call.callElsewhere
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.ChatInfo
import io.github.ducanhdz208.glassenger.core.Fresh
import io.github.ducanhdz208.glassenger.core.Line
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.core.Mentions
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Picked
import io.github.ducanhdz208.glassenger.core.Reader
import io.github.ducanhdz208.glassenger.core.Scene
import io.github.ducanhdz208.glassenger.core.Seek
import io.github.ducanhdz208.glassenger.core.Shut
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.core.Timers
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.media.Carried
import io.github.ducanhdz208.glassenger.ui.media.Carry
import io.github.ducanhdz208.glassenger.ui.media.Stoppable
import io.github.ducanhdz208.glassenger.ui.media.VoiceRecorder
import io.github.ducanhdz208.glassenger.ui.media.stickerSender
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Lift
import io.github.ducanhdz208.glassenger.ui.parts.LocalPage
import io.github.ducanhdz208.glassenger.ui.parts.LocalUnder
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.TopEdge
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.parts.rememberFromWindow
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import io.github.ducanhdz208.glassenger.ui.parts.rememberToday
import io.github.ducanhdz208.glassenger.ui.theme.InBubble
import io.github.ducanhdz208.glassenger.ui.theme.LocalDress
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.LocalTint
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt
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
internal fun forgetTyped(app: GlassengerApp, account: String): Set<String> {
    val gone = { key: String -> key.startsWith("$account/") }
    chosenPictures.keys.filter(gone).forEach { app.prepared.keep(it, emptyList()) }
    drafts.keys.removeAll(gone)
    chosenPictures.keys.removeAll(gone)
    namedPeople.keys.removeAll(gone)
    DraftNames.forget(app, account)
    return chosenPictures.values.flatten().mapNotNullTo(HashSet()) { it.path }
}

private const val PAGE = 60

/** How high the keyboard of this phone is, in pixels, once it was seen. */
private var lastKeyboard = 0

/** One chat: their words on the left beside their picture, one's own on the right in the colour of the chat. Without [onBack] it stands in a bubble. */
@Composable
fun Conversation(chat: Chat, onInfo: () -> Unit, onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val app = context.glassenger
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
    val still = chat.copy(snippet = "", sender = "", mine = false, activity = 0, unread = false, seen = 0, close = 0.0, mutedUntil = 0, readTo = 0, mark = "").let { remember(it) { it } }

    var limit by rememberSaveable { mutableIntStateOf(PAGE) }
    val initialMessages = remember(chat.id) { messenger.cachedMessages(chat.id) }
    // Only while the page is on the screen. Compose goes on without one, and there would be nobody to read what comes.
    val messages by remember(chat.id, limit) { messenger.messages(chat.id, limit) }.collectAsStateWithLifecycle(initialMessages)
    // The list grows from the bottom up, so the latest line comes first.
    // What was not read when the chat was opened. Taken once, and it stays while the chat is open: reading it changes nothing here.
    var freshAfter by rememberSaveable(chat.id) { mutableLongStateOf(-1L) }
    var freshUpTo by rememberSaveable(chat.id) { mutableLongStateOf(0L) }
    if (freshAfter < 0 && chat.activity > 0) {
        freshUpTo = chat.activity
        freshAfter = if (chat.unread) chat.readTo else 0
    }
    val told = remember(messages) { messages?.let(Talk::once) } // what is shown of them, each call once
    val unreadAt = remember(messages, freshAfter) { if (freshAfter <= 0) null else messages?.let { Talk.firstUnread(told.orEmpty(), Fresh(freshAfter, freshUpTo), cut = it.size >= limit) } }
    val keptMessages = remember(chat.id) { arrayOf(initialMessages) }
    val activeMessages = messages?.also { keptMessages[0] = it } ?: keptMessages[0]
    val shown = remember(activeMessages, today, unreadAt, Talk.hours12) {
        activeMessages?.let { Talk.lines(Talk.once(it), zone, today, unread = unreadAt).asReversed() }.orEmpty()
    }
    // Avoid animating 20 bubbles in mid-transition when a chat first loads; only animate subsequent arrivals.
    var animateRows by remember(chat.id) { mutableStateOf(false) }
    LaunchedEffect(chat.id, messages != null) {
        if (messages != null && !animateRows) {
            delay(260)
            animateRows = true
        }
    }
    val readers by remember(chat.id) { messenger.readers(chat.id) }.collectAsStateWithLifecycle(remember(chat.id) { messenger.cachedReaders(chat.id) })
    val info by remember(chat.id) { messenger.info(chat.id) }.collectAsStateWithLifecycle(remember(chat.id) { messenger.cachedInfo(chat.id) ?: ChatInfo() })
    val typing by messenger.typing.collectAsStateWithLifecycle()
    val typists by messenger.typists.collectAsStateWithLifecycle()
    val isOtherTyping = chat.id in typing
    val leaving = app.leaving.collectAsStateWithLifecycle().value.filter { it.chat == chat.id }.asReversed()
    LaunchedEffect(leaving.firstOrNull()?.key) { if (leaving.isNotEmpty()) list.animateScrollToItem(0) }
    val heads = remember(messages, readers) { Talk.heads(told.orEmpty(), readers) }
    // How far the latest message has come, if it is an own one that nobody has read yet.
    val mark = remember(messages, readers) { told?.lastOrNull { it.kind != Message.INFO }?.let { last -> Talk.mark(last, readers).takeIf { it == "sending" || it == "sent" || it == "delivered" }?.let { last.id to it } } }
    val pins by remember(chat.id) { messenger.pinned(chat.id) }.collectAsStateWithLifecycle(remember(chat.id) { messenger.cachedPinned(chat.id).orEmpty() })
    var accepted by rememberSaveable(chat.id) { mutableStateOf(false) }
    val shut = Talk.shut(chat).takeUnless { accepted && (it == Shut.REQUEST || it == Shut.SPAM) }
    val mayWrite = shut == null
    var choosing by rememberSaveable { mutableStateOf(false) } // stickers and GIFs
    var dressing by remember { mutableStateOf(false) } // the themes
    var allPins by remember { mutableStateOf(false) }
    var aboutMessage by remember { mutableStateOf<Message?>(null) } // whose times and readers are shown
    var reactionsOf by remember { mutableStateOf<Message?>(null) } // who reacted
    var selecting by remember { mutableStateOf<Message?>(null) } // whose words are to be marked
    var lookingAt by remember { mutableStateOf<Message?>(null) } // what may be looked at once, while it is
    val showReactors = remember { { message: Message -> reactionsOf = message } }
    var deed by remember { mutableStateOf<PollDeed?>(null) }
    var beginning by remember { mutableStateOf<String?>(null) }
    var bottom by remember { mutableIntStateOf(0) }
    val showGallery = LocalGallery.current
    var cameraOpen by rememberSaveable { mutableStateOf(false) } // it has to be there when the phone's camera app comes back
    var menuTarget by remember { mutableStateOf<HeldMessage?>(null) }
    val lifted = remember { Lift() }
    var forwarding by remember { mutableStateOf<Message?>(null) }
    var replying by remember { mutableStateOf<Message?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    val hearts = remember(chat.id) { Hearts(scope, CoroutineScope(app.scope.coroutineContext + Dispatchers.Main), { id, emoji -> messenger.react(chat.id, id, emoji) }) { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    LaunchedEffect(hearts, messages) { hearts.chat = messages.orEmpty() }
    val rewriting = remember { TextFieldState() } // apart from the draft, which would otherwise go out as a new message
    val composerFocus = remember { FocusRequester() }
    val own = lookOf(chat.id)
    val look = if (LocalTrying.current.value != null) own.copy(tint = null, scene = Scene.THEME) else own
    val busy = LocalDress.current.busy
    // A bubble has no clock above its header, which is as far from its upper edge there as from those at its sides.
    val lower = if (onBack == null) 6.dp else 0.dp

    val account = app.accounts.seat.value.key
    val draftKey = "$account/${chat.id}"
    val draft = remember(chat.id) { drafts.getOrPut(draftKey) { TextFieldState(app.drafts.value[draftKey].orEmpty()) } }
    val pickedMentions = remember(chat.id) { namedPeople.getOrPut(draftKey) { mutableStateListOf<Mention>().apply { addAll(DraftNames.kept(app, draftKey)) } } }
    fun keep(words: String) {
        app.keepDraft(draftKey, words)
        DraftNames.keep(app, draftKey, words, pickedMentions)
    }
    LaunchedEffect(draftKey) {
        snapshotFlow { draft.text.toString() }.drop(1).collectLatest {
            delay(500)
            keep(it)
        }
    }
    DisposableEffect(draftKey) { onDispose { keep(draft.text.toString()) } }
    val pictures = remember(chat.id) { chosenPictures.getOrPut(draftKey) { mutableStateListOf() } }
    LaunchedEffect(draftKey) {
        snapshotFlow { pictures.toList() }.collect {
            app.prepared.keep(draftKey, it)
            if (it.isNotEmpty()) messenger.warm(chat.id)
        }
    }
    val panel = remember(chat.id) { PhotoPanel(scope) }
    val recorder = remember(chat.id) { VoiceRecorder(context, scope) }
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
    // Something was just sent from this page, so the chat goes to it wherever one reads.
    var sentHere by remember { mutableStateOf(false) }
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
            sentHere = true
            replying = null
            pickedMentions.clear()
            // Not in the scope of this page: whoever leaves it at once has still said it.
            if (pictures.isEmpty()) app.scope.launch { messenger.send(chat.id, text, replyId, mentions) }
            else sendPictures(app, chat.id, pictures.toList(), text, replyId, mentions, draftKey)
            pictures.clear()
            if (panel.open) panel.close()
        }
    }

    LaunchedEffect(mayWrite) {
        if (mayWrite) return@LaunchedEffect
        if (panel.open) panel.close()
        focus.clearFocus()
        replying = null
        editing = null
        choosing = false
    }

    val now by rememberUpdatedState(messages.orEmpty())
    val read by rememberUpdatedState(readers)
    val open by rememberUpdatedState(mayWrite)
    // What the viewer can do with what it shows.
    val deeds = remember(chat.id) {
        ViewerDeeds(
            message = { id -> now.firstOrNull { it.id == id } },
            chosen = { hearts.chosen(it) },
            react = { msg, emoji -> hearts.react(msg, emoji) },
            reply = { msg ->
                editing = null
                replying = msg
                runCatching { composerFocus.requestFocus() }
                keyboard?.show()
            },
            forward = { msg -> forwarding = msg },
            open = { open },
        )
    }
    val places = remember(chat.id) { HashMap<String, Rect>() }
    val carry = remember(still) { Carry(app, still, { now }, places, { msg ->
        var last = Rect.Zero // it may leave the list while it is looked at
        // Its still opens by itself in the viewer where it is encrypted.
        showGallery(galleryOf(chat.id, now.filter { it.once == 0 }, msg, msg.url.takeUnless { msg.isSecret }.orEmpty(), { places[msg.key]?.also { last = it } ?: last }, deeds = deeds))
    }) { focus.clearFocus(); deed = it } }
    DisposableEffect(carry) { onDispose { carry.left = true } }
    DisposableEffect(chat.id) {
        // A voice message goes on, see VoiceBar.
        onDispose { messenger.sendTyping(chat.id, false) }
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

    val openPhoto = { clicked: Message, resolved: String, origin: () -> Rect -> showGallery(galleryOf(chat.id, messages.orEmpty().filter { it.once == 0 }, clicked, resolved, origin,
        originCropped = clicked.width > 0 && clicked.height > 0, deeds = deeds)) }

    // A message that somebody wants to see: one that the search has found, or what an answer is about. It may lie far up.
    var goal by remember(chat.id) { mutableStateOf<String?>(null) }
    var lit by remember(chat.id) { mutableStateOf<String?>(null) }
    var viewingPin by remember(chat.id) { mutableStateOf<Message?>(null) }
    val unlock = LocalUnlock.current
    val sought by app.sought.collectAsStateWithLifecycle()
    LaunchedEffect(sought) { sought?.takeIf { it.chat == chat.id }?.let { goal = it.message; app.sought.value = null } }
    var seeking by remember(chat.id) { mutableStateOf(false) } // further back than the phone has it
    // The way there waits for lines that are only loaded meanwhile, so it must not keep those that it began with.
    val standing by rememberUpdatedState(shown)
    val belowThem by rememberUpdatedState(leaving.size + if (isOtherTyping) 1 else 0)
    LaunchedEffect(goal) {
        val id = goal ?: return@LaunchedEffect
        fun place() = standing.indexOfFirst { line -> line is Line.Said && line.all.any { it.id == id } }
        var problem = "Could not load that message. Try again."
        if (place() < 0) {
            var depth = messenger.depth(chat.id, id)
            if (depth == 0) try {
                seeking = true
                val result = Seek.older(
                    loaded = messages?.size ?: 0, depth = { messenger.depth(chat.id, id) }, older = { messenger.older(chat.id) },
                    count = { most -> messenger.messages(chat.id, most).first().size },
                )
                when (result) {
                    is Seek.Result.Found -> depth = result.depth
                    is Seek.Result.Stopped -> problem = result.words
                }
            } finally {
                seeking = false
            }
            if (depth > limit) limit = depth + PAGE / 2
            if (depth > 0) withTimeoutOrNull(10_000) { snapshotFlow { place() }.first { it >= 0 } }
        }
        val at = place()
        if (at < 0) {
            val pin = pins.firstOrNull { it.id == id && (it.ts > 0 || it.text != "This message is not on this phone") }
            if (pin != null) {
                viewingPin = pin
            } else if (problem == "Older messages are locked with your Messenger PIN") {
                Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
                unlock()
            } else {
                Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
            }
        } else {
            val index = at + belowThem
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
    LaunchedEffect(latest?.id, chat.unread, looked) {
        if (looked) {
            delay(280)
            messenger.seen(chat.id)
        }
    }
    ComeBack(list, latest?.id) { goal == null && lit == null }
    var followed by remember(chat.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(latest?.key, isOtherTyping) {
        // Follows new words or typing bubble, unless somebody is reading further up.
        val came = latest?.key != followed
        followed = latest?.key
        if (goal != null || lit != null) return@LaunchedEffect
        // One's own from another device is news like any other: it takes nobody away from where they read.
        val own = latest != null && latest.mine && (sentHere || latest.state == Message.SENDING)
        if (own) sentHere = false
        // Who begins to write only moves those who are at the very end, and who stops nobody.
        val atEnd = list.firstVisibleItemIndex <= 1 && list.firstVisibleItemScrollOffset < with(density) { 48.dp.toPx() }
        if (came && (own || list.firstVisibleItemIndex <= 3) || isOtherTyping && atEnd) {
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
        delay(320)
        // Goes on until the screen is full, and again whenever somebody scrolls close to the oldest line.
        snapshotFlow {
            val near = list.layoutInfo.let { it.totalItemsCount == 0 || (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 8 }
            Triple(near, stored, pages)
        }.distinctUntilChanged().collect { (near, count) ->
            // What only went wrong once is tried again the next time somebody comes up here.
            if (!near && beginning != Link.BEGINNING && beginning != Link.LOCKED && beginning != "") beginning = null
            if (!near || count == null) return@collect
            // What lies on the phone is there, whatever was heard of the rest.
            if (count >= limit) {
                limit += PAGE
                // Exactly as many as were asked for: nothing changes then, and nobody would look further.
                if (withTimeoutOrNull(600) { snapshotFlow { stored }.first { it != count } } == null) pages++
            } else if (beginning == null) {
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

    val mentionTap = rememberMentionTap(chat, mentionMembers, onInfo)
    CompositionLocalProvider(LocalReactors provides showReactors, LocalMention provides mentionTap, LocalPhotoEditing provides photoEditing, LocalBusy provides busy, LocalHearts provides hearts, LocalPage provides rememberFromWindow(page)) { Box(Modifier.fillMaxSize().pointerInput(Unit) {}.onSizeChanged { panel.full = (it.height - status.getTop(density) - with(density) { 8.dp.toPx() }).coerceAtLeast(1f) }) {
        val navDp = with(density) { bars.getBottom(this).toDp() }
        val topRoomExtra = if (keyboardSettled) with(density) { (lastKeyboard - bars.getBottom(this)).coerceAtLeast(0).toDp() } else 0.dp
        // What is not a message is the ground of the chat, and holding that leads to its themes, as in Messenger.
        val held = if (!mayWrite) Modifier else Modifier.pointerInput(Unit) {
            detectTapGestures(onLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (panel.open) panel.close()
                keyboard?.hide()
                focus.clearFocus()
                dressing = true
            })
        }
        Box(Modifier.fillMaxSize().layerBackdrop(page).then(held), Alignment.TopCenter) {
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
                            TypingBubble(chat, typists[chat.id].orEmpty())
                        }
                    }
                }
                items(shown, { it.key }, { it::class }) { line ->
                    val itemAnim = if (animateRows) Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 480f), fadeOutSpec = tween(120)) else Modifier
                    when (line) {
                        is Line.Pause -> Box(itemAnim.fillMaxWidth().padding(top = line.gap.dp), Alignment.Center) { Aside(line.label) }
                        is Line.Unread -> UnreadLine(itemAnim.padding(top = line.gap.dp))
                        is Line.Said -> Box(Modifier.liftedBy(hearts, line.key).then(itemAnim)) {
                            Said(
                                chat = still,
                                line = line,
                                lit = line.all.any { it.id == lit },
                                mayWrite = mayWrite,
                                parent = { id -> now.firstOrNull { it.id == id } },
                                zone = zone,
                                today = today,
                                heads = line.all.flatMap { heads[it.id].orEmpty() },
                                // What is still on its way says so, also where something has come in below it.
                                mark = if (line.all.any { it.state == Message.SENDING }) "sending" else mark?.takeIf { (id, _) -> line.all.last().id == id }?.second.orEmpty(),
                                readers = { read },
                                hides = lifted::hides,
                                onPicture = openPhoto,
                                onAgain = { app.scope.launch { messenger.again(chat.id, line.message.id) } },
                                onDelete = {
                                    app.scope.launch(Dispatchers.Main) { messenger.deleteForMe(chat.id, line.message.id)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
                                },
                                onReply = { msg ->
                                    editing = null
                                    replying = msg
                                    runCatching { composerFocus.requestFocus() }
                                    keyboard?.show()
                                },
                                onMenu = { held -> menuTarget = held },
                                onJumpReply = { goal = it },
                                carry = carry,
                                onDetails = { aboutMessage = it },
                                onOnce = { focus.clearFocus(); lookingAt = it },
                            )
                        }
                    }
                }
                if (shown.isNotEmpty()) item("beginning") { Past(beginning.takeIf { (messages?.size ?: 0) < limit }, looking) }
            }
            if (messages?.isEmpty() == true) Box(Modifier.align(Alignment.Center).widthIn(max = 300.dp)) {
                Past(if (beginning == Link.BEGINNING) "Nothing here yet" else beginning, looking)
            }
        }
        TopEdge(page, below = 56, full = 0.32f, tint = if (busy) 0.25f else 0.64f, blur = 3f)
        Header(chat, page, lower, mayWrite, onBack?.let {
            {
                // As with the phone's own step back: what was said is not lost by a single one.
                if (recorder.recording && !recorder.paused) recorder.pause() else {
                    if (panel.open) panel.close()
                    it()
                }
            }
        }, {
            if (panel.open) panel.close()
            keyboard?.hide() // it would stay up over the page about the chat
            focus.clearFocus()
            onInfo()
        })
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 66.dp + lower), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            CallBar(page)
            Seeking(seeking, page) { goal = null }
            PinnedBar(pins, page, onAll = { allPins = true }) { goal = it }
        }
        AnimatedContent(
            shut,
            Modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).navigationBarsPadding().offset { IntOffset(0, -extraLift()) }.padding(horizontal = 12.dp).padding(bottom = 8.dp)
                .onSizeChanged { bottom = it.height },
            transitionSpec = { fadeIn(tween(200, 60)) togetherWith fadeOut(tween(100)) using SizeTransform(clip = false) { _, _ -> spring(0.86f, 460f) } },
            contentAlignment = Alignment.BottomCenter,
            label = "field",
        ) { closed ->
            if (closed != null) ClosedBar(chat, closed, page, onAccepted = { accepted = true }, onGone = { onBack?.invoke() })
            else Composer(
                chat = chat,
                page = page,
                panel = panel,
                recorder = recorder,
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
                    sentHere = true
                    sendPickedMedia(app, chat.id, uri, replyId)
                },
                onWriting = { writing = it },
                emoji = look.emoji.ifEmpty { chat.emoji.ifEmpty { LIKE } },
                modifier = Modifier,
                onEmoji = { emoji, size ->
                    val replyId = replying?.id.orEmpty()
                    replying = null
                    sentHere = true
                    app.scope.launch { if (size == 0) messenger.send(chat.id, emoji, replyId) else messenger.sendEmoji(chat.id, emoji, size, replyId) }
                },
                onVoice = { piece ->
                    val replyId = replying?.id.orEmpty()
                    replying = null
                    sentHere = true
                    app.scope.launch(Dispatchers.Main) {
                        val err = messenger.sendMedia(chat.id, listOf(piece), replyTo = replyId)
                        java.io.File(piece.file).delete()
                        if (err != null) Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                    }
                },
                onSend = send,
            )
        }
        ToLatest(list, told, page, Modifier.align(Alignment.BottomEnd).navigationBarsPadding().offset { IntOffset(0, -extraLift()) }.padding(end = 14.dp, bottom = with(density) { bottom.toDp() } + 20.dp))
        PhotoPanelView(
            panel,
            pictures,
            { showGallery(Gallery(listOf(GalleryItem(Message("", kind = Message.PHOTO, url = it.toString()), "", it.toString())))) },
            {
                // The words in the field go with the pictures.
                editing = null
                if (draft.text.length > Talk.LONGEST) Toast.makeText(context, "That is too long to send", Toast.LENGTH_SHORT).show() else {
                    send(draft.text.toString())
                    draft.clearText()
                }
            },
            { uri ->
                val replyId = replying?.id.orEmpty()
                replying = null
                sentHere = true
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
            mayWrite = mayWrite,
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
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Message", Talk.copied(msg)))) }
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            },
            onForward = { msg -> forwarding = msg },
            pinned = { msg -> pins.any { it.id == msg.id } },
            pinnable = { msg -> Talk.pinnable(msg, chat.encrypted) },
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
            onDetails = { aboutMessage = it },
            onSelect = { selecting = it },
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
        DeferredSheet(forwarding != null) { show -> ForwardSheet(chat.id, forwarding.takeIf { show }) { forwarding = null } }
        DeferredSheet(selecting != null) { show -> SelectSheet(selecting.takeIf { show }) { selecting = null } }
        DeferredSheet(reactionsOf != null) { show -> ReactorsSheet(chat, reactionsOf.takeIf { show }?.let { asked -> messages?.firstOrNull { it.key == asked.key } ?: asked }, hearts, mayWrite) { reactionsOf = null } }
        DeferredSheet(aboutMessage != null) { show -> InfoAbout(chat, aboutMessage.takeIf { show }?.let { asked -> messages?.firstOrNull { it.key == asked.key } ?: asked }, readers, zone, today) { aboutMessage = null } }
        val unpin: ((String) -> Unit)? = if (mayWrite) ({ id ->
            app.scope.launch(Dispatchers.Main) { messenger.pinMessage(chat.id, id, false)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
        }) else null
        DeferredSheet(allPins && pins.isNotEmpty()) { show -> PinsSheet(show, pins, zone, today, { allPins = false }, { goal = it }, unpin) }
        DeferredSheet(viewingPin != null) { show ->
            PinnedDetailSheet(
                chat, viewingPin.takeIf { show }, zone, today, { viewingPin = null },
                onCopy = { msg ->
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Message", Talk.copied(msg)))) }
                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                },
                onUnpin = unpin,
            )
        }
        DeferredSheet(deed != null) { show -> PollSheets(chat, deed.takeIf { show }, messages.orEmpty()) { deed = null } }
        fun give(one: Picked, how: suspend (String, Picked, String) -> String?) {
            val replyId = replying?.id.orEmpty()
            replying = null
            sentHere = true
            app.scope.launch(Dispatchers.Main) { how(chat.id, one, replyId)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
        }
        DeferredSheet(dressing) { show -> ThemeSheet(chat, show) { dressing = false } }
        DeferredSheet(choosing) { show -> StickerSheet(show, { choosing = false }, { give(it, stickerSender(context)) }, { give(it, messenger::sendGif) }) }
        }
        ViewOnce(chat, lookingAt) { lookingAt = null }
        DeferredSheet(cameraOpen) { show ->
            CameraSheet(
                open = show,
                onAdd = { uri -> if (pictures.size < MOST_PICTURES) pictures += uri },
                onSendNow = { uri -> sentHere = true; sendPictures(app, chat.id, listOf(uri), "", replying?.id.orEmpty()); replying = null },
                onClose = { cameraOpen = false },
            )
        }
        // All emoji for a photo that is being written on. The sheet comes after the editor, so that a step back closes it first.
        var emojiFor by remember { mutableStateOf<((String) -> Unit)?>(null) }
        PhotoEditorOver(photoEditing, pictures) { add -> emojiFor = add }
        if (lingering(emojiFor != null)) {
            var up by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { up = true }
            EmojiSheet(up && emojiFor != null, { emojiFor = null }, "Emoji", "") { emojiFor?.invoke(it) }
        }
    } }
}

/** Mounts an overlay only while open or animating out, avoiding frame-0 composition cost when opening a chat. */
@Composable
private fun DeferredSheet(open: Boolean, content: @Composable (Boolean) -> Unit) {
    if (!lingering(open)) return
    var up by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { up = true }
    content(up && open)
}

/** Pictures that are just being made ready. */
@Composable
private fun OnTheWay(batch: Leaving, modifier: Modifier) = Row(modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(6.dp, Alignment.End)) {
    val breath = rememberInfiniteTransition("leaving").animateFloat(0.55f, 0.85f, infiniteRepeatable(tween(700), RepeatMode.Reverse), "breath")
    for (one in batch.pictures.take(4)) Box(Modifier.size(if (batch.count == 1) 150.dp else 76.dp), Alignment.Center) {
        AsyncImage(
            one, "On its way", Modifier.fillMaxSize().graphicsLayer { alpha = breath.value }.clip(RoundedCornerShape(18.dp)).background(LocalPalette.current.fill), contentScale = ContentScale.Crop,
        )
        // What takes long is the first of those that are left, and it can be stopped there.
        if (one == batch.pictures.first()) batch.share?.let { share -> Stopping(share, batch.stop) }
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

/** Rounder on the outside, tighter where the next bubble of the same person follows. [around] is how far outside of the bubble the shape runs, with the same distance to it everywhere. */
private fun bubble(mine: Boolean, first: Boolean, last: Boolean, around: Dp = 0.dp): Shape {
    val round = 20.dp + around
    val above = if (first) round else 6.dp + around
    val below = if (last) round else 6.dp + around
    return if (mine) RoundedCornerShape(round, above, below, round) else RoundedCornerShape(above, round, round, below)
}

internal val FACE = 30.dp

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

/** A ring around the bubble that somebody was looking for, as wide on every side. [shape] is that of its outer edge. */
@Composable
private fun Modifier.lit(on: Boolean, shape: Shape): Modifier {
    val glow = animateFloatAsState(if (on) 1f else 0f, if (on) spring(0.55f, 420f) else tween(900), label = "lit")
    val color = LocalTint.current.voice(LocalPalette.current.dark)
    return drawBehind {
        if (glow.value <= 0f) return@drawBehind
        val out = RING.toPx() * if (on) glow.value else 1f // it grows out of the bubble, and fades where it is
        val edge = shape.createOutline(Size(size.width + 2 * out, size.height + 2 * out), layoutDirection, this)
        translate(-out, -out) { drawOutline(edge, color.copy(alpha = 0.5f * glow.value.coerceIn(0f, 1f))) }
    }
}

private val RING = 4.dp

@Composable
private fun Said(
    chat: Chat,
    line: Line.Said,
    lit: Boolean,
    mayWrite: Boolean,
    parent: (String) -> Message?,
    zone: ZoneId,
    today: LocalDate,
    heads: List<Reader>,
    mark: String,
    readers: () -> List<Reader>,
    hides: (String) -> Boolean,
    onPicture: (Message, String, () -> Rect) -> Unit,
    onAgain: () -> Unit,
    onDelete: () -> Unit,
    onReply: (Message) -> Unit,
    onMenu: (HeldMessage) -> Unit,
    onJumpReply: (String) -> Unit,
    carry: Carry,
    onDetails: (Message) -> Unit,
    onOnce: (Message) -> Unit,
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
    val canReact = mayWrite && Talk.answerable(message)
    val reactors = LocalReactors.current
    val hearts = LocalHearts.current
    val wish = hearts?.get(message.key)
    val room = roomForPill(message, wish)
    val finger = remember { arrayOf(Offset.Zero) }
    var bubbleBounds by remember(message.key) { mutableStateOf(Rect.Zero) }
    var photoBounds by remember(message.key) { mutableStateOf(Rect.Zero) }
    val heroHidden = LocalOpenPhotoKey.current == message.key
    if (message.kind == Message.VIDEO) DisposableEffect(message.key, carry) { onDispose { carry.places -= message.key } }
    // What may be looked at once is not fetched for the chat.
    val address = rememberAddress(chat, if (message.once == 0) message else message.copy(url = ""))
    val shape = remember(message.mine, line.first, line.last) { bubble(message.mine, line.first, line.last) }
    val ring = Modifier.lit(lit, remember(message.mine, line.first, line.last) { bubble(message.mine, line.first, line.last, RING) })
    val answers = message.replyId.isNotEmpty() || message.replyText.isNotEmpty() || message.replyUrl.isNotEmpty()

    // Swipe-to-reply inward drag state (right on theirs, left on mine — never conflicts with left-edge back gesture).
    val swipeX = remember(message.key) { Animatable(0f) }
    // Of several pictures the one that the finger came down on is answered.
    var touched by remember(message.key) { mutableStateOf<Message?>(null) }
    val asItIs by rememberUpdatedState(message) // it may be changed while the finger is waited for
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
                if (triggered) onReply(touched?.takeIf { it.state == Message.SENT } ?: asItIs)
            },
            onDragCancel = {
                scope.launch { swipeX.animateTo(0f, spring(0.75f, 650f)) }
            },
        )
    }

    val held = { HeldMessage(message, bubbleBounds, shape, address.value, room) { bubbleBounds } }
    val twice: (() -> Unit)? = if (!canReact) null else ({
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        hearts?.react(message, if (sameEmoji(hearts.chosen(message), "❤️")) "" else "❤️", finger[0])
    })
    val touch = Modifier.finger { finger[0] = it }.combinedClickable(
        null, null,
        onLongClickLabel = "Message options",
        onDoubleClick = twice,
        onLongClick = { onMenu(held()) },
        onClick = {
            when {
                failed -> if (mayWrite) onAgain()
                message.once != 0 -> if (!message.mine && message.once == Message.ONCE_NEW) onOnce(message) else timeShown = !timeShown
                message.carries -> carry.tap(message)
                message.kind == Message.CALL -> timeShown = !timeShown // a call begins with the button on it, not by a touch in passing
                message.link.isNotEmpty() && message.about.isEmpty() -> openLink(context, message.link)
                message.url.isNotEmpty() -> address.value.let { if (it == null) Unit else if (it.isEmpty()) address.again() else onPicture(message, it) { photoBounds.takeUnless { r -> r.isEmpty } ?: bubbleBounds } }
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
                    if (chat.group && line.first && !message.mine && !answers) { // "Mai replied to you" has the name already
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
                    if (answers) {
                        val fallbackParent = remember(message) { if (message.replyUrl.isEmpty() && message.replyId.isNotEmpty()) parent(message.replyId)?.takeIf { it.once == 0 } else null }
                        val replyUrl = message.replyUrl.ifEmpty { fallbackParent?.url.orEmpty() }
                        val replyKind = message.replyKind.ifEmpty { fallbackParent?.kind.orEmpty() }
                        val label = Talk.replied(message, if (chat.group) "Somebody" else chat.short)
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
                    if (line.more.isNotEmpty()) Column(ring, verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start) {
                        InBubble {
                            Album(chat, line.all, shape, hides, onPicture, onMenu, carry) { touched = it }
                            if (message.text.isNotEmpty()) Words(message, shape) {}
                        }
                    }
                    else Box(
                        Modifier.graphicsLayer { alpha = if (hides(message.key)) 0f else 1f },
                    ) {
                        Column(
                            Modifier.above(room).graphicsLayer { alpha = paleness.value }.then(touch),
                            Arrangement.spacedBy(2.dp), if (message.mine) Alignment.End else Alignment.Start,
                        ) {
                            Column(
                                ring.onGloballyPositioned { bubbleBounds = Rect(it.positionInRoot(), it.size.toSize()) }, // all of it, also what is beyond the screen
                                Arrangement.spacedBy(2.dp),
                                if (message.mine) Alignment.End else Alignment.Start,
                            ) {
                                InBubble {
                                    MessageBubbleContent(
                                        chat, message, shape, address.value, carry,
                                        photoHidden = heroHidden,
                                        onPhotoBounds = { if (message.kind == Message.VIDEO) carry.places[message.key] = it else photoBounds = it },
                                        onTwice = twice,
                                        // Where nothing can be written, nobody is called either.
                                        onCallBack = if (mayWrite && message.kind == Message.CALL) ({ callBack(context, chat, video = message.text.substringBefore('\n').contains("video", true)) }) else null,
                                    ) { onMenu(held()) }
                                }
                            }
                        }
                        Reacted(message, wish, room, Modifier.matchParentSize()) { reactors(message) }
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
                NotSent(if (mayWrite) onAgain else null, onDelete)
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
            if (heads.isNotEmpty()) Heads(chat, heads, Modifier.align(Alignment.End).padding(end = 2.dp)) { onDetails(line.all.last()) }
        }
    }
}

/** Under what did not get through: that it did not, and both ways out of it. [onAgain] is null where nothing can be written any more. */
@Composable
private fun NotSent(onAgain: (() -> Unit)?, onDelete: () -> Unit) {
    val palette = LocalPalette.current
    @Composable
    fun deed(name: String, color: Color, tap: () -> Unit) = Box(
        Modifier.heightIn(min = 48.dp).clip(Capsule()).clickable(role = Role.Button, onClick = tap).padding(horizontal = 10.dp), Alignment.Center,
    ) { Text(name, style = Type.footnoteStrong, color = color, maxLines = 1) }
    Row(Modifier.padding(end = 2.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        Whisper("Not sent", Modifier.padding(end = 4.dp), bold = true)
        if (onAgain != null) deed("Try again", palette.control, onAgain)
        deed("Delete", palette.danger, onDelete)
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
    onCallBack: (() -> Unit)? = null,
    onTwice: (() -> Unit)? = null,
    onMenu: () -> Unit,
) {
    val palette = LocalPalette.current
    if (message.about.isNotEmpty()) Answered(chat, message)
    if (message.once != 0 && message.kind != Message.UNSENT) OnceBubble(message, shape)
    else if (message.ballot != null && message.kind == Message.POLL) PollCard(message, shape, carry, onMenu)
    else if (message.kind in CARDS) Shared(message, address, shape, onCallBack) else {
        if (message.carries) Carried(carry, chat, message, shape, photoHidden, onPhotoBounds, onTwice, onMenu)
        else if (message.url.isNotEmpty()) Stoppable(chat.id, message) { Photo(message, address, shape, photoHidden, onPhotoBounds) }
        if (message.text.isNotEmpty() && !((message.kind == Message.FILE || message.isGif) && message.text == message.name)) Words(message, shape, onMenu)
        else if (message.url.isEmpty() && !message.carries) Text(
            message.kind, Modifier.clip(shape).background(if (LocalBusy.current) palette.bubble else palette.fill).padding(horizontal = 14.dp, vertical = 9.dp), Type.subhead, LocalPalette.current.secondary,
        )
    }
}

/** Small words below a message, without anything behind them. On a picture a soft light around them keeps them readable. */
@Composable
internal fun Whisper(text: String, modifier: Modifier = Modifier, bold: Boolean = false, align: TextAlign = TextAlign.End) {
    val palette = LocalPalette.current
    val busy = LocalBusy.current
    val style = remember(palette, busy, bold) {
        Type.caption.copy(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal).let { if (busy) it.onPicture(palette) else it }
    }
    Text(text, modifier, style, if (busy) palette.ink else palette.secondary, align)
}

/** Those who have read as far as here. */
@Composable
private fun Heads(chat: Chat, heads: List<Reader>, modifier: Modifier, onTap: () -> Unit) = Row(
    modifier.padding(top = 4.dp).clip(Capsule()).clickable(role = Role.Button, onClickLabel = "Message info", onClick = onTap)
        .semantics(mergeDescendants = true) { contentDescription = "Seen by " + heads.joinToString(", ") { it.name } },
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
    val messenger = LocalContext.current.glassenger.messenger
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

/** Calls back as the button at the top does, which goes to Messenger where Glassenger can't call. */
private fun callBack(context: Context, chat: Chat, video: Boolean) = if (CallActivity.canCall(context, chat)) CallActivity.call(context, chat, video) else callElsewhere(context, chat)

/** What Glassenger can't do, such as calls, the official app can. */
fun openInMessenger(context: Context, chat: Chat) {
    val there = Intent(Intent.ACTION_VIEW, Uri.parse("fb-messenger://${if (chat.group) "groupthreadfbid" else "user-thread"}/${chat.id}")).setPackage(MESSENGER)
    val start = context.packageManager.getLaunchIntentForPackage(MESSENGER)
    if (runCatching { context.startActivity(there) }.isSuccess) return
    if (start != null && runCatching { context.startActivity(start) }.isSuccess) return
    Toast.makeText(context, "The Messenger app isn't installed", Toast.LENGTH_SHORT).show()
}

private const val MESSENGER = "com.facebook.orca"
