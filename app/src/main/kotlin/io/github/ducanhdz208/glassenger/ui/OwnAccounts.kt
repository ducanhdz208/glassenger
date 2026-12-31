package io.github.ducanhdz208.glassenger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Choices
import io.github.ducanhdz208.glassenger.core.choosing
import io.github.ducanhdz208.glassenger.core.of
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Card
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type

/** Keeps what one account does differently, and tells its connection at once. */
private fun GlassengerApp.choose(account: String, choice: Choices) {
    settings.update { it.choosing(account, choice) }
    accounts.messenger(account).run {
        visible(choice.active)
        receipts(choice.receipts)
    }
}

/** With several accounts each can have its own word about being seen, read receipts and notifications. */
@Composable
internal fun OwnAccounts() {
    val app = LocalContext.current.glassenger
    val book by app.accounts.book.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val list = book.list.filter { it.me.id.isNotEmpty() }
    if (list.size < 2) return
    Text("For each account", Modifier.padding(start = 4.dp, top = 18.dp).semantics { heading() }, Type.title3)
    Text("The switches on this page count for every account that has not been set otherwise here.", Modifier.padding(horizontal = 4.dp), Type.footnote, LocalPalette.current.secondary)
    for (account in list) {
        val choice = settings.of(account.key)
        val name = account.me.asChat().title
        Card {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Orb(account.me.asChat(), 36.dp)
                Text(name, Modifier.weight(1f).semantics { heading() }, Type.headline, maxLines = 1)
            }
            Rule()
            SwitchRow("Show when active", { choice.active }, spoken = "Show when $name is active") { app.choose(account.key, choice.copy(active = it)) }
            Rule()
            SwitchRow("Send read receipts", { choice.receipts }, spoken = "Send read receipts for $name") { app.choose(account.key, choice.copy(receipts = it)) }
            // Without notifications at all, one account can't have them by itself.
            if (settings.notify) {
                Rule()
                SwitchRow("Notifications", { choice.notify }, spoken = "Notifications for $name") { app.choose(account.key, choice.copy(notify = it)) }
            }
        }
    }
}
