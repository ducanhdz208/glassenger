package io.github.ducanhdz208.glassenger.ui

import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.ChatLook
import io.github.ducanhdz208.glassenger.core.MessengerTheme
import io.github.ducanhdz208.glassenger.core.Scene
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Card
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberPicture
import io.github.ducanhdz208.glassenger.ui.theme.Dress
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.dressOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The themes of Messenger as small chats, those with pictures first. What is chosen here is seen by everybody in the chat. */
@Composable
fun ThemePicker(chat: Chat) {
    val app = LocalContext.current.glassenger
    val worn = wornBy(chat)
    var chosen by remember { mutableStateOf<MessengerTheme?>(null) }
    Offers(worn, worn) { chosen = it }
    val look = lookOf(chat.id)
    Closer(chosen, chosen?.id == worn && !look.own, { chosen = null }) { theme ->
        chosen = null
        app.scope.launch(Dispatchers.Main) { choose(app, chat, theme, worn) }
    }
}

/** The number of the theme that a chat has, where the usual one goes by a single one. */
@Composable
private fun wornBy(chat: Chat): String {
    val themes by LocalContext.current.glassenger.messenger.themes.collectAsStateWithLifecycle()
    return chat.theme.ifEmpty { MessengerTheme.USUAL }.let { if (themes[it]?.usual == true) MessengerTheme.USUAL else it }
}

private suspend fun choose(app: GlassengerApp, chat: Chat, theme: MessengerTheme, worn: String) {
    // What somebody has set up for themself would hide it.
    app.looks.change(app.looks.key(app.accounts.seat.value.key, chat.id)) { it.copy(tint = null, scene = Scene.THEME) }
    if (theme.id != worn) app.messenger.setTheme(chat.id, theme.id)?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() }
}

/** The themes that can be chosen, or that they are on their way, or what went wrong. [inOneRow] is for where there is little room. */
@Composable
private fun Offers(worn: String, marked: String, inOneRow: Boolean = false, onTap: (MessengerTheme) -> Unit) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val themes by app.messenger.themes.collectAsStateWithLifecycle()
    var problem by remember { mutableStateOf<String?>(null) }
    var answered by remember { mutableStateOf(false) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(tries) {
        if (tries == 0) delay(300)
        problem = null
        answered = false
        problem = app.messenger.lookForThemes()
        answered = true
    }
    val before = remember { worn } // the one that the chat had when the page was opened stands first, and does not run away under the finger
    val groups = remember(themes, before) {
        themes.values.filter { it.offered || it.id == before }.sortedBy { it.id != before }.partition { it.pictured }.toList()
            .let { (pictured, plain) -> if (inOneRow) listOf((pictured + plain).sortedBy { it.id != before }) else listOf(pictured, plain) }.filter { it.isNotEmpty() }
    }
    // More than the one that the chat wears, or all that there is: Messenger may offer no more than that one.
    val some = groups.any { it.size > 1 } || answered && problem == null && groups.isNotEmpty()
    Crossfade(if (some) READY else if (problem != null || answered) FAILED else WAITING, animationSpec = tween(320), label = "themes") { state ->
        when (state) {
            READY -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                for (group in groups) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (groups.size > 1) Text(if (group[0].pictured) "With a picture" else "Colors and gradients", Modifier.padding(horizontal = 34.dp), Type.footnote, palette.secondary)
                    LazyRow(Modifier.selectableGroup(), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(group, { it.id }) { theme -> Tile(theme, theme.id == marked) { onTap(theme) } }
                    }
                }
            }
            FAILED -> Card(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    "${problem ?: "That did not work"}. Tap to try again.",
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { tries++ }.heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 16.dp), Type.message, palette.secondary,
                )
            }
            else -> Waiting()
        }
    }
}

/** Comes up when the ground of a chat is held. What is tapped is tried on by the chat above it, and only the button gives it to everybody. */
@Composable
fun ThemeSheet(chat: Chat, shown: Boolean, onClose: () -> Unit) {
    val app = LocalContext.current.glassenger
    val palette = LocalPalette.current
    val worn = wornBy(chat)
    val look = lookOf(chat.id)
    val trying = LocalTrying.current
    var using by remember { mutableStateOf(false) }
    // However the sheet goes, nothing stays tried on that was not chosen.
    LaunchedEffect(shown) { if (!shown && !using) trying.value = null }
    DisposableEffect(Unit) { onDispose { if (!using) trying.value = null } }
    SheetOver(shown, onClose, dims = false) {
        val tried = trying.value
        val already = (tried?.id ?: worn) == worn && !look.own
        Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Text("Theme", style = Type.headline)
            Offers(worn, tried?.id ?: worn, inOneRow = true) { trying.value = it }
            Text(
                if (tried == null) "Tap a theme to try it on." else if (already) "This chat has it now." else "Only you see it so far. Everybody in this chat will, in Messenger too.",
                Modifier.padding(horizontal = 22.dp), Type.footnote, palette.secondary, align = TextAlign.Center,
            )
            AnimatedVisibility(tried != null && !already, enter = expandVertically(spring(0.9f, 480f)) + fadeIn(), exit = shrinkVertically(spring(1f, 600f)) + fadeOut()) {
                key(palette) { // its glass keeps the colours that it was made with
                    LiquidButton({
                        if (tried != null && !using) {
                            using = true
                            onClose()
                            app.scope.launch(Dispatchers.Main) {
                                // The chat keeps it on until it has it, or until Messenger has refused.
                                choose(app, chat, tried, worn)
                                trying.value = null
                            }
                        }
                    }, rememberCardBackdrop(palette.sheet), Modifier.semantics {}, height = 48.dp, floats = false, lit = true) { Text("Use this theme", style = Type.subheadStrong, color = palette.onAccent) }
                }
            }
        }
    }
}

