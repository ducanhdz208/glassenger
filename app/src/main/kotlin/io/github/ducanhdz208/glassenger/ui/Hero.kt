package io.github.ducanhdz208.glassenger.ui

import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.ui.parts.Orb

/**
 * The picture of a person travels between the small place in the chat and the large one on the page about it, so that both
 * pages are one thing. [share] is 0 in the chat and 1 on the page.
 */
@Stable
class Hero {
    var share by mutableFloatStateOf(0f)
    internal var small by mutableStateOf<Rect?>(null)
    internal var large by mutableStateOf<Rect?>(null)

    val travels: Boolean get() = share > 0f && share < 1f && small != null && large != null
}

val LocalHero = staticCompositionLocalOf<Hero?> { null }

/** Marks one of the two places. It is empty while the picture is on its way. */
@Composable
fun Modifier.heroPlace(large: Boolean): Modifier {
    val hero = LocalHero.current ?: return this
    return onGloballyPositioned { at ->
        val place = Rect(at.positionInRoot(), at.size.toSize())
        if (large) hero.large = place else hero.small = place
    }.graphicsLayer { alpha = if (hero.travels) 0f else 1f }
}

/** The picture on its way. */
@Composable
fun Travelling(hero: Hero, chat: Chat) {
    if (!hero.travels) return
    val from = hero.small ?: return
    val to = hero.large ?: return
    Orb(
        chat, LARGE_ORB,
        Modifier.offset { lerp(from, to, hero.share).let { IntOffset(it.left.toInt(), it.top.toInt()) } }.graphicsLayer {
            val scale = lerp(from, to, hero.share).width / to.width
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        },
    )
}

val LARGE_ORB = 96.dp
