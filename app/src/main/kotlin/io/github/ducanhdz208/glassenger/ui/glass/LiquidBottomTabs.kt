/*
 * From the sample components of Backdrop, https://github.com/Kyant0/AndroidLiquidGlass
 * Copyright Kyant. Licensed under the Apache License, Version 2.0
 * (assets/licenses/Apache-2.0.txt). Changed: colours from the app's palette, the pill runs to
 * a finger anywhere on the bar and not only to one that grabs it, the bar is clearer, it can be lower, and it can stand upright.
 */
package io.github.ducanhdz208.glassenger.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** [height] is how thick the bar is. An [upright] one is as long as its [modifier] makes it high. */
@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    height: Dp = 64.dp,
    containerColor: Color = LocalPalette.current.glass.copy(alpha = 0.42f),
    onTap: (index: Int) -> Unit = {}, // at once, and also for the tab that is shown already
    upright: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = LocalPalette.current
    val plain = backdrop is PlainBackdrop
    val isLightTheme = !palette.dark
    val accentColor = palette.ink
    val share = height / 64.dp // the light bends as much as the bar is high
    val told by rememberUpdatedState(onTabSelected)
    val taps by rememberUpdatedState(onTap)

    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(
        modifier,
        contentAlignment = if (upright) Alignment.TopCenter else Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val length = if (upright) constraints.maxHeight else constraints.maxWidth
        val tabLength = with(density) {
            (length.toFloat() - 8f.dp.toPx()) / tabsCount
        }
        // Along the bar, and across it.
        fun Modifier.long() = if (upright) fillMaxHeight() else fillMaxWidth()
        fun Modifier.thick(size: Dp) = if (upright) width(size) else height(size)

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, length) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / length).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = upright || LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        var currentIndex by remember(selectedTabIndex) {
            mutableIntStateOf(selectedTabIndex())
        }
        val dampedDragAnimation = remember(animationScope) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f
            )
        }
        LaunchedEffect(selectedTabIndex) {
            snapshotFlow { selectedTabIndex() }
                .collectLatest { index ->
                    currentIndex = index
                }
        }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentIndex }
                .drop(1)
                .collectLatest { index ->
                    dampedDragAnimation.animateToValue(index.toFloat())
                    told(index)
                    dampedDragAnimation.rests()
                }
        }

        val interactiveHighlight = remember(animationScope, tabLength, upright) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, offset ->
                    val along = (dampedDragAnimation.value + 0.5f) * tabLength
                    if (upright) Offset(size.width / 2f, along + panelOffset)
                    else Offset((if (isLtr) along else size.width - along) + panelOffset, size.height / 2f)
                }
            )
        }

        val ends = if (upright) Modifier.padding(vertical = 4f.dp) else Modifier.padding(horizontal = 4f.dp)

        // The finger holds the pill: it runs to the tab that is touched, follows, and stays where it is let go.
        val gestures = Modifier.pointerInput(dampedDragAnimation, length, tabsCount, isLtr, upright) {
            fun Offset.along() = if (upright) y else x
            val places = TabPlaces((if (upright) size.height else size.width).toFloat(), 4f.dp.toPx(), tabsCount, isLtr)
            var from = 0f
            var slides = false
            fun letGo(index: Int) {
                currentIndex = index
                dampedDragAnimation.animateToValue(index.toFloat())
                animationScope.launch { offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f)) }
            }
            inspectDragGestures(
                onDragStart = { down ->
                    from = down.position.along()
                    slides = false
                    dampedDragAnimation.press()
                    dampedDragAnimation.updateValue(places.tabAt(from).toFloat())
                },
                onDragEnd = { up ->
                    val index = places.tabAt(up.position.along())
                    taps(index)
                    letGo(index)
                },
                // Android took the finger away, for example to go to the home screen. Nothing was chosen.
                onDragCancel = { letGo(currentIndex) }
            ) { change, dragAmount ->
                if (abs(change.position.along() - from) > viewConfiguration.touchSlop) slides = true
                if (slides) {
                    dampedDragAnimation.updateValue(places.pillAt(change.position.along()))
                    animationScope.launch { offsetAnimation.snapTo(offsetAnimation.value + dragAmount.along()) }
                }
            }
        }

        Along(
            upright,
            Modifier
                .graphicsLayer {
                    if (upright) translationY = panelOffset else translationX = panelOffset
                }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
                    effects = {
                        if (!plain) {
                            vibrancy()
                            blur(BAR_BLUR.dp.toPx())
                            lens(24f.dp.toPx() * share, 28f.dp.toPx() * share)
                        }
                    },
                    layerBlock = {
                        val progress = dampedDragAnimation.pressProgress
                        val scale = lerp(1f, 1f + 16f.dp.toPx() / size.maxDimension, progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = { drawRect(containerColor) }
                )
                .then(interactiveHighlight.modifier)
                .thick(height)
                .long()
                .padding(4f.dp),
            content
        )

        CompositionLocalProvider(
            LocalLiquidBottomTabScale provides {
                lerp(1f, 1.2f, dampedDragAnimation.pressProgress)
            }
        ) {
            Along(
                upright,
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer {
                        if (upright) translationY = panelOffset else translationX = panelOffset
                    }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule() },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            if (!plain) {
                                vibrancy()
                                blur(BAR_BLUR.dp.toPx())
                                if (progress > 0f) lens(
                                    24f.dp.toPx() * progress * share,
                                    24f.dp.toPx() * progress * share
                                )
                            }
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = progress)
                        },
                        onDrawSurface = { drawRect(containerColor) }
                    )
                    .then(interactiveHighlight.modifier)
                    .thick(height - 8f.dp)
                    .long()
                    .then(ends)
                    .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                content
            )
        }

        Box(
            Modifier
                .then(ends)
                .graphicsLayer {
                    val along = dampedDragAnimation.value * tabLength
                    if (upright) translationY = along + panelOffset
                    else translationX = (if (isLtr) along else size.width - along - tabLength) + panelOffset
                }
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { Capsule() },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        if (progress > 0f) lens(
                            10f.dp.toPx() * progress * share,
                            14f.dp.toPx() * progress * share,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        val progress = dampedDragAnimation.pressProgress
                        Highlight.Default.copy(alpha = progress)
                    },
                    shadow = {
                        val progress = dampedDragAnimation.pressProgress
                        Shadow(alpha = progress)
                    },
                    innerShadow = {
                        val progress = dampedDragAnimation.pressProgress
                        InnerShadow(
                            radius = 8f.dp * progress,
                            alpha = progress
                        )
                    },
                    layerBlock = {
                        scaleX = dampedDragAnimation.scaleX
                        scaleY = dampedDragAnimation.scaleY
                        val velocity = dampedDragAnimation.velocity / 10f
                        // It grows long on its way, and thin.
                        val long = 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        val thin = 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                        if (upright) { scaleY /= long; scaleX *= thin } else { scaleX /= long; scaleY *= thin }
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        drawRect(
                            if (isLightTheme) Color.Black.copy(0.1f)
                            else Color.White.copy(0.1f),
                            alpha = 1f - progress
                        )
                        drawRect(Color.Black.copy(alpha = 0.03f * progress))
                    }
                )
                .thick(height - 8f.dp)
                .then(if (upright) Modifier.fillMaxHeight(1f / tabsCount) else Modifier.fillMaxWidth(1f / tabsCount))
        )

        // Lies over everything, so that a touch counts wherever it lands. The tabs below still speak to TalkBack.
        Box(
            Modifier
                .matchParentSize()
                .then(interactiveHighlight.gestureModifier)
                .then(gestures)
        )
    }
}

/** Shares the length out evenly, beside each other or one below the other. */
@Composable
private fun Along(upright: Boolean, modifier: Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { tabs, limits ->
    val width = limits.maxWidth
    val height = limits.maxHeight
    val count = tabs.size.coerceAtLeast(1)
    val placed = tabs.map { it.measure(if (upright) Constraints.fixed(width, height / count) else Constraints.fixed(width / count, height)) }
    layout(width, height) {
        placed.forEachIndexed { index, tab -> if (upright) tab.place(0, height * index / count) else tab.placeRelative(width * index / count, 0) }
    }
}

/** Just enough for the names of the tabs to be read over a line of text. */
private const val BAR_BLUR = 4f
