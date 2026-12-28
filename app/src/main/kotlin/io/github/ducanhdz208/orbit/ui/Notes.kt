package io.github.ducanhdz208.orbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Crowd
import io.github.ducanhdz208.orbit.core.Guest
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.launch

/** The person, and everybody around them, with what they have to say today. */
@Composable
fun PeopleRow(chats: List<Chat>, now: Long, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.orbit
    val friends by app.messenger.friends.collectAsStateWithLifecycle()
    val book by app.accounts.book.collectAsStateWithLifecycle()
    val guests = remember(friends, chats, now) { Crowd.of(friends, chats, now) }
    val mine = friends.firstOrNull { it.me }
    val self = remember(book.current.me) { book.current.me.asChat() }
    var writing by remember { mutableStateOf(false) }
    var read by remember { mutableStateOf<Guest?>(null) }
    LazyRow(contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 4.dp)) {
        item("me") { Place(self, "Your note", mine?.note.orEmpty().ifEmpty { "Note…" }, mine?.note.isNullOrEmpty(), now, false, { writing = true }) { writing = true } }
        items(guests, { it.chat.id }) { guest ->
            Place(guest.chat, guest.chat.short, guest.note, false, now, guest.chat.unread, { read = guest }) { onOpen(guest.chat) }
        }
    }
    if (writing) NoteEditor(self, mine?.note.orEmpty(), now) { writing = false }
    read?.let { guest -> NoteReader(guest, now, { read = null }) { read = null; onOpen(guest.chat) } }
}

private val ROOM = 40.dp // above an orb, for its note

@Composable
private fun Place(chat: Chat, name: String, note: String, empty: Boolean, now: Long, lit: Boolean, onNote: () -> Unit, onTap: () -> Unit) {
    val palette = LocalPalette.current
    Box(Modifier.width(80.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(top = ROOM).clip(RoundedRectangle(20.dp)).combinedClickable(
                null, null, role = Role.Button, onLongClickLabel = if (note.isEmpty()) null else "Read the note", onLongClick = if (note.isEmpty()) null else onNote, onClick = onTap,
            ).padding(bottom = 6.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
        ) {
            LiveOrb(chat, 62.dp, now, ago = true)
            Text(name, Modifier.padding(horizontal = 2.dp), if (lit) Type.footnoteStrong else Type.footnote, if (lit) palette.ink else palette.secondary, TextAlign.Center, maxLines = 1)
        }
        if (note.isNotEmpty()) Bubble(note, empty, Modifier.align(Alignment.TopCenter), onNote)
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

@Composable
private fun Sheet(onClose: () -> Unit, content: @Composable () -> Unit) = Dialog(onClose) {
    val palette = LocalPalette.current
    Column(
        Modifier.imePadding().widthIn(max = 360.dp).fillMaxWidth().clip(RoundedRectangle(32.dp)).background(if (palette.dark) palette.sheet else palette.ground).padding(22.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun NoteReader(guest: Guest, now: Long, onClose: () -> Unit, onMessage: () -> Unit) = Sheet(onClose) {
    val palette = LocalPalette.current
    val card = rememberCanvasBackdrop { drawRect(palette.sheet) }
    LiveOrb(guest.chat, 84.dp, now)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(guest.chat.title, style = Type.headline, maxLines = 1)
        Text(listOfNotNull(Crowd.age(guest.noteAt, now), Talk.active(guest.chat.seen, now)).joinToString(" · "), style = Type.footnote, color = palette.secondary)
    }
    Text(guest.note, Modifier.padding(vertical = 4.dp), Type.title3, align = TextAlign.Center)
    LiquidButton(onMessage, card, height = 48.dp, floats = false, lit = true) { Text("Message", style = Type.subheadStrong, color = palette.onAccent) }
}

@Composable
private fun NoteEditor(self: Chat, before: String, now: Long, onClose: () -> Unit) = Sheet(onClose) {
    val palette = LocalPalette.current
    val messenger = LocalContext.current.orbit.messenger
    val scope = rememberCoroutineScope()
    val card = rememberCanvasBackdrop { drawRect(palette.sheet) }
    val text = remember { TextFieldState(before) }
    val focus = remember { FocusRequester() }
    var busy by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf("") }
    fun share(words: String) {
        if (busy) return
        busy = true
        trouble = ""
        scope.launch {
            val problem = messenger.setNote(words)
            busy = false
            if (problem == null) onClose() else trouble = problem
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LiveOrb(self, 72.dp, now)
    Box(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(palette.fill).padding(horizontal = 16.dp, vertical = 14.dp)) {
        if (text.text.isEmpty()) Text("What's on your mind?", color = palette.secondary)
        BasicTextField(
            text, Modifier.fillMaxWidth().focusRequester(focus), enabled = !busy, inputTransformation = InputTransformation.maxLength(Crowd.NOTE),
            textStyle = Type.body.copy(color = palette.ink), cursorBrush = SolidColor(palette.control), lineLimits = TextFieldLineLimits.MultiLine(1, 4),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
        )
    }
    Text(
        trouble.ifEmpty { "${text.text.length} of ${Crowd.NOTE}. It stays for 24 hours, for the people you chose in Messenger." }, style = Type.footnote,
        color = if (trouble.isEmpty()) palette.secondary else palette.danger, align = TextAlign.Center,
    )
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (before.isNotEmpty()) {
            Text("Delete", Modifier.clip(RoundedRectangle(20.dp)).clickable(role = Role.Button) { share("") }.padding(horizontal = 18.dp, vertical = 13.dp), Type.subheadStrong, palette.danger)
            Spacer(Modifier.weight(1f))
        }
        LiquidButton({ if (text.text.isNotBlank()) share(text.text.toString()) }, card, height = 48.dp, floats = false, lit = true) {
            Text(if (busy) "One moment…" else "Share", style = Type.subheadStrong, color = palette.onAccent)
        }
    }
}
