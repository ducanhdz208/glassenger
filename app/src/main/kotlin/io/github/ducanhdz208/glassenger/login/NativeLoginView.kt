package io.github.ducanhdz208.glassenger.login

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.ducanhdz208.glassenger.core.NativeField
import io.github.ducanhdz208.glassenger.core.NativeStep
import io.github.ducanhdz208.glassenger.core.NativeSteps
import io.github.ducanhdz208.glassenger.engine.Engine
import io.github.ducanhdz208.glassenger.engine.NativeLogin
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Card
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Native Messenger login driven by mautrix-meta's Bloks engine — no WebView required. */
@Composable
fun NativeLoginView(
    onOpenBrowser: () -> Unit,
    onLoggedIn: (userId: String, cookiesJson: String) -> Unit,
    onNote: (String) -> Unit,
) {
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val plain = rememberCardBackdrop(palette.ground)

    var session by remember { mutableStateOf<NativeLogin>(Engine.newNativeLogin()) }
    var step by remember(session) { mutableStateOf(NativeSteps.parse(session.start())) }
    val values = remember { mutableStateMapOf<String, String>() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var offerBrowser by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }

    LaunchedEffect(step) {
        values.clear()
        values.putAll(NativeSteps.initialValues(step))
    }

    DisposableEffect(session) {
        val owned = session
        onDispose { owned.close() }
    }

    fun isCredentials(s: NativeStep): Boolean = s.stepId.endsWith("email_password")

    fun reset() {
        generation++
        busy = false
        error = ""
        offerBrowser = false
        session.close()
        val fresh = Engine.newNativeLogin()
        session = fresh
        step = NativeSteps.parse(fresh.start())
    }

    fun handle(next: NativeStep, tag: Int) {
        if (tag != generation) return
        busy = false
        when (next.kind) {
            "done" -> {
                onNote("Native login: signed in")
                onLoggedIn(next.userId, next.cookies)
            }
            "input", "wait" -> {
                onNote("Native login: ${next.stepId.ifEmpty { next.kind }}")
                error = ""
                offerBrowser = false
                step = next
            }
            "browser" -> {
                onNote("Native login: browser fallback")
                error = next.error.ifEmpty { next.instructions.ifEmpty { "Use Browser login for this account." } }
                offerBrowser = true
                if (isCredentials(step)) {
                    session.close()
                    session = Engine.newNativeLogin()
                }
            }
            else -> {
                if (next.error == "Cancelled") return
                onNote("Native login: error (${next.stepId.ifEmpty { "step" }})")
                error = next.error.ifEmpty { "Could not sign in. Try again." }
                offerBrowser = false
                if (isCredentials(step)) {
                    session.close()
                    session = Engine.newNativeLogin()
                }
            }
        }
    }

    fun submit() {
        if (busy || !NativeSteps.canSubmit(step, values)) return
        focus.clearFocus()
        val tag = ++generation
        val payload = NativeSteps.encodeInput(step.fields, values)
        val active = session
        busy = true
        error = ""
        offerBrowser = false
        scope.launch {
            val raw = withContext(Dispatchers.IO) { active.submit(payload) }
            handle(NativeSteps.parse(raw), tag)
        }
    }

    fun tryAnotherWay() {
        if (busy && step.kind != "wait") return
        focus.clearFocus()
        val tag = ++generation
        val active = session
        busy = true
        error = ""
        offerBrowser = false
        scope.launch {
            val raw = withContext(Dispatchers.IO) { active.back() }
            handle(NativeSteps.parse(raw), tag)
        }
    }

    // Automatically polls Meta while waiting for "Approve from another device".
    LaunchedEffect(step.kind, step.stepId, session) {
        if (step.kind != "wait") return@LaunchedEffect
        val tag = ++generation
        val active = session
        val raw = withContext(Dispatchers.IO) { active.poll() }
        handle(NativeSteps.parse(raw), tag)
    }

    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            AnimatedContent(
                step,
                transitionSpec = {
                    (fadeIn(tween(200)) + slideInHorizontally(spring(0.9f, 480f)) { it / 12 }) togetherWith
                        (fadeOut(tween(120)) + slideOutHorizontally(spring(0.9f, 480f)) { -it / 12 })
                },
                label = "native-login-step",
            ) { current ->
                Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
                    if (current.kind == "wait") {
                        WaitingCard(current.instructions)
                    } else {
                        if (current.instructions.isNotEmpty()) {
                            Text(current.instructions, style = Type.subhead, color = palette.secondary, modifier = Modifier.padding(horizontal = 4.dp))
                        }
                        if (current.image.isNotEmpty()) {
                            CaptchaCard(current.image)
                        }
                        val selects = current.fields.filter { it.type == "select" }
                        val inputs = current.fields.filter { it.type != "select" }
                        if (inputs.isNotEmpty()) {
                            Card(Modifier.fillMaxWidth()) {
                                inputs.forEachIndexed { idx, field ->
                                    if (idx > 0) Box(Modifier.fillMaxWidth().padding(start = 18.dp).height(0.7.dp).background(palette.rule))
                                    InputRow(
                                        field = field,
                                        value = values[field.id].orEmpty(),
                                        onChange = { values[field.id] = it; error = "" },
                                        isLast = idx == inputs.lastIndex && selects.isEmpty(),
                                        enabled = !busy,
                                        onNext = { focus.moveFocus(FocusDirection.Down) },
                                        onDone = ::submit,
                                    )
                                }
                            }
                        }
                        for (field in selects) {
                            SelectCard(
                                field = field,
                                chosen = values[field.id].orEmpty(),
                                enabled = !busy,
                                onPick = { values[field.id] = it; error = "" },
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(error.isNotEmpty()) {
                Text(error, style = Type.footnoteStrong, color = palette.danger, modifier = Modifier.padding(horizontal = 4.dp))
            }

            if (step.kind == "input") {
                val ready = !busy && NativeSteps.canSubmit(step, values)
                LiquidButton(
                    ::submit,
                    plain,
                    Modifier.fillMaxWidth().graphicsLayer { alpha = if (ready) 1f else 0.55f },
                    height = 52.dp,
                    lit = true,
                ) {
                    val label = when {
                        busy && isCredentials(step) -> "Signing in…"
                        busy -> "Checking…"
                        isCredentials(step) -> "Log in"
                        else -> "Continue"
                    }
                    Text(label, style = Type.headline, color = palette.onAccent)
                }
            }

            if (step.canCancel) {
                LiquidButton(
                    ::tryAnotherWay,
                    plain,
                    Modifier.fillMaxWidth().graphicsLayer { alpha = if (busy && step.kind != "wait") 0.55f else 1f },
                    height = 48.dp,
                    floats = false,
                    surfaceColor = palette.fill,
                ) {
                    Text(if (busy && step.kind != "wait") "Switching…" else "Try another way", style = Type.subheadStrong)
                }
            }

            if (offerBrowser) {
                LiquidButton(
                    onOpenBrowser,
                    plain,
                    Modifier.fillMaxWidth(),
                    height = 48.dp,
                    floats = false,
                    surfaceColor = palette.fill,
                ) { Text("Open Browser login", style = Type.subheadStrong, color = palette.control) }
            }

            if (!isCredentials(step)) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).clickable(enabled = !busy, role = Role.Button, onClick = ::reset)
                        .heightIn(min = 44.dp).padding(horizontal = 16.dp),
                    Alignment.Center,
                ) { Text("Start over", style = Type.subhead, color = palette.secondary) }
            }
        }
    }
}

