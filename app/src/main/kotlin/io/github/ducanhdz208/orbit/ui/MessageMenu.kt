package io.github.ducanhdz208.orbit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Emojis
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.search
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.launch

/**
 * Long-press overlay for a single message: reaction bar on top, selected snippet in center,
 * and floating bottom action bar with Reply, Copy, Forward, Edit, Unsend (2 sides), and Delete for me.
 */
@Composable
fun MessageMenu(
    message: Message?,
    onReact: (Message, String) -> Unit,
    onReply: (Message) -> Unit,
    onCopy: (Message) -> Unit,
    onForward: (Message) -> Unit,
    onEdit: (Message) -> Unit,
    onUnsend: (Message) -> Unit,
    onDeleteForMe: (Message) -> Unit,
    onClose: () -> Unit,
) {
    val kept = remember { mutableStateOf(message) }.apply { if (message != null) value = message }.value ?: return
    val visible = message != null
    val palette = LocalPalette.current
    val app = LocalContext.current.orbit
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val rise = remember { Animatable(0f) }
    var allEmoji by remember(kept.id) { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            allEmoji = false
            rise.animateTo(1f, spring(0.76f, 520f))
        } else {
            rise.animateTo(0f, spring(1f, 950f))
        }
    }
    if (!visible && rise.value <= 0.01f) return

    BackHandler(visible, onClose)
    val surface = if (palette.dark) palette.cardSolid else palette.ground
    val canReact = kept.state == Message.SENT && kept.kind != Message.UNSENT
    val canCopy = kept.text.isNotBlank() && kept.kind != Message.UNSENT
    val canForward = kept.state == Message.SENT && kept.kind in listOf(Message.TEXT, Message.PHOTO, Message.LINK) && (kept.text.isNotBlank() || kept.url.isNotEmpty() || kept.link.isNotEmpty())
    val canEdit = kept.mine && kept.state == Message.SENT && kept.kind == Message.TEXT && kept.text.isNotBlank()
    val canUnsend = kept.mine && kept.state == Message.SENT && kept.kind != Message.UNSENT
    val chosen = kept.reactions.firstOrNull { it.mine }?.emoji.orEmpty()
    val quick = remember(settings.skinTone) { Emojis.quickReactions(settings.skinTone) }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = rise.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = if (palette.dark) 0.64f else 0.40f))
                .clickable(null, null, onClickLabel = "Close", onClick = onClose),
        )
        Column(
            Modifier.align(Alignment.BottomCenter)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .graphicsLayer {
                    val v = rise.value.coerceIn(0f, 1.1f)
                    alpha = (v * 1.4f).coerceIn(0f, 1f)
                    translationY = (1f - v) * 48.dp.toPx()
                    val sc = 0.92f + 0.08f * v
                    scaleX = sc
                    scaleY = sc
                    transformOrigin = TransformOrigin(0.5f, 1f)
                },
            Arrangement.spacedBy(12.dp),
            Alignment.CenterHorizontally,
        ) {
            if (canReact) {
                val pickEmoji: (String) -> Unit = { emoji ->
                    onClose()
                    onReact(kept, if (sameEmoji(emoji, chosen)) "" else emoji)
                }
                AnimatedContent(
                    allEmoji,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(100)) using SizeTransform(false) { _, _ -> spring(0.8f, 500f) }
                    },
                    label = "menu-emoji",
                ) { expanded ->
                    if (expanded) {
                        Column(
                            Modifier.shadow(18.dp, RoundedRectangle(26.dp)).clip(RoundedRectangle(26.dp)).background(surface).width(328.dp).padding(10.dp),
                        ) {
                            EmojiGrid(chosen.ifEmpty { quick[0] }, onChoose = pickEmoji)
                        }
                    } else {
                        Row(
                            Modifier.shadow(16.dp, Capsule()).clip(Capsule()).background(surface).padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val list = if (chosen.isEmpty() || quick.any { sameEmoji(it, chosen) }) quick else quick.dropLast(1) + chosen
                            for (emoji in list) {
                                val on = sameEmoji(emoji, chosen)
                                Box(
                                    Modifier.size(44.dp, 48.dp)
                                        .clickable(null, null, role = Role.Button) { pickEmoji(emoji) }
                                        .semantics { contentDescription = if (on) "Remove $emoji" else "React $emoji" },
                                    Alignment.Center,
                                ) {
                                    Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) palette.fill else Color.Transparent), Alignment.Center) {
                                        Text(emoji, style = Type.body.copy(fontSize = 26.sp, lineHeight = 32.sp))
                                    }
                                }
                            }
                            Box(
                                Modifier.size(44.dp, 48.dp)
                                    .clickable(null, null, role = Role.Button) { allEmoji = true }
                                    .semantics { contentDescription = "More emoji" },
                                Alignment.Center,
                            ) {
                                Box(Modifier.size(34.dp).clip(CircleShape).background(palette.fill), Alignment.Center) {
                                    Icon(Icons.Plus, null, size = 17.dp, color = palette.secondary)
                                }
                            }
                        }
                    }
                }
            }

            // Compact preview of the selected message so the user always sees what they're acting on.
            val snippet = kept.text.ifBlank { kept.kind }
            if (snippet.isNotEmpty()) {
                Box(
                    Modifier.widthIn(max = 320.dp)
                        .clip(RoundedRectangle(18.dp))
                        .background(surface.copy(alpha = 0.92f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(snippet, style = Type.footnote, color = palette.secondary, maxLines = 2, align = TextAlign.Center)
                }
            }

            // Bottom action bar: Reply, Copy, Forward, Edit, Unsend (2 sides), Delete (for me)
            Row(
                Modifier.fillMaxWidth()
                    .shadow(18.dp, RoundedRectangle(28.dp))
                    .clip(RoundedRectangle(28.dp))
                    .background(surface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                Alignment.CenterVertically,
            ) {
                if (canReact) ActionTile(Icons.Reply, "Reply") { onClose(); onReply(kept) }
                if (canCopy) ActionTile(Icons.Copy, "Copy") { onClose(); onCopy(kept) }
                if (canForward) ActionTile(Icons.Share, "Forward") { onClose(); onForward(kept) }
                if (canEdit) ActionTile(Icons.Pen, "Edit") { onClose(); onEdit(kept) }
                if (canUnsend) ActionTile(Icons.Unsend, "Unsend", danger = true) { onClose(); onUnsend(kept) }
                ActionTile(Icons.Trash, "For me", danger = true) { onClose(); onDeleteForMe(kept) }
            }
        }
    }
}

