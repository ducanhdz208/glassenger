package io.github.ducanhdz208.orbit.ui

import io.github.ducanhdz208.orbit.call.CallActivity
import kotlinx.coroutines.delay
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import io.github.ducanhdz208.orbit.ui.theme.ownBubbleBrush
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.ChatInfo
import io.github.ducanhdz208.orbit.core.ChatLook
import io.github.ducanhdz208.orbit.core.Member
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Scene
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.Card
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.LiveOrb
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.rememberNow
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.theme.Dress
import io.github.ducanhdz208.orbit.ui.theme.DressedTheme
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Tint
import io.github.ducanhdz208.orbit.ui.theme.Type
import io.github.ducanhdz208.orbit.ui.theme.dressOf
import kotlinx.coroutines.launch

/** Everything about one chat: who is in it, how it looks, and what pictures were sent. */
@Composable
fun InfoPage(chat: Chat, shown: Boolean, onClose: () -> Unit, onName: (Member) -> Unit) {
    val context = LocalContext.current
    val app = context.orbit
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val look = lookOf(chat.id)
    val theme = themeOf(chat)
    val key = remember(chat.id) { app.looks.key(app.accounts.seat.value.key, chat.id) }
    val info by remember(chat.id) { app.messenger.info(chat.id) }.collectAsState(ChatInfo())
    val showGallery = LocalGallery.current
    val gallery = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) app.scope.launch { app.looks.usePhoto(key, uri) } }

    // Neither back nor a tap may be held up by a page that is already on its way out.
    BackHandler(shown, onClose)
    Box(Modifier.fillMaxSize().background(palette.ground).then(if (shown) Modifier.pointerInput(Unit) {} else Modifier), Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(top = topRoom() + 28.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp),
        ) {
            item("who") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    val now = rememberNow()
                    LiveOrb(chat, LARGE_ORB, now, around = Modifier.heroPlace(large = true))
                    Text(chat.title, Modifier.padding(top = 12.dp).semantics { heading() }, Type.title, align = TextAlign.Center, maxLines = 2)
                    val below = when {
                        chat.group -> if (info.members.isEmpty()) "Group" else "${info.members.size} people"
                        info.name.isNotEmpty() && info.name != chat.title -> info.name
                        else -> ""
                    }
                    Talk.active(chat.seen, now)?.let { Text(it, style = Type.subhead, color = palette.secondary) }
                    if (below.isNotEmpty()) Text(below, style = Type.subhead, color = palette.secondary, align = TextAlign.Center)
                    if (chat.encrypted) Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                        Icon(Icons.Lock, null, size = 11.dp, color = palette.secondary)
                        Text("End-to-end encrypted", style = Type.footnote, color = palette.secondary)
                    }
                    Row(Modifier.padding(top = 16.dp), Arrangement.spacedBy(10.dp)) {
                        val own = CallActivity.canCall(context, chat)
                        Deed(Icons.Call, "Call") { if (own) CallActivity.call(context, chat, video = false) else openInMessenger(context, chat) }
                        if (own) Deed(Icons.Video, "Video") { CallActivity.call(context, chat, video = true) }
                        Deed(Icons.Muted, if (chat.muted) "Unmute" else "Mute", chat.muted) {
                            scope.launch { app.messenger.mute(chat.id, !chat.muted)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
                        }
                        Deed(Icons.Pin, if (chat.pinned) "Unpin" else "Pin", chat.pinned) { scope.launch { app.messenger.pin(chat.id, !chat.pinned) } }
                    }
                }
            }
            if (!chat.group) item("nickname") {
                Card(Modifier.padding(horizontal = 16.dp).padding(top = 22.dp)) {
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onName(Member(chat.id, info.name, chat.title.takeIf { it != info.name && info.name.isNotEmpty() }.orEmpty(), chat.picture)) }
                            .heightIn(min = 54.dp).padding(horizontal = 18.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Text("Nickname", Modifier.weight(1f))
                        Text(if (info.name.isNotEmpty() && info.name != chat.title) chat.title else "Set", color = palette.control, maxLines = 1)
                    }
                }
            }
            item("theme") {
                Head("Theme")
                ThemePicker(chat)
                Text("Everybody in this chat sees its theme, in Messenger too.", Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), Type.footnote, palette.secondary)
                OwnLook(look) { app.looks.change(key) { it.copy(tint = null, scene = Scene.THEME) } }
            }
            item("colour") {
                Head("Your own color")
                Card(Modifier.padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 10.dp, vertical = 10.dp)) {
                        // The way back to the color that the chat has in Messenger comes first.
                        Swatch(remember(theme, chat.themeColor, palette) { dressOf(theme, chat.themeColor, null, Scene.THEME, palette).own }, "The color of the theme", look.tint == null) { app.looks.change(key) { it.copy(tint = null) } }
                        for (tint in Tint.entries) Swatch(listOf(tint.from, tint.to), tint.name.lowercase(), tint == look.tint) { app.looks.change(key) { it.copy(tint = tint) } }
                    }
                }
            }
            item("ground") {
                Head("Your own background")
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp),
                ) {
                    val pick = { gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                    for (scene in Scene.entries) {
                        val dress = remember(theme, chat.themeColor, look.tint, palette) { dressOf(theme, chat.themeColor, look.tint, scene, palette) }
                        Preview(look.copy(scene = scene), dress, scene.title, scene == look.scene) {
                            // The own picture is chosen anew when it is already there.
                            if (scene == Scene.PHOTO && (look.photo.isEmpty() || look.scene == Scene.PHOTO)) pick() else app.looks.change(key) { it.copy(scene = scene) }
                        }
                    }
                }
                Text("Your own color and background are only for you, on this phone.", Modifier.padding(horizontal = 20.dp).padding(top = 8.dp), Type.footnote, palette.secondary)
            }
            item("emoji") {
                Head("Quick emoji")
                Card(Modifier.padding(horizontal = 16.dp)) {
                    EmojiGrid(look.emoji.ifEmpty { chat.emoji.ifEmpty { LIKE } }, Modifier.padding(8.dp)) { emoji -> app.looks.change(key) { it.copy(emoji = emoji) } }
                }
            }
            if (chat.group && info.members.isNotEmpty()) {
                item("members") { Head("People") }
                items(info.members, { "member ${it.id}" }) { member -> Person(member) { onName(member) } }
            }
            if (info.photos.isNotEmpty()) {
                item("photos") { Head("Photos") }
                items(info.photos.chunked(3), { row -> "photos ${row.first().id}" }) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 3.dp), Arrangement.spacedBy(3.dp)) {
                        for (photo in row) Thumb(chat, photo, Modifier.weight(1f)) { address, rect -> showGallery(galleryOf(chat.id, info.photos, photo, address, rect, originCornerDp = 8f)) }
                        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
            if (!chat.group || !chat.left) {
                item("manage") {
                    var confirming by remember { mutableStateOf(false) }
                    val dangerLabel = if (chat.group) "Leave group" else if (chat.blocked) "Unblock ${chat.short}" else "Block ${chat.short}"
                    val dangerIcon = if (chat.group) Icons.Leave else Icons.Block
                    Card(Modifier.padding(horizontal = 16.dp).padding(top = 24.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) { confirming = true }.heightIn(min = 54.dp).padding(horizontal = 18.dp),
                            Arrangement.spacedBy(12.dp),
                            Alignment.CenterVertically,
                        ) {
                            Icon(dangerIcon, null, size = 20.dp, color = palette.danger)
                            Text(dangerLabel, color = palette.danger)
                        }
                    }
                    SheetOver(confirming, { confirming = false }) {
                        val card = rememberCanvasBackdrop { drawRect(palette.sheet) }
                        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                            Text(dangerLabel, style = Type.headline)
                            Text(
                                if (chat.group) "You will stop receiving messages from this group."
                                else if (chat.blocked) "Allow ${chat.title} to message and call you again."
                                else "They won't be able to message or call you on Messenger.",
                                style = Type.subhead, color = palette.secondary, align = TextAlign.Center,
                            )
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                                LiquidButton({ confirming = false }, card, Modifier.weight(1f), height = 48.dp, floats = false, surfaceColor = palette.fill) {
                                    Text("Cancel", style = Type.subheadStrong)
                                }
                                LiquidButton(
                                    {
                                        confirming = false
                                        scope.launch {
                                            val err = if (chat.group) app.messenger.leaveGroup(chat.id) else app.messenger.block(chat.id, !chat.blocked)
                                            if (err != null) Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                            else if (chat.group) onClose()
                                        }
                                    },
                                    card, Modifier.weight(1f), height = 48.dp, floats = false, surfaceColor = palette.danger,
                                ) { Text(if (chat.group) "Leave" else if (chat.blocked) "Unblock" else "Block", style = Type.subheadStrong, color = Color.White) }
                            }
                        }
                    }
                }
            }
        }
        // What scrolls up fades away before it reaches the clock.
        Box(Modifier.fillMaxWidth().height(topRoom() + 40.dp).background(Brush.verticalGradient(0.55f to palette.ground, 1f to palette.ground.copy(alpha = 0f))))
        // The button back belongs to the page behind and stays where it is, see Root.
    }
}

