package io.github.ducanhdz208.glassenger.ui

import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.setValue
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.Rights
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.LiveOrb
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberNow
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** What is open above the page about a chat. */
@Immutable
sealed interface InfoSheet {
    /** More people for the group, besides those who are [inside]. */
    data class Add(val inside: Set<String>) : InfoSheet
    data object Rename : InfoSheet

    /** Somebody in the group, and what the person may do with them. */
    data class Of(val member: Member, val rights: Rights) : InfoSheet
    data class Remove(val member: Member) : InfoSheet

    /** Leaves the group, blocks somebody, or lets them write again. */
    data object Part : InfoSheet

    /** What was said here, what was shared, for how long it is silent, and after how long messages disappear. */
    data object Find : InfoSheet
    data object Things : InfoSheet
    data object Mute : InfoSheet
    data object Timer : InfoSheet

    /** The link by which others can join. */
    data object Invite : InfoSheet
}

private val InfoSheet.tall: Boolean get() = this is InfoSheet.Add || this is InfoSheet.Find || this is InfoSheet.Things || this is InfoSheet.Invite

/**
 * The sheets of [InfoPage]. They have a place of their own, because the button back lies above that page. [onGone] leaves the
 * page when the group was left, and [onOpen] goes to the chat with somebody, whom no list may know yet.
 */
@Composable
fun InfoSheets(chat: Chat, shown: Boolean, sheet: InfoSheet?, onShow: (InfoSheet?) -> Unit, onGone: () -> Unit, onName: (Member) -> Unit, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.glassenger
    val scope = rememberCoroutineScope()
    val here by rememberUpdatedState(shown)
    val close = { onShow(null) }
    // Each stays what it was while it goes down.
    val adding = remember { mutableStateOf(InfoSheet.Add(emptySet())) }.apply { if (sheet is InfoSheet.Add) value = sheet }.value
    val small = remember { mutableStateOf<InfoSheet?>(null) }.apply { if (sheet != null && !sheet.tall) value = sheet }.value
    AddPeopleSheet(chat, adding.inside, shown && sheet is InfoSheet.Add, close)
    FindSheet(chat, shown && sheet is InfoSheet.Find, close) { close(); onGone() }
    SharedSheet(chat, shown && sheet is InfoSheet.Things, close) { close(); onGone() }
    InviteSheet(chat, shown && sheet is InfoSheet.Invite, close)
    SheetOver(shown && sheet != null && !sheet.tall, close) { Fitting {
        AnimatedContent(
            small, Modifier.fillMaxWidth(),
            transitionSpec = { (fadeIn(tween(190, 50)) + slideInHorizontally(spring(0.86f, 420f)) { it / 7 }) togetherWith fadeOut(tween(110)) using SizeTransform(clip = false) { _, _ -> spring(0.88f, 460f) } }, label = "sheet",
        ) { one ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 18.dp, bottom = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                when (one) {
                    is InfoSheet.Of -> Person(one.member, one.rights, {
                        close()
                        onOpen(Chat(one.member.id, one.member.name.ifEmpty { one.member.nick }, one.member.picture))
                        meet(app, one.member.id)
                    }, { close(); onName(one.member) }, {
                        close()
                        val who = one.member.called
                        app.tell(if (one.member.admin) "$who is no admin any more" else "$who is an admin now") { it.makeAdmin(chat.id, one.member.id, !one.member.admin) }
                    }) { onShow(InfoSheet.Remove(one.member)) }
                    is InfoSheet.Remove -> Sure("Remove ${one.member.called}?", "They won't see what is written from now on. Somebody in the group can add them again.", "Remove", close) {
                        close()
                        app.tell("${one.member.called} was removed") { it.removePerson(chat.id, one.member.id) }
                    }
                    InfoSheet.Rename -> Rename(chat, shown && sheet == InfoSheet.Rename) { name ->
                        close()
                        if (name.isNotEmpty() && name != chat.name) app.tell(null) { it.rename(chat.id, name) }
                    }
                    InfoSheet.Part -> Sure(
                        parting(chat),
                        if (chat.group) "You will stop receiving messages from this group." else if (chat.blocked) "Allow ${chat.title} to message and call you again." else "They won't be able to message or call you on Messenger.",
                        if (chat.group) "Leave" else if (chat.blocked) "Unblock" else "Block", close,
                    ) {
                        close()
                        app.tell(null, { if (chat.group && scope.isActive && here) onGone() }) { if (chat.group) it.leaveGroup(chat.id) else it.block(chat.id, !chat.blocked) }
                    }
                    InfoSheet.Mute -> Choose("Mute ${chat.title}?", "", MUTES, null) { minutes ->
                        close()
                        app.tell(null) { if (minutes < 0) it.mute(chat.id, true) else it.muteFor(chat.id, minutes) }
                    }.also { Quiet(chat) }
                    InfoSheet.Timer -> Choose(
                        "Disappearing messages",
                        if (chat.group) "New messages go from every phone after this time. Everybody in the group is told about it." else "New messages go from both phones after this time. ${chat.short} is told about it.",
                        TIMERS, chat.timer,
                    ) { seconds ->
                        close()
                        if (seconds != chat.timer) app.tell(null) { it.setTimer(chat.id, seconds) }
                    }
                    else -> Unit
                }
            }
        }
    } }
}

