package io.github.ducanhdz208.glassenger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Crowd
import io.github.ducanhdz208.glassenger.core.Friend
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Clock
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.LiveOrb
import io.github.ducanhdz208.glassenger.ui.parts.LocalUnder
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Segments
import io.github.ducanhdz208.glassenger.ui.parts.SmallButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.pane
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.parts.rememberNow
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.tintOf
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What is open about notes. */
sealed interface NotePage {
    data object Mine : NotePage
    data object Write : NotePage
    data class Of(val person: String) : NotePage
}

/** Opens one of them, above everything else. */
val LocalNotes = staticCompositionLocalOf<(NotePage) -> Unit> { {} }

/** The person, and everybody around them, with what they have to say today. */
@Composable
internal fun PeopleTray(chats: List<Chat>, now: Long, list: LazyListState, vertical: Boolean, below: Dp = 4.dp, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.glassenger
    val friends by app.messenger.friends.collectAsStateWithLifecycle()
    val book by app.accounts.book.collectAsStateWithLifecycle()
    val guests = remember(friends, chats, now) { Crowd.of(friends, chats, now) }
    val mine = friends.firstOrNull { it.me }?.note.orEmpty()
    val self = remember(book.current.me) { book.current.me.asChat() }
    val show = LocalNotes.current
    val side = if (vertical) 8.dp else 10.dp
    val padding = PaddingValues(start = side, end = side, top = 6.dp, bottom = below)
    val entries: LazyListScope.() -> Unit = {
        item("me") { Place(self, "Your note", mine.ifEmpty { "Note…" }, mine.isEmpty(), now, false, vertical) { show(if (mine.isEmpty()) NotePage.Write else NotePage.Mine) } }
        items(guests, { it.chat.id }) { guest ->
            Place(guest.chat, guest.chat.short, guest.note, false, now, guest.chat.unread, vertical) { if (guest.note.isEmpty()) onOpen(guest.chat) else show(NotePage.Of(guest.chat.id)) }
        }
    }
    if (vertical) LazyColumn(state = list, contentPadding = padding, content = entries)
    else LazyRow(state = list, contentPadding = padding, content = entries)
}

/** Above an orb, for its note. Large words need more of it. */
private val ROOM: Dp @Composable get() = 40.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.7f)

@Composable
private fun Place(chat: Chat, name: String, note: String, empty: Boolean, now: Long, lit: Boolean, compact: Boolean, onTap: () -> Unit) {
    val palette = LocalPalette.current
    val room = when {
        !compact -> ROOM
        note.isNotEmpty() -> ROOM * 0.65f
        else -> 4.dp
    }
    val style = if (compact) { if (lit) Type.captionStrong else Type.caption }
    else { if (lit) Type.footnoteStrong else Type.footnote }
    Box(Modifier.width(if (compact) 72.dp else 80.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(top = room).clip(RoundedRectangle(20.dp)).clickable(null, null, role = Role.Button, onClick = onTap).padding(bottom = if (compact) 4.dp else 6.dp),
            Arrangement.spacedBy(if (compact) 3.dp else 6.dp), Alignment.CenterHorizontally,
        ) {
            LiveOrb(chat, if (compact) 42.dp else 62.dp, now, ago = true)
            Text(name, Modifier.padding(horizontal = 2.dp), style, if (lit) palette.ink else palette.secondary, TextAlign.Center, maxLines = 1)
        }
        if (note.isNotEmpty()) Bubble(note, empty, room, compact, Modifier.align(Alignment.TopCenter), onTap)
    }
}

