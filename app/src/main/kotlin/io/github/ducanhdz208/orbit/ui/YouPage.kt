package io.github.ducanhdz208.orbit.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import io.github.ducanhdz208.orbit.notify.Bell
import io.github.ducanhdz208.orbit.notify.Stay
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.Light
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.orbit.BuildConfig
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidToggle
import io.github.ducanhdz208.orbit.ui.parts.Card
import io.github.ducanhdz208.orbit.ui.parts.AccentPicker
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Look
import io.github.ducanhdz208.orbit.ui.theme.Type
import io.github.ducanhdz208.orbit.update.UpdateState
import kotlinx.coroutines.launch

@Composable
fun YouPage() {
    val context = LocalContext.current
    val app = context.orbit
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val unlock = LocalUnlock.current
    val clipboard = LocalClipboard.current
    val haptics = LocalHapticFeedback.current
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val link by app.messenger.link.collectAsStateWithLifecycle()
    val update by app.updates.state.collectAsStateWithLifecycle()
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumed++ }
    val mayInstall = remember(resumed) { app.updates.mayInstall() }
    val me by app.messenger.me.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = topRoom(), bottom = bottomRoom()),
        Arrangement.spacedBy(10.dp),
    ) {
        PageTitle("You", Modifier.padding(start = 4.dp))

        Section("Accounts")
        Card(Modifier) { AccountRows() }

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
        Trouble()

        Section("Notifications")
        Card {
            val allowed = remember(resumed) { Bell.allowed(context) }
            val mayStay = remember(resumed) { Stay.mayStay(context) }
            val settingsPage = { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
            val ask = rememberLauncherForActivityResult(RequestPermission()) { yes -> resumed++; if (yes) app.setNotify(true) else settingsPage() }
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("New messages", Modifier.weight(1f))
                LiquidToggle({ settings.notify }, { on -> if (on && !allowed) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else app.setNotify(on) }, rememberCardBackdrop())
            }
            if (settings.notify && !allowed) {
                Rule()
                Action("Allow notifications", tap = settingsPage)
            }
            if (settings.notify && !mayStay) {
                Rule()
                Action("Allow Orbit to stay connected") {
                    @SuppressLint("BatteryLife") // there is no server that could wake the phone instead
                    val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                    context.startActivity(request)
                }
            }
            Text(
                "Orbit stays connected for this and uses a little more battery. Others don't see you as active meanwhile.",
                Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp, top = if (settings.notify && (!allowed || !mayStay)) 6.dp else 0.dp), Type.footnote, palette.secondary,
            )
        }

        Section("Active status")
        Card {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Show when you're active", Modifier.weight(1f))
                LiquidToggle({ settings.active }, app::setActive, rememberCardBackdrop())
            }
            Text("Only while you look at Orbit. If you switch it off, you don't see when others are active.", Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp), Type.footnote, palette.secondary)
        }

        Section("Appearance")
        Card {
            LightPicker(settings.light, app::setLight)
            Rule()
            AccentPicker(settings.look, ::nameOf, { look -> app.settings.update { it.copy(look = look) } })
        }

        Section("Updates")
        Card {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Install by itself", Modifier.weight(1f))
                LiquidToggle({ settings.autoUpdate }, { on -> app.settings.update { it.copy(autoUpdate = on) } }, rememberCardBackdrop())
            }
            if (settings.autoUpdate && !mayInstall) {
                Rule()
                Action("Allow Orbit to install its updates") {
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

        Section("This account")
        Card {
            var copied by remember { mutableIntStateOf(0) }
            LaunchedEffect(copied) { if (copied > 0) { delay(2_500); copied = 0 } }
            Action("Copy technical log", if (copied > 0) "Copied" else "") {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Orbit log", app.technicalLog())))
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
        Text(
            "Orbit is not made by Meta. It stands on mautrix-meta and is free software under the AGPL.",
            Modifier.padding(horizontal = 18.dp, vertical = 6.dp), Type.footnote, palette.secondary,
        )
    }
}

@Composable
private fun LightPicker(chosen: Light, onChoose: (Light) -> Unit) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth().selectableGroup().padding(8.dp), Arrangement.spacedBy(4.dp)) {
        for (light in Light.entries) {
            val on = light == chosen
            Box(
                Modifier.weight(1f).height(44.dp).clip(RoundedRectangle(16.dp)).background(if (on) palette.ink else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onChoose(light) },
                Alignment.Center,
            ) {
                Text(
                    when (light) { Light.PHONE -> "Automatic"; Light.LIGHT -> "Light"; Light.DARK -> "Dark" },
                    style = if (on) Type.subheadStrong else Type.subhead, color = if (on) palette.ground else palette.ink, maxLines = 1,
                )
            }
        }
    }
}

private fun nameOf(look: Look) = when (look) {
    Look.LAMP -> "Lamp"
    Look.DUSK -> "Dusk"
    Look.SEA -> "Sea"
    Look.AURORA -> "Aurora"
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
private fun Rule() = Box(Modifier.fillMaxWidth().padding(start = 18.dp).height(0.7.dp).background(LocalPalette.current.rule))

@Composable
private fun Fact(name: String, value: String) = Row(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 12.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f))
    Text(value, color = LocalPalette.current.secondary)
}

@Composable
private fun Action(name: String, value: String = "", tap: () -> Unit) = Action(name, value, Color.Unspecified, tap)

@Composable
private fun Action(name: String, value: String = "", color: Color, tap: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tap).heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 12.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f), color = color)
    if (value.isNotEmpty()) Text(value, color = LocalPalette.current.secondary)
}
