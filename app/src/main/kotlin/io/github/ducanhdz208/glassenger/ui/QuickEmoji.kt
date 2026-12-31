package io.github.ducanhdz208.glassenger.ui

import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.Emojis
import io.github.ducanhdz208.glassenger.core.SkinTone
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Corner
import io.github.ducanhdz208.glassenger.ui.parts.Pop
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.launch
import io.github.ducanhdz208.glassenger.ui.parts.LocalUnder
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import kotlinx.coroutines.delay
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateColorAsState
import io.github.ducanhdz208.glassenger.ui.parts.LocalPage
import io.github.ducanhdz208.glassenger.ui.parts.pane

/** Default quick emoji (light skin tone 👍🏻). */
const val LIKE = Emojis.DEFAULT_LIKE

/** After so long the emoji that is held has grown to its next size. */
private val GROWS = longArrayOf(420, 520, 620)

/** One tap sends the emoji of the chat. While it is held it grows, and it is sent as large as it was let go. Pulled away it is not sent. */
@Composable
fun QuickEmoji(emoji: String, onSend: (String, Int) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val size = remember { Animatable(1f) }
    val send by rememberUpdatedState { large: Int ->
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        onSend(emoji, large)
    }
    Box(
        Modifier.size(54.dp).semantics {
            contentDescription = "Send $emoji"
            role = Role.Button
            onClick { send(0); true }
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                var large = 0
                val growing = scope.launch {
                    size.animateTo(0.86f, spring(0.7f, 900f))
                    for (wait in GROWS) {
                        delay(wait)
                        large++
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        size.animateTo(1f + large * 0.75f, spring(0.45f, 380f))
                    }
                }
                var gone = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    // The phone has taken the finger for a gesture of its own, such as a step back from the edge right beside this. Nobody let go here.
                    if (change == null || change.isConsumed) { gone = true; break }
                    if ((change.position - down.position).getDistance() > 90.dp.toPx()) { gone = true; break }
                    change.consume()
                    if (!change.pressed) break
                }
                growing.cancel()
                if (!gone) send(large)
                scope.launch {
                    if (large == 0 && !gone) size.snapTo(1.35f)
                    size.animateTo(1f, spring(0.42f, 420f))
                }
            }
        },
        Alignment.Center,
    ) {
        Text(emoji, Modifier.graphicsLayer { scaleX = size.value; scaleY = size.value; clip = false; transformOrigin = TransformOrigin(0.72f, 0.8f) }, Type.body.copy(fontSize = 23.sp, lineHeight = 30.sp))
    }
}

/** The quick emoji of a chat on a card: a few common ones, and the way to all others. */
@Composable
fun QuickEmojiRow(chosen: String, onChoose: (String) -> Unit) {
    val app = LocalContext.current.glassenger
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val palette = LocalPalette.current
    var all by remember { mutableStateOf(false) }
    val common = remember(settings.skinTone) { Emojis.gridChoices(settings.skinTone).take(6) }
    // The one that holds is always among them, also in another tone.
    fun alike(a: String, b: String) = sameEmoji(Emojis.stripTone(a), Emojis.stripTone(b))
    val shown = if (common.any { alike(it, chosen) }) common.map { if (alike(it, chosen)) chosen else it } else listOf(chosen) + common.dropLast(1)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp).selectableGroup()) {
        for (emoji in shown) Box(
            Modifier.weight(1f).height(48.dp).selectable(sameEmoji(emoji, chosen), null, null, role = Role.RadioButton) { onChoose(emoji) }.semantics { contentDescription = emoji }, Alignment.Center,
        ) {
            val ground by animateColorAsState(if (sameEmoji(emoji, chosen)) palette.fill else Color.Transparent, spring(stiffness = 500f), label = "chosen")
            Box(Modifier.size(40.dp).clip(CircleShape).background(ground), Alignment.Center) {
                Text(colorEmoji(emoji), style = Type.body.copy(fontSize = 24.sp, lineHeight = 30.sp))
            }
        }
        Box(
            Modifier.weight(1f).height(48.dp).clickable(null, null, role = Role.Button) { all = true }.semantics { contentDescription = "All emoji" }, Alignment.Center,
        ) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(palette.fill), Alignment.Center) { Icon(Icons.Plus, null, size = 18.dp, color = palette.control) }
        }
    }
    OverEverything(all) { up -> EmojiSheet(up, { all = false }, "Quick emoji", chosen, onChoose) }
}

/**
 * A window over the whole screen for a sheet that is opened from a part of a page. [content] is told whether it is to be shown, at first
 * not, so that the sheet comes up, and stays until it has gone down again.
 */
@Composable
private fun OverEverything(shown: Boolean, content: @Composable (Boolean) -> Unit) {
    var there by remember { mutableStateOf(false) }
    var up by remember { mutableStateOf(false) }
    LaunchedEffect(shown) {
        if (shown) there = true else {
            up = false
            delay(450)
            there = false
        }
    }
    if (!there) return
    val dark = LocalPalette.current.dark
    Dialog({}, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            // The sheet brings its own dark and its own movement.
            window.setDimAmount(0f)
            window.setWindowAnimations(0)
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            // As under the app itself nothing lies behind the clock and the handle but the page.
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            @Suppress("DEPRECATION") // Android 13 and 14 still paint the bars.
            run { window.statusBarColor = android.graphics.Color.TRANSPARENT; window.navigationBarColor = android.graphics.Color.TRANSPARENT }
            window.isNavigationBarContrastEnforced = false
            WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }
        LaunchedEffect(shown) { up = shown }
        // What the sheet looks through is the page as another window sees it.
        CompositionLocalProvider(LocalUnder provides LocalPage.current) { Box(Modifier.fillMaxSize()) { content(up && shown) } }
    }
}

@Composable
fun EmojiGrid(chosen: String, modifier: Modifier = Modifier, onChoose: (String) -> Unit) {
    val app = LocalContext.current.glassenger
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val palette = LocalPalette.current
    val choices = remember(settings.skinTone) { Emojis.gridChoices(settings.skinTone) }
    val all = remember(chosen, choices) { if (chosen in choices) choices else listOf(chosen) + choices.dropLast(1) }
    Column(modifier, Arrangement.spacedBy(4.dp)) {
        for (row in all.chunked(6)) Row(Modifier.fillMaxWidth()) {
            for (emoji in row) Box(
                Modifier.weight(1f).height(46.dp).selectable(sameEmoji(emoji, chosen), null, null, role = Role.RadioButton) { onChoose(emoji) }, Alignment.Center,
            ) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(if (sameEmoji(emoji, chosen)) palette.fill else Color.Transparent), Alignment.Center) {
                    Text(emoji, style = Type.body.copy(fontSize = 25.sp, lineHeight = 32.sp))
                }
            }
        }
        // Compact skin tone selector (defaults to Light 👍🏻)
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp, end = 4.dp).clip(Capsule()).background(palette.fill.copy(alpha = 0.65f)).padding(horizontal = 4.dp, vertical = 3.dp),
            Arrangement.SpaceEvenly,
            Alignment.CenterVertically,
        ) {
            for (tone in SkinTone.entries) {
                val active = tone == settings.skinTone
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(if (active) palette.card else Color.Transparent)
                        .selectable(active, null, null, role = Role.RadioButton) {
                            app.settings.update { it.copy(skinTone = tone) }
                        }
                        .semantics { contentDescription = "${tone.label} skin tone" },
                    Alignment.Center,
                ) {
                    Text(tone.sample, style = Type.body.copy(fontSize = 18.sp, lineHeight = 22.sp))
                }
            }
        }
    }
}
