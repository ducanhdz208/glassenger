package io.github.ducanhdz208.glassenger.ui

import androidx.compose.ui.graphics.TransformOrigin
import io.github.ducanhdz208.glassenger.ui.parts.Pop
import io.github.ducanhdz208.glassenger.ui.parts.LocalRepaint
import io.github.ducanhdz208.glassenger.ui.parts.Corner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Me
import io.github.ducanhdz208.glassenger.core.Signs
import io.github.ducanhdz208.glassenger.login.LoginActivity
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.parts.LocalPage
import io.github.ducanhdz208.glassenger.ui.parts.pane

/** An account looks like a person in the chat list. */
fun Me.asChat() = Chat(id, name.ifBlank { "Your account" }, picture)

/** One's own picture. A tap shows the accounts, a second one goes to another. */
@Composable
fun AccountButton(modifier: Modifier = Modifier) {
    val accounts = LocalContext.current.glassenger.accounts
    val book by accounts.book.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { open = true }.semantics { contentDescription = "Accounts" },
            Alignment.Center,
        ) { Orb(book.current.me.asChat(), 38.dp) }
        // With notifications all accounts are connected, so their news are known. Without them only the menu looks into the others.
        val settings by LocalContext.current.glassenger.settings.state.collectAsStateWithLifecycle()
        val elsewhere = settings.notify && book.list.filter { it.key != book.current.key && it.me.id.isNotEmpty() }.map { key(it.key) { unreadOf(it.key) } }.any { it > 0 }
        AnimatedVisibility(elsewhere, Modifier.align(Alignment.TopEnd).padding(5.dp), enter = scaleIn(spring(0.6f, 700f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            val palette = LocalPalette.current
            Box(Modifier.size(12.dp).clip(CircleShape).background(palette.ground).padding(2.dp).clip(CircleShape).background(palette.markBrush).semantics { contentDescription = "New messages in another account" })
        }
        val place = with(LocalDensity.current) { remember { Corner(right = true, below = true, gap = -(6.dp.roundToPx())) } }
        Pop(open, { open = false }, place, TransformOrigin(0.92f, 0f)) {
                Column(
                    Modifier.pane(LocalPage.current, RoundedRectangle(24.dp)).width(270.dp).padding(vertical = 6.dp),
                ) { AccountRows { open = false } }
        }
    }
}

/** How many chats of another account have something new, as far as the phone knows. */
@Composable
private fun unreadOf(key: String): Int {
    val accounts = LocalContext.current.glassenger.accounts
    val messenger = remember(key) { accounts.messenger(key) }
    val chats by messenger.chats.collectAsStateWithLifecycle()
    return Signs.unread(chats.orEmpty())
}

/** All accounts, and room for one more. */
@Composable
fun AccountRows(onChosen: () -> Unit = {}) {
    val context = LocalContext.current
    val accounts = context.glassenger.accounts
    val palette = LocalPalette.current
    val repaint = LocalRepaint.current
    val book by accounts.book.collectAsStateWithLifecycle()
    for (account in book.list) {
        val here = account.key == book.current.key
        Row(
            Modifier.fillMaxWidth().selectable(here, role = Role.RadioButton) { onChosen(); if (!here) repaint(waits = 160) { accounts.show(account.key) } }.heightIn(min = 60.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Orb(account.me.asChat(), 40.dp)
            Text(account.me.asChat().title, Modifier.weight(1f), if (here) Type.headline else Type.body, maxLines = 1)
            if (here) Icon(Icons.Check, null, size = 20.dp, color = palette.control)
            else if (account.me.id.isNotEmpty()) {
                val waiting = unreadOf(account.key)
                if (waiting > 0) Box(Modifier.semantics { contentDescription = if (waiting == 1) "1 unread chat" else "$waiting unread chats" }) { Badge(waiting) }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { onChosen(); LoginActivity.open(context, adding = true) }.heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(palette.fill), Alignment.Center) { Icon(Icons.Plus, null, size = 18.dp) }
        Text("Add account", Modifier.weight(1f))
    }
}
