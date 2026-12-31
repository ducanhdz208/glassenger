package io.github.ducanhdz208.glassenger.ui

import io.github.ducanhdz208.glassenger.ui.parts.Clock
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Unlocked
import io.github.ducanhdz208.glassenger.login.LoginActivity
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.launch

private const val DIGITS = 6

/**
 * Asks for the PIN of Messenger's own backup. Messenger allows only a few wrong ones, so the digits can be seen
 * and nothing is sent before the button is tapped.
 */
@Composable
fun PinPage(shown: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val messenger = context.glassenger.messenger
    val palette = LocalPalette.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val plain = rememberCardBackdrop(palette.ground)
    val focus = remember { FocusRequester() }
    val pin = remember { TextFieldState() } // not saved: the PIN is to be forgotten with the page
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<Unlocked?>(null) }
    val closed = answer?.result in listOf("blocked", "none", "login")

    fun send() {
        if (busy || pin.text.length != DIGITS) return
        busy = true
        scope.launch {
            val got = messenger.unlock(pin.text.toString())
            busy = false
            pin.clearText()
            if (got.result == "open") {
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onClose()
            } else {
                haptics.performHapticFeedback(HapticFeedbackType.Reject)
                answer = got
            }
        }
    }

    NoPictures() // the digits can be read, so no screenshot or recording gets them
    // Not while it slides away: that would swallow the next step back.
    BackHandler(shown) { if (!busy) onClose() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    if (shown) Clock(palette.dark) // the chat below may be dark where this is not
    Column(
        // Swallows touches, or they would reach the page below.
        Modifier.fillMaxSize().background(palette.ground).pointerInput(Unit) {}.statusBarsPadding().imePadding().navigationBarsPadding()
            .padding(horizontal = 24.dp).padding(bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            LiquidButton({ if (!busy) onClose() }, plain, Modifier.semantics { contentDescription = "Close" }, height = 52.dp, padding = 15.dp) { Icon(Icons.Cross, null) }
        }
        Column(
            Modifier.weight(1f).widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(top = 22.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Text("Unlock old messages", style = Type.largeTitle)
            Text(
                "Enter the 6-digit PIN you chose in Messenger for your encrypted chats. Glassenger uses it once and doesn't keep it.",
                style = Type.body, color = palette.secondary,
            )
            Spacer(Modifier.height(12.dp))
            if (!closed) Digits(pin, answer != null && pin.text.isEmpty(), !busy, Modifier.focusRequester(focus), ::send)
            Text(
                when {
                    busy -> "Opening… this can take a few seconds"
                    answer != null && pin.text.isEmpty() -> says(answer!!)
                    else -> "Forgot it? You can set a new one in the Messenger app."
                },
                Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(top = 6.dp), if (answer != null && !busy && pin.text.isEmpty()) Type.subheadStrong else Type.subhead,
                if (answer != null && !busy && pin.text.isEmpty()) palette.danger else palette.secondary,
            )
        }
        when (answer?.result) {
            "blocked", "none" -> Main("Close", true, plain, onClose)
            "login" -> Main("Log in again", true, plain) { onClose(); LoginActivity.open(context) }
            else -> Main("Unlock", !busy && pin.text.length == DIGITS, plain, ::send)
        }
    }
}

/** For as long as this is there, Android takes no picture of the window, also none for the list of recent apps. */
@Composable
private fun NoPictures() {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

private fun says(answer: Unlocked): String = when (answer.result) {
    "wrong" -> when (answer.left) {
        -1 -> "That PIN isn't right."
        1 -> "Wrong PIN. One try left, so look it up in Messenger first."
        else -> "Wrong PIN. ${answer.left} tries left."
    }
    "blocked" -> "Too many wrong PINs. Messenger has locked this; open the Messenger app to sort it out."
    "none" -> "This account has no saved encrypted messages."
    "login" -> "Messenger wants a fresh login before it opens this. Your chats stay here."
    else -> "Messenger didn't answer. Try again in a moment."
}

@Composable
private fun Main(name: String, enabled: Boolean, backdrop: com.kyant.backdrop.Backdrop, tap: () -> Unit) {
    val palette = LocalPalette.current
    LiquidButton(
        tap, backdrop, Modifier.widthIn(max = 420.dp).fillMaxWidth(), enabled, height = 54.dp, floats = false, lit = enabled, surfaceColor = palette.fill,
    ) { Text(name, style = Type.headline, color = if (enabled) palette.onAccent else palette.secondary) }
}

@Composable
private fun Digits(pin: TextFieldState, wrong: Boolean, enabled: Boolean, modifier: Modifier, onGo: () -> Unit) {
    val palette = LocalPalette.current
    BasicTextField(
        pin, modifier.fillMaxWidth().semantics { contentDescription = "PIN, six digits" }, readOnly = !enabled,
        inputTransformation = InputTransformation { if (length > DIGITS || !asCharSequence().all { it in '0'..'9' }) revertAllChanges() },
        textStyle = Type.body.copy(color = Color.Transparent), lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done, autoCorrectEnabled = false),
        onKeyboardAction = { onGo() },
        decorator = {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                repeat(DIGITS) { index ->
                    val shape = RoundedRectangle(16.dp)
                    val edge = if (wrong) palette.danger else if (enabled && index == pin.text.length) palette.ink else Color.Transparent
                    Box(Modifier.weight(1f).height(60.dp).clip(shape).background(palette.fill).border(2.dp, edge, shape), Alignment.Center) {
                        Text(pin.text.getOrNull(index)?.toString().orEmpty(), style = Type.title, align = TextAlign.Center)
                    }
                }
            }
        },
    )
}