@Composable
private fun InputRow(
    field: NativeField,
    value: String,
    onChange: (String) -> Unit,
    isLast: Boolean,
    enabled: Boolean,
    onNext: () -> Unit,
    onDone: () -> Unit,
) {
    val palette = LocalPalette.current
    val isPassword = field.type == "password"
    var revealed by remember(field.id) { mutableStateOf(false) }
    val keyboardType = when (field.type) {
        "password" -> KeyboardType.Password
        "email", "username" -> KeyboardType.Email
        "phone_number" -> KeyboardType.Phone
        "2fa_code" -> KeyboardType.Number
        "captcha_code" -> KeyboardType.Ascii
        else -> KeyboardType.Text
    }
    // So that a password manager knows what it may offer here. It is the one that keeps the password, and it asks before it does.
    val offered = when (field.type) {
        "email", "username" -> ContentType.Username + ContentType.EmailAddress
        "phone_number" -> ContentType.PhoneNumber
        "password" -> ContentType.Password
        "2fa_code" -> ContentType.SmsOtpCode
        else -> null
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        // The whole line leads into the field, and not only its few letters.
        Modifier.fillMaxWidth().pointerInput(enabled) { if (enabled) detectTapGestures { focus.requestFocus(); keyboard?.show() } }.heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = 12.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            val label = field.name.ifEmpty { field.id }
            Text(label, style = Type.caption, color = palette.secondary)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                enabled = enabled,
                singleLine = true,
                textStyle = Type.body.copy(color = palette.ink),
                cursorBrush = SolidColor(palette.control),
                visualTransformation = if (isPassword && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = keyboardType,
                    imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { onNext() },
                    onDone = { onDone() },
                ),
                decorationBox = { inner ->
                    Box {
                        if (value.isEmpty()) {
                            val hint = field.placeholder.ifEmpty {
                                when (field.type) {
                                    "username" -> "Email or username"
                                    "password" -> "Password"
                                    "2fa_code" -> "Enter code"
                                    "captcha_code" -> "Characters shown above"
                                    else -> label
                                }
                            }
                            Text(hint, style = Type.body, color = palette.faint)
                        }
                        inner()
                    }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { if (offered != null) contentType = offered },
            )
        }
        if (isPassword) {
            Box(
                Modifier.clip(CircleShape).clickable(role = Role.Button) { revealed = !revealed }.heightIn(min = 36.dp).padding(horizontal = 10.dp),
                Alignment.Center,
            ) { Text(if (revealed) "Hide" else "Show", style = Type.footnoteStrong, color = palette.control) }
        }
    }
}

