package io.github.ducanhdz208.glassenger.ui

import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.core.EmojiBook
import io.github.ducanhdz208.glassenger.core.Emojis
import io.github.ducanhdz208.glassenger.core.SkinTone
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.SmallButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.pane
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** So many are remembered as used of late. */
private const val RECENT = 32

/** What this phone's font can draw. Finding out takes a moment, so it is done once, away from the screen, and kept. */
private val drawn = lazy {
    val paint = Paint()
    EmojiBook.groups.map { group -> EmojiBook.Group(group.name, group.sign, group.emoji.filter(paint::hasGlyph)) }
}
private val drawable by lazy { drawn.value.flatMapTo(HashSet()) { it.emoji } }

private fun signOf(group: Int): ImageVector = listOf(Icons.Face, Icons.Leaf, Icons.Cup, Icons.Car, Icons.Ball, Icons.Bulb, Icons.Hash, Icons.Banner)[group]

/** An emoji that is held, and where it lies in the picker. */
private class Holding(val emoji: String, val at: Rect)

/**
 * All emoji, to be searched or leafed through. Those that were used of late come first, and holding one that has a skin offers its six
 * tones. It takes the height that it is given, which must have an end.
 */
@Composable
fun EmojiPicker(chosen: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val app = LocalContext.current.glassenger
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val palette = LocalPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val tone = settings.skinTone
    // As it was when the picker came: what is picked must not push the others about.
    val recent = remember { settings.recentEmoji }
    val groups by produceState(if (drawn.isInitialized()) drawn.value else null) { value = withContext(Dispatchers.Default) { drawn.value } }
    val query = rememberTextFieldState()
    var found by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { query.text.toString() }.collectLatest { words ->
            found = if (words.isBlank()) null else withContext(Dispatchers.Default) { EmojiBook.find(words, 200).filter { it in drawable } }
        }
    }
    val choose by rememberUpdatedState(onPick)
    val pick = remember {
        { emoji: String ->
            app.settings.update { it.copy(recentEmoji = (listOf(emoji) + it.recentEmoji.filterNot { old -> sameEmoji(old, emoji) }).take(RECENT)) }
            choose(emoji)
        }
    }

    val browse = rememberLazyGridState()
    val results = rememberLazyGridState()
    LaunchedEffect(found) { if (found != null) results.scrollToItem(0) }
    var holding by remember { mutableStateOf<Holding?>(null) }
    var here by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // The tones go when the list moves under them or is another one.
    LaunchedEffect(found) { holding = null }
    LaunchedEffect(Unit) { snapshotFlow { browse.isScrollInProgress || results.isScrollInProgress }.collect { if (it) holding = null } }
    BackHandler(holding != null) { holding = null }
    val density = LocalDensity.current
    val paint = remember(density) { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = with(density) { 28.sp.toPx() } } }
    val hold = { emoji: String, cell: LayoutCoordinates -> here?.let { holding = Holding(emoji, it.localBoundingBoxOf(cell)) }; Unit }
    // What comes late, or is jumped to, fades in.
    val seen = remember { Animatable(if (drawn.isInitialized()) 1f else 0f) }
    LaunchedEffect(groups != null) { if (groups != null) seen.animateTo(1f, tween(180)) }

    // Where each sign's part of the list begins.
    val starts = remember(groups, recent) {
        buildList {
            var at = 0
            if (recent.isNotEmpty()) { add(at); at += 1 + recent.size }
            for (group in groups.orEmpty()) { add(at); at += 1 + group.emoji.size }
        }
    }
    val current by remember(starts) { derivedStateOf { starts.indexOfLast { it <= browse.firstVisibleItemIndex }.coerceAtLeast(0) } }

    // On a phone that lies on its side there is no room for the groups, until the sheet is drawn up.
    var roomy by remember { mutableStateOf(true) }
    val tight = cramped()
    Box(modifier.fillMaxWidth().onPlaced { here = it }.onSizeChanged { roomy = it.height >= with(density) { 220.dp.toPx() } }) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (tight) 0.dp else 10.dp, bottom = if (tight) 0.dp else 4.dp).clip(RoundedRectangle(18.dp)).background(palette.fill).height(46.dp).padding(start = 13.dp),
                Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
            ) {
                Icon(Icons.Search, null, size = 17.dp, color = palette.secondary)
                Box(Modifier.weight(1f).fillMaxHeight(), Alignment.CenterStart) {
                    if (query.text.isEmpty()) Text("Search emoji", color = palette.secondary, maxLines = 1)
                    BasicTextField(
                        query, Modifier.fillMaxSize().semantics { contentDescription = "Search emoji" },
                        textStyle = Type.body.copy(color = palette.ink),
                        cursorBrush = SolidColor(palette.control),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = { keyboard?.hide() },
                        decorator = { field -> Box(Modifier.fillMaxSize(), Alignment.CenterStart) { field() } },
                    )
                }
                AnimatedVisibility(query.text.isNotEmpty(), enter = fadeIn() + scaleIn(spring(0.6f, 800f), 0.6f), exit = fadeOut() + scaleOut(targetScale = 0.6f)) {
                    Box(Modifier.size(46.dp).clickable(null, null, role = Role.Button) { query.clearText() }.semantics { contentDescription = "Clear search" }, Alignment.Center) {
                        Icon(Icons.Cross, null, size = 14.dp, color = palette.secondary)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).graphicsLayer { alpha = seen.value }) {
                val searched = found
                if (searched == null) {
                    Grid(browse) {
                        if (recent.isNotEmpty() && groups != null) {
                            item("recent", { GridItemSpan(maxLineSpan) }, "head") { Heading("Recent") }
                            items(recent, { "recent $it" }, contentType = { "emoji" }) { Cell(it, sameEmoji(it, chosen), paint, EmojiBook.toneable(it), hold, pick) }
                        }
                        for (group in groups.orEmpty()) {
                            item(group.name, { GridItemSpan(maxLineSpan) }, "head") { Heading(group.name) }
                            items(group.emoji, { it }, contentType = { "emoji" }) { plain ->
                                val skin = EmojiBook.toneable(plain)
                                val emoji = if (skin) remember(plain, tone) { EmojiBook.withTone(plain, tone) } else plain
                                Cell(emoji, sameEmoji(emoji, chosen), paint, skin, hold, pick)
                            }
                        }
                    }
                } else {
                    // The one of the search, not the one of the list, keeps its own place.
                    key("found") {
                        Grid(results) {
                            items(searched, { it }, contentType = { "emoji" }) { plain ->
                                val skin = EmojiBook.toneable(plain)
                                val emoji = if (skin) remember(plain, tone) { EmojiBook.withTone(plain, tone) } else plain
                                Cell(emoji, sameEmoji(emoji, chosen), paint, skin, hold, pick, Modifier.animateItem(fadeInSpec = tween(140), placementSpec = null, fadeOutSpec = null))
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(searched.isEmpty(), Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(180, 120)), exit = fadeOut(tween(80))) {
                        Text("No emoji found", Modifier.padding(top = 32.dp), Type.subhead, palette.secondary)
                    }
                }
            }
            // While searching there are no groups to go to, and the room is better used.
            AnimatedVisibility(query.text.isEmpty() && roomy, enter = expandVertically(spring(0.9f, 500f)) + fadeIn(), exit = shrinkVertically(spring(1f, 700f)) + fadeOut()) {
                val signs = buildList {
                    if (recent.isNotEmpty()) add(Icons.Recent to "Recent")
                    groups.orEmpty().forEachIndexed { i, group -> add(signOf(i) to group.name) }
                }
                Signs(signs, current) { i ->
                    scope.launch {
                        holding = null
                        seen.snapTo(0.25f)
                        browse.scrollToItem(starts[i])
                        seen.animateTo(1f, tween(220))
                    }
                }
            }
        }
        Tones(holding, tone, { holding = null }) { picked, emoji ->
            holding = null
            app.settings.update { it.copy(skinTone = picked) }
            pick(emoji)
        }
    }
}

