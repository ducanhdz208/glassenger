package io.github.ducanhdz208.orbit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.orbit.core.ChatLook
import io.github.ducanhdz208.orbit.core.Scene
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.LocalTint
import io.github.ducanhdz208.orbit.ui.theme.Type

@Composable
fun lookOf(chat: String): ChatLook {
    val app = LocalContext.current.orbit
    val all by app.looks.all.collectAsStateWithLifecycle()
    return all[app.looks.key(app.accounts.seat.value.key, chat)] ?: ChatLook()
}

/** Whether something other than a plain colour lies behind the messages. Small print then needs a ground of its own. */
val LocalBusy = staticCompositionLocalOf { false }

/** What lies behind the messages of a chat. The graphics chip keeps it as one picture, since all glass looks at it. */
@Composable
fun ChatGround(look: ChatLook, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val tint = LocalTint.current
    val whole = modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.background(palette.ground)
    when (look.scene) {
        Scene.PLAIN -> Box(whole)
        Scene.PHOTO -> Box(whole) {
            AsyncImage(rememberPicture("file://${look.photo}"), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(if (palette.dark) Color.Black.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.12f)))
        }
        Scene.GLOW -> Box(
            whole.drawBehind {
                val strength = if (palette.dark) 0.5f else 0.26f
                fun light(color: Color, x: Float, y: Float, reach: Float) = drawRect(
                    Brush.radialGradient(
                        0f to color.copy(alpha = strength), 0.4f to color.copy(alpha = strength * 0.5f), 0.75f to color.copy(alpha = strength * 0.12f), 1f to color.copy(alpha = 0f),
                        center = Offset(size.width * x, size.height * y), radius = size.width * reach,
                    ),
                )
                light(tint.from, 0f, 0.05f, 1.2f)
                light(tint.to, 1.05f, 0.45f, 1.1f)
                light(tint.from, 0.3f, 1.05f, 1.2f)
            },
        )
        else -> Box(whole.background(Brush.verticalGradient(colorsOf(look.scene, palette.dark))))
    }
}

private fun colorsOf(scene: Scene, dark: Boolean): List<Color> = when (scene) {
    Scene.DAWN -> if (dark) listOf(Color(0xFF331724), Color(0xFF1D1335), Color(0xFF0B0D20)) else listOf(Color(0xFFFFE0CC), Color(0xFFF8D3E3), Color(0xFFD9D8FB))
    Scene.SEA -> if (dark) listOf(Color(0xFF07283A), Color(0xFF081634), Color(0xFF0A0C1C)) else listOf(Color(0xFFD9F0FF), Color(0xFFC9E0FA), Color(0xFFD6F5EF))
    else -> if (dark) listOf(Color(0xFF0E2B1B), Color(0xFF0A1C1C), Color(0xFF0A0F12)) else listOf(Color(0xFFE0F2E0), Color(0xFFCFEADB), Color(0xFFF1EED2))
}

/** Small print between the messages: a day, a silence, a name. It can be read on any ground. */
@Composable
fun Aside(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.footnote, align: TextAlign = TextAlign.Center) {
    val palette = LocalPalette.current
    val bold = LocalBusy.current
    Text(
        text, if (bold) modifier.clip(Capsule()).background(palette.ground.copy(alpha = 0.62f)).padding(horizontal = 10.dp, vertical = 3.dp) else modifier,
        style, if (bold) palette.ink else palette.secondary, align,
    )
}
