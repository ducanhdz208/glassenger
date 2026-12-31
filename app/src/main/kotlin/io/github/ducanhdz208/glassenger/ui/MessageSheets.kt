package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Reactor
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Chips
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Reader
import io.github.ducanhdz208.glassenger.core.Timers
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.ui.parts.SmallButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.time.LocalDate
import java.time.ZoneId

/** The head of a sheet about messages. */
@Composable
internal fun SheetHead(title: String) =
    Text(title, Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 8.dp).semantics { heading() }, Type.headline, maxLines = 1)

/** All pinned messages, the one that was pinned last first. A tap goes to it. [onUnpin] is null where nothing can be changed. */
@Composable
internal fun PinsSheet(shown: Boolean, pins: List<Message>, zone: ZoneId, today: LocalDate, onClose: () -> Unit, onGo: (String) -> Unit, onUnpin: ((String) -> Unit)?) {
    // Stays while it goes.
    val last = remember { mutableStateOf(pins) }.apply { if (pins.isNotEmpty()) value = pins }.value
    SheetOver(shown, onClose) {
        val palette = LocalPalette.current
        SheetHead("Pinned messages")
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(bottom = 10.dp)) {
            items(last, { it.id }) { one ->
                Row(
                    Modifier.animateItem().fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClickLabel = "Go to this message") {
                        onClose()
                        onGo(one.id)
                    }.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        val who = if (one.mine) "You" else one.sender.ifEmpty { "Pinned" }
                        val meta = if (one.ts > 0) "$who · ${Talk.moment(one.ts, zone, today)}" else who
                        Text(meta, style = Type.caption, color = palette.secondary, maxLines = 1)
                        Text(one.words.ifBlank { one.kind }, style = Type.subhead, maxLines = 3)
                    }
                    if (onUnpin != null) Box(
                        Modifier.heightIn(min = 48.dp).clip(RoundedRectangle(14.dp)).clickable(role = Role.Button) { onUnpin(one.id) }.padding(horizontal = 12.dp), Alignment.Center,
                    ) { Text("Unpin", style = Type.footnoteStrong, color = palette.control) }
                }
            }
        }
    }
}

/** Full view of an old pinned message when it lies outside the loaded chat history. */
@Composable
internal fun PinnedDetailSheet(
    chat: Chat,
    message: Message?,
    zone: ZoneId,
    today: LocalDate,
    onClose: () -> Unit,
    onCopy: (Message) -> Unit,
    onUnpin: ((String) -> Unit)?,
) {
    val last = remember { mutableStateOf(message) }.apply { if (message != null) value = message }.value
    SheetOver(message != null, onClose) {
        val one = last ?: return@SheetOver
        val context = LocalContext.current
        val palette = LocalPalette.current
        val colors = remember(palette) { TextSelectionColors(palette.control, palette.control.copy(alpha = 0.32f)) }
        SheetHead("Pinned message")
        val who = if (one.mine) "You" else one.sender.ifEmpty { "Pinned" }
        val meta = if (one.ts > 0) "$who · ${Talk.moment(one.ts, zone, today)}" else who
        Text(meta, Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp), Type.caption, palette.secondary, maxLines = 1)
        Column(
            Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 14.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            if (one.kind == Message.PHOTO && one.url.isNotEmpty()) {
                val at = rememberAddress(chat, one).value
                if (!at.isNullOrEmpty()) AsyncImage(
                    rememberPicture(at), one.kind,
                    Modifier.widthIn(max = 260.dp).aspectRatio((one.width.coerceAtLeast(1) / one.height.coerceAtLeast(1).toFloat()).coerceIn(0.6f, 2f)).clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            CompositionLocalProvider(LocalTextSelectionColors provides colors) {
                SelectionContainer { Text(one.words.ifBlank { one.kind }, Modifier.fillMaxWidth(), Type.message) }
            }
            if (one.link.startsWith("http")) Text(
                one.link,
                Modifier.fillMaxWidth().clip(RoundedRectangle(12.dp)).clickable(role = Role.Button) { openLink(context, one.link) }.padding(vertical = 4.dp),
                Type.footnote, palette.control, maxLines = 2,
            )
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            if (one.words.isNotBlank()) SmallButton({ onCopy(one); onClose() }) { Text("Copy", style = Type.footnoteStrong) }
            if (onUnpin != null) SmallButton({ onUnpin(one.id); onClose() }) { Text("Unpin", style = Type.footnoteStrong, color = palette.control) }
        }
    }
}

/** When a message was sent, what became of it and who has seen it, as far as Messenger tells. */
@Composable
internal fun InfoAbout(chat: Chat, message: Message?, readers: List<Reader>, zone: ZoneId, today: LocalDate, onClose: () -> Unit) {
    // Stays while it goes.
    val last = remember { mutableStateOf(message) }.apply { if (message != null) value = message }.value
    SheetOver(message != null, onClose) {
        val one = last ?: return@SheetOver
        val palette = LocalPalette.current
        val seen = Talk.readBy(one, readers)
        val reached = Talk.reached(one, readers)
        SheetHead("Message info")
        Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(bottom = 14.dp)) {
            Text(one.words.ifBlank { one.kind }, Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp), Type.subhead, palette.secondary, maxLines = 3)
            val time = Talk.moment(one.ts, zone, today)
            when {
                one.state == Message.SENDING -> Fact("Status", "Sending…")
                one.state == Message.FAILED -> Fact("Status", "Not sent")
                one.mine -> Fact("Sent", time)
                else -> Fact("Sent by ${one.sender.ifEmpty { chat.title }}", time)
            }
            if (one.duration > 0) Fact("Length", Measure.clock(one.duration))
            if (one.size > 0) Fact("Size", Measure.size(one.size))
            if (one.edited) Fact("Changed", "Edited after it was sent")
            if (one.forwarded) Fact("From", "Forwarded from another chat")
            if (one.expires > 0) Fact("Disappears", "In ${Timers.short((one.expires - System.currentTimeMillis()).coerceAtLeast(1_000) / 1_000)}")
            if (one.state == Message.SENT && one.kind != Message.UNSENT) {
                People(chat, "Seen by", seen)
                People(chat, "Delivered to", reached)
                if (one.mine && seen.isEmpty() && reached.isEmpty()) Fact("Status", "Sent, not delivered yet")
            }
        }
    }
}

