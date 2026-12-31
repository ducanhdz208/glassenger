package io.github.ducanhdz208.glassenger.ui.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Wave
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.ownBubbleBrush
import io.github.ducanhdz208.glassenger.ui.theme.ownWords
import io.github.ducanhdz208.glassenger.ui.theme.spoken

/** A voice message: a button, how loud it is as a line of bars that one can wind through, its time, and how fast it goes. */
@Composable
fun VoiceBubble(message: Message, shape: Shape, onMenu: () -> Unit, onFrom: (Float) -> Unit, onToggle: () -> Unit) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val voices = app.voices
    val progress by app.messenger.progress.collectAsStateWithLifecycle()
    val mine = message.mine
    val here = voices.current == message.key
    val ink = if (mine) ownWords.second else palette.ink
    val lit = if (mine) ownWords.second else spoken
    val length = if (here && voices.length > 0) voices.length else message.duration
    // Longer messages are longer here too, up to the width of a picture.
    val bars = (18 + (message.duration / 1000).toInt()).coerceIn(20, 34)
    val wave = message.wave.ifEmpty { voices.drawn[message.key].orEmpty() }
    val heights = remember(wave, bars) { Wave.bars(wave, bars).ifEmpty { Wave.calm(bars) } }
    Row(
        Modifier.clip(shape).background(if (mine) ownBubbleBrush else SolidColor(palette.bubble)).padding(start = 6.dp, end = if (here) 8.dp else 14.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 50.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        PlayButton(
            here && voices.playing, if (voices.loading == message.key) progress[message.id] ?: -1 else progress[message.id].takeIf { message.state == Message.SENDING }, lit, if (mine) ownWords.first else palette.bubble, 40.dp,
            if (here && voices.playing) "Pause the voice message" else "Play the voice message", onMenu, onToggle,
        )
        WaveLine(heights, { if (here && voices.length > 0) voices.at / voices.length.toFloat() else 0f }, lit, Modifier.weight(1f, fill = false).width((bars * 4.5f).dp).height(28.dp), voices::seek.takeIf { here }, onFrom.takeIf { message.state == Message.SENT }, onMenu)
        val time = if (here && voices.length > 0) Measure.clock(voices.at) else if (length > 0) Measure.clock(length) else "Voice"
        Text(time, style = Type.footnote.copy(fontFeatureSettings = "tnum"), color = ink.copy(alpha = 0.88f), maxLines = 1)
        AnimatedVisibility(here, enter = expandHorizontally(spring(0.86f, 560f)) + fadeIn(), exit = shrinkHorizontally(spring(1f, 700f)) + fadeOut()) { Speed(voices, ink) }
    }
}

@Composable
internal fun Speed(voices: Voices, ink: Color) = Box(
    Modifier.widthIn(min = 42.dp).heightIn(min = 44.dp).clickable(null, null, role = Role.Button, onClick = voices::faster).semantics { contentDescription = "Speed" }, Alignment.Center,
) {
    Text(
        (if (voices.speed == 1.5f) "1.5" else "${voices.speed.toInt()}") + "×",
        Modifier.clip(CircleShape).background(ink.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 4.dp), Type.footnoteStrong, ink, maxLines = 1,
    )
}

/** Play and pause in a filled circle. [share] is how much was loaded, null when nothing is on its way; then a tap stops that. */
@Composable
internal fun PlayButton(playing: Boolean, share: Int?, ground: Color, sign: Color, size: Dp, says: String, onHold: (() -> Unit)?, onTap: () -> Unit) = Box(
    Modifier.size(size.coerceAtLeast(42.dp)).combinedClickable(null, null, role = Role.Button, onLongClick = onHold, onClick = onTap).semantics { contentDescription = if (share != null) "Stop" else says },
    Alignment.Center,
) {
    Box(Modifier.size(size - 2.dp).clip(CircleShape).background(ground), Alignment.Center) {
        Crossfade(if (share != null) 2 else if (playing) 1 else 0, animationSpec = tween(150), label = "sign") { now ->
            Box(Modifier.size(size - 2.dp), Alignment.Center) {
                Icon(
                    if (now == 2) Icons.Cross else if (now == 1) Icons.Pause else Icons.Play,
                    null,
                    modifier = Modifier.absoluteOffset(x = if (now == 0) 0.75.dp else 0.dp),
                    size = when (now) {
                        2 -> size * 0.34f
                        1 -> size * 0.48f
                        else -> size * 0.54f
                    },
                    color = sign,
                )
            }
        }
    }
    if (share != null) Ring(share, ground, Modifier.size(size + 2.dp))
}

/** How far something has come. Where nobody knows, it goes round. */
@Composable
fun Ring(share: Int, color: Color, modifier: Modifier = Modifier, width: Dp = 2.5.dp) {
    val turn by rememberInfiniteTransition("ring").animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), "turn")
    val shown by animateFloatAsState(if (share < 0) 0.22f else (share / 100f).coerceIn(0.03f, 1f), spring(1f, 220f), label = "share")
    Canvas(modifier) {
        val line = Stroke(width.toPx(), cap = StrokeCap.Round)
        val inset = width.toPx() / 2
        val box = Size(size.width - 2 * inset, size.height - 2 * inset)
        drawArc(color.copy(alpha = color.alpha * 0.25f), 0f, 360f, false, Offset(inset, inset), box, style = line)
        drawArc(color, (if (share < 0) turn else 0f) - 90f, 360f * shown, false, Offset(inset, inset), box, style = line)
    }
}

/** The bars. What was heard is lit. With [onSeek] a finger winds through them; with only [onFrom] a tap begins at that place, and drawing across them stays free for an answer. */
@Composable
fun WaveLine(heights: List<Float>, share: () -> Float, color: Color, modifier: Modifier = Modifier, onSeek: ((Float) -> Unit)? = null, onFrom: ((Float) -> Unit)? = null, onHold: (() -> Unit)? = null) = Box(
    modifier.then(
        if (onSeek == null) if (onFrom == null) Modifier else Modifier.pointerInput(onFrom) { detectTapGestures(onLongPress = { onHold?.invoke() }) { onFrom(it.x / size.width) } }
        else Modifier.pointerInput(onSeek) { detectTapGestures(onLongPress = { onHold?.invoke() }) { onSeek(it.x / size.width) } }.pointerInput(onSeek) {
            detectHorizontalDragGestures { change, _ ->
                change.consume()
                onSeek(change.position.x / size.width)
            }
        }.semantics {
            contentDescription = "Position in the voice message"
            progressBarRangeInfo = ProgressBarRangeInfo(share().coerceIn(0f, 1f), 0f..1f)
            setProgress { onSeek(it); true }
        },
    ),
) {
    Canvas(Modifier.fillMaxSize()) {
        if (heights.isEmpty()) return@Canvas
        val step = size.width / heights.size
        val wide = (step * 0.56f).coerceAtMost(3.dp.toPx())
        val at = share() * heights.size
        heights.forEachIndexed { index, value ->
            val high = (size.height * value).coerceAtLeast(wide)
            // The bar that is being heard fills up instead of changing at once.
            val heard = (at - index).coerceIn(0f, 1f)
            drawRoundRect(
                Brush.verticalGradient(listOf(color, color)), Offset(index * step + (step - wide) / 2, (size.height - high) / 2), Size(wide, high), CornerRadius(wide / 2), alpha = 0.36f + 0.64f * heard,
            )
        }
    }
}
