package io.github.ducanhdz208.glassenger.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Emojis
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.core.search
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Lift
import io.github.ducanhdz208.glassenger.ui.parts.LocalUnder
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.SmallButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.pane
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Snapshot of the exact bubble being lifted on long-press, including its already-resolved media address. [room] is what its reactions
 * need below it, and [place] says where the bubble on the page is now: it can move while its menu is open.
 */
@Immutable
data class HeldMessage(
    val message: Message,
    val bounds: Rect,
    val shape: Shape,
    val address: String?,
    val room: () -> Int = { 0 },
    /** One picture of several, which is cut to its cell. */
    val cut: Boolean = false,
    val place: () -> Rect = { bounds },
)

/**
 * Long-press context menu that lifts the exact message bubble in place with compositor-only motion
 * (zero per-frame recomposition): the underlying bubble reads [lift] and stays hidden until the return spring lands.
 */
@Composable
fun MessageMenu(
    target: HeldMessage?,
    mayWrite: Boolean,
    lift: Lift,
    onReact: (Message, String) -> Unit,
    onReply: (Message) -> Unit,
    onCopy: (Message) -> Unit,
    onForward: (Message) -> Unit,
    pinned: (Message) -> Boolean,
    pinnable: (Message) -> Boolean,
    onPin: (Message, Boolean) -> Unit,
    onHand: (Message, Boolean) -> Unit,
    onEdit: (Message) -> Unit,
    onUnsend: (Message) -> Unit,
    onDeleteForMe: (Message) -> Unit,
    onDetails: (Message) -> Unit,
    onSelect: (Message) -> Unit,
    onClose: () -> Unit,
    bubble: @Composable (HeldMessage) -> Unit,
) {
    val kept = remember { mutableStateOf<HeldMessage?>(null) }.apply { if (target != null) value = target }.value
    val visible = target != null
    val rise = lift.rise
    // The message whose "+" was tapped: the menu goes, and all emoji come up from below.
    var asking by remember { mutableStateOf<Message?>(null) }
    val asked = remember { mutableStateOf<Message?>(null) }.apply { if (asking != null) value = asking }.value
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(visible, kept?.message?.key) {
        if (visible) {
            kept?.message?.key?.let(lift::take)
            rise.animateTo(1f, spring(0.82f, 520f, 0.001f))
        } else if (rise.value > 0f) {
            rise.animateTo(0f, spring(1f, 680f, 0.001f))
        }
    }

    val active by remember(visible, kept) { derivedStateOf { kept != null && (visible || lift.up) } }
    if (active && kept != null) MessageMenuBody(
        held = kept,
        mayWrite = mayWrite,
        onMore = { message ->
            keyboard?.hide()
            asking = message
            onClose()
        },
        visible = visible,
        progress = { rise.value },
        onReact = onReact,
        onReply = onReply,
        onCopy = onCopy,
        onForward = onForward,
        pinned = pinned,
        pinnable = pinnable,
        onPin = onPin,
        onHand = onHand,
        onEdit = onEdit,
        onUnsend = onUnsend,
        onDeleteForMe = onDeleteForMe,
        onDetails = onDetails,
        onSelect = onSelect,
        onClose = onClose,
        bubble = bubble,
    )

    val had = asked?.reactions?.firstOrNull { it.mine }?.emoji.orEmpty()
    ReactSheet(asking != null, { asking = null }, had) { emoji -> asked?.let { onReact(it, if (sameEmoji(emoji, had)) "" else emoji) } }
}

