package io.github.ducanhdz208.glassenger.ui

import android.Manifest
import android.app.Activity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import java.time.format.DateTimeFormatter
import java.time.LocalTime
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Maker
import io.github.ducanhdz208.glassenger.core.Mark
import io.github.ducanhdz208.glassenger.core.Phone
import io.github.ducanhdz208.glassenger.core.Setup
import io.github.ducanhdz208.glassenger.core.Step
import io.github.ducanhdz208.glassenger.core.Tell
import io.github.ducanhdz208.glassenger.notify.Bubbles
import io.github.ducanhdz208.glassenger.notify.Channels
import io.github.ducanhdz208.glassenger.notify.Pages
import io.github.ducanhdz208.glassenger.notify.Stay
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.glass.LiquidToggle
import io.github.ducanhdz208.glassenger.ui.parts.Card
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the phone allows at the moment. It is read anew whenever the person comes back from the phone's settings. */
@Composable
private fun rememberPhone(on: Boolean): Phone {
    val context = LocalContext.current
    var back by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { back++ }
    return remember(back, on) { Channels.phone(context, on) }
}

/** Asks Android for the permission, and switches notifications on with it. Where Android does not ask any more, its page is opened. */
@Composable
private fun rememberAsk(phone: Phone, not: () -> Unit = {}, then: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val app = context.glassenger
    var away by remember { mutableStateOf(false) }
    fun on() {
        app.setNotify(true)
        then()
    }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { yes ->
        if (!yes) not()
        if (yes) on() else if ((context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) != true) {
            away = true
            Pages.open(context, Step.ALLOWED, phone)
        }
    }
    LaunchedEffect(phone.allowed) { if (away && phone.allowed) { away = false; on() } }
    return { if (phone.allowed) on() else ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

/** On the page "You". */
@Composable
fun NotificationCard() {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val tell = settings.tell
    val phone = rememberPhone(settings.notify)
    val steps = Setup.of(phone, tell.looked)
    var refused by remember { mutableIntStateOf(0) }
    val ask = rememberAsk(phone, { refused++ }) { if (Setup.next(Setup.of(phone.copy(on = true, allowed = true), tell.looked)) != null) app.bell.setup.value = true }
    fun change(change: (Tell) -> Tell) = app.settings.update { it.copy(tell = change(it.tell)) }
    Card {
        Switch("New messages", settings.notify, refused) { on -> if (on) ask() else app.setNotify(false) }
        if (settings.notify) {
            Rule()
            Action("Set up notifications", Setup.sum(steps)) { app.bell.setup.value = true }
            Rule()
            Switch("Show what is written", tell.words) { on -> change { it.copy(words = on) } }
            Rule()
            Switch("Reactions to your messages", tell.reactions) { on -> change { it.copy(reactions = on) } }
            Rule()
            Switch("Mentions in muted groups", tell.mentions) { on -> change { it.copy(mentions = on) } }
            Rule()
            Floating(tell.bubbles) { on ->
                change { it.copy(bubbles = on) }
                if (!on) app.bell.unfloat()
            }
            Rule()
            QuietHours(tell, ::change)
            // Only there once a test has shown that it is needed, or it would ring twice on every other phone.
            if (tell.own) {
                Rule()
                Switch("Glassenger plays the sound itself", true) { change { it.copy(own = false) } }
            }
        }
        Rule()
        Switch("Soft sound while Glassenger is open", tell.soft) { on -> change { it.copy(soft = on) } }
        Text(
            if (settings.notify) "Glassenger stays connected for this and uses a little more battery. Others don't see you as active meanwhile." else "Glassenger would stay connected for this and use a little more battery.",
            Modifier.padding(horizontal = 18.dp).padding(bottom = 14.dp, top = 2.dp), Type.footnote, palette.secondary,
        )
    }
}

/** Between two hours of the day notifications come without a sound. */
@Composable
private fun QuietHours(tell: Tell, change: ((Tell) -> Tell) -> Unit) = Column {
    val palette = LocalPalette.current
    Switch("Quiet hours", tell.hush) { on -> change { it.copy(hush = on) } }
    Text("Messages still arrive, without sound or vibration. Calls ring as usual.", Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp), Type.footnote, palette.secondary)
    AnimatedVisibility(tell.hush, enter = expandVertically(spring(0.9f, 400f)) + fadeIn(), exit = shrinkVertically(spring(1f, 500f)) + fadeOut()) {
        Column {
            Hour("From", tell.hushFrom) { hour -> change { it.copy(hushFrom = hour) } }
            Hour("Until", tell.hushUntil) { hour -> change { it.copy(hushUntil = hour) } }
        }
    }
}

/** A full hour of the day, one step at a time, written as the phone writes times. */
@Composable
private fun Hour(name: String, hour: Int, change: (Int) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 18.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val context = LocalContext.current
    val words = remember(hour) { DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h a").format(LocalTime.of(hour, 0)) }
    Text(name, Modifier.weight(1f))
    Step(Icons.Minus, "$name: an hour earlier") { change((hour + 23) % 24) }
    Text(words, Modifier.widthIn(min = 64.dp), Type.headline, align = TextAlign.Center)
    Step(Icons.Plus, "$name: an hour later") { change((hour + 1) % 24) }
}

@Composable
private fun Step(icon: ImageVector, name: String, tap: () -> Unit) = Box(
    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = tap).semantics { contentDescription = name }, Alignment.Center,
) {
    Box(Modifier.size(32.dp).clip(CircleShape).background(LocalPalette.current.fill), Alignment.Center) { Icon(icon, null, size = 16.dp) }
}

/** The switch for bubbles, and where the phone has them off, the way to its page for that. */
@Composable
private fun Floating(on: Boolean, change: (Boolean) -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var back by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { back++ }
    val allowed = remember(back) { Bubbles.allowed(context) }
    var missing by rememberSaveable { mutableStateOf(false) }
    Column {
        Switch("Chat bubbles", on, change = change)
        Text("A chat can stay above other apps as a small round picture.", Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp), Type.footnote, palette.secondary)
        AnimatedVisibility(on && !allowed, enter = expandVertically(spring(0.9f, 400f)) + fadeIn(), exit = shrinkVertically(spring(1f, 500f)) + fadeOut()) {
            Column {
                Rule()
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { if (!Bubbles.settings(context)) missing = true }
                        .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 12.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Allow bubbles on this phone")
                        Text(if (missing) "Your phone may not offer bubbles." else "They are switched off for Glassenger.", Modifier.padding(top = 1.dp), Type.footnote, palette.secondary)
                    }
                    Icon(Icons.Forward, null, size = 14.dp, color = palette.faint)
                }
            }
        }
    }
}