/** What somebody thinks, with the two little bubbles that lead to their head. */
@Composable
private fun Bubble(text: String, empty: Boolean, room: Dp, compact: Boolean, modifier: Modifier, tap: () -> Unit) {
    val palette = LocalPalette.current
    val ground = if (palette.dark) palette.bubble else palette.ground
    Box(modifier.heightIn(min = room + if (compact) 8.dp else 11.dp), Alignment.BottomStart) {
        Box(Modifier.offset(x = 14.dp, y = 0.dp).size(9.dp).clip(CircleShape).background(ground))
        Box(Modifier.offset(x = 11.dp, y = 5.dp).size(4.dp).clip(CircleShape).background(ground))
        Text(
            text.replace('\n', ' '),
            Modifier.padding(bottom = 4.dp).shadow(3.dp, RoundedRectangle(15.dp)).clip(RoundedRectangle(15.dp)).background(ground).clickable(role = Role.Button, onClick = tap)
                .widthIn(min = 34.dp, max = if (compact) 70.dp else 79.dp).padding(horizontal = 7.dp, vertical = if (compact) 2.dp else 4.dp),
            Type.note, if (empty) palette.secondary else palette.ink, TextAlign.Center, maxLines = if (compact) 2 else 3,
        )
    }
}


/** The sheet with a note, or the page for a new one, above all other pages. */
@Composable
fun NotePages(page: NotePage?, chats: List<Chat>, onShow: (NotePage?) -> Unit, onOpen: (String) -> Unit) {
    val app = LocalContext.current.glassenger
    val friends by app.messenger.friends.collectAsStateWithLifecycle()
    val now = rememberNow()
    // Stays what it was while it slides away.
    val sheet = remember { mutableStateOf<NotePage?>(null) }.apply { if (page != null && page != NotePage.Write) value = page }.value
    val open = page != null && page != NotePage.Write
    BackHandler(page != null) { onShow(null) }
    SheetOver(open, { onShow(null) }, back = false) {
                if (sheet is NotePage.Of) {
                    val friend = friends.firstOrNull { it.id == sheet.person } ?: Friend(sheet.person)
                    val chat = chats.firstOrNull { it.id == sheet.person } ?: Crowd.asChat(friend)
                    NoteOf(chat, friend, now, open, { onShow(NotePage.Write) }, { onShow(null) }) { onShow(null); onOpen(chat.id) }
                } else {
                    val me = friends.firstOrNull { it.me } ?: Friend("", me = true)
                    MyNote(me, now, { onShow(null) }) { onShow(NotePage.Write) }
                }
    }
    AnimatedVisibility(page == NotePage.Write, enter = slideInVertically(spring(0.9f, 420f)) { it / 3 } + fadeIn(tween(180)), exit = slideOutVertically(spring(1f, 600f)) { it / 3 } + fadeOut(tween(160))) {
        NewNote(friends.firstOrNull { it.me } ?: Friend("", me = true), page == NotePage.Write) { onShow(null) }
    }
}

/** A sheet above everything, with the rest in the dark. */
@Composable
fun SheetOver(shown: Boolean, onClose: () -> Unit, back: Boolean = true, behind: Backdrop? = LocalUnder.current, stretches: Boolean = false, dims: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    // Made anew each time it opens: the page below may have been there later, and the latest one gets the step back.
    if (back && shown) BackHandler(onBack = onClose)
    AnimatedVisibility(shown, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (!dims) 0f else if (behind == null) 0.5f else 0.38f)).clickable(null, null, onClickLabel = "Close", onClick = onClose))
    }
    AnimatedVisibility(shown, enter = slideInVertically(spring(0.86f, 420f)) { it }, exit = slideOutVertically(spring(1f, 600f)) { it }) {
        Box(Modifier.fillMaxSize(), Alignment.BottomCenter) { if (stretches) TallSheet(onClose, behind, content) else Sheet(onClose, behind, content) }
    }
}

/** A sheet holds whole pages of words, so less shines through than through a menu. */
private const val SHEET_VEIL = 0.76f

/** Comes up from below, and goes when it is pulled down. */
@Composable
private fun Sheet(onClose: () -> Unit, behind: Backdrop?, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val pulled = remember { Animatable(0f) }
    val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().graphicsLayer { translationY = pulled.value }.then(if (behind == null) Modifier.clip(shape).background(palette.sheet) else Modifier.pane(behind, shape, SHEET_VEIL))
            .draggable(
                rememberDraggableState { by -> scope.launch { pulled.snapTo((pulled.value + by).coerceAtLeast(0f)) } }, Orientation.Vertical,
                onDragStopped = { speed -> if (pulled.value > 320f || speed > 1400f) onClose() else pulled.animateTo(0f, spring(0.85f, 500f)) },
            ).pointerInput(Unit) { detectTapGestures {} }.imePadding().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.padding(top = 9.dp).size(36.dp, 5.dp).clip(CircleShape).background(palette.track))
        content()
    }
}

