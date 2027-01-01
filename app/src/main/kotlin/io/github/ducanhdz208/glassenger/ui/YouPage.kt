package io.github.ducanhdz208.glassenger.ui

import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Plate
import io.github.ducanhdz208.glassenger.ui.parts.LocalRepaint
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.Light
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.glassenger.BuildConfig
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidToggle
import io.github.ducanhdz208.glassenger.ui.parts.Card
import io.github.ducanhdz208.glassenger.ui.parts.AccentPicker
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Look
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.update.UpdateState
import kotlinx.coroutines.launch

@Composable
fun YouPage(scroll: ScrollState, onBlocked: () -> Unit, onLicences: () -> Unit) {
    val context = LocalContext.current
    val app = context.glassenger
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val unlock = LocalUnlock.current
    val clipboard = LocalClipboard.current
    val haptics = LocalHapticFeedback.current
    val repaint = LocalRepaint.current
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val link by app.messenger.link.collectAsStateWithLifecycle()
    val update by app.updates.state.collectAsStateWithLifecycle()
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed++ }
    val mayInstall = remember(resumed) { app.updates.mayInstall() }
    val me by app.messenger.me.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = topRoom(), bottom = bottomRoom()),
        Arrangement.spacedBy(10.dp),
    ) {
        PageTitle("You", Modifier.padding(start = 4.dp))

        Section("Accounts")
        Card(Modifier) { AccountRows() }

        Trouble()

        Section("Active status")
        Card {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Show when you're active", Modifier.weight(1f))
                LiquidToggle({ settings.active }, app::setActive, rememberCardBackdrop())
            }
            Text("Only while you look at Glassenger. If you switch it off, you don't see when others are active.", Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp), Type.footnote, palette.secondary)
        }

        Section("Appearance")
        Card {
            Plate(
                Light.entries, settings.light, { when (it) { Light.PHONE -> "Auto"; Light.LIGHT -> "Light"; Light.DARK -> "Dark" } }, Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            ) { light ->
                // Only Android knows how light the phone is, so for that it has to be asked first.
                if (light == settings.light) Unit
                else if (light == Light.PHONE) repaint(waits = 700) { app.setLight(light); app.tellLight(light) }
                else repaint(after = { app.tellLight(app.settings.value.light) }) { app.setLight(light) }
            }
            Rule()
            AccentPicker(settings.look, ::nameOf, { look -> if (look != settings.look) repaint { app.settings.update { it.copy(look = look) } } })
        }

        Section("Updates")
        Card {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Install by itself", Modifier.weight(1f))
                LiquidToggle({ settings.autoUpdate }, { on -> app.settings.update { it.copy(autoUpdate = on) } }, rememberCardBackdrop())
            }
            if (settings.autoUpdate && !mayInstall) {
                Rule()
                Action("Allow Glassenger to install its updates") {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                }
            }
            Rule()
            when (val now = update) {
                is UpdateState.Available -> Action("Update to ${now.release.version}") { app.updates.installNow(now.release) }
                is UpdateState.Downloading -> Fact("Downloading ${now.release.version}", "${(now.share * 100).toInt()}%")
                is UpdateState.Installing -> Fact("Installing ${now.release.version}", "")
                UpdateState.Checking -> Fact("Version ${BuildConfig.VERSION_NAME}", "Checking…")
                UpdateState.Current -> Action("Version ${BuildConfig.VERSION_NAME}", "Up to date", app.updates::look)
                is UpdateState.Failed -> Action("That didn't work. Try again", tap = app.updates::look)
                UpdateState.Idle -> Action("Version ${BuildConfig.VERSION_NAME}", "Check now", app.updates::look)
            }
        }

        PrivacySection(onBlocked)

        Section("Notifications")
        NotificationCard()

        OwnAccounts()

        Section("Storage")
        StorageCard()

        Section("Connection")
        Card {
            Fact("Messenger", connection(link))
            Rule()
            Fact("Encrypted chats", if (link.encrypted) "Connected" else if (link.trouble.isNotEmpty()) "Not connected" else "Waiting")
            if (link.history.isNotEmpty()) {
                Rule()
                when (link.history) {
                    Link.LOCKED -> Action("Old encrypted messages", "Unlock", unlock)
                    "open" -> Fact("Old encrypted messages", "Unlocked")
                    else -> Fact("Old encrypted messages", "None saved")
                }
            }
            if (link.trouble.isNotEmpty()) Text(link.trouble, Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp), Type.footnote, palette.secondary)
        }

        Section("This account")
        Card {
            var copied by remember { mutableIntStateOf(0) }
            LaunchedEffect(copied) { if (copied > 0) { delay(2_500); copied = 0 } }
            Action("Copy technical log", if (copied > 0) "Copied" else "") {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Glassenger log", app.technicalLog())))
                    copied++
                }
            }
            Rule()
            if (!leaving) Action("Log out", color = palette.danger) { leaving = true } else {
                Text(
                    "This deletes the chats of ${me.asChat().title} from this phone. Encrypted messages that aren't in your Messenger backup can't be brought back here.",
                    Modifier.padding(horizontal = 18.dp).padding(top = 14.dp), Type.subhead, palette.secondary,
                )
                Action("Log out and delete", color = palette.danger) { app.scope.launch { app.accounts.logout() } }
                Rule()
                Action("Stay") { leaving = false }
            }
        }
        Card { Action("Licenses", tap = onLicences) }
        Text(
            "Glassenger is not made by Meta. It stands on mautrix-meta and is free software under the AGPL.",
            Modifier.padding(horizontal = 18.dp, vertical = 6.dp), Type.footnote, palette.secondary,
        )
    }
}

private fun nameOf(look: Look) = when (look) {
    Look.DEFAULT -> "Default"
    Look.MONO -> "Mono"
    Look.DUSK -> "Dusk"
    Look.SEA -> "Sea"
    Look.AURORA -> "Aurora"
    Look.EMBER -> "Ember"
    Look.BLOSSOM -> "Blossom"
    Look.IRIS -> "Iris"
}

private fun connection(link: Link) = when (link.state) {
    Link.ONLINE -> "Connected"
    Link.CONNECTING -> "Connecting…"
    Link.LOGIN -> "Signed out"
    Link.CHECK -> "Waiting for you"
    Link.ERROR -> "Trouble"
    else -> "Offline"
}

@Composable
private fun Section(title: String) =
    Text(title, Modifier.padding(start = 4.dp, top = 18.dp).semantics { heading() }, Type.title3)

@Composable
internal fun Rule() = Box(Modifier.fillMaxWidth().padding(start = 18.dp).height(0.7.dp).background(LocalPalette.current.rule))

@Composable
private fun Fact(name: String, value: String) = Row(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 12.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f))
    Text(value, color = LocalPalette.current.secondary)
}

@Composable
internal fun Action(name: String, value: String = "", tap: () -> Unit) = Action(name, value, Color.Unspecified, tap = tap)

@Composable
internal fun Action(name: String, style: TextStyle, tap: () -> Unit) = Action(name, "", Color.Unspecified, style, tap)

@Composable
private fun Action(name: String, value: String = "", color: Color, style: TextStyle = Type.body, tap: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tap).heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 12.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f), style, color)
    // A row that does something shows it: in the colour for that, or by the arrow.
    if (value.isNotEmpty()) Text(value, color = LocalPalette.current.control) else Icon(Icons.Forward, null, size = 14.dp, color = LocalPalette.current.faint)
}