@Composable
private fun Switch(name: String, on: Boolean, refused: Int = 0, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f).padding(end = 12.dp))
    // It has gone over with the finger already. Another reader makes it look again, and go back.
    LiquidToggle({ refused >= 0 && on }, change, rememberCardBackdrop())
}

/** Goes through everything that has to be right for a message to be noticed. */
@Composable
fun NotificationSetup() {
    val app = LocalContext.current.glassenger
    val shown by app.bell.setup.collectAsStateWithLifecycle()
    SheetOver(shown, { app.bell.setup.value = false }) { Steps { app.bell.setup.value = false } }
}

@Composable
private fun ColumnScope.Steps(onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.glassenger
    val palette = LocalPalette.current
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val phone = rememberPhone(settings.notify)
    val steps = Setup.of(phone, settings.tell.looked)
    val next = Setup.next(steps)
    val ask = rememberAsk(phone)
    val plain = rememberCardBackdrop(if (palette.dark) palette.sheet else palette.ground)
    fun go(step: Step) {
        if (step == Step.ALLOWED && !(phone.on && phone.allowed)) return ask()
        app.settings.update { it.copy(tell = it.tell.copy(looked = it.tell.looked + step)) }
        if (step == Step.POWER) Stay.froze = false // it shows again if that did not help
        Pages.open(context, step, phone)
    }
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Preview()
        Text(if (next == null) "You won't miss a thing" else "Don't miss a message", Modifier.fillMaxWidth().padding(top = 20.dp, start = 6.dp).semantics { heading() }, Type.title)
        Text(
            if (phone.maker.switches.isEmpty()) "Your phone decides how a message reaches you. These are the places where it can go wrong."
            else "${phone.maker.title} has switches of its own for each app, and leaves some of them off. No app can turn them on, or even see them, so please have a look.",
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp, start = 6.dp, end = 6.dp), Type.subhead, palette.secondary,
        )
        Column(Modifier.fillMaxWidth().clip(RoundedRectangle(26.dp)).background(palette.fill)) {
            steps.forEachIndexed { index, (step, mark) ->
                if (index > 0) Rule()
                StepRow(step, mark, phone, step == next) { go(step) }
            }
        }
        if (phone.on && phone.allowed) Trial(settings.tell)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
        if (next == null) LiquidButton(onClose, plain, Modifier.weight(1f), height = 52.dp, floats = false, lit = true) { Text("Done", style = Type.headline, color = palette.onAccent) }
        else {
            LiquidButton(onClose, plain, height = 52.dp, floats = false, surfaceColor = palette.fill) { Text("Not now", style = Type.headline) }
            LiquidButton({ go(next) }, plain, Modifier.weight(1f), height = 52.dp, floats = false, lit = true) { Text(if (next == Step.ALLOWED) "Turn on" else "Open settings", style = Type.headline, color = palette.onAccent, maxLines = 1) }
        }
    }
}