@Composable
private fun MessageMenuBody(
    held: HeldMessage,
    mayWrite: Boolean,
    visible: Boolean,
    progress: () -> Float,
    onReact: (Message, String) -> Unit,
    onReply: (Message) -> Unit,
    onCopy: (Message) -> Unit,
    onForward: (Message) -> Unit,
    pinned: (Message) -> Boolean,
    pinnable: (Message) -> Boolean,
    onPin: (Message, Boolean) -> Unit,
    onHand: (Message, Boolean) -> Unit,
    onEdit: (Message) -> Unit,
    onUnsend: (Message) -> Unit,
    onDeleteForMe: (Message) -> Unit,
    onDetails: (Message) -> Unit,
    onSelect: (Message) -> Unit,
    onClose: () -> Unit,
    onMore: (Message) -> Unit,
    bubble: @Composable (HeldMessage) -> Unit,
) {
    val kept = held.message
    val origin = held.bounds
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val app = LocalContext.current.glassenger
    val settings by app.settings.state.collectAsStateWithLifecycle()
    BackHandler(visible, onClose)
    val under = LocalUnder.current
    val canReact = mayWrite && Talk.answerable(kept)
    val canCopy = kept.once == 0 && Talk.copied(kept).isNotBlank()
    val canSelect = kept.once == 0 && kept.words.isNotBlank() && kept.kind != Message.UNSENT && kept.kind !in CARDS
    // What may be looked at once can't be copied, saved or passed on.
    val media = kept.once == 0 && kept.kind in listOf(Message.PHOTO, Message.GIF, Message.VIDEO, Message.VOICE, Message.FILE, Message.STICKER)
    val canForward = kept.once == 0 && kept.state == Message.SENT && (media || kept.kind in listOf(Message.TEXT, Message.LINK, Message.PLACE, Message.CONTACT)) && (media || kept.text.isNotBlank() || kept.link.isNotEmpty())
    val canEdit = mayWrite && kept.mayEdit(remember(kept.key, visible) { System.currentTimeMillis() })
    val canUnsend = mayWrite && kept.mine && Talk.answerable(kept)
    val chosen = kept.reactions.firstOrNull { it.mine }?.emoji.orEmpty()
    val quick = remember(settings.skinTone, settings.quick) { Emojis.reactions(settings.quick, settings.skinTone) }

    val statusTop = WindowInsets.statusBars.getTop(density)
    val bottomInset = maxOf(WindowInsets.ime.getBottom(density), WindowInsets.navigationBars.getBottom(density))

    var reactHeight by remember(kept.key) { mutableIntStateOf(with(density) { 58.dp.roundToPx() }) }
    var actionsHeight by remember(kept.key) { mutableIntStateOf(with(density) { 86.dp.roundToPx() }) }
    var bubbleHeight by remember(kept.key) { mutableIntStateOf(origin.height.roundToInt().coerceAtLeast(with(density) { 40.dp.roundToPx() })) }

    val gapPx = with(density) { 12.dp.roundToPx() }
    val padPx = with(density) { 14.dp.roundToPx() }
    val shadowAmbient = Color.Black.copy(alpha = if (palette.dark) 0.45f else 0.16f)
    val shadowSpot = Color.Black.copy(alpha = if (palette.dark) 0.55f else 0.22f)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenH = with(density) { maxHeight.roundToPx() }
        val reactSpace = if (canReact) reactHeight + gapPx else 0
        val actionsSpace = actionsHeight + gapPx
        val safeTop = statusTop + padPx + reactSpace
        val safeBottom = (screenH - bottomInset - padPx - actionsSpace).coerceAtLeast(safeTop)
        val rawTop = origin.top
        val targetTop = when {
            bubbleHeight > (safeBottom - safeTop) -> (safeTop + (safeBottom - safeTop - bubbleHeight) / 2).coerceAtLeast(statusTop + padPx).toFloat()
            else -> rawTop.coerceIn(safeTop.toFloat(), (safeBottom - bubbleHeight).coerceAtLeast(safeTop).toFloat())
        }
        // Up it goes from where it was, and back to where its place is by then.
        val from = { if (visible) rawTop else held.place().top }
        val shift = { from() + (targetTop - from()) * progress() }
        val pivotX = if (kept.mine) 1f else 0f

        // Dimmed backdrop scrim (compositor-only alpha).
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = if (palette.dark) 0.66f else 0.42f))
                .clickable(null, null, onClickLabel = "Close", onClick = onClose),
        )

        // One would look through a shadow around emoji, or around a bubble with something smaller above it.
        val filled = kept.about.isEmpty() && !remember(kept.text) { kept.text.isNotEmpty() && Talk.isEmojiOnly(kept.text) }

        // The reactions hang below the bubble and cast no shadow.
        val casts = remember(held) {
            object : Shape {
                override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
                    held.shape.createOutline(size.copy(height = (size.height - held.room()).coerceAtLeast(1f)), layoutDirection, density)
            }
        }

        // Exact bubble pinned to its true (origin.left, origin.top) and width, lifted purely via graphicsLayer.
        Box(
            Modifier
                .offset { IntOffset(origin.left.roundToInt(), origin.top.roundToInt()) }
                .then(if (origin.width > 1f) Modifier.width(with(density) { origin.width.toDp() }) else Modifier)
                .onSizeChanged { if (it.height > 0) bubbleHeight = it.height }
                .graphicsLayer {
                    val p = progress()
                    val clamped = p.coerceIn(0f, 1f)
                    translationY = shift() - origin.top.roundToInt()
                    val sc = 1f + 0.025f * p.coerceIn(0f, 1.12f)
                    scaleX = sc
                    scaleY = sc
                    transformOrigin = TransformOrigin(pivotX, 0.5f)
                    shape = casts
                    shadowElevation = if (filled) (10.dp * clamped).toPx() else 0f
                    ambientShadowColor = shadowAmbient
                    spotShadowColor = shadowSpot
                },
            contentAlignment = if (kept.mine) Alignment.TopEnd else Alignment.TopStart,
        ) {
            bubble(held)
        }

        // Reaction bar directly above the lifted bubble (placement & layer driven lazily from progress).
        if (canReact) {
            val pickEmoji: (String) -> Unit = { emoji ->
                onClose()
                onReact(kept, if (sameEmoji(emoji, chosen)) "" else emoji)
            }
            val minTop = statusTop + with(density) { 8.dp.roundToPx() }
            Box(
                Modifier.fillMaxWidth()
                    .offset {
                        val curTop = shift()
                        IntOffset(0, (curTop.roundToInt() - reactHeight - gapPx).coerceAtLeast(minTop))
                    }
                    .padding(horizontal = 14.dp)
                    .onSizeChanged { reactHeight = it.height }
                    .graphicsLayer {
                        val v = progress().coerceIn(0f, 1.12f)
                        alpha = (v * 1.6f).coerceIn(0f, 1f)
                        val sc = 0.84f + 0.16f * v
                        scaleX = sc
                        scaleY = sc
                        translationY = (1f - v) * 14.dp.toPx()
                        transformOrigin = TransformOrigin(if (kept.mine) 0.88f else 0.12f, 1f)
                    },
                contentAlignment = if (kept.mine) Alignment.BottomEnd else Alignment.BottomStart,
            ) {
                Row(
                    Modifier.pane(under, Capsule()).padding(horizontal = 6.dp, vertical = 5.dp),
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
                                Text(colorEmoji(emoji), style = Type.body.copy(fontSize = 26.sp, lineHeight = 32.sp))
                            }
                        }
                    }
                    Box(
                        Modifier.size(44.dp, 48.dp)
                            .clickable(null, null, role = Role.Button) { onMore(kept) }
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

        // Action bar directly below the lifted bubble (clamped above keyboard / navigation bar).
        val maxActionsTop = (screenH - bottomInset - padPx - actionsHeight).coerceAtLeast(statusTop + padPx)
        Box(
            Modifier.fillMaxWidth()
                .offset {
                    val curTop = shift()
                    IntOffset(0, (curTop.roundToInt() + bubbleHeight + gapPx).coerceAtMost(maxActionsTop))
                }
                .padding(horizontal = 14.dp)
                .onSizeChanged { actionsHeight = it.height }
                .graphicsLayer {
                    val v = progress().coerceIn(0f, 1.12f)
                    alpha = (v * 1.6f).coerceIn(0f, 1f)
                    translationY = (1f - v) * -12.dp.toPx()
                    val sc = 0.9f + 0.1f * v
                    scaleX = sc
                    scaleY = sc
                    transformOrigin = TransformOrigin(0.5f, 0f)
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            val s = RoundedRectangle(28.dp)
            // As it was when the menu came: the word must not change while it goes.
            val isPinned = remember(kept.key, visible) { pinned(kept) }
            // What cannot be taken back lies beside the rest, so the first tap only asks.
            var sure by remember(kept.key, visible) { mutableStateOf("") }
            val choices = buildList {
                if (canReact) add(Choice(Icons.Reply, "Reply") { onReply(kept) })
                if (canCopy) add(Choice(Icons.Copy, "Copy") { onCopy(kept) })
                if (canSelect) add(Choice(Icons.Letters, "Select text") { onSelect(kept) })
                if (canForward) add(Choice(Icons.Share, "Forward") { onForward(kept) })
                if (mayWrite && (isPinned || pinnable(kept))) add(Choice(Icons.Pin, if (isPinned) "Unpin" else "Pin") { onPin(kept, !isPinned) })
                if (media && kept.state == Message.SENT) {
                    add(Choice(Icons.Save, "Save") { onHand(kept, false) })
                    add(Choice(Icons.ShareOut, "Share") { onHand(kept, true) })
                }
                if (canEdit) add(Choice(Icons.Pen, "Edit") { onEdit(kept) })
                add(Choice(Icons.Recent, "Info") { onDetails(kept) })
                if (canUnsend) add(Choice(Icons.Unsend, "Unsend", danger = true) { onUnsend(kept) })
                add(Choice(Icons.Trash, "For me", danger = true) { onDeleteForMe(kept) })
            }
            val across = if (choices.size <= 5) choices.size else if (choices.size <= 10) (choices.size + 1) / 2 else (choices.size + 2) / 3
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().pane(under, s).padding(horizontal = 8.dp, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
                for (row in choices.chunked(across)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp), Alignment.Top) {
                    for (one in row) ActionTile(one.icon, if (one.label == sure) "Tap again" else one.label, one.danger) {
                        if (one.danger && sure != one.label) sure = one.label else { onClose(); one.act() }
                    }
                    repeat(across - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private class Choice(val icon: ImageVector, val label: String, val danger: Boolean = false, val act: () -> Unit)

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
        Text(label, style = Type.caption, color = tint, maxLines = 2, align = TextAlign.Center)
    }
}

/** Bottom sheet to forward a message to one or more chats. */
@Composable
fun ForwardSheet(
    fromChat: String,
    message: Message?,
    onClose: () -> Unit,
) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val chats by app.messenger.chats.collectAsStateWithLifecycle()
    val target = remember { mutableStateOf(message) }.apply { if (message != null) value = message }.value
    val sent = remember(target?.id) { mutableStateMapOf<String, String>() } // chatId -> "sending" | "sent" | error

    // Sending updates chat recency. Keep recipients in the order they appeared while this sheet is open.
    val chatsById = remember(chats) { chats.orEmpty().filter { !it.left && !it.blocked }.associateBy { it.id } }
    var order by remember(target?.id) { mutableStateOf(emptyList<String>()) }
    val rowIds = remember(order, chatsById) { order + (chatsById.keys - order.toSet()) }
    SideEffect { order = rowIds }
    val recipients = remember(rowIds, chatsById) { rowIds.mapNotNull(chatsById::get) }

    SheetOver(message != null, onClose, stretches = true) {
        if (target == null) return@SheetOver
        val query = rememberTextFieldState()
        val words = query.text.toString()
        val found = remember(recipients, words) { search(recipients, words) }
        Column(
            Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Text("Forward to", Modifier.padding(horizontal = 20.dp), Type.headline)
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedRectangle(18.dp)).background(palette.fill).padding(horizontal = 14.dp),
            ) { OneLine(query, "Search chats", options = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Search)) { keyboard?.hide() } }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                items(found, { it.id }) { chat ->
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
                        SmallButton(
                            {
                                sent[chat.id] = "sending"
                                app.scope.launch(Dispatchers.Main) {
                                    val err = app.messenger.forward(fromChat, target.id, chat.id)
                                    sent[chat.id] = err ?: "sent"
                                    if (err != null) Toast.makeText(app, err, Toast.LENGTH_SHORT).show()
                                }
                            }, enabled = !done && !busy, lit = !done,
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