/** For what may be higher than the room above the keyboard, on a phone that lies on its side: the field that is written in stays in sight. */
@Composable
internal fun ColumnScope.Fitting(modifier: Modifier = Modifier, gap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    val at = rememberScrollState()
    // Where all of it has room, a finger moves the sheet and not what is in it.
    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(at, at.maxValue in 1 until Int.MAX_VALUE).then(modifier), Arrangement.spacedBy(gap), Alignment.CenterHorizontally, content)
}

/** How high a [TallSheet] is. [pulled] is how far it was drawn below its lower height, on its way out. */
private class Stretch {
    var high by mutableFloatStateOf(0f)
    var pulled by mutableFloatStateOf(0f)
    var low = 0f
    var most = 0f

    /** Follows a finger, down when [by] is more than nothing, and says how much of it was used. */
    fun drag(by: Float): Float {
        val risen = if (by < 0) by.coerceAtLeast(-pulled) else 0f
        pulled += risen
        val rest = by - risen
        val was = high
        high = (high - rest).coerceIn(low, most)
        val left = rest - (was - high)
        if (left > 0) pulled += left
        return if (left > 0) by else risen + (was - high)
    }
}

/**
 * A sheet for a long list: a little more than half of the screen, or nearly all of it when it is drawn up, by its top or by the list. The list
 * in it takes the room that is left with a weight. It never goes under the clock, also not with the keyboard.
 */
@Composable
private fun TallSheet(onClose: () -> Unit, behind: Backdrop?, content: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize(), Alignment.BottomCenter) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
    val top = WindowInsets.statusBars.getTop(density) + with(density) { 10.dp.toPx() }
    val ime = WindowInsets.ime
    val bars = WindowInsets.navigationBars
    val whole = constraints.maxHeight.toFloat()
    val stretch = remember { Stretch() }
    // What the keyboard takes comes on top, as far as there is room.
    fun keys() = (ime.getBottom(density) - bars.getBottom(density)).coerceAtLeast(0)
    remember(whole, top) {
        val up = stretch.high > stretch.low
        stretch.low = minOf(whole * 0.58f, whole - top)
        stretch.most = whole - top
        stretch.high = if (up) stretch.most else stretch.low
    }
    val settling = remember { mutableStateOf<Job?>(null) }
    val onDone by rememberUpdatedState(onClose)
    fun settle(speed: Float) {
        settling.value?.cancel()
        if (stretch.pulled > 0f && (stretch.pulled > whole * 0.14f || speed > 1_400f)) return onDone()
        val up = if (kotlin.math.abs(speed) > 700f) speed < 0 else stretch.high > (stretch.low + stretch.most) / 2
        settling.value = scope.launch {
            launch { animate(stretch.pulled, 0f, animationSpec = spring(0.85f, 500f)) { at, _ -> stretch.pulled = at.coerceAtLeast(0f) } }
            animate(stretch.high, if (up) stretch.most else stretch.low, -speed, spring(0.9f, 420f)) { at, _ -> stretch.high = at.coerceIn(stretch.low, stretch.most) }
        }
    }
    val list = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val follows = available.y < 0 && (stretch.pulled > 0 || stretch.high + keys() < stretch.most)
                if (!follows) return Offset.Zero
                settling.value?.cancel()
                return Offset(0f, stretch.drag(available.y))
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0) return Offset.Zero
                settling.value?.cancel()
                return Offset(0f, stretch.drag(available.y))
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (stretch.pulled <= 0f && (stretch.high <= stretch.low || stretch.high >= stretch.most)) return Velocity.Zero
                settle(available.y)
                return available
            }
        }
    }
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth()
            .layout { measurable, limits ->
                val height = (stretch.high + keys()).coerceAtMost(stretch.most).roundToInt()
                val placed = measurable.measure(limits.copy(minHeight = height, maxHeight = height))
                layout(placed.width, height) { placed.place(0, 0) }
            }
            .graphicsLayer { translationY = stretch.pulled }.then(if (behind == null) Modifier.clip(shape).background(palette.sheet) else Modifier.pane(behind, shape, SHEET_VEIL))
            .draggable(
                rememberDraggableState { by -> stretch.drag(by) }, Orientation.Vertical,
                onDragStarted = {
                    settling.value?.cancel()
                    keyboard?.hide()
                },
                onDragStopped = { speed -> settle(speed) },
            ).nestedScroll(list).pointerInput(Unit) { detectTapGestures {} }.imePadding().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.padding(top = 9.dp).size(36.dp, 5.dp).clip(CircleShape).background(palette.track))
        content()
    }
}

