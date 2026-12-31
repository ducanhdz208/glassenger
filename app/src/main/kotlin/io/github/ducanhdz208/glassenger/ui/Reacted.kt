package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Reaction
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun shownOn(message: Message, wish: Wish?): List<Reaction> = if (wish == null) message.reactions else message.reactions.withMine(wish.emoji)

/** What the reactions need below a bubble, in pixels. It opens when there is something to land there, and closes behind the last one. */
@Composable
fun roomForPill(message: Message, wish: Wish?): () -> Int {
    val density = LocalDensity.current
    val waits by remember(wish) { derivedStateOf { wish?.flight?.let { it.alone && it.trip.value == 0f } == true } }
    val share = animateFloatAsState(if (shownOn(message, wish).isEmpty() || waits) 0f else 1f, spring(0.92f, 380f, 0.001f), label = "room")
    return remember(density) { { with(density) { (15.dp.toPx() * fontScale.coerceIn(1f, 2f) * share.value).roundToInt() } } }
}

/** Remembers where a finger came down, without taking anything from whoever is below. */
fun Modifier.finger(at: (Offset) -> Unit): Modifier = pointerInput(Unit) { awaitEachGesture { at(awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position) } }

/** A line of the chat lies above its neighbours while a heart flies over it. */
fun Modifier.liftedBy(hearts: Hearts, key: String): Modifier = layout { measurable, constraints ->
    val placed = measurable.measure(constraints)
    layout(placed.width, placed.height) { placed.place(0, 0, if (hearts[key]?.flight != null) 1f else 0f) }
}

/** The reactions on the lower edge of the bubble whose place [modifier] gives, and one's own on its way there. [room] is what lies below the bubble. */
@Composable
fun Reacted(message: Message, wish: Wish?, room: () -> Int, modifier: Modifier, onTap: () -> Unit) {
    val shown = shownOn(message, wish)
    val fresh = remember { shown.isEmpty() } // came after the line was in view
    val ever = remember { booleanArrayOf(false) }.also { if (shown.isNotEmpty()) it[0] = true }[0]
    if (ever) Pill(shown, fresh, message.mine, wish, room, modifier, onTap)
}

private class Slot(val emoji: String, there: Boolean) {
    val name = bare(emoji)
    val state = MutableTransitionState(there)
}

/** Messenger may give an emoji back without the sign for colour. It is still the same one. */
private fun bare(emoji: String) = emoji.replace("\uFE0F", "")

private class Spots {
    var all: LayoutCoordinates? = null
    var own: LayoutCoordinates? = null
}