@Composable
private fun Grid(state: LazyGridState, content: LazyGridScope.() -> Unit) =
    // As many columns as have room: eight on a phone of 411 dp.
    LazyVerticalGrid(GridCells.Adaptive(46.dp), Modifier.fillMaxSize().padding(horizontal = 8.dp), state, PaddingValues(bottom = 8.dp), content = content)

@Composable
private fun Heading(name: String) =
    Text(name, Modifier.padding(start = 10.dp, top = 12.dp, bottom = 4.dp).semantics { heading() }, Type.footnoteStrong, LocalPalette.current.secondary)

/** One emoji. It is drawn straight onto the canvas: hundreds of texts would be laid out one by one while the list runs. */
@Composable
private fun Cell(emoji: String, on: Boolean, paint: Paint, skin: Boolean, onHold: (String, LayoutCoordinates) -> Unit, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val fill = LocalPalette.current.fill
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        modifier.fillMaxWidth().height(46.dp).onPlaced { place[0] = it }
            .combinedClickable(
                null, null, role = Role.Button, onLongClickLabel = if (skin) "Choose a skin tone" else null,
                onLongClick = if (skin) ({ place[0]?.let { onHold(emoji, it) }; Unit }) else null,
            ) { onPick(emoji) }
            .semantics { contentDescription = emoji; if (on) selected = true }
            .drawBehind {
                if (on) drawCircle(fill, 22.dp.toPx())
                drawIntoCanvas { it.nativeCanvas.drawText(emoji, size.width / 2, size.height / 2 - (paint.ascent() + paint.descent()) / 2, paint) }
            },
    )
}