@Composable
private fun Top(chat: Chat, at: Long, now: Long, onName: (() -> Unit)?, actions: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    val palette = LocalPalette.current
    Row(
        Modifier.weight(1f).clip(RoundedRectangle(24.dp)).then(if (onName == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = "Open the chat", onClick = onName)),
        Arrangement.spacedBy(11.dp), Alignment.CenterVertically,
    ) {
        LiveOrb(chat, 42.dp, now)
        Text(chat.title, Modifier.weight(1f, fill = false), Type.headline, maxLines = 1)
        Text(Crowd.age(at, now), Modifier.padding(end = 6.dp), Type.subhead, palette.secondary, maxLines = 1)
    }
    actions()
}

/** Somebody and what they think, in the light of their colour. */
@Composable
private fun Thinking(chat: Chat, modifier: Modifier = Modifier, bubble: @Composable () -> Unit) {
    val palette = LocalPalette.current
    val tint = tintOf(chat.id)
    Column(
        modifier.fillMaxWidth().drawBehind {
            val middle = Offset(size.width / 2, size.height - 46.dp.toPx())
            val reach = 150.dp.toPx()
            val light = if (palette.dark) tint.to else lerp(tint.to, Color.White, 0.25f)
            drawCircle(Brush.radialGradient(0.25f to light.copy(alpha = 0.42f), 0.62f to light.copy(alpha = 0.16f), 1f to light.copy(alpha = 0f), center = middle, radius = reach), reach, middle)
        },
        Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally,
    ) {
        bubble()
        Orb(chat, 92.dp)
    }
}

/** A speech bubble with its tip in the middle below. */
@Composable
private fun Speech(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    val ground = if (palette.dark) palette.bubble else Color.White
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.clip(RoundedRectangle(20.dp)).background(ground).widthIn(min = 84.dp, max = 260.dp).padding(horizontal = 16.dp, vertical = 10.dp), Alignment.Center) { content() }
        Box(
            Modifier.size(18.dp, 8.dp).drawBehind {
                drawPath(Path().apply { moveTo(0f, 0f); quadraticTo(size.width * 0.3f, 0f, size.width / 2, size.height); quadraticTo(size.width * 0.7f, 0f, size.width, 0f); close() }, ground)
            },
        )
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, solid: Boolean = false, tap: () -> Unit) {
    val palette = LocalPalette.current
    Box(Modifier.size(48.dp), Alignment.Center) {
        SmallButton(tap, Modifier.semantics { contentDescription = label }, height = 38.dp, padding = 10.5.dp, color = if (solid) palette.ink else palette.fill) { Icon(icon, null, size = 17.dp, color = if (solid) palette.ground else palette.ink) }
    }
}

private fun audience(code: String) = when (code) {
    "PUBLIC" -> "Anyone"
    "CONTACTS" -> "Contacts"
    "CUSTOM" -> "Your list"
    else -> "Friends"
}

