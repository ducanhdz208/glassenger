package io.github.ducanhdz208.glassenger.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Option
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.media.Carry
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What is to be done with a poll, in a sheet of its own. */
@Immutable
sealed interface PollDeed {
    data object New : PollDeed
    data class Add(val message: Message) : PollDeed
    data class Votes(val message: Message) : PollDeed
}

/** A poll in the chat. A tap on an answer votes for it or takes the vote back, and several may be chosen. */
@Composable
fun PollCard(message: Message, shape: Shape, carry: Carry, onMenu: () -> Unit) {
    val palette = LocalPalette.current
    val ballot = message.ballot
    val options = ballot?.options.orEmpty()
    val most = options.maxOfOrNull { it.count } ?: 0
    val votes = ballot?.votes ?: 0
    Column(
        Modifier.width(276.dp).clip(shape).background(palette.bubble).combinedClickable(null, null, onLongClickLabel = "Message options", onLongClick = onMenu) { if (votes > 0) carry.poll(PollDeed.Votes(message)) }
            .animateContentSize(spring(0.86f, 480f)).padding(vertical = 10.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp).padding(bottom = 6.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            Icon(Icons.Poll, null, size = 18.dp, color = palette.secondary)
            Text(message.text.ifEmpty { "Poll" }, Modifier.weight(1f), Type.subheadStrong, maxLines = 5)
        }
        for (option in options) key(option.id) {
            Answer(option, most, ballot?.sealed == true, onMenu) {
                val chosen = options.filter { it.mine }.mapTo(HashSet()) { it.id }
                carry.vote(message, if (option.mine) chosen - option.id else chosen + option.id)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            val words = when {
                ballot?.sealed == true -> "Votes are in Messenger"
                votes == 0 -> "No votes yet"
                votes == 1 -> "1 vote"
                else -> "$votes votes"
            }
            Text(words, Modifier.padding(horizontal = 8.dp, vertical = 12.dp), Type.footnote, palette.secondary)
            if (ballot?.sealed == false && message.state == Message.SENT) Text(
                "Add option", Modifier.clip(CircleShape).clickable(role = Role.Button) { carry.poll(PollDeed.Add(message)) }.padding(horizontal = 10.dp, vertical = 12.dp), Type.footnoteStrong, palette.control,
            )
        }
    }
}

@Composable
private fun Answer(option: Option, most: Int, sealed: Boolean, onMenu: () -> Unit, onVote: () -> Unit) {
    val palette = LocalPalette.current
    val share = animateFloatAsState(if (most == 0) 0f else option.count / most.toFloat(), spring(0.9f, 220f), label = "share")
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(enabled = !sealed, role = Role.Checkbox, onLongClickLabel = "Message options", onLongClick = onMenu, onClick = onVote)
            .semantics { selected = option.mine }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        if (!sealed) Box(Modifier.size(22.dp).border(1.6.dp, if (option.mine) Color.Transparent else palette.secondary.copy(alpha = 0.6f), CircleShape), Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(option.mine, enter = scaleIn(spring(0.55f, 700f), 0.3f) + fadeIn(tween(100)), exit = scaleOut(tween(120), 0.4f) + fadeOut(tween(120))) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(palette.accentBrush), Alignment.Center) { Icon(Icons.Check, null, size = 13.dp, color = palette.onAccent) }
            }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(option.text, Modifier.weight(1f), Type.subhead, maxLines = 4)
                Row(horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
                    for (index in 0 until minOf(3, option.faces.size)) Orb(remember(option, index) { Chat("${option.id}-$index", option.who.getOrElse(index) { "" }, option.faces[index]) }, 18.dp)
                }
                if (option.count > 0) Text("${option.count}", style = Type.footnoteStrong, color = palette.secondary)
            }
            if (!sealed) Box(
                Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(palette.track).drawBehind {
                    drawRoundRect(palette.accentBrush, size = size.copy(width = size.width * share.value), cornerRadius = CornerRadius(size.height / 2))
                },
            )
        }
    }
}

/** What belongs to polls and needs more room than a bubble has. [messages] is asked for the poll as it is now. */
@Composable
fun PollSheets(chat: Chat, deed: PollDeed?, messages: List<Message>, onClose: () -> Unit) {
    val last = remember { mutableStateOf(deed) }.apply { if (deed != null) value = deed }.value
    SheetOver(deed != null, onClose, stretches = last is PollDeed.New || last is PollDeed.Votes) {
        when (last) {
            is PollDeed.New -> NewPoll(chat, deed != null, onClose)
            is PollDeed.Add -> Fitting { AddOption(chat, last.message, deed != null, onClose) }
            is PollDeed.Votes -> Votes(messages.firstOrNull { it.key == last.message.key } ?: last.message)
            null -> Unit
        }
    }
}