/** The row of the groups. A pill slides to the one that is shown. */
@Composable
private fun Signs(signs: List<Pair<ImageVector, String>>, current: Int, onGo: (Int) -> Unit) {
    val palette = LocalPalette.current
    val at = animateFloatAsState(current.toFloat(), spring(0.82f, 600f), label = "sign")
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(0.75.dp).background(palette.rule))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp).selectableGroup().drawBehind {
                if (signs.isEmpty()) return@drawBehind
                val each = size.width / signs.size
                val pill = Size(minOf(each, 40.dp.toPx()), 36.dp.toPx())
                drawRoundRect(palette.fill, Offset(at.value * each + (each - pill.width) / 2, (size.height - pill.height) / 2), pill, CornerRadius(pill.height / 2))
            },
        ) {
            for ((i, sign) in signs.withIndex()) Box(
                Modifier.weight(1f).height(46.dp).selectable(i == current, null, null, role = Role.Tab) { onGo(i) }.semantics { contentDescription = sign.second },
                Alignment.Center,
            ) { Icon(sign.first, null, size = 21.dp, color = if (i == current) palette.ink else palette.secondary) }
        }
    }
}

/** The six tones of the emoji that is held, above it. A tap elsewhere puts them away. It is no window, or the keyboard would go. */
@Composable
private fun Tones(holding: Holding?, usual: SkinTone, onClose: () -> Unit, onPick: (SkinTone, String) -> Unit) {
    val palette = LocalPalette.current
    // Stays what it was while it fades.
    val kept = remember { mutableStateOf<Holding?>(null) }.apply { if (holding != null) value = holding }.value ?: return
    val grown = remember { Animatable(0f) }
    LaunchedEffect(holding) {
        if (holding != null) grown.animateTo(1f, spring(0.72f, 700f)) else grown.animateTo(0f, tween(130))
    }
    val gone by remember { derivedStateOf { grown.value == 0f } }
    if (holding == null && gone) return
    // Any touch elsewhere, a tap or the beginning of a swipe.
    if (holding != null) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onPress = { onClose() }) })
    var from by remember { mutableIntStateOf(0) }
    var wide by remember { mutableIntStateOf(1) }
    Box(
        Modifier.fillMaxSize().layout { measurable, room ->
            val bar = measurable.measure(Constraints())
            val edge = 8.dp.roundToPx()
            val x = (kept.at.center.x - bar.width / 2).roundToInt().coerceIn(edge, (room.maxWidth - bar.width - edge).coerceAtLeast(edge))
            val above = (kept.at.top - bar.height).roundToInt()
            val y = if (above >= -edge) above else kept.at.bottom.roundToInt()
            from = (kept.at.center.x - x).roundToInt()
            wide = bar.width
            layout(room.maxWidth, room.maxHeight) {
                bar.placeWithLayer(x, y) {
                    val v = grown.value
                    alpha = v.coerceIn(0f, 1f)
                    scaleX = 0.6f + 0.4f * v
                    scaleY = 0.6f + 0.4f * v
                    transformOrigin = TransformOrigin(from.toFloat() / wide, if (above >= -edge) 1f else 0f)
                }
            }
        },
    ) {
        val shape = RoundedRectangle(28.dp)
        Row(Modifier.pane(null, shape).background(if (palette.dark) palette.fill else Color.Transparent).padding(6.dp).selectableGroup()) {
            // The yellow one first, then from light to dark.
            for (tone in listOf(SkinTone.DEFAULT) + SkinTone.entries.filter { it != SkinTone.DEFAULT }) {
                val emoji = remember(kept.emoji, tone) { EmojiBook.withTone(kept.emoji, tone) }
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(if (tone == usual) palette.fill else Color.Transparent)
                        .selectable(tone == usual, null, null, enabled = holding != null, role = Role.RadioButton) { onPick(tone, emoji) }
                        .semantics { contentDescription = "${tone.label} skin tone" },
                    Alignment.Center,
                ) { Text(emoji, style = Type.body.copy(fontSize = 27.sp, lineHeight = 34.sp)) }
            }
        }
    }
}

