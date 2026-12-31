package io.github.ducanhdz208.glassenger.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ducanhdz208.glassenger.core.Format
import io.github.ducanhdz208.glassenger.core.Links
import io.github.ducanhdz208.glassenger.core.Mention
import io.github.ducanhdz208.glassenger.core.Mentions
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.ownBubble
import io.github.ducanhdz208.glassenger.ui.theme.ownWords
import io.github.ducanhdz208.glassenger.ui.theme.theirBubble
import kotlinx.coroutines.withTimeoutOrNull

/** Goes to somebody who is named in a message, or null where that leads nowhere. */
val LocalMention = staticCompositionLocalOf<((Mention) -> Unit)?> { null }

private val underlined = TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))

/** Where it is not known who was named, what looks like a name behind an @ stands out a little. */
private val guessed = Regex("(?<=^|\\s)@[\\p{L}\\p{N}_.-]+(?:\\s+[\\p{L}\\p{N}_.-]+)?")

private val emphasised = SpanStyle(fontWeight = FontWeight.SemiBold)

/**
 * The words as they are shown: the signs of [Format] turned into what they stand for, addresses that can be tapped, and those of
 * [mentions] who are named. [color] is that of the words.
 */
private fun dress(text: String, mentions: List<Mention>, color: Color, onLink: (String) -> Unit, onMention: ((Mention) -> Unit)?): List<Pair<Format.Kind, AnnotatedString>> {
    val links = Links.find(text)
    val named = Mentions.where(text, mentions)
    return Format.read(text, links.map { it.range } + named.map { it.first }).map { block ->
        block.kind to buildAnnotatedString {
            append(block.text)
            for (span in block.spans) {
                val style = when (span.style) {
                    Format.Style.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                    Format.Style.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                    Format.Style.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                    Format.Style.CODE -> SpanStyle(fontFamily = FontFamily.Monospace, background = color.copy(alpha = 0.14f))
                }
                addStyle(style, span.range.first, span.range.last + 1)
            }
            val taken = ArrayList<IntRange>()
            for (link in links) {
                val at = block.shown(link.range) ?: continue
                taken += at
                addLink(LinkAnnotation.Url(link.target, underlined) { onLink(link.target) }, at.first, at.last + 1)
            }
            for ((typed, who) in named) {
                val at = block.shown(typed) ?: continue
                addStyle(emphasised, at.first, at.last + 1)
                if (!who.everyone && onMention != null && block.kind != Format.Kind.CODE) addLink(LinkAnnotation.Clickable(who.id) { onMention(who) }, at.first, at.last + 1)
            }
            if (mentions.isEmpty() && '@' in block.text && block.kind != Format.Kind.CODE) {
                for (hit in guessed.findAll(block.text)) {
                    if (taken.none { hit.range.first <= it.last && hit.range.last >= it.first }) addStyle(emphasised, hit.range.first, hit.range.last + 1)
                }
            }
        }
    }
}

/** The words of a message in their bubble, or large and without one where they are only emoji. */
@Composable
internal fun Words(message: Message, shape: Shape, onMenu: () -> Unit) {
    val palette = LocalPalette.current
    val large = remember(message.text) { Talk.isEmojiOnly(message.text) }
    val color = if (message.mine && !large) ownWords.second else palette.ink
    val onMention = LocalMention.current
    val context = LocalContext.current
    val blocks = remember(message.text, message.mentions, color, onMention) { dress(message.text, message.mentions, color, { openLink(context, it) }, onMention) }
    if (large) {
        val size = when (message.big) { 0 -> 34.sp; 1 -> 48.sp; 2 -> 72.sp; else -> 104.sp }
        BasicText(message.text, Modifier.padding(horizontal = 4.dp), style = Type.body.copy(fontSize = size, lineHeight = size * 1.24f, color = color))
        return
    }
    val surface = if (message.mine) Modifier.clip(shape).ownBubble() else Modifier.clip(shape).theirBubble()
    val tapped = remember(blocks) { blocks.any { it.second.hasLinkAnnotations(0, it.second.length) } }
    val bubble = surface.heldAt(links = tapped, onMenu).padding(horizontal = 14.dp, vertical = 9.dp)
    val style = Type.message.copy(color = color)
    val only = blocks.singleOrNull()
    if (only != null && only.first == Format.Kind.WORDS) {
        BasicText(only.second, bubble, style = style)
        return
    }
    Column(bubble, Arrangement.spacedBy(6.dp)) {
        for ((kind, words) in blocks) when (kind) {
            Format.Kind.WORDS -> BasicText(words, style = style)
            Format.Kind.QUOTE -> BasicText(
                words,
                Modifier.drawBehind { drawRoundRect(color.copy(alpha = 0.45f), size = Size(3.dp.toPx(), size.height), cornerRadius = CornerRadius(1.5.dp.toPx())) }.padding(start = 11.dp),
                style = style.copy(color = color.copy(alpha = 0.78f)),
            )
            Format.Kind.CODE -> BasicText(
                words,
                Modifier.drawBehind { drawRoundRect(color.copy(alpha = 0.12f), cornerRadius = CornerRadius(10.dp.toPx())) }.padding(horizontal = 10.dp, vertical = 7.dp),
                style = style.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 19.sp),
            )
        }
    }
}

/** A link takes the finger for itself, and a message may be nothing but one. Held, it is the message that is meant. */
@Composable
private fun Modifier.heldAt(links: Boolean, onHold: () -> Unit): Modifier {
    if (!links) return this
    val haptics = LocalHapticFeedback.current
    val hold by rememberUpdatedState(onHold)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!down.isConsumed) return@awaitEachGesture // beside the links, where the message feels it itself
            val over = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                do {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                } while (change != null && change.pressed && !change.isConsumed && (change.position - down.position).getDistance() < viewConfiguration.touchSlop)
            }
            if (over != null) return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            hold()
            // Letting go must not open the link then.
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}