@Composable
private fun Head(title: String) = Text(title, Modifier.padding(start = 20.dp, top = 28.dp, bottom = 10.dp).semantics { heading() }, Type.title3)

@Composable
private fun Deed(icon: ImageVector, name: String, on: Boolean = false, tap: () -> Unit) {
    val palette = LocalPalette.current
    Column(
        Modifier.width(80.dp).clip(RoundedRectangle(20.dp)).background(if (on) palette.ink else palette.card).clickable(role = Role.Button, onClick = tap).padding(vertical = 12.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, color = if (on) palette.ground else palette.ink)
        Text(name, style = Type.footnoteStrong, color = if (on) palette.ground else palette.ink, maxLines = 1)
    }
}

@Composable
private fun Swatch(colors: List<Color>, name: String, on: Boolean, tap: () -> Unit) = Box(
    Modifier.size(48.dp).selectable(on, role = Role.RadioButton, onClick = tap).semantics { contentDescription = name }.padding(4.dp)
        .border(2.dp, if (on) LocalPalette.current.ink else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape)
        .background(Brush.linearGradient(if (colors.size == 1) colors + colors else colors)),
)

/** A ground as a small chat of its own. */
@Composable
private fun Preview(look: ChatLook, dress: Dress, name: String, on: Boolean, tap: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedRectangle(20.dp)
    Column(Modifier.selectable(on, null, null, role = Role.RadioButton, onClick = tap), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp, 118.dp).clip(shape).border(if (on) 2.5.dp else 1.dp, if (on) palette.ink else palette.rule, shape)) {
            if (look.scene == Scene.PHOTO && look.photo.isEmpty()) {
                Box(Modifier.fillMaxSize().background(palette.card), Alignment.Center) { Icon(Icons.Plus, null) }
            } else DressedTheme(dress) {
                ChatGround(look)
                Column(Modifier.fillMaxSize().padding(10.dp), Arrangement.spacedBy(6.dp, Alignment.Bottom)) {
                    Box(Modifier.size(38.dp, 13.dp).clip(Capsule()).background(LocalPalette.current.bubble))
                    Box(Modifier.size(28.dp, 13.dp).clip(Capsule()).background(LocalPalette.current.bubble))
                    Box(Modifier.align(Alignment.End).size(42.dp, 13.dp).clip(Capsule()).background(ownBubbleBrush))
                }
            }
        }
        Text(name, style = if (on) Type.footnoteStrong else Type.footnote, color = if (on) palette.ink else palette.secondary)
    }
}