@Composable
private fun SelectCard(field: NativeField, chosen: String, enabled: Boolean, onPick: (String) -> Unit) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        if (field.name.isNotEmpty()) {
            Text(field.name, style = Type.footnoteStrong, color = palette.secondary, modifier = Modifier.padding(horizontal = 4.dp))
        }
        Card(Modifier.fillMaxWidth()) {
            field.options.forEachIndexed { idx, opt ->
                if (idx > 0) Box(Modifier.fillMaxWidth().padding(start = 18.dp).height(0.7.dp).background(palette.rule))
                val isSelected = opt.value == chosen
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(enabled = enabled, role = Role.RadioButton) { onPick(opt.value) }
                        .semantics { selected = isSelected }
                        .heightIn(min = 54.dp)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    Text(opt.label.ifEmpty { opt.value }, Modifier.weight(1f), style = if (isSelected) Type.subheadStrong else Type.body)
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .border(2.dp, if (isSelected) palette.control else palette.faint, CircleShape),
                        Alignment.Center,
                    ) {
                        if (isSelected) Box(Modifier.size(11.dp).clip(CircleShape).background(palette.control))
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptchaCard(base64Image: String) {
    val bitmap = remember(base64Image) {
        runCatching {
            val bytes = Base64.decode(base64Image, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    bitmap?.let { img ->
        Card(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().padding(14.dp), Alignment.Center) {
                Image(img, "Verification image", Modifier.fillMaxWidth().heightIn(max = 120.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Fit)
            }
        }
    }
}

@Composable
private fun WaitingCard(instructions: String) {
    val palette = LocalPalette.current
    val turn by rememberInfiniteTransition("waiting").animateFloat(
        0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "spin",
    )
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
            Arrangement.spacedBy(16.dp),
            Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(54.dp).drawBehind {
                    val width = 3.dp.toPx()
                    val radius = (size.minDimension - width) / 2
                    drawCircle(palette.track, radius, style = Stroke(width))
                    drawArc(
                        palette.markBrush,
                        turn,
                        105f,
                        false,
                        Offset(width / 2, width / 2),
                        Size(radius * 2, radius * 2),
                        style = Stroke(width, cap = StrokeCap.Round),
                    )
                },
            )
            Text("Waiting for approval", style = Type.headline, align = TextAlign.Center)
            Text(
                instructions.ifEmpty { "Check your notifications on another device where you're logged in to Facebook and approve this login." },
                style = Type.subhead,
                color = palette.secondary,
                align = TextAlign.Center,
            )
        }
    }
}
