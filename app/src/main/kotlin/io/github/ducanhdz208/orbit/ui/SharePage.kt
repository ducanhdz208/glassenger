package io.github.ducanhdz208.orbit.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.OrbitApp
import io.github.ducanhdz208.orbit.Wanted
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Measure
import io.github.ducanhdz208.orbit.core.search
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.share.Incoming
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.Card
import io.github.ducanhdz208.orbit.ui.parts.Clock
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.orbit.ui.parts.rememberNow
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** At a time. */
private const val MOST_CHATS = 10

/** Where to send what another app has shared. It lies over everything for as long as there is something to send. */
@Composable
fun SharePage() {
    val app = LocalContext.current.orbit
    val incoming by app.incoming.collectAsStateWithLifecycle()
    // Stays what it was while it goes.
    val last = remember { mutableStateOf(incoming) }.apply { if (incoming != null) value = incoming }.value
    AnimatedVisibility(
        incoming != null, enter = fadeIn(tween(200)) + slideInVertically(spring(0.9f, 420f)) { it / 6 }, exit = fadeOut(tween(200)) + slideOutVertically(spring(1f, 600f)) { it / 6 },
    ) { last?.let { one -> key(one) { Sharing(one, incoming != null) } } }
}

@Composable
private fun Sharing(shared: Incoming, shown: Boolean) {
    val app = LocalContext.current.orbit
    val palette = LocalPalette.current
    val plain = rememberCardBackdrop(palette.ground)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val chats by app.messenger.chats.collectAsStateWithLifecycle()
    val words = rememberTextFieldState()
    val note = rememberTextFieldState()
    var chosen by rememberSaveable { mutableStateOf(ArrayList(listOfNotNull(shared.chat))) }
    val files by produceState<List<Carried>?>(null) { value = withContext(Dispatchers.IO) { shared.files.map { describe(app, it) } } }
    fun close() {
        keyboard?.hide()
        app.incoming.value = null
    }
    // Not while it slides away: that would swallow the next step back.
    BackHandler(shown) { close() }
    if (shown) Clock(palette.dark) // the chat below may be dark where this is not
    // What was being written below must not get what is typed here.
    LaunchedEffect(Unit) {
        focus.clearFocus()
        keyboard?.hide()
    }

    // The latest first. The one that was tapped in the phone's share sheet stands above them all.
    val all = remember(chats) { chats?.filter { !it.left && !it.blocked }?.sortedWith(compareByDescending<Chat> { it.id == shared.chat }.thenByDescending { it.activity }) }
    val found = remember(all, words.text.toString()) { search(all.orEmpty(), words.text.toString()) }
    // In the order in which they were chosen.
    val picked = remember(all, chosen) { chosen.filter { id -> all.orEmpty().any { it.id == id } } }
    val list = rememberLazyListState()
    LaunchedEffect(words.text.toString()) { list.scrollToItem(0) }

    fun turn(chat: String) {
        if (chat !in chosen && chosen.size >= MOST_CHATS) return Toast.makeText(app, "Up to $MOST_CHATS chats at a time", Toast.LENGTH_SHORT).show()
        chosen = ArrayList(if (chat in chosen) chosen - chat else chosen + chat)
        // The next one is looked for anew.
        words.clearText()
    }

    Column(
        // Swallows touches, or they would reach the page below.
        Modifier.fillMaxSize().background(palette.ground).pointerInput(Unit) {}.statusBarsPadding().imePadding().navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            LiquidButton(::close, plain, Modifier.semantics { contentDescription = "Close" }, height = 44.dp, padding = 12.dp) { Icon(Icons.Cross, null, size = 20.dp) }
            Text("Send to", Modifier.weight(1f).semantics { heading() }, Type.headline, align = TextAlign.Center)
            Spacer(Modifier.width(44.dp)) // so that the title stands in the middle
        }
        Preview(shared.text, files)
        Row(
            Modifier.padding(horizontal = 14.dp).padding(top = 10.dp, bottom = 6.dp).fillMaxWidth().clip(RoundedRectangle(24.dp)).background(palette.fill).heightIn(min = 48.dp).padding(horizontal = 16.dp),
            Arrangement.spacedBy(11.dp), Alignment.CenterVertically,
        ) {
            Icon(Icons.Search, null, size = 19.dp, color = palette.secondary)
            OneLine(words, "Search", Modifier.weight(1f), options = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Search)) { keyboard?.hide() }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(bottom = 8.dp)) {
            items(found, { it.id }) { chat ->
                To(chat, chat.id in chosen, chosen.size < MOST_CHATS || chat.id in chosen, Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 420f), fadeOutSpec = tween(120))) { turn(chat.id) }
            }
            if (chats != null && found.isEmpty()) item("nobody") {
                Text(if (all.isNullOrEmpty()) "No chats yet" else "Nobody by that name", Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 32.dp), Type.subhead, palette.secondary, TextAlign.Center)
            }
        }
        Chosen(picked.mapNotNull { id -> all?.firstOrNull { it.id == id }?.short })
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Words(note, Modifier.weight(1f))
            AnimatedVisibility(
                picked.isNotEmpty(),
                enter = expandHorizontally(spring(0.8f, 500f), clip = false) + scaleIn(spring(0.55f, 500f), 0.4f) + fadeIn(tween(140)),
                exit = shrinkHorizontally(spring(1f, 700f), clip = false) + scaleOut(tween(140), 0.5f) + fadeOut(tween(120)),
            ) {
                // Stays what it was while it goes.
                val count = remember { mutableStateOf(1) }.apply { if (picked.isNotEmpty()) value = picked.size }.value
                LiquidButton(
                    { if (picked.isNotEmpty() && shown) { keyboard?.hide(); send(app, shared, picked, note.text.toString().trim()) } },
                    plain, Modifier.padding(start = 10.dp).semantics { contentDescription = if (count == 1) "Send" else "Send to $count chats" }, height = 50.dp, padding = 22.dp, floats = false, lit = true,
                ) { Text(if (count == 1) "Send" else "Send · $count", style = Type.headline, color = palette.onAccent, maxLines = 1) }
            }
        }
    }
}