/** What the way out of a chat is called. */
internal fun parting(chat: Chat): String = if (chat.group) "Leave group" else if (chat.blocked) "Unblock ${chat.short}" else "Block ${chat.short}"

/** What somebody goes by in the group, as short as in a chat. */
private val Member.called: String get() = nick.ifEmpty { Talk.first(name) }.ifEmpty { "Somebody" }

/** Works on while the person goes on, and tells what went wrong, or [done]. */
private fun GlassengerApp.tell(done: String?, then: () -> Unit = {}, work: suspend (Messenger) -> String?) {
    val messenger = this.messenger // of this account, even if another one is shown by then
    scope.launch(Dispatchers.Main) {
        val problem = work(messenger)
        (problem ?: done)?.let { Toast.makeText(this@tell, it, Toast.LENGTH_SHORT).show() }
        if (problem == null) then()
    }
}

/** Somebody in a group, and what can be done with them. */
@Composable
private fun Person(member: Member, rights: Rights, onMessage: () -> Unit, onName: () -> Unit, onAdmin: () -> Unit, onRemove: () -> Unit) {
    val palette = LocalPalette.current
    val name = member.nick.ifEmpty { member.name }.ifEmpty { "Somebody" }
    LiveOrb(remember(member) { Chat(member.id, name, member.picture) }, 76.dp, rememberNow())
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(if (member.me) "$name (you)" else name, style = Type.headline, align = TextAlign.Center, maxLines = 2)
        val below = listOf(member.name.takeIf { member.nick.isNotEmpty() && it != member.nick }.orEmpty(), if (member.admin) "Admin of this group" else "").filter { it.isNotEmpty() }.joinToString(" · ")
        if (below.isNotEmpty()) Text(below, style = Type.footnote, color = palette.secondary, align = TextAlign.Center)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
        val one = Modifier.weight(1f, fill = false).width(88.dp)
        if (!member.me) Tile(Icons.Bubble, "Message", one, tap = onMessage)
        Tile(Icons.Pen, "Nickname", one, tap = onName)
        if (rights.admins) Tile(Icons.Shield, if (member.admin) "Remove as admin" else "Make admin", one, member.admin, lines = 2, tap = onAdmin)
        if (rights.mayRemove(member)) Tile(Icons.RemovePerson, "Remove", one, danger = true, tap = onRemove)
    }
}

/** Asks once more before something that can't simply be taken back. */
@Composable
private fun Sure(title: String, text: String, deed: String, onCancel: () -> Unit, onSure: () -> Unit) {
    val palette = LocalPalette.current
    val card = rememberCardBackdrop(palette.sheet)
    Text(title, style = Type.headline, align = TextAlign.Center)
    Text(text, style = Type.subhead, color = palette.secondary, align = TextAlign.Center)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        LiquidButton(onCancel, card, Modifier.weight(1f), height = 48.dp, floats = false, surfaceColor = palette.fill) { Text("Cancel", style = Type.subheadStrong) }
        LiquidButton(onSure, card, Modifier.weight(1f), height = 48.dp, floats = false, surfaceColor = palette.danger) { Text(deed, style = Type.subheadStrong, color = if (palette.dark) Color.Black else Color.White) }
    }
}

