package io.github.ducanhdz208.glassenger.ui.parts

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.ui.theme.tintOf
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.network.HttpException
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.ducanhdz208.glassenger.call.CallBrowser
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Scrub
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Tint
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** A person, or a group: a ball in the colour of the chat, or the picture. A group has a ring around it. */
@Composable
fun Orb(chat: Chat, size: Dp, modifier: Modifier = Modifier, lit: Boolean = false, crossfade: Boolean = true) {
    val tint = tintOf(chat.id)
    val palette = LocalPalette.current
    val app = LocalContext.current.glassenger
    // First the one that another orb has loaded already: trying a dead address before it would show the initials for a moment.
    val pictures = remember(chat.picture, chat.spare) {
        val known = SingletonImageLoader.get(app).memoryCache
        listOf(chat.picture, chat.spare).filter { it.isNotEmpty() }.distinct().sortedByDescending { known?.get(MemoryCache.Key(pictureKey(it))) != null }
    }
    var dead by remember(pictures) { mutableIntStateOf(0) }
    val picture = pictures.getOrNull(dead)
    // Without a network no picture comes, and that says nothing about its address.
    var missed by remember(pictures) { mutableStateOf(false) }
    if (missed) LaunchedEffect(pictures) {
        app.messenger.link.map { it.state }.distinctUntilChanged().drop(1).first { it == Link.ONLINE }
        missed = false
        dead = 0
    }
    if (picture == null && chat.group && chat.faces.size > 1) return Faces(chat.faces, size, modifier, lit, crossfade)
    Box(
        modifier.size(size).drawBehind {
            if (!lit) return@drawBehind
            // Light falls off softly around somebody who has written. No blur: this is drawn for many orbs.
            val reach = this.size.minDimension * 0.86f
            // On a light ground a deep colour would look like a shadow.
            val light = if (palette.dark) tint.pale else lerp(tint.to, Color.White, 0.3f)
            val strength = if (palette.dark) 0.55f else 0.62f
            drawCircle(
                Brush.radialGradient(
                    0.52f to light.copy(alpha = strength), 0.72f to light.copy(alpha = strength * 0.3f), 1f to light.copy(alpha = 0f), radius = reach,
                ),
                reach,
            )
        },
        Alignment.Center,
    ) {
        val inset = if (chat.group) size * 0.085f else 0.dp
        if (chat.group) Box(
            Modifier.fillMaxSize().drawBehind {
                val width = 1.75.dp.toPx()
                drawCircle(Brush.linearGradient(listOf(tint.from, tint.to)), (this.size.minDimension - width) / 2, style = Stroke(width))
            },
        )
        Box(Modifier.padding(inset).fillMaxSize().clip(CircleShape).ball(tint), Alignment.Center) {
            BasicInitials(chat.title, size)
            if (picture != null) AsyncImage(
                rememberPicture(picture, crossfade), null, Modifier.fillMaxSize(),
                onError = {
                    // The process of calls draws this too, and must never open the engine a second time. So the messenger is asked for only here and above.
                    if (!CallBrowser.isHere()) {
                        app.messenger.noPicture(chat.id, "${reason(it.result.throwable)} at ${Scrub.site(picture)}, ${pictures.size - dead - 1} more to try")
                        if (it.result.throwable !is HttpException) missed = true
                    }
                    dead++
                },
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** A group without a picture: two of the people in it. */
@Composable
private fun Faces(faces: List<String>, size: Dp, modifier: Modifier, lit: Boolean, crossfade: Boolean) {
    val palette = LocalPalette.current
    Box(
        modifier.size(size).drawBehind {
            if (!lit) return@drawBehind
            val reach = this.size.minDimension * 0.82f
            val light = palette.mark[palette.mark.size / 2]
            drawCircle(Brush.radialGradient(0.4f to light.copy(alpha = 0.5f), 1f to light.copy(alpha = 0f), radius = reach), reach)
        },
    ) {
        AsyncImage(
            rememberPicture(faces[1], crossfade), null, Modifier.align(Alignment.TopEnd).size(size * 0.66f).clip(CircleShape).background(palette.fill), contentScale = ContentScale.Crop,
        )
        AsyncImage(
            rememberPicture(faces[0], crossfade), null,
            Modifier.align(Alignment.BottomStart).size(size * 0.7f).clip(CircleShape).background(palette.ground).padding(2.dp).clip(CircleShape).background(palette.fill),
            contentScale = ContentScale.Crop,
        )
    }
}

private fun reason(problem: Throwable): String =
    if (problem is HttpException) "HTTP ${problem.response.code}" else problem.javaClass.simpleName

/** A ball under a soft light from the upper left. */
fun Modifier.ball(tint: Tint): Modifier = ball(listOf(tint.from, tint.to))

fun Modifier.ball(colors: List<Color>): Modifier = background(Brush.linearGradient(colors)).drawWithContent {
    drawRect(
        Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.34f), 1f to Color.Transparent,
            center = Offset(size.width * 0.3f, size.height * 0.2f), radius = size.minDimension * 0.62f,
        ),
    )
    drawContent()
}

@Composable
private fun BasicInitials(name: String, size: Dp) {
    val initials = remember(name) {
        name.split(' ').filter { it.firstOrNull()?.isLetterOrDigit() == true }.let { words ->
            listOfNotNull(words.firstOrNull(), words.drop(1).lastOrNull()).joinToString("") { it.take(1).uppercase() }
        }
    }
    // Grows with the orb and not with the phone's font size: it is a picture, and the name stands below.
    val scale = LocalContext.current.resources.configuration.fontScale
    Text(
        initials, Modifier.clearAndSetSemantics {}, Type.headline.copy(fontSize = (size.value * 0.34f / scale).sp, lineHeight = 1.em),
        Color.White, maxLines = 1,
    )
}

/** Facebook's addresses change every few days while the picture stays the same, so the changing part is no part of the key. */
private fun pictureKey(url: String) = url.substringBefore('?')

@Composable
fun rememberPicture(url: String, crossfade: Boolean = true): ImageRequest {
    val context = LocalContext.current
    return remember(url, crossfade) {
        val key = pictureKey(url)
        // The memory keeps one size of each picture, often a smaller one. That is still better than nothing while the right one is read.
        ImageRequest.Builder(context).data(url).memoryCacheKey(key).placeholderMemoryCacheKey(key).diskCacheKey(key).apply { if (crossfade) crossfade(120) }.build()
    }
}