private const val MOST_OPTIONS = 20
private const val LONGEST_OPTION = 140
private val sentence = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Next)

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.NewPoll(chat: Chat, shown: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.glassenger
    val palette = LocalPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val question = remember { TextFieldState() }
    val options = remember { mutableStateListOf(TextFieldState(), TextFieldState()) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(shown) { if (shown) { delay(260); runCatching { focus.requestFocus() } } else keyboard?.hide() }
    // There is always an empty one to go on with.
    LaunchedEffect(Unit) {
        snapshotFlow { options.last().text.isNotBlank() }.collect { if (it && options.size < MOST_OPTIONS) options += TextFieldState() }
    }
    val given by remember { derivedStateOf { options.map { it.text.toString().trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() } } }
    val ready by remember { derivedStateOf { question.text.isNotBlank() && given.size >= 2 } }
    // The sheet stays until Messenger has the poll, so that nothing that was typed is lost when it refuses.
    var asking by remember { mutableStateOf(false) }
    val there by rememberUpdatedState(shown)
    fun create() {
        if (!ready || asking) return
        val words = question.text.toString().trim()
        val answers = given
        asking = true
        app.scope.launch(Dispatchers.Main) {
            val problem = app.messenger.newPoll(chat.id, words, answers)
            asking = false
            if (problem != null) Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
            else if (there) onClose() // unless it was closed meanwhile, and something else is up
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text("New poll", Modifier.semantics { heading() }, Type.headline)
        val may = ready && !asking
        LiquidButton(::create, rememberCardBackdrop(palette.sheet), enabled = may, height = 48.dp, floats = false, lit = may) {
            Text(if (asking) "Creating…" else "Create", style = Type.subheadStrong, color = if (may) palette.onAccent else palette.secondary)
        }
    }
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
        Field { OneLine(question, "Ask a question", Modifier.focusRequester(focus), LONGEST_OPTION, sentence) { } }
        Box(Modifier.height(4.dp))
        options.forEachIndexed { index, option ->
            key(option) { Field { OneLine(option, "Option ${index + 1}", most = LONGEST_OPTION, options = sentence) { } } }
        }
        Text("Everybody can choose several answers and add their own.", Modifier.padding(horizontal = 6.dp, vertical = 6.dp), Type.footnote, palette.secondary)
    }
}

@Composable
private fun Field(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(LocalPalette.current.fill).padding(horizontal = 16.dp)) { content() }

@Composable
private fun AddOption(chat: Chat, message: Message, shown: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.glassenger
    val palette = LocalPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val words = remember(message.key) { TextFieldState() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(shown) { if (shown) { delay(260); runCatching { focus.requestFocus() } } else keyboard?.hide() }
    var asking by remember(message.key) { mutableStateOf(false) }
    val there by rememberUpdatedState(shown)
    fun add() {
        val text = words.text.toString().trim()
        if (text.isEmpty() || asking) return
        asking = true
        app.scope.launch(Dispatchers.Main) {
            val problem = app.messenger.addOption(chat.id, message.poll, text)
            asking = false
            if (problem != null) Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
            else if (there) onClose()
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 18.dp), Arrangement.spacedBy(14.dp)) {
        Text("Add an option", Modifier.semantics { heading() }, Type.headline)
        Text(message.text, style = Type.subhead, color = palette.secondary, maxLines = 2)
        Field { OneLine(words, "Your answer", Modifier.focusRequester(focus), LONGEST_OPTION, KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)) { add() } }
        LiquidButton(::add, rememberCardBackdrop(palette.sheet), Modifier.align(Alignment.End), enabled = !asking, height = 48.dp, floats = false, lit = !asking) {
            Text(if (asking) "Adding…" else "Add", style = Type.subheadStrong, color = if (asking) palette.secondary else palette.onAccent)
        }
    }
}

/** Who has voted for what. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Votes(message: Message) {
    val palette = LocalPalette.current
    Text(message.text.ifEmpty { "Poll" }, Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 8.dp).semantics { heading() }, Type.headline)
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        for (option in message.ballot?.options.orEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp)) {
                Text(option.text, Modifier.weight(1f), Type.subheadStrong)
                Text("${option.count}", style = Type.subheadStrong, color = palette.secondary)
            }
            val names = option.who + if (option.mine) listOf("You") else emptyList()
            if (names.isEmpty()) Text("Nobody yet", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), Type.footnote, palette.secondary)
            names.forEachIndexed { index, name ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    val me = LocalContext.current.glassenger.messenger.me.value
                    Orb(remember(option, index) { if (name == "You") Chat(me.id, me.name, me.picture) else Chat("${option.id}-$index", name, option.faces.getOrElse(index) { "" }) }, 34.dp)
                    Text(name, maxLines = 1)
                }
            }
        }
    }
}