/** Whether the keyboard leaves room for hardly anything, on a phone that lies on its side. The emoji need it more than a heading then. */
@Composable
private fun cramped(): Boolean {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val whole = LocalWindowInfo.current.containerSize.height
    return remember(density, whole) { derivedStateOf { ime.getBottom(density).let { it > 0 && whole - it < with(density) { 280.dp.toPx() } } } }.value
}

/** The heading of a sheet with the picker. */
@Composable
private fun ColumnScope.Head(content: @Composable () -> Unit) =
    AnimatedVisibility(!cramped(), enter = expandVertically(spring(0.9f, 500f)) + fadeIn(), exit = shrinkVertically(spring(1f, 700f)) + fadeOut(tween(100))) { content() }

/** A tall sheet for the picker. The keyboard goes when the sheet does. */
@Composable
private fun PickerSheet(shown: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = SheetOver(shown, onClose, stretches = true) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(shown) { if (!shown) { keyboard?.hide(); focus.clearFocus() } }
    Column(Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp), content = content)
}

@Composable
private fun SheetTitle(title: String, modifier: Modifier = Modifier) =
    Text(title, modifier.padding(start = 20.dp, end = 8.dp).semantics { heading() }, Type.headline, maxLines = 1)

/** A word that does something, at the head of a sheet. */
@Composable
private fun Quiet(word: String, color: Color, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 44.dp).clip(Capsule()).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp), Alignment.Center,
) { Text(word, style = Type.subheadStrong, color = color, maxLines = 1) }

/** The picker in a sheet at the bottom. It fills what it stands in, so it belongs to a whole page. A pick closes it. */
@Composable
fun EmojiSheet(shown: Boolean, onClose: () -> Unit, title: String, chosen: String, onPick: (String) -> Unit) = PickerSheet(shown, onClose) {
    Head { Box(Modifier.heightIn(min = 44.dp), Alignment.CenterStart) { SheetTitle(title) } }
    EmojiPicker(chosen, Modifier.weight(1f)) {
        if (!shown) return@EmojiPicker
        onPick(it)
        onClose()
    }
}

