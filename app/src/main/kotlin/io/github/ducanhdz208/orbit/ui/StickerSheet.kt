package io.github.ducanhdz208.orbit.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.orbit.core.Lot
import io.github.ducanhdz208.orbit.core.Pack
import io.github.ducanhdz208.orbit.core.Picked
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Segments
import io.github.ducanhdz208.orbit.ui.parts.SmallButton
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.rememberPicture
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.delay

private enum class Shelf(val title: String) { STICKERS("Stickers"), GIFS("GIFs") }

/** Stickers and GIFs to choose from. One tap sends. */
@Composable
fun StickerSheet(shown: Boolean, onClose: () -> Unit, onSticker: (Picked) -> Unit, onGif: (Picked) -> Unit) = SheetOver(shown, onClose, stretches = true) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val palette = LocalPalette.current
    LaunchedEffect(shown) { if (!shown) { keyboard?.hide(); focus.clearFocus() } }
    var shelf by rememberSaveable { mutableStateOf(Shelf.STICKERS) }
    val sought = remember { TextFieldState() }
    Column(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp)) {
        Segments(Shelf.entries, shelf, { it.title }, Modifier.padding(horizontal = 16.dp), on = palette.sheet) { shelf = it }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp).clip(RoundedRectangle(18.dp)).background(palette.fill).padding(start = 13.dp),
            Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
        ) {
            Icon(Icons.Search, null, size = 17.dp, color = palette.secondary)
            Box(Modifier.weight(1f)) {
                OneLine(sought, if (shelf == Shelf.GIFS) "Search GIFs" else "Search stickers", Modifier.semantics { contentDescription = "Search" }, options = KeyboardOptions(imeAction = ImeAction.Search)) { keyboard?.hide() }
            }
            if (sought.text.isNotEmpty()) Box(Modifier.size(46.dp).clickable(null, null, role = Role.Button) { sought.clearText() }.semantics { contentDescription = "Clear search" }, Alignment.Center) {
                Icon(Icons.Cross, null, size = 14.dp, color = palette.secondary)
            }
        }
        val words = sought.text.toString().trim()
        AnimatedContent(shelf, Modifier.fillMaxWidth().weight(1f), transitionSpec = { fadeIn(tween(200, 60)) togetherWith fadeOut(tween(100)) }, label = "shelf") { on ->
            if (on == Shelf.GIFS) Gifs(words) { if (shown) { onClose(); onGif(it) } } else Stickers(words) { if (shown) { onClose(); onSticker(it) } }
        }
    }
}

/** Null while it is still being looked for. */
@Composable
private fun <T> found(words: String, tries: Int, more: Any? = null, find: suspend () -> Lot<T>): Lot<T>? {
    var lot by remember { mutableStateOf<Lot<T>?>(null) }
    LaunchedEffect(words, tries, more) {
        if (words.isNotEmpty()) delay(350) // nobody waits for what was found for half a word
        lot = null
        lot = find()
    }
    return lot
}

private val roomBelow @Composable get() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp

@Composable
private fun Stickers(words: String, onPick: (Picked) -> Unit) {
    val messenger = LocalContext.current.orbit.messenger
    val palette = LocalPalette.current
    var tries by remember { mutableIntStateOf(0) }
    val packs = found<Pack>("", tries) { messenger.stickerPacks() }
    var pack by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(packs) { packs?.list?.let { all -> if (all.isNotEmpty() && all.none { it.id == pack }) pack = all.first().id } }
    val lot = found(words, tries, pack to (packs != null)) {
        when {
            words.isNotEmpty() -> messenger.findStickers(words)
            pack.isNotEmpty() -> messenger.stickers(pack)
            packs?.problem != null -> Lot(problem = packs.problem)
            packs != null -> messenger.findStickers("hello") // somebody who has no packs of their own
            else -> { delay(60_000); Lot() } // the packs come first, and then this is begun anew
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (words.isEmpty() && packs != null && packs.list.size > 1) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 12.dp).padding(top = 8.dp), Arrangement.spacedBy(4.dp),
        ) {
            for (one in packs.list) Box(
                Modifier.heightIn(min = 44.dp).clip(Capsule()).background(if (one.id == pack) palette.fill else Color.Transparent).selectable(one.id == pack, role = Role.Tab) { pack = one.id }.padding(horizontal = 14.dp), Alignment.Center,
            ) { Text(one.name.ifEmpty { "Stickers" }, style = Type.subheadStrong, color = if (one.id == pack) palette.ink else palette.secondary, maxLines = 1) }
        }
        State(lot, "No stickers found", { tries++ }) { list ->
            LazyVerticalGrid(GridCells.Adaptive(82.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = roomBelow), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list ?: List(20) { Picked("$it") }, { it.id }) { one ->
                    Box(Modifier.aspectRatio(1f).clip(RoundedRectangle(16.dp)).then(if (list == null) Modifier.background(palette.fill.copy(alpha = 0.5f)) else Modifier.clickable(role = Role.Button, onClickLabel = "Send") { onPick(one) })) {
                        if (one.look.isNotEmpty()) AsyncImage(rememberPicture(one.look), one.title.ifEmpty { "Sticker" }, Modifier.fillMaxSize().padding(5.dp), contentScale = ContentScale.Fit)
                    }
                }
            }
        }
    }
}

@Composable
private fun Gifs(words: String, onPick: (Picked) -> Unit) {
    val messenger = LocalContext.current.orbit.messenger
    val palette = LocalPalette.current
    var tries by remember { mutableIntStateOf(0) }
    val lot = found(words, tries) { messenger.findGifs(words) }
    State(lot, "No GIFs found", { tries++ }) { list ->
        LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = roomBelow), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalItemSpacing = 6.dp) {
            items(list ?: List(10) { Picked("$it", width = 100, height = 70 + it % 3 * 20) }, { it.id }) { one ->
                Box(Modifier.fillMaxWidth().aspectRatio(one.shape).clip(RoundedRectangle(14.dp)).background(palette.fill).then(if (list == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = "Send") { onPick(one) })) {
                    if (one.look.isNotEmpty()) AsyncImage(rememberPicture(one.look), one.title.ifEmpty { "GIF" }, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
        }
    }
}

/** What was found, empty places while it is looked for, or why there is nothing. */
@Composable
private fun <T> State(lot: Lot<T>?, nothing: String, onAgain: () -> Unit, content: @Composable (List<T>?) -> Unit) {
    val palette = LocalPalette.current
    AnimatedContent(
        if (lot == null) 0 else if (lot.problem != null) 1 else if (lot.list.isEmpty()) 2 else 3, Modifier.fillMaxSize(),
        transitionSpec = { fadeIn(tween(180)) + scaleIn(spring(0.9f, 500f), 0.98f) togetherWith fadeOut(tween(100)) }, label = "found",
    ) { state ->
        // What goes keeps what it showed.
        val kept = remember { mutableStateOf(lot) }.apply { if (lot != null) value = lot }.value
        when (state) {
            0 -> content(null)
            3 -> content(kept?.list.orEmpty())
            else -> Column(Modifier.fillMaxWidth().padding(32.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                Text(if (state == 1) kept?.problem ?: "That did not work" else nothing, style = Type.subhead, color = palette.secondary, align = TextAlign.Center)
                if (state == 1) SmallButton(onAgain) { Text("Try again", style = Type.subheadStrong) }
            }
        }
    }
}