@Composable
private fun ActionTile(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val tint = if (danger) palette.danger else palette.ink
    Column(
        Modifier.width(68.dp).clip(RoundedRectangle(18.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(if (danger) palette.danger.copy(alpha = 0.12f) else palette.fill), Alignment.Center) {
            Icon(icon, null, size = 20.dp, color = tint)
        }
        Text(label, style = Type.caption, color = tint, maxLines = 1, align = TextAlign.Center)
    }
}

/** Bottom sheet to forward a message to one or more chats. */
@Composable
fun ForwardSheet(
    fromChat: String,
    message: Message?,
    onClose: () -> Unit,
) {
    val app = LocalContext.current.orbit
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val chats by app.messenger.chats.collectAsStateWithLifecycle()
    val target = remember { mutableStateOf(message) }.apply { if (message != null) value = message }.value
    val sent = remember(target?.id) { mutableStateMapOf<String, String>() } // chatId -> "sending" | "sent" | error

    SheetOver(message != null, onClose) {
        if (target == null) return@SheetOver
        val query = rememberTextFieldState()
        val found = remember(chats, query.text.toString()) { search(chats.orEmpty(), query.text.toString()) }
        Column(
            Modifier.fillMaxWidth().imePadding().padding(top = 14.dp, bottom = 12.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Text("Forward to", Modifier.padding(horizontal = 20.dp), Type.headline)
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedRectangle(18.dp)).background(palette.fill).padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (query.text.isEmpty()) Text("Search chats", color = palette.secondary, maxLines = 1)
                BasicTextField(
                    query, Modifier.fillMaxWidth(),
                    textStyle = Type.body.copy(color = palette.ink),
                    cursorBrush = SolidColor(palette.control),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(found.take(30), { it.id }) { chat ->
                    val status = sent[chat.id]
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 6.dp),
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        Orb(chat, 42.dp)
                        Text(chat.title, Modifier.weight(1f), style = Type.subheadStrong, maxLines = 1)
                        val done = status == "sent"
                        val busy = status == "sending"
                        Box(
                            Modifier.clip(Capsule())
                                .then(if (done) Modifier.background(palette.fill) else Modifier.background(palette.accentBrush))
                                .clickable(enabled = !done && !busy, role = Role.Button) {
                                    sent[chat.id] = "sending"
                                    scope.launch {
                                        val err = app.messenger.forward(fromChat, target.id, chat.id)
                                        sent[chat.id] = err ?: "sent"
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                when {
                                    done -> "Sent"
                                    busy -> "Sending…"
                                    status != null -> "Retry"
                                    else -> "Send"
                                },
                                style = Type.footnoteStrong,
                                color = if (done) palette.secondary else palette.onAccent,
                            )
                        }
                    }
                }
            }
        }
    }
}