@Composable
private fun Pill(shown: List<Reaction>, fresh: Boolean, mine: Boolean, wish: Wish?, room: () -> Int, modifier: Modifier, onTap: () -> Unit) {
    val palette = LocalPalette.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val flight = wish?.flight
    val there = remember { Animatable(if (fresh) 0f else 1f, 0.001f) }
    LaunchedEffect(shown.isEmpty()) { if (shown.isEmpty()) there.animateTo(0f, tween(130)) else there.animateTo(1f, spring(0.55f, 600f)) }
    val gone by remember { derivedStateOf { there.value < 0.01f } }
    val none by rememberUpdatedState(shown.isEmpty())

    // Stays what it was while it goes.
    val kept = remember { mutableStateOf(shown) }.apply { if (shown.isNotEmpty()) value = shown }.value
    val slots = remember { mutableStateListOf<Slot>().apply { kept.forPill().forEach { add(Slot(it.emoji, true)) } } }
    remember(kept) {
        val now = kept.forPill().associate { bare(it.emoji) to it.emoji }
        val old = slots.filter { it.state.targetState || it.state.currentState }
        val next = withLeaving(old.map { it.name }, now.keys.toList()).map { name -> old.firstOrNull { it.name == name } ?: Slot(now.getValue(name), false) }
        next.forEach { it.state.targetState = it.name in now }
        if (next != slots.toList()) { slots.clear(); slots.addAll(next) }
    }
    val count = if (flight == null) kept.sumOf { it.count } else flight.counted

    // A little push where it lands.
    val push = remember { Animatable(1f, 0.001f) }
    val landings = wish?.landings ?: 0
    LaunchedEffect(landings) { if (landings > 0) scope.launch { push.animateTo(1f, spring(0.42f, 620f), 4.5f) } }

    val spots = remember { Spots() }
    val small = with(density) { 13.sp.toPx() }
    val large = with(density) { maxOf(LARGE_HEART.toPx(), small * 1.6f) }
    Layout(
        {
            if (!none || !gone) Row(
                Modifier.layoutId(PILL).graphicsLayer {
                    val coming = wish?.flight?.takeIf { it.alone }?.let { openedFor(it.trip.value) } ?: 1f
                    val scale = lerp(0.3f, 1f, there.value) * lerp(0.4f, 1f, coming) * push.value
                    scaleX = scale
                    scaleY = scale
                    alpha = (there.value * 3f).coerceIn(0f, 1f) * (coming * 2f).coerceAtMost(1f)
                }.clip(Capsule()).background(palette.pill).border(1.5.dp, palette.ground, Capsule()).clickable(!none, role = Role.Button, onClick = onTap)
                    .semantics(mergeDescendants = true) {}.padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (slot in slots) key(slot.name) {
                    AnimatedVisibility(
                        slot.state,
                        enter = expandHorizontally(spring(0.9f, 620f), Alignment.CenterHorizontally, false) + scaleIn(spring(0.6f, 620f), 0.3f) + fadeIn(tween(120)),
                        exit = shrinkHorizontally(spring(1f, 700f), Alignment.CenterHorizontally, false) + scaleOut(tween(160), 0.2f) + fadeOut(tween(140)),
                    ) {
                        val own = wish != null && sameEmoji(slot.emoji, wish.emoji)
                        Text(
                            colorEmoji(slot.emoji),
                            Modifier.padding(horizontal = 1.dp).then(if (own) Modifier.onPlaced { spots.own = it } else Modifier)
                                .graphicsLayer { alpha = if (wish?.flight.let { it != null && !it.shared && sameEmoji(it.emoji, slot.emoji) }) 0f else 1f },
                            Type.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                        )
                    }
                }
                val number = remember { mutableIntStateOf(count) }.apply { if (count > 1) intValue = count }.intValue
                AnimatedVisibility(
                    count > 1, enter = expandHorizontally(spring(0.9f, 620f), Alignment.Start) + fadeIn(tween(160)), exit = shrinkHorizontally(spring(1f, 700f), Alignment.Start) + fadeOut(tween(120)),
                ) {
                    AnimatedContent(
                        number, Modifier.padding(start = 3.dp, end = 1.dp),
                        transitionSpec = {
                            val up = if (targetState > initialState) 1 else -1
                            (slideInVertically(spring(0.7f, 520f)) { up * it } + fadeIn(tween(140))) togetherWith (slideOutVertically(tween(160)) { -up * it } + fadeOut(tween(110)))
                        },
                        label = "count",
                    ) { Text("$it", style = Type.caption, color = palette.pillInk) }
                }
            }
            if (flight != null) Text(
                colorEmoji(flight.emoji),
                Modifier.layoutId(HEART).graphicsLayer {
                    if (wish.flight !== flight) { alpha = 0f; return@graphicsLayer } // it has just landed
                    val all = spots.all?.takeIf { it.isAttached } ?: return@graphicsLayer
                    val from = poppingAt(flight.from, Size(all.size.width.toFloat(), all.size.height.toFloat() - room()), large * 0.6f)
                    val share = flight.trip.value
                    val place = spots.own?.takeIf { it.isAttached }?.let { all.localPositionOf(it, it.size.toSize().center) } ?: from
                    val at = along(from, place, share)
                    translationX = at.x - size.width / 2
                    translationY = at.y - size.height / 2
                    val scale = flight.size.value * lerp(1f, small / large, share)
                    scaleX = scale
                    scaleY = scale
                    alpha = (flight.size.value * 3f).coerceIn(0f, 1f)
                }.clearAndSetSemantics {},
                with(density) { Type.caption.copy(fontSize = large.toSp(), lineHeight = (large * 18f / 13f).toSp()) },
                maxLines = 1,
            )
        },
        modifier.onPlaced { spots.all = it },
    ) { parts, constraints ->
        val pill = parts.firstOrNull { it.layoutId == PILL }?.measure(Constraints())
        val heart = parts.firstOrNull { it.layoutId == HEART }?.measure(Constraints())
        layout(constraints.maxWidth, constraints.maxHeight) {
            pill?.let { it.place(pillAt(constraints.maxWidth, it.width, 6.dp.roundToPx(), mine), constraints.maxHeight - it.height) }
            heart?.place(0, 0)
        }
    }
}

private val LARGE_HEART = 58.dp
private const val PILL = "pill"
private const val HEART = "heart"
