package io.github.ducanhdz208.orbit.ui

import androidx.compose.ui.graphics.TransformOrigin
import io.github.ducanhdz208.orbit.ui.parts.Pop
import io.github.ducanhdz208.orbit.ui.parts.LocalRepaint
import io.github.ducanhdz208.orbit.ui.parts.Corner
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
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Me
import io.github.ducanhdz208.orbit.login.LoginActivity
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Orb
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type

/** An account looks like a person in the chat list. */
fun Me.asChat() = Chat(id, name.ifBlank { "Your account" }, picture)

/** One's own picture. A tap shows the accounts, a second one goes to another. */
@Composable
fun AccountButton(modifier: Modifier = Modifier) {
    val accounts = LocalContext.current.orbit.accounts
    val book by accounts.book.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { open = true }.semantics { contentDescription = "Accounts" },
            Alignment.Center,
        ) { Orb(book.current.me.asChat(), 38.dp) }
        val palette = LocalPalette.current
        val place = with(LocalDensity.current) { remember { Corner(right = true, below = true, gap = -(6.dp.roundToPx())) } }
        Pop(open, { open = false }, place, TransformOrigin(0.92f, 0f)) {
                Column(
                    Modifier.shadow(18.dp, RoundedRectangle(24.dp)).clip(RoundedRectangle(24.dp))
                        .background(if (palette.dark) palette.pressed else palette.ground).width(270.dp).padding(vertical = 6.dp),
                ) { AccountRows { open = false } }
        }
    }
}

/** All accounts, and room for one more. */
@Composable
fun AccountRows(onChosen: () -> Unit = {}) {
    val context = LocalContext.current
    val accounts = context.orbit.accounts
    val palette = LocalPalette.current
    val repaint = LocalRepaint.current
    val book by accounts.book.collectAsStateWithLifecycle()
    for (account in book.list) {
        val here = account.key == book.current.key
        Row(
            Modifier.fillMaxWidth().selectable(here, role = Role.RadioButton) { onChosen(); if (!here) repaint { accounts.show(account.key) } }.heightIn(min = 60.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Orb(account.me.asChat(), 40.dp)
            Text(account.me.asChat().title, Modifier.weight(1f), if (here) Type.headline else Type.body, maxLines = 1)
            if (here) Icon(Icons.Check, null, size = 20.dp, color = palette.control)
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
