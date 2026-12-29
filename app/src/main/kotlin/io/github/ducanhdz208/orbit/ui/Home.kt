package io.github.ducanhdz208.orbit.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedContent
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.github.ducanhdz208.orbit.call.CallBar
import io.github.ducanhdz208.orbit.call.callRoom
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Link
import io.github.ducanhdz208.orbit.core.search
import io.github.ducanhdz208.orbit.login.LoginActivity
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.glass.LiquidBottomTab
import io.github.ducanhdz208.orbit.ui.glass.LiquidBottomTabs
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.Card
import io.github.ducanhdz208.orbit.ui.parts.GlassBar
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.TopEdge
import io.github.ducanhdz208.orbit.ui.theme.Ground
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Type

/** The room that the floating bar takes at the bottom, without the edge of the screen. */
val BarRoom = 84.dp

/** [here] is false while a chat is above it, or on its way. */
@Composable
fun Home(chats: List<Chat>?, here: Boolean, onOpen: (Chat) -> Unit) {
    val palette = LocalPalette.current
    val page = rememberLayerBackdrop()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The bar watches this reader for changes, so it has to stay the same object on every recomposition.
    val current by rememberUpdatedState(tab)
    val selected = remember { { current } }
    var searching by rememberSaveable { mutableStateOf(false) }
    val words = rememberTextFieldState()
    val stopSearching = {
        searching = false
        words.clearText()
    }
    val found = if (searching) remember(chats, words.text.toString()) { search(chats.orEmpty(), words.text.toString()) } else null

    // A chat that comes or goes is still above this page, and a step back belongs to it.
    BackHandler(here && searching) { stopSearching() }
    BackHandler(here && !searching && tab != 0) { tab = 0 }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(page), Alignment.TopCenter) {
            Ground()
            // -1 is the search. A page comes from the side on which its tab lies.
            val last = remember { mutableStateOf(emptyList<Chat>()) }.apply { if (found != null) value = found }.value
            AnimatedContent(
                if (searching) -1 else tab, Modifier.widthIn(max = 640.dp),
                transitionSpec = {
                    if (targetState < 0 || initialState < 0) (fadeIn(tween(200)) + scaleIn(tween(240), 0.97f)) togetherWith fadeOut(tween(120))
                    else {
                        val side = if (targetState > initialState) 1 else -1
                        (fadeIn(tween(200)) + slideInHorizontally(spring(0.9f, 480f)) { side * it / 10 }) togetherWith (fadeOut(tween(120)) + slideOutHorizontally(spring(0.9f, 480f)) { -side * it / 10 })
                    }
                },
                label = "tabs",
            ) { shown ->
                    when (shown) {
                        -1 -> SearchPage(last, words.text.toString(), chats.orEmpty(), Modifier.imePadding()) { stopSearching(); onOpen(it) }
                        0 -> ChatsPage(chats, onOpen)
                        1 -> OrbitPage(chats, onYou = { tab = 2 }, onOpen)
                        else -> YouPage()
                    }
            }
        }
        val edge by animateFloatAsState(if (searching || tab != 1) 1f else 0f, tween(220), label = "edge")
        if (edge > 0f) TopEdge(page, Modifier.graphicsLayer { alpha = edge })
        CallBar(page, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 82.dp), below = true)
        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 10.dp)
                .widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 20.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            if (searching) {
                SearchField(words, page, Modifier.weight(1f)) { found?.firstOrNull()?.let { stopSearching(); onOpen(it) } }
                LiquidButton(stopSearching, page, Modifier.semantics { contentDescription = "Close search" }, height = 56.dp, padding = 17.dp) {
                    Icon(Icons.Cross, null)
                }
            } else {
                LiquidBottomTabs(selected, { tab = it }, page, 3, Modifier.weight(1f)) {
                    listOf(Icons.Chats to "Chats", Icons.Orbit to "Orbit", Icons.You to "You").forEachIndexed { index, (icon, name) ->
                        LiquidBottomTab(index == tab, { tab = index }) {
                            Icon(icon, null)
                            Text(name, style = Type.tab, maxLines = 1)
                        }
                    }
                }
                LiquidButton({ searching = true }, page, Modifier.semantics { contentDescription = "Search" }, height = 64.dp, padding = 21.dp) {
                    Icon(Icons.Search, null)
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    words: androidx.compose.foundation.text.input.TextFieldState, backdrop: Backdrop, modifier: Modifier = Modifier, onGo: () -> Unit,
) {
    val palette = LocalPalette.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    GlassBar(backdrop, modifier.height(56.dp)) {
        BasicTextField(
            words, Modifier.fillMaxWidth().padding(horizontal = 20.dp).focusRequester(focus),
            textStyle = Type.body.copy(color = palette.ink), cursorBrush = SolidColor(palette.control),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Go),
            onKeyboardAction = { onGo() },
            decorator = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (words.text.isEmpty()) Text("Type a name", color = palette.secondary)
                    field()
                }
            },
        )
    }
}

/** The large title of a page. */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, Type.largeTitle, maxLines = 2)

/** Room for the status bar above the title, and for the floating bar below the last row. */
@Composable
fun topRoom() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 18.dp

@Composable
fun bottomRoom() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BarRoom + callRoom()

/** Says what is wrong and offers the one thing that helps. Shows nothing while all is well. */
@Composable
fun Trouble(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val messenger = context.orbit.messenger
    val link by messenger.link.collectAsStateWithLifecycle()
    val palette = LocalPalette.current
    val plain = rememberCanvasBackdrop { drawRect(palette.cardSolid) }
    val (title, text, action) = when (link.state) {
        Link.LOGIN -> Triple("Facebook signed you out", "Log in again to go on. Your chats stay on this phone.", "Log in")
        Link.CHECK -> Triple(
            "Facebook wants to check that it's you", "Open Facebook, answer its questions, then come back. Orbit waits and doesn't try again by itself.", "Open Facebook",
        )
        Link.ERROR -> Triple("Orbit can't connect", link.detail.ifEmpty { "Facebook gave an answer that Orbit doesn't understand." }, "Try again")
        else -> return
    }
    Card(modifier) {
        Column(Modifier.padding(18.dp), Arrangement.spacedBy(6.dp)) {
            Text(title, style = Type.headline)
            Text(text, style = Type.subhead, color = palette.secondary)
            Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
                LiquidButton(
                    {
                        when (link.state) {
                            Link.LOGIN -> LoginActivity.open(context)
                            Link.CHECK -> runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url.ifEmpty { "https://www.facebook.com/" })))
                            }
                            else -> messenger.reconnect()
                        }
                    },
                    plain, height = 46.dp, lit = true,
                ) { Text(action, style = Type.subheadStrong, color = palette.onAccent) }
                if (link.state == Link.CHECK) LiquidButton(messenger::reconnect, plain, height = 46.dp, floats = false, surfaceColor = palette.fill) {
                    Text("I've done it", style = Type.subheadStrong)
                }
            }
        }
    }
}