/** Who was chosen, also when the list no longer shows them. */
@Composable
private fun Chosen(names: List<String>) {
    // Stays what it was while it goes.
    val last = remember { mutableStateOf("") }.apply { if (names.isNotEmpty()) value = "To " + names.joinToString(", ") }.value
    AnimatedVisibility(names.isNotEmpty(), enter = expandVertically(spring(0.86f, 480f)) + fadeIn(), exit = shrinkVertically(spring(1f, 700f)) + fadeOut()) {
        Text(last, Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 8.dp), Type.footnote, LocalPalette.current.secondary, maxLines = 1)
    }
}

/** What is about to be sent: pictures small, a file with its name and size, the beginning of a text. */
@Composable
private fun Preview(text: String, files: List<Carried>?) {
    val palette = LocalPalette.current
    val pictures = files.orEmpty().filter { it.picture }
    val others = files.orEmpty().filterNot { it.picture }
    Card(Modifier.padding(horizontal = 14.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(10.dp)) {
            if (pictures.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val few = if (pictures.size > 4) 3 else pictures.size
                for ((index, one) in pictures.take(few).withIndex()) AsyncImage(
                    one.uri, "Picture ${index + 1} of ${pictures.size}", Modifier.size(70.dp).clip(RoundedRectangle(16.dp)).background(palette.fill), contentScale = ContentScale.Crop,
                )
                if (pictures.size > few) Box(Modifier.size(70.dp).clip(RoundedRectangle(16.dp)).background(palette.fill), Alignment.Center) {
                    Text("+${pictures.size - few}", style = Type.title3, color = palette.secondary)
                }
            }
            for (one in others.take(2)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedRectangle(14.dp)).background(palette.fill), Alignment.Center) {
                    Icon(if (one.video) Icons.Video else Icons.File, null, size = 22.dp, color = palette.control)
                }
                Column(Modifier.weight(1f)) {
                    Text(one.name, style = Type.subheadStrong, maxLines = 1)
                    val size = Measure.size(one.size)
                    if (size.isNotEmpty()) Text(size, style = Type.footnote, color = palette.secondary, maxLines = 1)
                }
            }
            if (others.size > 2) Text("And ${others.size - 2} more", style = Type.footnote, color = palette.secondary)
            if (text.isNotEmpty()) Text(text, style = Type.subhead, maxLines = 3)
            if (pictures.size > MOST_PICTURES) Text("Only the first $MOST_PICTURES pictures will be sent", style = Type.footnoteStrong, color = palette.danger)
        }
    }
}

