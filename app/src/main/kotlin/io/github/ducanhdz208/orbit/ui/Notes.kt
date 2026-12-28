package io.github.ducanhdz208.orbit.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Crowd
import io.github.ducanhdz208.orbit.core.Friend
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberNow
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Tint
import io.github.ducanhdz208.orbit.ui.theme.Type
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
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
fun PeopleRow(chats: List<Chat>, now: Long, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.orbit
    val friends by app.messenger.friends.collectAsStateWithLifecycle()
    val book by app.accounts.book.collectAsStateWithLifecycle()
    val guests = remember(friends, chats, now) { Crowd.of(friends, chats, now) }
    val mine = friends.firstOrNull { it.me }?.note.orEmpty()
    val self = remember(book.current.me) { book.current.me.asChat() }
    val show = LocalNotes.current
    LazyRow(contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 4.dp)) {
        item("me") { Place(self, "Your note", mine.ifEmpty { "Note…" }, mine.isEmpty(), now, false) { show(if (mine.isEmpty()) NotePage.Write else NotePage.Mine) } }
        items(guests, { it.chat.id }) { guest ->
            Place(guest.chat, guest.chat.short, guest.note, false, now, guest.chat.unread) { if (guest.note.isEmpty()) onOpen(guest.chat) else show(NotePage.Of(guest.chat.id)) }
        }
    }
}

private val ROOM = 40.dp // above an orb, for its note

@Composable
private fun Place(chat: Chat, name: String, note: String, empty: Boolean, now: Long, lit: Boolean, onTap: () -> Unit) {
    val palette = LocalPalette.current
    Box(Modifier.width(80.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(top = ROOM).clip(RoundedRectangle(20.dp)).clickable(null, null, role = Role.Button, onClick = onTap).padding(bottom = 6.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
        ) {
            LiveOrb(chat, 62.dp, now, ago = true)
            Text(name, Modifier.padding(horizontal = 2.dp), if (lit) Type.footnoteStrong else Type.footnote, if (lit) palette.ink else palette.secondary, TextAlign.Center, maxLines = 1)
        }
        if (note.isNotEmpty()) Bubble(note, empty, Modifier.align(Alignment.TopCenter), onTap)
    }
}

/** What somebody thinks, with the two little bubbles that lead to their head. */
@Composable
private fun Bubble(text: String, empty: Boolean, modifier: Modifier, tap: () -> Unit) {
    val palette = LocalPalette.current
    val ground = if (palette.dark) palette.bubble else palette.ground
    Box(modifier.heightIn(min = ROOM + 11.dp), Alignment.BottomStart) {
        Box(Modifier.offset(x = 14.dp, y = 0.dp).size(9.dp).clip(CircleShape).background(ground))
        Box(Modifier.offset(x = 11.dp, y = 5.dp).size(4.dp).clip(CircleShape).background(ground))
        Text(
            text.replace('\n', ' '),
            Modifier.padding(bottom = 4.dp).shadow(3.dp, RoundedRectangle(15.dp)).clip(RoundedRectangle(15.dp)).background(ground).clickable(role = Role.Button, onClick = tap)
                .widthIn(min = 34.dp, max = 78.dp).padding(horizontal = 9.dp, vertical = 5.dp),
            Type.caption, if (empty) palette.secondary else palette.ink, TextAlign.Center, maxLines = 2,
        )
    }
}


/** The sheet with a note, or the page for a new one, above all other pages. */
@Composable
fun NotePages(page: NotePage?, chats: List<Chat>, onShow: (NotePage?) -> Unit, onOpen: (String) -> Unit) {
    val app = LocalContext.current.orbit
    val friends by app.messenger.friends.collectAsStateWithLifecycle()
    val now = rememberNow()
    // Stays what it was while it slides away.
    val sheet = remember { mutableStateOf<NotePage?>(null) }.apply { if (page != null && page != NotePage.Write) value = page }.value
    val open = page != null && page != NotePage.Write
    BackHandler(page != null) { onShow(null) }
    AnimatedVisibility(open, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(null, null, onClickLabel = "Close") { onShow(null) })
    }
    AnimatedVisibility(open, enter = slideInVertically(spring(0.86f, 420f)) { it }, exit = slideOutVertically(spring(1f, 600f)) { it }) {
        Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
            Sheet({ onShow(null) }) {
                if (sheet is NotePage.Of) {
                    val friend = friends.firstOrNull { it.id == sheet.person } ?: Friend(sheet.person)
                    val chat = chats.firstOrNull { it.id == sheet.person } ?: Crowd.asChat(friend)
                    NoteOf(chat, friend, now, open, { onShow(NotePage.Write) }, { onShow(null) }) { onShow(null); onOpen(chat.id) }
                } else {
                    val me = friends.firstOrNull { it.me } ?: Friend("", me = true)
                    MyNote(me, now, { onShow(null) }) { onShow(NotePage.Write) }
                }
            }
        }
    }
    AnimatedVisibility(page == NotePage.Write, enter = slideInVertically(spring(0.9f, 420f)) { it / 3 } + fadeIn(tween(180)), exit = slideOutVertically(spring(1f, 600f)) { it / 3 } + fadeOut(tween(160))) {
        NewNote(friends.firstOrNull { it.me } ?: Friend("", me = true), page == NotePage.Write) { onShow(null) }
    }
}