@Composable
private fun Person(member: Member, onName: () -> Unit) {
    val name = member.nick.ifEmpty { member.name }.ifEmpty { "Somebody" }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Change the nickname", onClick = onName).heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 6.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Orb(remember(member) { Chat(member.id, name, member.picture) }, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(if (member.me) "$name (you)" else name, maxLines = 1)
            if (member.nick.isNotEmpty() && member.name.isNotEmpty() && member.nick != member.name) {
                Text(member.name, style = Type.footnote, color = LocalPalette.current.secondary, maxLines = 1)
            }
        }
        Icon(Icons.Pen, null, size = 17.dp, color = LocalPalette.current.control)
    }
}

@Composable
private fun Thumb(chat: Chat, photo: Message, modifier: Modifier, onOpen: (String, Rect) -> Unit) {
    val address = rememberAddress(chat, photo)
    val shown = address.value
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val hidden = LocalOpenPhotoKey.current == photo.key
    Box(
        modifier.aspectRatio(1f).clip(RoundedRectangle(8.dp)).background(LocalPalette.current.fill)
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            .graphicsLayer { alpha = if (hidden) 0f else 1f }
            .clickable(role = Role.Image) { if (!shown.isNullOrEmpty()) onOpen(shown, bounds) else if (shown != null) address.again() },
    ) {
        if (!shown.isNullOrEmpty()) AsyncImage(rememberPicture(shown), "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Asks how somebody is to be called in this chat. */
@Composable
fun Naming(chat: Chat, member: Member?, onClose: () -> Unit) {
    val app = LocalContext.current.orbit
    val palette = LocalPalette.current
    val card = rememberCanvasBackdrop { drawRect(palette.sheet) }
    // Stays who it was while the sheet goes down.
    val who = remember { mutableStateOf(member) }.apply { if (member != null) value = member }.value
    SheetOver(member != null, onClose) {
        if (who == null) return@SheetOver
        val words = remember(who) { TextFieldState(who.nick) }
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(member) { if (member != null) { delay(260); runCatching { focus.requestFocus() } } else keyboard?.hide() }
        fun save(name: String) {
            onClose()
            if (name != who.nick) app.setNickname(chat.id, who.id, name)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 18.dp, bottom = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            Orb(remember(who) { Chat(who.id, who.name.ifEmpty { who.nick }, who.picture) }, 72.dp)
            Text(if (who.me) "Your nickname" else "Nickname for ${who.name.ifEmpty { "them" }}", style = Type.headline, align = TextAlign.Center)
            Box(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(palette.fill).padding(horizontal = 16.dp, vertical = 14.dp)) {
                if (words.text.isEmpty()) Text(who.name.ifEmpty { "Nickname" }, color = palette.secondary, maxLines = 1)
                BasicTextField(
                    words, Modifier.fillMaxWidth().focusRequester(focus), inputTransformation = InputTransformation.maxLength(50), textStyle = Type.body.copy(color = palette.ink),
                    cursorBrush = SolidColor(palette.control), lineLimits = TextFieldLineLimits.SingleLine, keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    onKeyboardAction = { save(words.text.toString().trim()) },
                )
            }
            Text("Everybody in this chat sees it, in Messenger too.", style = Type.footnote, color = palette.secondary, align = TextAlign.Center)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (who.nick.isNotEmpty()) Text(
                    "Remove", Modifier.clip(RoundedRectangle(20.dp)).clickable(role = Role.Button) { save("") }.padding(horizontal = 16.dp, vertical = 13.dp), Type.subheadStrong, palette.danger,
                ) else Box(Modifier)
                LiquidButton({ save(words.text.toString().trim()) }, card, height = 48.dp, floats = false, lit = true) { Text("Save", style = Type.subheadStrong, color = palette.onAccent) }
            }
        }
    }
}