@Composable
private fun MyNote(me: Friend, now: Long, onClose: () -> Unit, onNew: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val app = context.glassenger
    val book by app.accounts.book.collectAsStateWithLifecycle()
    val self = remember(book.current.me) { book.current.me.asChat() }
    var sure by remember { mutableStateOf(false) }
    Top(self, me.noteAt, now, null) {}
    Thinking(self, Modifier.padding(top = 26.dp)) { Speech { Text(me.note, style = Type.body, align = TextAlign.Center) } }
    Text(
        if (me.audience.isEmpty()) "Shared for 24 hours" else "Shared with ${if (me.audience == "PUBLIC") "public" else audience(me.audience).lowercase()} for 24 hours", Modifier.padding(top = 44.dp), Type.subhead, palette.secondary, TextAlign.Center,
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        @Composable
        fun deed(icon: ImageVector, name: String, color: Color, tap: () -> Unit) = Column(
            Modifier.widthIn(min = 96.dp).clip(RoundedRectangle(20.dp)).clickable(role = Role.Button, onClick = tap).padding(8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(if (color == palette.danger) color.copy(alpha = 0.18f) else palette.fill), Alignment.Center) { Icon(icon, null, size = 19.dp, color = color) }
            Text(name, style = Type.footnote, color = if (color == palette.danger) color else palette.secondary)
        }
        deed(Icons.Cross, if (sure) "Tap to delete" else "Delete", if (sure) palette.danger else palette.ink) {
            if (!sure) sure = true else {
                onClose()
                app.shareNote("", "")
            }
        }
        deed(Icons.Plus, "New note", palette.ink, onNew)
    }
}

/** What Messenger offers for a note. */
private val answers = listOf("❤️", "😆", "😮", "😢", "😡", "👍", "🤗")

@Composable
private fun ColumnScope.NoteOf(chat: Chat, friend: Friend, now: Long, shown: Boolean, onNew: () -> Unit, onClose: () -> Unit, onChat: () -> Unit) = Fitting {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val app = context.glassenger
    val haptics = LocalHapticFeedback.current
    val words = remember(chat.id) { TextFieldState() }
    val focus = remember { FocusRequester() }
    fun answer(text: String, reaction: Boolean) {
        if (text.isBlank()) return
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        app.answerNote(chat.id, text, reaction)
        onClose()
    }
    Top(chat, friend.noteAt, now, onChat) { Round(Icons.Plus, "New note", tap = onNew) }
    Thinking(chat, Modifier.padding(top = 22.dp)) { Speech { Text(friend.note, style = Type.body, align = TextAlign.Center) } }
    if (!friend.answers) {
        Text("This note can't be answered", Modifier.padding(top = 40.dp, bottom = 26.dp), Type.subhead, palette.secondary)
        return@Fitting
    }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(shown) { if (shown) { delay(320); runCatching { focus.requestFocus() } } else keyboard?.hide() }
    Row(
        Modifier.fillMaxWidth().padding(top = 44.dp, bottom = 12.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        Row(Modifier.width(236.dp).heightIn(min = 48.dp).clip(RoundedRectangle(24.dp)).background(palette.fill), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                words, Modifier.weight(1f).focusRequester(focus), textStyle = Type.body.copy(color = palette.ink),
                cursorBrush = SolidColor(palette.control), lineLimits = TextFieldLineLimits.MultiLine(1, 3), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                decorator = { field -> Box(Modifier.padding(start = 17.dp, end = 6.dp).padding(vertical = 12.dp), Alignment.CenterStart) { if (words.text.isEmpty()) Text("Reply to ${chat.short}", color = palette.secondary, maxLines = 1); field() } },
            )
            if (words.text.isNotBlank()) Box(
                Modifier.padding(end = 5.dp).size(38.dp).clip(CircleShape).background(palette.accentBrush).clickable(role = Role.Button) { answer(words.text.toString(), false) }.semantics { contentDescription = "Send" },
                Alignment.Center,
            ) { Icon(Icons.ArrowUp, null, size = 19.dp, color = palette.onAccent) }
        }
        for (emoji in answers) Box(
            Modifier.size(48.dp).clickable(null, null, role = Role.Button) { answer(emoji, true) }.semantics { contentDescription = "React with $emoji" }, Alignment.Center,
        ) { Text(emoji, style = Type.body.copy(fontSize = 32.sp, lineHeight = 40.sp)) }
    }
}

private val vibes = listOf("😴", "📚", "🎧", "🔥", "🥲", "☕", "🎉", "💀")

