package io.github.ducanhdz208.glassenger.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidToggle
import io.github.ducanhdz208.glassenger.ui.parts.Card
import io.github.ducanhdz208.glassenger.ui.parts.Segments
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What keeps others out, on the You page. */
@Composable
fun PrivacySection(onBlocked: () -> Unit) {
    Text("Privacy", Modifier.padding(start = 4.dp, top = 18.dp).semantics { heading() }, Type.title3)
    Card {
        LockRows()
        Rule()
        val app = LocalContext.current.glassenger
        val settings by app.settings.state.collectAsStateWithLifecycle()
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Send read receipts", Modifier.weight(1f))
            LiquidToggle({ settings.receipts }, app::setReceipts, rememberCardBackdrop(), Modifier.semantics { contentDescription = "Send read receipts" })
        }
        Text(
            "When this is off, others don't see that you have read their messages. Chats that are not encrypted then stay unread on your other devices.",
            Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp), Type.footnote, LocalPalette.current.secondary,
        )
        Rule()
        Action("Blocked people", tap = onBlocked)
    }
}

@Composable
private fun LockRows() {
    val app = LocalContext.current.glassenger
    val context = LocalContext.current
    val activity = LocalActivity.current ?: return
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    // Where the switch stands while the phone asks. It goes back if that does not end well.
    var asking by remember { mutableStateOf<Boolean?>(null) }
    var bare by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (app.lock.secure()) bare = false }
    fun turn(on: Boolean) {
        if (asking != null) return
        asking = on
        if (!app.lock.secure()) {
            app.lock.check()
            bare = on
            scope.launch {
                delay(250)
                asking = null
            }
        } else app.lock.ask(activity, if (on) "Turn on the lock" else "Turn off the lock") { ok, _ ->
            if (ok) {
                // First open, then on: the other way round the lock would stand before this page for a moment.
                if (on) app.lock.opened()
                app.settings.update { it.copy(lock = on) }
            }
            asking = null
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text("Lock Glassenger", Modifier.weight(1f))
        LiquidToggle({ asking ?: settings.lock }, ::turn, rememberCardBackdrop(), Modifier.semantics { contentDescription = "Lock Glassenger" })
    }
    Text(
        "Your fingerprint, face or screen lock opens the app. Calls still ring and can be answered.",
        Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp), Type.footnote, palette.secondary,
    )
    if (bare && !settings.lock) {
        Rule()
        Text("Set a screen lock on this phone first", Modifier.padding(horizontal = 18.dp).padding(top = 14.dp), Type.subheadStrong, palette.danger)
        Action("Open phone settings") { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
    }
    if (settings.lock) {
        Rule()
        Text("Lock after", Modifier.padding(horizontal = 18.dp).padding(top = 14.dp))
        BoxWithConstraints(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
            // A quarter of a narrow phone, or of large print, has no room for the long word.
            val measurer = rememberTextMeasurer()
            val fits = measurer.measure("Immediately", Type.subheadStrong).size.width < constraints.maxWidth / 4 - with(LocalDensity.current) { 4.dp.toPx() }
            Segments(
                listOf(0, 1, 15, 60), settings.lockAfter, { when (it) { 0 -> if (fits) "Immediately" else "At once"; 60 -> "1 hour"; else -> "$it min" } },
            ) { minutes -> app.settings.update { it.copy(lockAfter = minutes) } }
        }
    }
}