/** How it is going to look: a message drops in from above. */
@Composable
private fun Preview() {
    val palette = LocalPalette.current
    val drop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(260); drop.animateTo(1f, spring(0.62f, 240f)) }
    Row(
        Modifier.padding(top = 20.dp).widthIn(max = 330.dp).fillMaxWidth().graphicsLayer {
            translationY = (drop.value - 1f) * 64.dp.toPx()
            alpha = (drop.value * 1.6f).coerceIn(0f, 1f)
            val size = 0.9f + 0.1f * drop.value
            scaleX = size
            scaleY = size
        }.shadow(16.dp, RoundedRectangle(24.dp)).clip(RoundedRectangle(24.dp)).background(if (palette.dark) palette.pressed else palette.ground).padding(horizontal = 14.dp, vertical = 12.dp).clearAndSetSemantics {},
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Orb(remember { Chat("204", "Glassenger") }, 40.dp)
        Column(Modifier.weight(1f)) {
            Text("Somebody you like", style = Type.subheadStrong, maxLines = 1)
            Text("are you up?", style = Type.subhead, color = palette.secondary, maxLines = 1)
        }
        Text("now", style = Type.footnote, color = palette.secondary)
    }
}

@Composable
private fun StepRow(step: Step, mark: Mark, phone: Phone, next: Boolean, tap: () -> Unit) {
    val palette = LocalPalette.current
    val (title, words) = saysOf(step, mark, phone)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tap).heightIn(min = 60.dp).padding(start = 14.dp, end = 16.dp).padding(vertical = 12.dp)
            .semantics { stateDescription = when (mark) { Mark.DONE -> "Done"; Mark.MISSING -> "Missing"; Mark.UNSURE -> "Not known"; Mark.LOOKED -> "You have looked at this" } },
        Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
    ) {
        AnimatedContent(mark, Modifier.size(28.dp), transitionSpec = { (scaleIn(spring(0.5f, 420f), 0.3f) + fadeIn(tween(120))) togetherWith fadeOut(tween(90)) }, label = "mark") { now ->
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(when (now) { Mark.DONE -> palette.control; Mark.LOOKED -> palette.control.copy(alpha = 0.22f); else -> palette.track }), Alignment.Center,
            ) {
                if (now == Mark.DONE || now == Mark.LOOKED) Icon(Icons.Check, null, size = 16.dp, color = if (now == Mark.DONE) (if (palette.mono && palette.dark) palette.ground else androidx.compose.ui.graphics.Color.White) else palette.control)
                else Text(if (now == Mark.MISSING) "!" else "?", style = Type.subheadStrong, color = if (next) palette.control else palette.secondary)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = if (next) Type.headline else Type.body)
            Text(words, Modifier.padding(top = 1.dp), Type.footnote, palette.secondary)
        }
        if (mark != Mark.DONE) Icon(Icons.Forward, null, size = 14.dp, color = palette.faint)
    }
}