@Composable
private fun Fact(name: String, value: String) = Row(
    Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 20.dp, vertical = 6.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f), Type.subhead)
    Text(value, style = Type.subhead, color = LocalPalette.current.secondary, align = TextAlign.End)
}

@Composable
private fun People(chat: Chat, title: String, people: List<Reader>) {
    if (people.isEmpty()) return
    Text(title, Modifier.padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 2.dp).semantics { heading() }, Type.footnoteStrong, LocalPalette.current.secondary)
    for (one in people) {
        val face = if (chat.group) Chat(one.id, one.name, one.picture) else chat
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 5.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Orb(face, 34.dp)
            Text(one.name.ifEmpty { face.title }, maxLines = 1)
        }
    }
}

/** Shows who reacted to a message. */
val LocalReactors = staticCompositionLocalOf<(Message) -> Unit> { {} }

/** Who put what on a message, all of them or those of one emoji. A tap on oneself takes it back, where [mayChange]. */
@Composable
internal fun ReactorsSheet(chat: Chat, message: Message?, hearts: Hearts, mayChange: Boolean, onClose: () -> Unit) {
    val app = LocalContext.current.glassenger
    // Stays while it goes.
    val last = remember { mutableStateOf(message) }.apply { if (message != null) value = message }.value
    SheetOver(message != null, onClose) {
        val one = last ?: return@SheetOver
        val palette = LocalPalette.current
        // Asked anew whenever the reactions change. Until the answer is there, and without one, the message itself has to do.
        val asked by produceState<List<Reactor>>(emptyList(), one.key, one.reactions) { value = app.messenger.reactors(chat.id, one.id) }
        val all = asked.ifEmpty { Talk.reactors(one.reactions, app.messenger.me.value) }
        var tab by remember(one.key) { mutableStateOf("") } // "" for all of them
        val emoji = all.map { it.emoji }.distinctBy { it.replace("\uFE0F", "") }
        val shown = if (tab.isEmpty() || emoji.none { sameEmoji(it, tab) }) all else all.filter { sameEmoji(it.emoji, tab) }
        SheetHead("Reactions")
        if (emoji.size > 1) Chips(listOf("") + emoji, tab, { name -> if (name.isEmpty()) "All ${all.size}" else "${colorEmoji(name)} ${all.count { sameEmoji(it.emoji, name) }}" }) { tab = it }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp).animateContentSize(spring(0.9f, 520f)).padding(bottom = 10.dp)) {
            items(shown.size, { index -> shown[index].let { "${it.id}/${it.name}/${it.emoji}/$index" } }) { index ->
                val who = shown[index]
                val own = who.me && mayChange
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(own, onClickLabel = "Remove your reaction", role = Role.Button) {
                        hearts.react(one, "")
                        if (all.size == 1) onClose()
                    }.padding(horizontal = 20.dp, vertical = 7.dp).semantics(mergeDescendants = true) {},
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Orb(remember(who) { Chat(who.id.ifEmpty { who.name }, who.name, who.picture) }, 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(if (who.me) "You" else who.name.ifEmpty { "Somebody" }, style = Type.subheadStrong, maxLines = 1)
                        if (own) Text("Tap to remove", style = Type.caption, color = palette.secondary, maxLines = 1)
                    }
                    Text(colorEmoji(who.emoji), style = Type.body.copy(fontSize = 24.sp, lineHeight = 30.sp))
                }
            }
        }
    }
}

/** The words of one message, to mark a part of them. Holding a message in the chat is its menu, so it is done here. */
@Composable
internal fun SelectSheet(message: Message?, onClose: () -> Unit) {
    // Stays while it goes.
    val last = remember { mutableStateOf(message) }.apply { if (message != null) value = message }.value
    SheetOver(message != null, onClose) {
        val one = last ?: return@SheetOver
        val palette = LocalPalette.current
        SheetHead("Select text")
        val colors = remember(palette) { TextSelectionColors(palette.control, palette.control.copy(alpha = 0.32f)) }
        CompositionLocalProvider(LocalTextSelectionColors provides colors) {
            Box(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 22.dp)) {
                SelectionContainer { Text(one.words, Modifier.fillMaxWidth(), Type.message) }
            }
        }
    }
}
