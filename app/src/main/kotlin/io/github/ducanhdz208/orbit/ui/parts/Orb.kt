package io.github.ducanhdz208.orbit.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Tint
import io.github.ducanhdz208.orbit.ui.theme.Type

/** A person, or a group: a ball in the colour of the chat, or the picture. A group has a ring around it. */
@Composable
fun Orb(chat: Chat, size: Dp, modifier: Modifier = Modifier, lit: Boolean = false) {
    val tint = remember(chat.id) { Tint.of(chat.id) }
    val palette = LocalPalette.current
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
            if (chat.picture.isNotEmpty()) AsyncImage(
                rememberPicture(chat.picture), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            )
        }
    }
}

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
@Composable
fun rememberPicture(url: String): ImageRequest {
    val context = LocalContext.current
    return remember(url) {
        val key = url.substringBefore('?')
        ImageRequest.Builder(context).data(url).memoryCacheKey(key).diskCacheKey(key).crossfade(120).build()
    }
}