/** Comes up from below, and goes when it is pulled down. */
@Composable
private fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val pulled = remember { Animatable(0f) }
    val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().graphicsLayer { translationY = pulled.value }.clip(shape).background(if (palette.dark) palette.sheet else palette.ground)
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
    val tint = remember(chat.id) { Tint.of(chat.id) }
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
        Box(Modifier.shadow(8.dp, RoundedRectangle(20.dp)).clip(RoundedRectangle(20.dp)).background(ground).widthIn(min = 84.dp, max = 260.dp).padding(horizontal = 16.dp, vertical = 10.dp), Alignment.Center) { content() }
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
    Box(Modifier.size(48.dp).clickable(null, null, role = Role.Button, onClick = tap).semantics { contentDescription = label }, Alignment.Center) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(if (solid) palette.ink else palette.fill), Alignment.Center) { Icon(icon, null, size = 17.dp, color = if (solid) palette.ground else palette.ink) }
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
    val app = context.orbit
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
                app.scope.launch(Dispatchers.Main) { app.messenger.setNote("", "")?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
            }
        }
        deed(Icons.Plus, "New note", palette.ink, onNew)
    }
}

/** What Messenger offers for a note. */
private val answers = listOf("❤️", "😆", "😮", "😢", "😡", "👍", "🤗")

