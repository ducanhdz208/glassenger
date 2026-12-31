package io.github.ducanhdz208.glassenger.ui

import android.content.ClipData
import android.widget.Toast
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Invite
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.SmallButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The way into a group by its link: whether there is one, who may come in by it, and who waits to be let in. */
@Composable
internal fun InviteSheet(chat: Chat, shown: Boolean, onClose: () -> Unit) = SheetOver(shown, onClose, stretches = true) {
    val context = LocalContext.current
    val app = context.glassenger
    val messenger = app.messenger
    val palette = LocalPalette.current
    val owner = LocalLifecycleOwner.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var invite by remember { mutableStateOf<Invite?>(null) }
    var askers by remember { mutableStateOf(emptyList<Member>()) }
    var working by remember { mutableIntStateOf(0) } // how many changes are on their way
    LaunchedEffect(shown) {
        if (!shown) return@LaunchedEffect
        owner.lifecycle.withResumed {}
        val now = messenger.invite(chat.id)
        invite = now
        if (now.problem.isEmpty() && now.mayChange) askers = messenger.askers(chat.id)
    }

    // What is changed is asked for again, so that what Messenger holds is what is shown.
    fun change(refused: () -> Unit = {}, work: suspend Messenger.() -> String?) {
        working++
        app.scope.launch(Dispatchers.Main) {
            messenger.work()?.let {
                Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
                refused()
            }
            val now = messenger.invite(chat.id)
            invite = now
            if (now.problem.isEmpty() && now.mayChange) askers = messenger.askers(chat.id)
            working--
        }
    }

    Column(Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp)) {
        Text("Invite with a link", Modifier.padding(horizontal = 20.dp).semantics { heading() }, Type.headline)
        val now = invite
        if (now == null || now.problem.isNotEmpty()) {
            Text(now?.problem ?: "Asking Messenger…", Modifier.fillMaxWidth().padding(32.dp), Type.subhead, palette.secondary, TextAlign.Center)
            return@Column
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp)) {
            item("link") {
                Column(Modifier.animateItem().padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedRectangle(24.dp)).background(palette.fill)) {
                    if (now.mayChange) {
                        // Stays where the finger put it while Messenger is asked.
                        var on by remember(now) { mutableStateOf(now.on) }
                        SwitchRow("Anyone with the link can join", { on }, ground = palette.sheet) { to ->
                            on = to
                            change({ on = !to }) { setInvite(chat.id, to) }
                        }
                    }
                    if (now.on && now.link.isNotEmpty()) {
                        Text(now.link, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), Type.subhead, palette.secondary, maxLines = 3)
                        var copied by remember { mutableStateOf(false) }
                        LaunchedEffect(copied) { if (copied) { delay(2_500); copied = false } }
                        var sure by remember(now.link) { mutableStateOf(false) }
                        FlowRow(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                            SmallButton({ shareLink(context, now.link) }, lit = true, height = 44.dp) { Text("Share", style = Type.footnoteStrong, color = palette.onAccent) }
                            SmallButton({ scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Invite", now.link))); copied = true } }, height = 44.dp) {
                                Text(if (copied) "Copied" else "Copy", style = Type.footnoteStrong)
                            }
                            // The old link stops working, which can't be undone.
                            if (now.mayChange) SmallButton({ if (sure) { sure = false; change { setInvite(chat.id, true, anew = true) } } else sure = true }, enabled = working == 0, height = 44.dp) {
                                Text(if (sure) "The old one stops. Tap again" else "New link", style = Type.footnoteStrong, color = if (sure) palette.danger else palette.ink)
                            }
                        }
                    } else if (!now.mayChange) {
                        Text("The link is off. An admin can turn it on in Messenger itself.", Modifier.padding(18.dp), Type.subhead, palette.secondary)
                    }
                }
            }
            if (now.mayChange) item("asks") {
                Column(Modifier.animateItem().padding(horizontal = 16.dp).padding(top = 12.dp).fillMaxWidth().clip(RoundedRectangle(24.dp)).background(palette.fill)) {
                    var asks by remember(now) { mutableStateOf(now.asks) }
                    SwitchRow("Admins approve who joins", { asks }, "Whoever uses the link waits until an admin lets them in.", ground = palette.sheet) { to ->
                        asks = to
                        change({ asks = !to }) { setAsks(chat.id, to) }
                    }
                }
            }
            if (now.mayChange && askers.isNotEmpty()) {
                item("waiting") { Text("Waiting to join", Modifier.animateItem().padding(horizontal = 20.dp, vertical = 12.dp).semantics { heading() }, Type.title3) }
                items(askers, { it.id }) { one ->
                    val name = one.name.ifEmpty { "Somebody" }
                    fun answer(letIn: Boolean) = change {
                        answerAsker(chat.id, one.id, letIn).also { problem -> if (problem == null) askers = askers.filter { it.id != one.id } }
                    }
                    Column(Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 420f), fadeOutSpec = tween(120))) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                            Orb(remember(one) { Chat(one.id, name, one.picture) }, 44.dp)
                            Text(name, Modifier.weight(1f), maxLines = 2)
                        }
                        FlowRow(Modifier.padding(start = 78.dp, end = 16.dp, bottom = 6.dp), Arrangement.spacedBy(8.dp)) {
                            SmallButton({ answer(true) }, enabled = working == 0, lit = true, height = 44.dp) { Text("Let in", style = Type.footnoteStrong, color = palette.onAccent) }
                            SmallButton({ answer(false) }, enabled = working == 0, height = 44.dp) { Text("Decline", style = Type.footnoteStrong) }
                        }
                    }
                }
            }
        }
    }
}
