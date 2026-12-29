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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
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
import kotlin.math.roundToInt

/**
 * Long-press context menu that lifts the actual message bubble out of the chat:
 * reaction bar floats above the bubble, action bar floats below it, and the bubble
 * springs smoothly from its original position into the safe vertical band.
 */
@Composable
fun MessageMenu(
    target: Pair<Message, Rect>?,
    onReact: (Message, String) -> Unit,
    onReply: (Message) -> Unit,
    onCopy: (Message) -> Unit,
    onForward: (Message) -> Unit,
    onEdit: (Message) -> Unit,
    onUnsend: (Message) -> Unit,
    onDeleteForMe: (Message) -> Unit,
    onClose: () -> Unit,
    bubble: @Composable (Message) -> Unit,
) {
    val keptPair = remember { mutableStateOf(target) }.apply { if (target != null) value = target }.value ?: return
    val kept = keptPair.first
    val origin = keptPair.second
    val visible = target != null
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val app = LocalContext.current.orbit
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val rise = remember { Animatable(0f) }
    var allEmoji by remember(kept.id) { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            allEmoji = false
            rise.animateTo(1f, spring(0.76f, 480f))
        } else {
            rise.animateTo(0f, spring(1f, 880f))
        }
    }
    if (!visible && rise.value <= 0.01f) return

    BackHandler(visible, onClose)
    val surface = if (palette.dark) palette.cardSolid else palette.ground
    val canReact = kept.state == Message.SENT && kept.kind != Message.UNSENT
    val canCopy = kept.text.isNotBlank() && kept.kind != Message.UNSENT
    val canForward = kept.state == Message.SENT && kept.kind in listOf(Message.TEXT, Message.PHOTO, Message.LINK) && (kept.text.isNotBlank() || kept.url.isNotEmpty() || kept.link.isNotEmpty())
    val canEdit = kept.mayEdit(remember(kept.id, visible) { System.currentTimeMillis() })
    val canUnsend = kept.mine && kept.state == Message.SENT && kept.kind != Message.UNSENT
    val chosen = kept.reactions.firstOrNull { it.mine }?.emoji.orEmpty()
    val quick = remember(settings.skinTone) { Emojis.quickReactions(settings.skinTone) }

    val statusTop = WindowInsets.statusBars.getTop(density)
    val bottomInset = maxOf(WindowInsets.ime.getBottom(density), WindowInsets.navigationBars.getBottom(density))

    var reactHeight by remember(kept.id) { mutableIntStateOf(with(density) { 58.dp.roundToPx() }) }
    var actionsHeight by remember(kept.id) { mutableIntStateOf(with(density) { 86.dp.roundToPx() }) }
    var bubbleHeight by remember(kept.id) { mutableIntStateOf(origin.height.roundToInt().coerceAtLeast(with(density) { 40.dp.roundToPx() })) }

    val gapPx = with(density) { 12.dp.roundToPx() }
    val padPx = with(density) { 14.dp.roundToPx() }
    val sidePadPx = with(density) { 12.dp.roundToPx() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenH = with(density) { maxHeight.roundToPx() }
        val screenW = with(density) { maxWidth.roundToPx() }
        val reactSpace = if (canReact) reactHeight + gapPx else 0
        val actionsSpace = actionsHeight + gapPx
        val safeTop = statusTop + padPx + reactSpace
        val safeBottom = screenH - bottomInset - padPx - actionsSpace
        val maxBubbleBottom = (safeBottom).coerceAtLeast(safeTop)
        val rawTop = origin.top.roundToInt()
        val targetTop = when {
            bubbleHeight > (maxBubbleBottom - safeTop) -> (safeTop + (maxBubbleBottom - safeTop - bubbleHeight) / 2).coerceAtLeast(statusTop + padPx)
            else -> rawTop.coerceIn(safeTop, (maxBubbleBottom - bubbleHeight).coerceAtLeast(safeTop))
        }
        val progress = rise.value
        val curTop = rawTop + ((targetTop - rawTop) * progress).roundToInt()
        val scale = 1f + 0.03f * progress.coerceIn(0f, 1.15f)
        val pivotX = if (kept.mine) 1f else 0f

        // Dimmed backdrop scrim
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = progress.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = if (palette.dark) 0.68f else 0.44f))
                .clickable(null, null, onClickLabel = "Close", onClick = onClose),
        )

        // Lifted bubble flying from its original bounds to the safe position
        val leftPx = if (kept.mine) 0 else origin.left.roundToInt().coerceIn(sidePadPx, (screenW / 3).coerceAtLeast(sidePadPx))
        val rightMarginPx = if (kept.mine) (screenW - origin.right.roundToInt()).coerceIn(sidePadPx, (screenW / 3).coerceAtLeast(sidePadPx)) else sidePadPx
        Box(
            Modifier.fillMaxWidth()
                .offset { IntOffset(0, curTop) }
                .padding(start = with(density) { leftPx.toDp() }, end = with(density) { rightMarginPx.toDp() })
                .onSizeChanged { bubbleHeight = it.height },
            contentAlignment = if (kept.mine) Alignment.TopEnd else Alignment.TopStart,
        ) {
            Box(
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(pivotX, 0.5f)
                    shadowElevation = (16.dp * progress.coerceIn(0f, 1f)).toPx()
                },
            ) {
                bubble(kept)
            }
        }

        // Reaction bar directly above the lifted bubble
        if (canReact) {
            val reactY = (curTop - reactHeight - gapPx).coerceAtLeast(statusTop + with(density) { 8.dp.roundToPx() })
            val pickEmoji: (String) -> Unit = { emoji ->
                onClose()
                onReact(kept, if (sameEmoji(emoji, chosen)) "" else emoji)
            }
            Box(
                Modifier.fillMaxWidth()
                    .offset { IntOffset(0, reactY) }
                    .padding(horizontal = 14.dp)
                    .onSizeChanged { reactHeight = it.height }
                    .graphicsLayer {
                        val v = progress.coerceIn(0f, 1.15f)
                        alpha = (v * 1.45f).coerceIn(0f, 1f)
                        val sc = 0.78f + 0.22f * v
                        scaleX = sc
                        scaleY = sc
                        translationY = (1f - v) * 18.dp.toPx()
                        transformOrigin = TransformOrigin(if (kept.mine) 0.85f else 0.15f, 1f)
                    },
                contentAlignment = if (kept.mine) Alignment.BottomEnd else Alignment.BottomStart,
            ) {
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
        }

        // Action bar directly below the lifted bubble (clamped above keyboard / navigation bar)
        val actionsY = (curTop + bubbleHeight + gapPx).coerceAtMost((screenH - bottomInset - padPx - actionsHeight).coerceAtLeast(statusTop + padPx))
        Box(
            Modifier.fillMaxWidth()
                .offset { IntOffset(0, actionsY) }
                .padding(horizontal = 14.dp)
                .onSizeChanged { actionsHeight = it.height }
                .graphicsLayer {
                    val v = progress.coerceIn(0f, 1.15f)
                    alpha = (v * 1.45f).coerceIn(0f, 1f)
                    translationY = (1f - v) * -14.dp.toPx()
                    val sc = 0.88f + 0.12f * v
                    scaleX = sc
                    scaleY = sc
                    transformOrigin = TransformOrigin(0.5f, 0f)
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            Row(
                Modifier.widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .shadow(18.dp, RoundedRectangle(28.dp))
                    .clip(RoundedRectangle(28.dp))
                    .background(surface)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                Arrangement.spacedBy(2.dp),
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
private fun RowScope.ActionTile(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val tint = if (danger) palette.danger else palette.ink
    Column(
        Modifier.weight(1f).clip(RoundedRectangle(18.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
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