@Composable
private fun NewNote(me: Friend, shown: Boolean, onClose: () -> Unit) {
    val palette = LocalPalette.current
    val app = LocalContext.current.glassenger
    val book by app.accounts.book.collectAsStateWithLifecycle()
    val self = remember(book.current.me) { book.current.me.asChat() }
    val plain = rememberCardBackdrop(palette.ground)
    val words = remember { TextFieldState(app.unshared[app.accounts.seat.value.key].orEmpty()) }
    val focus = remember { FocusRequester() }
    val usual = me.usual.ifEmpty { "FRIENDS" }
    var chosen by rememberSaveable { mutableStateOf("") }
    val ready = words.text.isNotBlank()
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(shown) { if (shown) { delay(180); runCatching { focus.requestFocus() } } else keyboard?.hide() }
    if (shown) Clock(palette.dark) // the chat below may be dark where this is not
    Column(
        Modifier.fillMaxSize().background(palette.ground).then(if (shown) Modifier.pointerInput(Unit) { detectTapGestures {} } else Modifier).statusBarsPadding().navigationBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 6.dp), Alignment.Center) {
            LiquidButton(onClose, plain, Modifier.align(Alignment.CenterStart).semantics { contentDescription = "Close" }, height = 52.dp, padding = 16.dp) { Icon(Icons.Cross, null, size = 20.dp) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("New note", style = Type.headline)
                Text(remember { LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)) }, style = Type.footnote, color = palette.secondary)
            }
            LiquidButton(
                { if (ready) { app.shareNote(words.text.toString(), chosen); onClose() } },
                plain, Modifier.align(Alignment.CenterEnd), ready, height = 46.dp, padding = 17.dp, floats = false, lit = ready, surfaceColor = palette.fill,
            ) { Text("Share", style = Type.subheadStrong, color = if (ready) palette.onAccent else palette.secondary) }
        }
        Box(Modifier.weight(1f), Alignment.Center) {
            Thinking(self) {
                Speech(Modifier.graphicsLayer { rotationZ = if (words.text.isEmpty()) 2.5f else 0f }) {
                    BasicTextField(
                        words, Modifier.widthIn(min = 90.dp, max = 230.dp).width(IntrinsicSize.Max).focusRequester(focus), inputTransformation = InputTransformation.maxLength(Crowd.NOTE),
                        textStyle = Type.body.copy(color = palette.ink, textAlign = TextAlign.Center), cursorBrush = SolidColor(palette.control), lineLimits = TextFieldLineLimits.MultiLine(1, 4),
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                        decorator = { field ->
                            // The words themselves give the bubble its width, up to its longest line.
                            Box(contentAlignment = Alignment.Center) {
                                Text(words.text.toString().ifEmpty { "current vibe…" } + " ", Modifier.graphicsLayer { alpha = if (words.text.isEmpty()) 1f else 0f }, Type.body, palette.secondary, TextAlign.Center)
                                Box(Modifier.matchParentSize()) { field() }
                            }
                        },
                    )
                }
            }
        }
        Row(Modifier.shadow(10.dp, Capsule()).clip(Capsule()).background(if (palette.dark) palette.bubble else Color.White).padding(horizontal = 6.dp, vertical = 3.dp)) {
            for (vibe in vibes) Box(Modifier.size(40.dp, 46.dp).clickable(null, null, role = Role.Button) { words.edit { if (length + vibe.length <= Crowd.NOTE) replace(selection.min, selection.max, vibe) } }, Alignment.Center) {
                Text(vibe, style = Type.body.copy(fontSize = 24.sp, lineHeight = 30.sp))
            }
        }
        Text(
            if (words.text.length > 40) "${Crowd.NOTE - words.text.length} characters left" else "Who sees it", Modifier.padding(top = 18.dp, bottom = 8.dp), Type.footnote, palette.secondary,
        )
        Segments(
            listOf("PUBLIC", "FRIENDS", "CONTACTS") + listOf("CUSTOM").filter { it == usual }, chosen.ifEmpty { usual }, ::audience, Modifier.padding(horizontal = 24.dp).widthIn(max = 380.dp).padding(bottom = 14.dp), on = palette.ground,
        ) { chosen = it }
    }
}
