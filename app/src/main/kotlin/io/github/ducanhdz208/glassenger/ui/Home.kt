package io.github.ducanhdz208.glassenger.ui

import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.github.ducanhdz208.glassenger.call.CallBar
import io.github.ducanhdz208.glassenger.call.callRoom
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Link
import io.github.ducanhdz208.glassenger.core.Links
import io.github.ducanhdz208.glassenger.core.Signs
import io.github.ducanhdz208.glassenger.core.search
import io.github.ducanhdz208.glassenger.login.LoginActivity
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidBottomTab
import io.github.ducanhdz208.glassenger.ui.glass.LiquidBottomTabs
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Card
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.TopEdge
import io.github.ducanhdz208.glassenger.ui.theme.Ground
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.parts.LocalPage
import io.github.ducanhdz208.glassenger.ui.parts.LocalUnder
import io.github.ducanhdz208.glassenger.ui.parts.rememberFromWindow
import kotlinx.coroutines.launch

/** The room that the floating bar takes at the bottom, without the edge of the screen. */
val BarRoom = 84.dp

/** From how many rows down the way to the top is cut short. */
private const val FAR = 14

/** [here] is false while a chat is above it, or on its way. */
@Composable
fun Home(chats: List<Chat>?, here: Boolean, onOpen: (Chat) -> Unit) {
    val page = rememberLayerBackdrop()
    val window = rememberFromWindow(page)
    val saved = rememberSaveableStateHolder()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The bar watches this reader for changes, so it has to stay the same object on every recomposition.
    val current by rememberUpdatedState(tab)
    val selected = remember { { current } }
    var searching by rememberSaveable { mutableStateOf(false) }
    var asideOpen by remember { mutableStateOf(false) }
    var blockedOpen by remember { mutableStateOf(false) }
    var licencesOpen by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var meeting by remember { mutableStateOf(false) }
    val words = rememberTextFieldState()
    // Kept here, so that the bar can bring the pages back to their top.
    val chatList = rememberLazyListState()
    val callList = rememberLazyListState()
    val youScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val unread = remember(chats) { Signs.unread(chats.orEmpty()) }
    /** A tap on the bar leads to the top of a page: the one that is shown runs there, another one begins there. */
    fun top(index: Int) {
        when (index) {
            0 -> if (tab != 0) chatList.requestScrollToItem(0) else scope.launch {
                // Only the last bit of the way is shown. All of it would take too long.
                if (chatList.firstVisibleItemIndex > FAR) chatList.scrollToItem(FAR)
                chatList.animateScrollToItem(0)
            }
            1 -> if (tab != 1) callList.requestScrollToItem(0) else scope.launch {
                if (callList.firstVisibleItemIndex > FAR) callList.scrollToItem(FAR)
                callList.animateScrollToItem(0)
            }
            2 -> scope.launch { if (tab != 2) youScroll.scrollTo(0) else youScroll.animateScrollTo(0, spring(1f, 300f)) }
        }
    }
    val stopSearching = {
        searching = false
        focus.clearFocus()
        words.clearText()
    }
    val found = if (searching) remember(chats, words.text.toString()) { search(chats.orEmpty(), words.text.toString()) } else null
    // Stays what it was while the page goes, or it would say for a moment that there is nothing.
    val last = remember { mutableStateOf("" to emptyList<Chat>()) }.apply { if (found != null) value = words.text.toString() to found }.value
    val lift = rememberLift()
    val above = Modifier.navigationBarsPadding().offset { IntOffset(0, -lift()) }

    // A chat that comes or goes is still above this page, and a step back belongs to it.
    BackHandler(here && searching) { stopSearching() }
    BackHandler(here && !searching && tab != 0) { tab = 0 }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(page), Alignment.TopCenter) {
            Ground()
            val destination = if (searching) -1 else tab
            val flight = LocalFlight.current
            AnimatedContent(
                destination,
                Modifier.widthIn(max = 640.dp).fillMaxSize(),
                transitionSpec = {
                    val enter = fadeIn(tween(200))
                    if (targetState < 0 || initialState < 0) enter togetherWith fadeOut(tween(140))
                    else {
                        val direction = if (targetState > initialState) 1 else -1
                        (enter + slideInHorizontally(tween(230)) { direction * it / 15 }) togetherWith fadeOut(tween(140))
                    }
                },
                label = "tabs",
            ) { shown ->
                // What flies lies above everything, so nothing does while there is a search: it would cover the field.
                CompositionLocalProvider(LocalFlight provides flight.takeIf { shown == destination && !searching }, LocalPage provides window) {
                    when (shown) {
                        -1 -> SearchPage(last.second, last.first, chats.orEmpty()) {
                            stopSearching()
                            onOpen(it)
                        }
                        else -> saved.SaveableStateProvider(shown) {
                            when (shown) {
                                0 -> ChatsPage(chats, chatList, onShowAside = { asideOpen = true }, onNew = { meeting = true }, onOpen = onOpen)
                                1 -> CallsPage(callList, onOpen)
                                else -> YouPage(youScroll, onBlocked = { blockedOpen = true }) { licencesOpen = true }
                            }
                        }
                    }
                }
            }
        }
        TopEdge(page)
        CallBar(page, Modifier.align(Alignment.BottomCenter).then(above).padding(bottom = 82.dp), below = true)
        UndoBar(page, Modifier.align(Alignment.BottomCenter).then(above).padding(bottom = 82.dp + callRoom()))
        // One turns into the other in its place, and both stand on the same line. The way up to the keyboard comes after that.
        AnimatedContent(
            searching, Modifier.align(Alignment.BottomCenter).then(above).padding(bottom = 10.dp).widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 20.dp),
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) using null }, label = "bar",
        ) { asks -> Row(Modifier.fillMaxWidth().height(64.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (asks) {
                SearchField(words, page, Modifier.weight(1f)) { found?.firstOrNull()?.let { stopSearching(); onOpen(it) } }
                LiquidButton(stopSearching, page, Modifier.semantics { contentDescription = "Close search" }, height = 56.dp, padding = 17.dp) {
                    Icon(Icons.Cross, null)
                }
            } else {
                Box(Modifier.weight(1f)) {
                    LiquidBottomTabs(selected, { tab = it }, page, 3, Modifier.fillMaxWidth(), onTap = ::top) {
                        listOf(Icons.Chats to "Chats", Icons.Call to "Calls", Icons.You to "You").forEachIndexed { index, (icon, name) ->
                            val waiting = if (index == 0 && unread > 0) Modifier.semantics { stateDescription = if (unread == 1) "1 unread chat" else "$unread unread chats" } else Modifier
                            LiquidBottomTab(index == tab, { top(index); tab = index }, waiting) {
                                Icon(icon, null, size = 23.dp)
                                Text(name, style = Type.tab, maxLines = 1)
                            }
                        }
                    }
                    // Above the bar and not in it: the bar draws what it holds in one colour under its glass, and a number would be lost there.
                    Row(Modifier.matchParentSize().padding(horizontal = 4.dp)) {
                        Box(Modifier.weight(1f), Alignment.TopCenter) { Badge(unread, Modifier.padding(top = 5.dp).offset(x = 17.dp)) }
                        Spacer(Modifier.weight(2f))
                    }
                }
                LiquidButton({ searching = true }, page, Modifier.semantics { contentDescription = "Search" }, height = 64.dp, padding = 21.dp) {
                    Icon(Icons.Search, null)
                }
            }
        } }
        if (tab == 2 && !searching) CompositionLocalProvider(LocalUnder provides page) {
            BlockedSheet(here && blockedOpen) { blockedOpen = false }
            LicencesSheet(here && licencesOpen) { licencesOpen = false }
        }
        if (tab == 0 && !searching) CompositionLocalProvider(LocalUnder provides page) {
            AsideSheet(here && asideOpen, { asideOpen = false }) { chat ->
                asideOpen = false
                onOpen(chat)
            }
            NewChatSheet(here && meeting, { meeting = false }) { chat ->
                meeting = false
                focus.clearFocus()
                keyboard?.hide()
                onOpen(chat)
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
            words, Modifier.fillMaxSize().focusRequester(focus),
            textStyle = Type.body.copy(color = palette.ink), cursorBrush = SolidColor(palette.control),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Go),
            onKeyboardAction = { onGo() },
            decorator = { field ->
                Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), Alignment.CenterStart) {
                    if (words.text.isEmpty()) Text("Search", color = palette.secondary)
                    field()
                }
            },
        )
    }
}