/** What stands in a row: what it is, and what to do there. */
private fun saysOf(step: Step, mark: Mark, phone: Phone): Pair<String, String> {
    val maker = phone.maker.title
    val hidden = if (mark == Mark.LOOKED) "You have looked at this. $maker doesn't tell apps whether it is on." else "$maker doesn't tell apps whether this is on."
    val off = Setup.off(phone)
    return when (step) {
        Step.ALLOWED -> if (mark == Mark.DONE) "Notifications are on" to "Glassenger may show new messages." else "Turn on notifications" to "Android asks once whether Glassenger may show them."
        Step.STAYING -> "Stay connected" to if (mark == Mark.DONE) "Glassenger keeps its connection while the phone sleeps." else "No server can wake Glassenger, so Android has to let it stay awake."
        Step.POWER -> "Background power use" to if (mark == Mark.MISSING) "$maker held Glassenger still for a long time, so messages came late. In Battery → Background power consumption, allow it for Glassenger."
        else "In Battery → Background power consumption, allow it for Glassenger, or messages wait until you open it. $hidden"
        Step.SEEN -> when {
            off.isNotEmpty() -> "Banner, sound and lock screen" to "Android has ${list(off)} switched off for messages."
            mark == Mark.DONE -> "Banner, sound and lock screen" to "Messages pop up, sound, vibrate and show on the locked screen."
            else -> "Banner, sound and lock screen" to "Turn on ${phone.maker.switches}, there and under Messages. $hidden"
        }
        Step.AUTOSTART -> if (phone.maker.switches.isEmpty()) "Don't put Glassenger to sleep" to "Add Glassenger to the apps that never sleep. $hidden"
        else "Start by itself" to "Find Glassenger in the list and let it start in the background, or it may be closed. $hidden"
        // A place for whatever else a call needs to ring.
        Step.CALLS -> "Calls on the locked screen" to if (mark == Mark.DONE) "A call may light up the screen." else "Allow full screen notifications, or a call only shows as a banner."
        Step.POPUPS -> "Lock screen & background pop-ups" to if (phone.maker == Maker.VIVO) {
            "In App info → Permissions, turn on Display on lock screen and Background pop-ups so notifications and calls appear reliably. $hidden"
        } else {
            "In App permissions, turn on Display on lock screen and Background pop-ups so notifications and calls appear reliably. $hidden"
        }
    }
}

private fun list(words: List<String>): String = if (words.size < 2) words.joinToString("") else words.dropLast(1).joinToString(", ") + " and " + words.last()

/** Sends a message to oneself, with enough time to lock the phone, and listens whether it could be heard. */
@Composable
private fun Trial(tell: Tell) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    var left by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<String?>(null) }
    var silent by remember { mutableStateOf(false) }
    val plain = rememberCardBackdrop(if (palette.dark) palette.sheet else palette.ground)
    fun run() {
        if (left > 0) return
        result = null
        silent = false
        left = WAIT
        // The test goes on when the sheet does not: the person is to leave Glassenger now.
        val done = app.scope.launch {
            delay(WAIT * 1000L)
            val heard = app.bell.test()
            silent = heard == false
            result = when (heard) {
                true -> "The phone played its sound. If no banner came down, turn on the banner above."
                false -> "The phone stayed silent, although Android says that it may sound."
                null -> "Your phone is set to be silent now, so there was nothing to hear."
            }
        }
        scope.launch {
            while (left > 0) { delay(1000); left-- }
            done.join()
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        LiquidButton(::run, plain, enabled = left == 0, height = 48.dp, floats = false, surfaceColor = palette.fill) {
            Text(if (left > 0) "Lock the phone now… $left" else "Send a test in $WAIT seconds", style = Type.subheadStrong, color = if (left > 0) palette.secondary else palette.ink)
        }
        AnimatedContent(result, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "result") { words ->
            if (words != null) Text(words, Modifier.padding(horizontal = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, Type.footnote, palette.secondary, androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (silent || tell.own) Row(
            Modifier.fillMaxWidth().clip(RoundedRectangle(22.dp)).background(palette.fill).heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Let Glassenger play the sound itself")
                Text("Only when the phone stays silent. It keeps to silent mode, Do Not Disturb and calls.", style = Type.footnote, color = palette.secondary)
            }
            LiquidToggle({ tell.own }, { on -> app.settings.update { it.copy(tell = it.tell.copy(own = on)) } }, rememberCardBackdrop())
        }
    }
}

private const val WAIT = 5
