package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.ui.parts.LiveOrb
import io.github.ducanhdz208.glassenger.ui.parts.rememberNow

/**
 * The picture of a person travels between the small place in the chat and the large one on the page about it, so that both
 * pages are one thing. [share] is 0 in the chat and 1 on the page.
 */
@Stable
class Hero {
    val progress = Animatable(0f)
    val share: Float get() = progress.value.coerceIn(0f, 1f)
    internal var small by mutableStateOf<Rect?>(null)
    internal var large by mutableStateOf<Rect?>(null)
    internal var header by mutableStateOf<Rect?>(null)

    fun currentRect(): Rect? {
        val from = small ?: return null
        val to = large ?: return null
        if (to.width <= 0f || to.bottom <= 0f) return null
        return lerp(from, to, share)
    }

    val travels: Boolean
        get() {
            val s = share
            val to = large
            return s > 0f && s < 1f && small != null && to != null && to.width > 0f && to.bottom > 0f
        }
}

val LocalHero = staticCompositionLocalOf<Hero?> { null }

/** Marks one of the two places. It is empty while the picture is on its way. */
@Composable
fun Modifier.heroPlace(large: Boolean): Modifier {
    val hero = LocalHero.current ?: return this
    if (large) DisposableEffect(hero) { onDispose { hero.large = null } }
    return onGloballyPositioned { at ->
        val place = Rect(at.positionInRoot(), at.size.toSize())
        if (large) hero.large = place else hero.small = place
    }.graphicsLayer { alpha = if (hero.travels) 0f else 1f }
}

/** The picture on its way. Stays mounted inside the info overlay and transforms in graphicsLayer without recomposition. */
@Composable
fun Travelling(hero: Hero, chat: Chat) {
    val now = rememberNow()
    Box(
        Modifier.graphicsLayer {
            val s = hero.share
            val from = hero.small
            val to = hero.large
            val flying = s > 0f && s < 1f && from != null && to != null && to.width > 0f && to.bottom > 0f
            alpha = if (flying) 1f else 0f
            if (flying) {
                val rect = lerp(from!!, to!!, s)
                translationX = rect.left
                translationY = rect.top
                val scale = rect.width / to.width
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        },
    ) { LiveOrb(chat, LARGE_ORB, now, crossfade = false) }
}

val LARGE_ORB = 96.dp
