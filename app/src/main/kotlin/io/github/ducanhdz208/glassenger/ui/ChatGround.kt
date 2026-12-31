package io.github.ducanhdz208.glassenger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.ducanhdz208.glassenger.core.ChatLook
import io.github.ducanhdz208.glassenger.core.MessengerTheme
import io.github.ducanhdz208.glassenger.core.Scene
import io.github.ducanhdz208.glassenger.core.ThemeSide
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import io.github.ducanhdz208.glassenger.ui.theme.LocalDress
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.LocalTint
import io.github.ducanhdz208.glassenger.ui.theme.Palette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

@Composable
fun lookOf(chat: String): ChatLook {
    val app = LocalContext.current.glassenger
    val all by app.looks.all.collectAsStateWithLifecycle()
    return all[app.looks.key(app.accounts.seat.value.key, chat)] ?: ChatLook()
}

/** Whether something other than a plain colour lies behind the messages. Small print then needs some help to be read. */
val LocalBusy = staticCompositionLocalOf { false }

/** The files of themes that were found since the app was started, so that a chat is there at once with everything when it is opened again. */
private val found = ConcurrentHashMap<String, String>()

@Composable
private fun rememberThemePicture(theme: MessengerTheme, night: Boolean): String? {
    val messenger = LocalContext.current.glassenger.messenger
    val key = "${theme.id} $night ${theme.side(night).picture.substringBefore('?')}"
    var file by remember(key) { mutableStateOf(found[key]) }
    val link by messenger.link.collectAsStateWithLifecycle()
    LaunchedEffect(key, link.state) { if (file == null) file = messenger.themePicture(theme.id, night)?.also { found[key] = it } }
    return file
}

/** What a theme of Messenger puts behind the messages: a colour, or several from above to below, and often a picture. */
@Composable
private fun ThemeGround(theme: MessengerTheme, side: ThemeSide, night: Boolean, whole: Modifier) = Box(
    if (side.ground.isEmpty()) whole else whole.background(Brush.verticalGradient(side.ground.map(::Color).let { if (it.size == 1) it + it else it })),
) {
    val file = if (side.picture.isEmpty()) null else rememberThemePicture(theme, night)
    if (file != null) AsyncImage(rememberPicture("file://$file"), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

/** What lies behind the messages of a chat. The graphics chip keeps it as one picture, since all glass looks at it. */
@Composable
fun ChatGround(look: ChatLook, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val tint = LocalTint.current
    val dress = LocalDress.current
    val whole = modifier.fillMaxSize().background(palette.ground)
    when (look.scene) {
        Scene.PLAIN -> Box(whole)
        Scene.THEME -> if (dress.theme != null && dress.ground != null) ThemeGround(dress.theme, dress.ground, dress.ground === dress.theme.dark, whole) else Box(whole)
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
        else -> Box(whole.background(Brush.verticalGradient(colorsOf(look.scene, palette.dark))).drawBehind {
            if (look.scene == Scene.HEARTS) hearts(if (palette.dark) Color(0xFFFF9EC4).copy(alpha = 0.10f) else Color(0xFFD6457F).copy(alpha = 0.10f))
            if (look.scene == Scene.NIGHT) stars(if (palette.dark) Color.White else Color(0xFF5B5FC7))
        })
    }
}

private fun colorsOf(scene: Scene, dark: Boolean): List<Color> = when (scene) {
    Scene.DAWN -> if (dark) listOf(Color(0xFF331724), Color(0xFF1D1335), Color(0xFF0B0D20)) else listOf(Color(0xFFFFE0CC), Color(0xFFF8D3E3), Color(0xFFD9D8FB))
    Scene.SEA -> if (dark) listOf(Color(0xFF07283A), Color(0xFF081634), Color(0xFF0A0C1C)) else listOf(Color(0xFFD9F0FF), Color(0xFFC9E0FA), Color(0xFFD6F5EF))
    Scene.HEARTS -> if (dark) listOf(Color(0xFF35142C), Color(0xFF260E24), Color(0xFF180A1A)) else listOf(Color(0xFFFFEDF3), Color(0xFFFCE1EB), Color(0xFFF8E3F4))
    Scene.NIGHT -> if (dark) listOf(Color(0xFF0B1030), Color(0xFF090C22), Color(0xFF05060F)) else listOf(Color(0xFFE3E6FB), Color(0xFFEAE6FA), Color(0xFFF4EFFA))
    else -> if (dark) listOf(Color(0xFF0E2B1B), Color(0xFF0A1C1C), Color(0xFF0A0F12)) else listOf(Color(0xFFE0F2E0), Color(0xFFCFEADB), Color(0xFFF1EED2))
}

/** Rows of hearts, every other one moved by half a step and all of them leaning a little. */
private fun DrawScope.hearts(color: Color) {
    val step = 74.dp.toPx()
    val heart = Path().apply { // one wide and high, around the middle
        moveTo(0f, 0.42f)
        cubicTo(-0.62f, 0.02f, -0.5f, -0.46f, -0.22f, -0.42f)
        cubicTo(-0.09f, -0.4f, -0.02f, -0.3f, 0f, -0.22f)
        cubicTo(0.02f, -0.3f, 0.09f, -0.4f, 0.22f, -0.42f)
        cubicTo(0.5f, -0.46f, 0.62f, 0.02f, 0f, 0.42f)
        close()
    }
    for (row in 0..(this.size.height / step).toInt() + 1) for (column in 0..(this.size.width / step).toInt() + 1) {
        val large = (row + column) % 2 == 0
        val size = (if (large) 24.dp else 14.dp).toPx()
        withTransform({
            translate(column * step + if (row % 2 == 0) 0f else step / 2, row * step)
            rotate(if (large) -14f else 12f, Offset.Zero)
            scale(size, size, Offset.Zero)
        }) { drawPath(heart, color) }
    }
}

/** Always the same sky: a chat must not twinkle whenever it is opened. */
private fun DrawScope.stars(color: Color) {
    val chance = Random(7)
    repeat(90) {
        val at = Offset(chance.nextFloat() * size.width, chance.nextFloat() * size.height)
        drawCircle(color.copy(alpha = 0.12f + chance.nextFloat() * 0.38f), (0.5f + chance.nextFloat()).dp.toPx(), at)
    }
}

/** Small print between the messages: a day, a silence, a name. Nothing lies behind it; on a picture a soft light keeps it readable. */
@Composable
fun Aside(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.footnote, align: TextAlign = TextAlign.Center) {
    val palette = LocalPalette.current
    val busy = LocalBusy.current
    Text(text, modifier, if (busy) remember(style, palette) { style.onPicture(palette) } else style, if (busy) palette.ink else palette.secondary, align)
}

/** Words that stand right on a picture. */
fun TextStyle.onPicture(palette: Palette): TextStyle =
    copy(fontWeight = maxOf(fontWeight ?: FontWeight.Normal, FontWeight.Medium), shadow = Shadow(palette.ground.copy(alpha = 0.65f), Offset(0f, 0.5f), blurRadius = 2f))