@Composable
private fun NoteOf(chat: Chat, friend: Friend, now: Long, shown: Boolean, onNew: () -> Unit, onClose: () -> Unit, onChat: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val app = context.orbit
    val haptics = LocalHapticFeedback.current
    val words = remember(chat.id) { TextFieldState() }
    val focus = remember { FocusRequester() }
    var busy by remember { mutableStateOf(false) }
    fun answer(text: String, reaction: Boolean) {
        if (busy || text.isBlank()) return
        busy = true
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        app.scope.launch(Dispatchers.Main) {
            val problem = app.messenger.answerNote(chat.id, text, reaction)
            busy = false
            Toast.makeText(context, problem ?: if (reaction) "Sent $text" else "Sent", Toast.LENGTH_SHORT).show()
            if (problem == null) onClose()
        }
    }
    Top(chat, friend.noteAt, now, onChat) { Round(Icons.Plus, "New note", tap = onNew) }
    Thinking(chat, Modifier.padding(top = 22.dp)) { Speech { Text(friend.note, style = Type.body, align = TextAlign.Center) } }
    if (!friend.answers) {
        Text("This note can't be answered", Modifier.padding(top = 40.dp, bottom = 26.dp), Type.subhead, palette.secondary)
        return
    }
    LaunchedEffect(shown) { if (shown) { delay(320); runCatching { focus.requestFocus() } } }
    Row(
        Modifier.fillMaxWidth().padding(top = 44.dp, bottom = 12.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).graphicsLayer { alpha = if (busy) 0.5f else 1f },
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
    ) {
        Row(Modifier.width(236.dp).heightIn(min = 48.dp).clip(RoundedRectangle(24.dp)).background(palette.fill), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                words, Modifier.weight(1f).focusRequester(focus).padding(start = 17.dp, end = 6.dp).padding(vertical = 12.dp), textStyle = Type.body.copy(color = palette.ink),
                cursorBrush = SolidColor(palette.control), lineLimits = TextFieldLineLimits.MultiLine(1, 3), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
                decorator = { field -> Box(contentAlignment = Alignment.CenterStart) { if (words.text.isEmpty()) Text("Reply to ${chat.short}", color = palette.secondary, maxLines = 1); field() } },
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
    val app = LocalContext.current.orbit
    val scope = rememberCoroutineScope()
    val book by app.accounts.book.collectAsStateWithLifecycle()
    val self = remember(book.current.me) { book.current.me.asChat() }
    val plain = rememberCanvasBackdrop { drawRect(palette.ground) }
    val words = remember { TextFieldState() }
    val focus = remember { FocusRequester() }
    var busy by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf("") }
    val usual = me.usual.ifEmpty { "FRIENDS" }
    var chosen by rememberSaveable { mutableStateOf("") }
    var choosing by remember { mutableStateOf(false) }
    val ready = words.text.isNotBlank() && !busy
    LaunchedEffect(shown) { if (shown) { delay(180); runCatching { focus.requestFocus() } } }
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
                {
                    if (ready) {
                        busy = true
                        trouble = ""
                        scope.launch {
                            val problem = app.messenger.setNote(words.text.toString(), chosen)
                            busy = false
                            if (problem == null) onClose() else trouble = problem
                        }
                    }
                },
                plain, Modifier.align(Alignment.CenterEnd), ready, height = 46.dp, padding = 17.dp, floats = false, lit = ready, surfaceColor = palette.fill,
            ) { Text(if (busy) "Sharing…" else "Share", style = Type.subheadStrong, color = if (ready) palette.onAccent else palette.secondary) }
        }
        Box(Modifier.weight(1f), Alignment.Center) {
            Thinking(self) {
                Speech(Modifier.graphicsLayer { rotationZ = if (words.text.isEmpty()) 2.5f else 0f }) {
                    BasicTextField(
                        words, Modifier.widthIn(min = 90.dp, max = 230.dp).width(IntrinsicSize.Max).focusRequester(focus), enabled = !busy, inputTransformation = InputTransformation.maxLength(Crowd.NOTE),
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
        if (trouble.isNotEmpty()) Text(trouble, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), Type.subhead, palette.danger, TextAlign.Center)
        Row(Modifier.shadow(10.dp, Capsule()).clip(Capsule()).background(if (palette.dark) palette.bubble else Color.White).padding(horizontal = 6.dp, vertical = 3.dp)) {
            for (vibe in vibes) Box(Modifier.size(40.dp, 46.dp).clickable(null, null, role = Role.Button) { words.edit { if (length + vibe.length <= Crowd.NOTE) replace(selection.min, selection.max, vibe) } }, Alignment.Center) {
                Text(vibe, style = Type.body.copy(fontSize = 24.sp, lineHeight = 30.sp))
            }
        }
        Box(Modifier.padding(vertical = 8.dp)) {
            Row(
                Modifier.clip(Capsule()).clickable(role = Role.Button, onClickLabel = "Who sees it") { choosing = true }.heightIn(min = 44.dp).padding(horizontal = 16.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Icon(Icons.You, null, size = 16.dp, color = palette.secondary)
                Text(audience(chosen.ifEmpty { usual }), style = Type.subhead, color = palette.secondary)
                Text(if (words.text.length > 40) "· ${Crowd.NOTE - words.text.length} left" else "›", style = Type.subhead, color = palette.secondary)
            }
            if (choosing) Popup(Alignment.BottomCenter, IntOffset(0, 0), { choosing = false }, PopupProperties(focusable = false)) {
                Column(Modifier.padding(16.dp).shadow(16.dp, RoundedRectangle(20.dp)).clip(RoundedRectangle(20.dp)).background(if (palette.dark) palette.pressed else palette.ground).width(230.dp)) {
                    for (code in listOf("PUBLIC", "FRIENDS", "CONTACTS") + listOf("CUSTOM").filter { it == usual }) Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { chosen = code; choosing = false }.padding(horizontal = 18.dp, vertical = 13.dp), Arrangement.SpaceBetween, Alignment.CenterVertically,
                    ) {
                        Text(audience(code))
                        if (code == chosen.ifEmpty { usual }) Icon(Icons.Check, null, size = 18.dp, color = palette.control)
                    }
                }
            }
        }
    }
}