@Composable
private fun Rename(chat: Chat, shown: Boolean, onSave: (String) -> Unit) {
    val palette = LocalPalette.current
    val card = rememberCardBackdrop(palette.sheet)
    // All of it is chosen, so that a new name simply takes its place.
    val words = remember { TextFieldState(chat.name, TextRange(0, chat.name.length)) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(shown) { if (shown) { delay(260); runCatching { focus.requestFocus() } } else keyboard?.hide() }
    val save = { onSave(words.text.toString().trim()) }
    Orb(chat, 72.dp)
    Text("Name of the group", style = Type.headline, align = TextAlign.Center)
    Box(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(palette.fill).padding(horizontal = 16.dp)) { OneLine(words, "Name", Modifier.focusRequester(focus), GROUP_NAME, onDone = save) }
    Text("Everybody in this group sees it, in Messenger too.", style = Type.footnote, color = palette.secondary, align = TextAlign.Center)
    Row(Modifier.fillMaxWidth(), Arrangement.End) { LiquidButton(save, card, height = 48.dp, floats = false, lit = true) { Text("Save", style = Type.subheadStrong, color = palette.onAccent) } }
}

/** What else of a chat keeps quiet: its calls, being named there while it is muted, and how it sounds. */
@Composable
private fun Quiet(chat: Chat) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    fun ask(refused: () -> Unit, deed: suspend Messenger.() -> String?) {
        val messenger = app.messenger
        app.scope.launch(Dispatchers.Main) {
            messenger.deed()?.let {
                Toast.makeText(app, it, Toast.LENGTH_SHORT).show()
                refused()
            }
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedRectangle(24.dp)).background(palette.fill)) {
        // Stays where the finger put it while Messenger is asked.
        var silent by remember(chat.id, chat.callsMuted) { mutableStateOf(chat.callsMuted) }
        SwitchRow("Mute only calls", { silent }, ground = palette.sheet) { on ->
            silent = on
            ask({ silent = !on }) { muteCalls(chat.id, on) }
        }
        if (chat.group) {
            Rule()
            var told by remember(chat.id, chat.namesMuted) { mutableStateOf(!chat.namesMuted) }
            SwitchRow("Mentions while muted", { told }, ground = palette.sheet) { on ->
                told = on
                ask({ told = !on }) { muteNames(chat.id, !on) }
            }
        }
        Rule()
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { app.bell.openTonesOf(chat) }.heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Text("Sound and vibration", Modifier.weight(1f))
            Icon(Icons.Forward, null, size = 14.dp, color = palette.secondary)
        }
    }
}

/** Says beside somebody's name that they manage the group. */
@Composable
internal fun AdminMark(modifier: Modifier = Modifier) = Text("Admin", modifier.clip(Capsule()).background(LocalPalette.current.fill).padding(horizontal = 9.dp, vertical = 3.dp), Type.footnote, LocalPalette.current.secondary, maxLines = 1)

/** Gives a group a picture of the phone, and tells how that went. */
internal fun changePicture(context: Context, chat: String, uri: Uri) {
    val app = context.glassenger
    val messenger = app.messenger
    CoroutineScope(app.scope.coroutineContext + Dispatchers.Main).launch {
        val file = withContext(Dispatchers.IO) { runCatching { smaller(app, uri) }.onFailure { app.note("A picture could not be opened: ${it.javaClass.simpleName}") }.getOrNull() }
        val problem = if (file == null) "The picture could not be opened" else messenger.groupPicture(chat, file.path)
        withContext(Dispatchers.IO) { file?.delete() }
        Toast.makeText(app, problem ?: "The picture was changed", Toast.LENGTH_SHORT).show()
    }
}

/** It is only ever shown small. As a new file, where and with what it was taken stays on the phone. */
private fun smaller(context: Context, uri: Uri): File {
    val opened = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = max(info.size.width, info.size.height)
        if (longest > LONGEST) decoder.setTargetSize(max(1, info.size.width * LONGEST / longest), max(1, info.size.height * LONGEST / longest))
    }
    // A JPEG can't be seen through, and what was clear would turn black.
    val solid = if (!opened.hasAlpha()) opened else Bitmap.createBitmap(opened.width, opened.height, Bitmap.Config.ARGB_8888).also { Canvas(it).run { drawColor(android.graphics.Color.WHITE); drawBitmap(opened, 0f, 0f, null) } }
    return File(context.cacheDir, "group-${System.nanoTime()}.jpg").also { file -> file.outputStream().use { solid.compress(Bitmap.CompressFormat.JPEG, 92, it) } }
}

private const val LONGEST = 1440