private const val WAITING = 0
private const val READY = 1
private const val FAILED = 2

/** Says that the chat looks different here, and leads back to its theme. */
@Composable
fun OwnLook(look: ChatLook, onBack: () -> Unit) = AnimatedVisibility(look.own, enter = expandVertically(spring(0.9f, 480f)) + fadeIn(), exit = shrinkVertically(spring(1f, 600f)) + fadeOut()) {
    val what = when {
        look.tint != null && look.scene != Scene.THEME -> "your own color and background"
        look.tint != null -> "your own color"
        else -> "your own background"
    }
    Card(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp)) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onBack).heightIn(min = 54.dp).padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(2.dp)) {
            Text("Use the chat's theme", style = Type.message, color = LocalPalette.current.control)
            Text("You see $what here.", style = Type.footnote, color = LocalPalette.current.secondary)
        }
    }
}

/** Tiles that breathe while Messenger is asked. */
@Composable
private fun Waiting() {
    val breath by rememberInfiniteTransition("themes").animateFloat(0.45f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), "breath")
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).graphicsLayer { alpha = breath }, Arrangement.spacedBy(10.dp)) {
        repeat(4) { Box(Modifier.size(76.dp, 107.dp).clip(RoundedRectangle(20.dp)).background(LocalPalette.current.card)) }
    }
}

@Composable
private fun Tile(theme: MessengerTheme, on: Boolean, tap: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedRectangle(20.dp)
    val ring by animateColorAsState(if (on) palette.ink else palette.rule, tween(220), label = "ring")
    Column(Modifier.width(76.dp).selectable(on, null, null, role = Role.RadioButton, onClick = tap), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        SmallChat(theme, Modifier.size(76.dp, 107.dp).clip(shape).border(if (on) 2.5.dp else 1.dp, ring, shape), 13.dp)
        Text(theme.name.ifEmpty { "Theme" }, style = if (on) Type.footnoteStrong else Type.footnote, color = if (on) palette.ink else palette.secondary, align = TextAlign.Center, maxLines = 1)
    }
}

/** A chat in a theme, drawn in one go: there may be a hundred of them. [line] is how high a bubble is. */
@Composable
private fun SmallChat(theme: MessengerTheme, modifier: Modifier, line: Dp) {
    val palette = LocalAround.current ?: LocalPalette.current // what is tried on may be light where the next one would be dark
    val dress: Dress = remember(theme, palette) { dressOf(theme, 0, null, Scene.THEME, palette) }
    val ground = dress.ground?.ground.orEmpty().map(::Color).ifEmpty { listOf(if (dress.night) Color.Black else Color.White) }
    Box(modifier.background(Brush.verticalGradient(ground.twice()))) {
        // The file is there only for themes that a chat wears. Here the address will do, which was told lately.
        dress.ground?.picture?.takeIf { it.isNotEmpty() }?.let { AsyncImage(rememberPicture(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(
            Modifier.fillMaxSize().drawBehind {
                val high = line.toPx()
                val edge = high * 0.75f
                val round = CornerRadius(high / 2)
                // As on the large screen, one light goes over all of one's own bubbles.
                val own = Brush.verticalGradient(dress.own.twice(), 0f, size.height)
                val theirs = Brush.verticalGradient(dress.theirs.twice(), 0f, size.height)
                fun bubble(mine: Boolean, width: Float, row: Int) = drawRoundRect(
                    if (mine) own else theirs, Offset(if (mine) size.width - edge - width * size.width else edge, size.height - edge - high - row * high * 1.42f), Size(width * size.width, high), round,
                )
                bubble(false, 0.46f, 4)
                bubble(true, 0.52f, 3)
                bubble(true, 0.36f, 2)
                bubble(false, 0.34f, 1)
                bubble(true, 0.48f, 0)
            },
        )
    }
}

private fun List<Color>.twice() = if (size == 1) this + this else this

/** The theme from close by, before everybody in the chat gets it. */
@Composable
private fun Closer(theme: MessengerTheme?, worn: Boolean, onClose: () -> Unit, onUse: (MessengerTheme) -> Unit) {
    // Stays what it was while the sheet goes down.
    val last = remember { mutableStateOf(theme to worn) }.apply { if (theme != null) value = theme to worn }.value
    var there by remember { mutableStateOf(false) }
    var up by remember { mutableStateOf(false) }
    LaunchedEffect(theme != null) {
        if (theme != null) there = true
        up = theme != null
        if (theme == null) { delay(500); there = false }
    }
    if (!there) return
    val palette = LocalPalette.current
    // A window of its own, because the button back lies above the page.
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        (LocalView.current.parent as? DialogWindowProvider)?.window?.apply { setDimAmount(0f); setWindowAnimations(0) }
        Box(Modifier.fillMaxSize()) {
            SheetOver(up, onClose) {
                val (shown, already) = last
                if (shown == null) return@SheetOver
                val card = rememberCardBackdrop(palette.sheet)
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 18.dp, bottom = 18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                    val shape = RoundedRectangle(28.dp)
                    SmallChat(shown, Modifier.size(190.dp, 300.dp).clip(shape).border(1.dp, palette.rule, shape), 30.dp)
                    Text(shown.name.ifEmpty { "Theme" }, style = Type.headline, align = TextAlign.Center)
                    Text(if (already) "This chat has it now." else "Everybody in this chat sees it, in Messenger too.", style = Type.footnote, color = palette.secondary, align = TextAlign.Center)
                    if (!already) LiquidButton({ onUse(shown) }, card, Modifier.semantics {}, height = 48.dp, floats = false, lit = true) { Text("Use this theme", style = Type.subheadStrong, color = palette.onAccent) }
                }
            }
        }
    }
}
