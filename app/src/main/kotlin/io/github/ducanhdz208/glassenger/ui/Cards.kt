package io.github.ducanhdz208.glassenger.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Links
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type

/** The kinds that stand on a card of their own. */
internal val CARDS = setOf(Message.LINK, Message.CALL, Message.PLACE, Message.CONTACT)

private val TUCK = 13.dp

/** What is answered lies a little below the answer, which covers its lower edge. */
internal fun Modifier.tucked(covers: Boolean) = if (!covers) padding(bottom = 3.dp) else layout { measurable, limits ->
    val placed = measurable.measure(limits)
    layout(placed.width, (placed.height - TUCK.roundToPx()).coerceAtLeast(0)) { placed.place(0, 0) }
}

/** Who answered whom, above it. */
@Composable
internal fun Replied(words: String) = Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
    Icon(Icons.Reply, null, size = 13.dp, color = if (LocalBusy.current) LocalPalette.current.ink else LocalPalette.current.secondary)
    Whisper(words)
}

/** The words that are answered: a bubble as large as any, but pale. Its lower edge is empty, since the answer lies on it. */
@Composable
internal fun Quoted(words: String) {
    val palette = LocalPalette.current
    Box(Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(20.dp)).background(palette.bubble.copy(alpha = 0.58f)).padding(start = 14.dp, end = 14.dp, top = 9.dp, bottom = 9.dp + TUCK)) {
        Text(words, style = Type.message, color = palette.inBubble.secondary, maxLines = 3)
    }
}

/** The note or the story that a message answers. A story that is over has no picture any more. */
@Composable
internal fun Answered(chat: Chat, message: Message) {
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
internal fun Shared(message: Message, address: String?, shape: Shape, onCallBack: (() -> Unit)? = null) {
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
        if (call && onCallBack != null) Box(
            Modifier.padding(horizontal = 10.dp).padding(bottom = 10.dp).fillMaxWidth().heightIn(min = 40.dp).clip(CircleShape).background(palette.fill).clickable(role = Role.Button, onClick = onCallBack),
            Alignment.Center,
        ) { Text("Call back", style = Type.footnoteStrong) }
    }
}

/** Every tap on an address in a chat comes through here. */
internal fun openLink(context: Context, link: String) {
    if (!openGroup(context, link) { openOutside(context, link) }) openOutside(context, link)
}

private fun openOutside(context: Context, link: String) {
    if (!Links.mayOpen(link)) return Toast.makeText(context, "Glassenger does not open links like this", Toast.LENGTH_SHORT).show()
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link).normalizeScheme())) }.onFailure { Toast.makeText(context, "Nothing on this phone opens that", Toast.LENGTH_SHORT).show() }
}
