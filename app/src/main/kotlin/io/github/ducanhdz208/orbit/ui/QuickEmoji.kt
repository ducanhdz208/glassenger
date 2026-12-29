package io.github.ducanhdz208.orbit.ui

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
import io.github.ducanhdz208.orbit.core.Emojis
import io.github.ducanhdz208.orbit.core.SkinTone
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Corner
import io.github.ducanhdz208.orbit.ui.parts.Pop
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.launch

/** Default quick emoji (light skin tone 👍🏻). */
const val LIKE = Emojis.DEFAULT_LIKE

/** One tap sends the emoji of the chat. Holding it offers others. */
@Composable
fun QuickEmoji(emoji: String, onSend: (String) -> Unit, onChange: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val size = remember { Animatable(1f) }
    var choosing by remember { mutableStateOf(false) }
    Box(
        Modifier.size(54.dp).combinedClickable(
            null, null, role = Role.Button, onLongClickLabel = "Choose another emoji",
            onLongClick = { choosing = true },
        ) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            onSend(emoji)
            scope.launch {
                size.snapTo(1.35f)
                size.animateTo(1f, spring(0.42f, 420f))
            }
        }.semantics { contentDescription = "Send $emoji" },
        Alignment.Center,
    ) {
        Text(emoji, Modifier.graphicsLayer { scaleX = size.value; scaleY = size.value; clip = false }, Type.body.copy(fontSize = 23.sp, lineHeight = 30.sp))
        val palette = LocalPalette.current
        val place = with(LocalDensity.current) { remember { Corner(right = true, below = false, gap = -(4.dp.roundToPx())) } }
        Pop(choosing, { choosing = false }, place, TransformOrigin(0.92f, 1f)) {
            Column(
                Modifier.shadow(18.dp, RoundedRectangle(24.dp)).clip(RoundedRectangle(24.dp)).background(if (palette.dark) palette.pressed else palette.ground).width(308.dp).padding(8.dp),
            ) { EmojiGrid(emoji) { choosing = false; onChange(it) } }
        }
    }
}

@Composable
fun EmojiGrid(chosen: String, modifier: Modifier = Modifier, onChoose: (String) -> Unit) {
    val app = LocalContext.current.orbit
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
