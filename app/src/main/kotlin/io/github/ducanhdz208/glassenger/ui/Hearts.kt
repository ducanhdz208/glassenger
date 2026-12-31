package io.github.ducanhdz208.glassenger.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Reaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot

/** One's own reaction on its way: large where the finger was, then small in its place below the message. It is there only once. */
@Stable
class HeartFlight internal constructor(
    val emoji: String,
    /** Where the finger was, or null for the middle of the bubble. */
    internal val from: Offset?,
    /** What the number beside the emoji says until it lands. */
    internal val counted: Int,
    /** Nobody else has reacted, so what it lands in has to come with it. */
    internal val alone: Boolean,
    /** Somebody else has chosen the same one, which stays where it is. */
    internal val shared: Boolean,
) {
    internal val size = Animatable(0f, 0.001f)
    internal val trip = Animatable(0f, 0.001f)
    internal var job: Job? = null
}

/** What a message is to carry of one's own, from the tap until the chat says the same. An empty one takes it back. */
@Stable
class Wish internal constructor(emoji: String, internal var held: String) {
    var emoji by mutableStateOf(emoji)
        internal set
    var flight by mutableStateOf<HeartFlight?>(null)
        internal set
    internal var landings by mutableIntStateOf(0)
    internal var asking = false
}

/**
 * The own reactions in one chat that are flying or not confirmed yet. Whoever changes their mind quickly is asked for only once
 * more: the last wish counts. [motion] ends with the page, [work] goes on after it.
 */
@Stable
class Hearts(private val motion: CoroutineScope, private val work: CoroutineScope, private val ask: suspend (message: String, emoji: String) -> String?, private val tell: (String) -> Unit) {
    private val all = mutableStateMapOf<String, Wish>()

    /** The chat as Messenger has it. */
    internal var chat by mutableStateOf<List<Message>>(emptyList())

    operator fun get(key: String): Wish? = all[key]

    fun chosen(message: Message): String = all[message.key]?.emoji ?: message.reactions.mine

    fun react(message: Message, emoji: String, at: Offset? = null) {
        val before = all[message.key].let { if (it == null) message.reactions else message.reactions.withMine(it.emoji) }
        val others = before.withMine("")
        val wish = all.getOrPut(message.key) { Wish(emoji, message.reactions.mine) }
        wish.emoji = emoji
        if (emoji.isEmpty()) leave(wish) else fly(wish, HeartFlight(emoji, at, before.sumOf { it.count }, others.isEmpty(), others.any { sameEmoji(it.emoji, emoji) }))
        if (!wish.asking) send(message, wish)
    }

    private fun send(message: Message, wish: Wish) {
        wish.asking = true
        work.launch {
            var sent: String
            var problem: String?
            do {
                sent = wish.emoji
                problem = ask(message.id, sent)
                if (problem == null) wish.held = sent
            } while (wish.emoji != sent)
            wish.asking = false
            if (problem != null) {
                wish.emoji = wish.held
                leave(wish)
                tell(problem)
            }
            // From here on the chat is right. It is given a moment to say so, or the emoji would go and come again.
            withTimeoutOrNull(PATIENCE) { snapshotFlow { chat.firstOrNull { it.key == message.key }?.reactions?.mine }.first { it != null && sameEmoji(it, wish.emoji) } }
            withTimeoutOrNull(PATIENCE) { snapshotFlow { wish.flight }.first { it == null } }
            if (!wish.asking && all[message.key] === wish) all.remove(message.key)
        }
    }

    private fun fly(wish: Wish, flight: HeartFlight) {
        wish.flight?.job?.cancel()
        // Who has switched off animations sees it in its place at once.
        wish.flight = flight.takeIf { ValueAnimator.areAnimatorsEnabled() } ?: return
        flight.job = motion.launch {
            launch { flight.size.animateTo(1f, spring(0.48f, 420f)) }
            animate(0f, 1f, animationSpec = tween(POP, easing = LinearEasing)) { _, _ -> }
            flight.trip.animateTo(1f, tween(TRIP, easing = CubicBezierEasing(0.5f, 0f, 0.3f, 1f)))
            wish.landings++
            wish.flight = null
        }
    }

    /** It goes where it is just now. */
    private fun leave(wish: Wish) {
        val flight = wish.flight ?: return
        flight.job?.cancel()
        flight.job = motion.launch {
            flight.size.animateTo(0f, tween(170))
            if (wish.flight === flight) wish.flight = null
        }
    }

    private companion object {
        const val POP = 330
        const val TRIP = 380
        const val PATIENCE = 4_000L
    }
}

val LocalHearts = staticCompositionLocalOf<Hearts?> { null }

/** One's own among the reactions, or nothing. */
val List<Reaction>.mine: String get() = firstOrNull { it.mine }?.emoji.orEmpty()

/** The same reactions with [emoji] as one's own, in the order in which the engine gives them: a new one comes last. */
fun List<Reaction>.withMine(emoji: String): List<Reaction> {
    if (sameEmoji(mine, emoji)) return this
    val others = mapNotNull { if (!it.mine) it else if (it.count > 1) it.copy(count = it.count - 1, mine = false) else null }
    if (emoji.isEmpty()) return others
    val same = others.indexOfFirst { sameEmoji(it.emoji, emoji) }
    return if (same < 0) others + Reaction(emoji, mine = true) else others.mapIndexed { index, one -> if (index == same) one.copy(count = one.count + 1, mine = true) else one }
}

/** There is room for [most] emoji. One's own is always among them. */
fun List<Reaction>.forPill(most: Int = 3): List<Reaction> {
    val first = take(most)
    val own = firstOrNull { it.mine } ?: return first
    return if (own in first) first else first.dropLast(1) + own
}

/** The emoji [now], and between them those that are just leaving, each where it was. */
fun withLeaving(before: List<String>, now: List<String>): List<String> {
    val all = now.toMutableList()
    before.forEachIndexed { index, one -> if (one !in now) all.add(if (index == 0) 0 else all.indexOf(before[index - 1]) + 1, one) }
    return all
}

/** The middle of a large emoji that reaches [reach] to each side: where the finger was, but inside the bubble where that is large enough. */
fun poppingAt(finger: Offset?, bubble: Size, reach: Float): Offset {
    fun inside(at: Float?, length: Float) = if (at == null || length <= 2 * reach) length / 2 else at.coerceIn(reach, length - reach)
    return Offset(inside(finger?.x, bubble.width), inside(finger?.y, bubble.height))
}

/** The way from the bubble to the pill, in a low bow. */
fun along(from: Offset, to: Offset, share: Float): Offset {
    val way = to - from
    return from + way * share - Offset(0f, hypot(way.x, way.y) * 0.22f * 4 * share * (1 - share))
}

/** How much of the pill is there while the emoji for which it comes is still flying: nothing at first, all when it lands. */
fun openedFor(share: Float): Float = ((share - 0.8f) / 0.2f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** The left edge of the pill: [inset] from the inner corner of the bubble. Where the bubble is too short for it, it grows away from the edge of the screen. */
fun pillAt(bubble: Int, pill: Int, inset: Int, mine: Boolean): Int = if (mine) minOf(inset, bubble - pill) else maxOf(bubble - pill - inset, 0)