/** The emoji for a message, and the place to change which six are offered first. */
@Composable
fun ReactSheet(shown: Boolean, onClose: () -> Unit, chosen: String, onPick: (String) -> Unit) = PickerSheet(shown, onClose) {
    val app = LocalContext.current.glassenger
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val palette = LocalPalette.current
    val usual = remember(settings.skinTone) { Emojis.quickReactions(settings.skinTone) }
    var customizing by remember { mutableStateOf(false) }
    // Null stands for the usual six, which go with the skin tone.
    var own by remember { mutableStateOf<List<String>?>(null) }
    var slot by remember { mutableIntStateOf(0) }
    val six = own ?: usual
    val short = LocalWindowInfo.current.containerDpSize.height < 480.dp
    BackHandler(shown && customizing) { customizing = false }

    Head { AnimatedContent(
        customizing,
        transitionSpec = { fadeIn(tween(200, 60)) togetherWith fadeOut(tween(100)) using SizeTransform(clip = false) { _, _ -> spring(0.86f, 460f) } },
        label = "head",
    ) { changing ->
        if (!changing) Row(Modifier.fillMaxWidth().padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SheetTitle("React", Modifier.weight(1f))
            Quiet("Customize", palette.control) {
                own = settings.quick.takeIf { it.size == 6 }
                slot = 0
                customizing = true
            }
        } else Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(end = 14.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                SheetTitle("Your reactions", Modifier.weight(1f))
                Quiet("Reset", palette.secondary) { own = null }
                SmallButton(
                    {
                        app.settings.update { it.copy(quick = own?.takeIf { picked -> picked != usual }.orEmpty()) }
                        customizing = false
                    }, Modifier.heightIn(min = 44.dp), lit = true,
                ) { Text("Done", style = Type.subheadStrong, color = palette.onAccent) }
            }
            Slots(six, slot) { slot = it }
            if (!short) Text("Tap one, then choose an emoji for it.", Modifier.padding(horizontal = 20.dp), Type.footnote, palette.secondary)
        }
    } }
    EmojiPicker(if (customizing) six.getOrElse(slot) { "" } else chosen, Modifier.weight(1f)) { emoji ->
        if (!shown) return@EmojiPicker
        if (customizing) {
            // One that is there already changes places.
            val there = six.indexOfFirst { sameEmoji(it, emoji) }
            own = six.toMutableList().also {
                if (there >= 0) it[there] = it[slot]
                it[slot] = emoji
            }
        } else {
            onPick(emoji)
            onClose()
        }
    }
}

/** The six places of the reactions. A pill lies under the one that is being filled. */
@Composable
private fun Slots(six: List<String>, chosen: Int, onChoose: (Int) -> Unit) {
    val palette = LocalPalette.current
    val at = animateFloatAsState(chosen.toFloat(), spring(0.78f, 520f), label = "slot")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).selectableGroup().drawBehind {
            val each = size.width / six.size
            val round = 26.dp.toPx()
            val middle = Offset((at.value + 0.5f) * each, size.height / 2)
            drawCircle(palette.fill, round, middle)
            drawCircle(palette.control, round - 1.dp.toPx(), middle, style = Stroke(2.dp.toPx()))
        },
    ) {
        for ((i, emoji) in six.withIndex()) Box(
            Modifier.weight(1f).height(54.dp).selectable(i == chosen, null, null, role = Role.RadioButton) { onChoose(i) }.semantics { contentDescription = "Reaction ${i + 1}: $emoji" },
            Alignment.Center,
        ) {
            AnimatedContent(emoji, transitionSpec = { scaleIn(spring(0.6f, 700f), 0.4f) + fadeIn() togetherWith scaleOut(targetScale = 0.4f) + fadeOut(tween(80)) using SizeTransform(clip = false) }, label = "one") {
                Text(colorEmoji(it), style = Type.body.copy(fontSize = 29.sp, lineHeight = 36.sp))
            }
        }
    }
}