/**
 * How far what stands at the bottom has to go up for the keyboard, in pixels. It goes by itself to where the keyboard will end: some keyboards
 * arrive in one step, or grow by a row once they are there, and following them would be a jerk. While the keyboard glides it is never behind it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun rememberLift(): () -> Int {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val start = WindowInsets.imeAnimationSource
    val goal = WindowInsets.imeAnimationTarget
    val bars = WindowInsets.navigationBars
    val own = remember { Animatable(ime.getBottom(density).toFloat()) }
    LaunchedEffect(density) { snapshotFlow { goal.getBottom(density) }.collectLatest { own.animateTo(it.toFloat(), spring(1f, 900f)) } }
    return remember(density) { {
        val now = ime.getBottom(density)
        val at = own.value.roundToInt()
        ((if (start.getBottom(density) != goal.getBottom(density)) maxOf(at, now) else at) - bars.getBottom(density)).coerceAtLeast(0)
    } }
}

/** The large title of a page. */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier, maxLines: Int = 2) =
    Text(text, modifier.semantics { heading() }, Type.largeTitle, maxLines = maxLines)

/** Room for the status bar above the title, and for the floating bar below the last row. */
@Composable
fun topRoom() = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 18.dp

@Composable
fun bottomRoom() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BarRoom + callRoom()

/** Says what is wrong and offers the one thing that helps. Shows nothing while all is well. */
@Composable
fun Trouble(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val messenger = context.glassenger.messenger
    val link by messenger.link.collectAsStateWithLifecycle()
    val palette = LocalPalette.current
    val plain = rememberCardBackdrop(palette.cardSolid)
    val (title, text, action) = when (link.state) {
        Link.LOGIN -> Triple("Facebook signed you out", "Log in again to go on. Your chats stay on this phone.", "Log in")
        Link.CHECK -> Triple(
            "Facebook wants to check that it's you", "Open Facebook, answer its questions, then come back. Glassenger waits and doesn't try again by itself.", "Open Facebook",
        )
        Link.ERROR -> Triple("Glassenger can't connect", link.detail.ifEmpty { "Facebook gave an answer that Glassenger doesn't understand." }, "Try again")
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
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url.takeIf(Links::onFacebook) ?: "https://www.facebook.com/")))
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