@Composable
private fun To(chat: Chat, on: Boolean, free: Boolean, modifier: Modifier, tap: () -> Unit) {
    val palette = LocalPalette.current
    val full = animateFloatAsState(if (on) 1f else 0f, spring(0.55f, 800f), label = "tick")
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedRectangle(20.dp)).toggleable(on, role = Role.Checkbox) { tap() }
            .heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        LiveOrb(chat, 46.dp, rememberNow())
        Text(chat.title, Modifier.weight(1f), color = if (free) palette.ink else palette.secondary, maxLines = 1)
        Box(Modifier.size(25.dp).border(1.75.dp, palette.faint, CircleShape), Alignment.Center) {
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = full.value; scaleY = full.value; alpha = full.value.coerceIn(0f, 1f) }.clip(CircleShape).background(palette.control), Alignment.Center) {
                Icon(Icons.Check, null, size = 14.dp, color = if (palette.dark) Color.Black else Color.White)
            }
        }
    }
}

/** The field for a message of one's own that goes with it. */
@Composable
private fun Words(words: TextFieldState, modifier: Modifier) {
    val palette = LocalPalette.current
    BasicTextField(
        words, modifier.clip(RoundedRectangle(25.dp)).background(palette.fill).semantics { contentDescription = "Add a message" },
        textStyle = Type.body.copy(color = palette.ink), cursorBrush = SolidColor(palette.control), lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
        decorator = { field ->
            Box(Modifier.heightIn(min = 50.dp).padding(horizontal = 18.dp, vertical = 14.dp), Alignment.CenterStart) {
                if (words.text.isEmpty()) Text("Add a message", color = palette.secondary, maxLines = 1)
                field()
            }
        },
    )
}

/** One file of what was shared, as far as the app that has it tells. */
private class Carried(val uri: Uri, val mime: String, val name: String, val size: Long) {
    // A GIF keeps moving only as a file of its own.
    val picture: Boolean get() = mime.startsWith("image/") && mime != "image/gif" && !name.endsWith(".gif", true)
    val video: Boolean get() = mime.startsWith("video/")
}

private fun describe(context: Context, uri: Uri): Carried {
    var name = ""
    var size = 0L
    // An app that does not tell is no reason not to send its file.
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { row ->
            if (row.moveToFirst()) {
                name = row.getString(0).orEmpty()
                if (!row.isNull(1)) size = row.getLong(1)
            }
        }
    }
    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()).orEmpty()
    return Carried(uri, mime, name.ifBlank { uri.lastPathSegment?.substringAfterLast('/') ?: "File" }, size)
}

/**
 * Sends it all and leaves at once. The files are read right away, while the other app's leave to read them holds: that lasts as long
 * as the page of Orbit that was given it.
 */
private fun send(app: OrbitApp, shared: Incoming, chats: List<String>, note: String) {
    val messenger = app.messenger
    if (chats.size == 1) app.wanted.value = Wanted(app.accounts.seat.value.key, chats.first())
    else Toast.makeText(app, "Sent to ${chats.size} chats", Toast.LENGTH_SHORT).show()
    app.incoming.value = null
    app.scope.launch {
        val files = withContext(Dispatchers.IO) { shared.files.map { describe(app, it) } }
        // The functions that send go to the account that is shown.
        if (app.messenger !== messenger) return@launch withContext(Dispatchers.Main) { Toast.makeText(app, "Not sent: the account was changed", Toast.LENGTH_LONG).show() }
        val (pictures, others) = files.partition { it.picture }
        if (pictures.size > MOST_PICTURES) withContext(Dispatchers.Main) { Toast.makeText(app, "Only the first $MOST_PICTURES pictures were sent", Toast.LENGTH_LONG).show() }
        val words = listOf(shared.text, note).filter { it.isNotBlank() }
        for (chat in chats) {
            // With pictures the words follow them. Each of the others goes by itself.
            if (pictures.isNotEmpty()) sendPictures(app, chat, pictures.take(MOST_PICTURES).map { it.uri }, words.joinToString("\n"))
            else launch { for (line in words) messenger.send(chat, line) }
            for (one in others) sendPickedMedia(app, chat, one.uri)
        }
    }
}
