package io.github.ducanhdz208.glassenger.ui

import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.platform.LocalConfiguration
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

/** Whether the tabs stand at the side, as on a phone that lies on its side. Nothing floats below the last row then. */
private val LocalSideTabs = staticCompositionLocalOf { false }
private val SideTabsRoom = 84.dp

/** The room that the field of the search takes above its page where it stands at the top. */
internal val FieldRoom = 50.dp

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
    // A notification may lead away from here. The sheets would come back with the page.
    LaunchedEffect(here) {
        if (!here) {
            asideOpen = false
            blockedOpen = false
            licencesOpen = false
            meeting = false
        }
    }
    val lift = rememberLift()
    val above = Modifier.navigationBarsPadding().offset { IntOffset(0, -lift()) }

    // A chat that comes or goes is still above this page, and a step back belongs to it.
    BackHandler(here && searching) { stopSearching() }
    BackHandler(here && !searching && tab != 0) { tab = 0 }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE && maxWidth >= 540.dp
        val sides = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        Box(Modifier.fillMaxSize().layerBackdrop(page), Alignment.TopCenter) {
            Ground()
            val flight = LocalFlight.current
            val room = if (landscape) sides else Modifier.widthIn(max = 640.dp)
            CompositionLocalProvider(LocalPage provides window, LocalSideTabs provides landscape) {
                Tabs(tab.takeUnless { searching }, 3, landscape, room.fillMaxSize(), { !chatList.isScrollInProgress && here }) { shown, front ->
                    // What flies lies above everything, so nothing does while there is a search: it would cover the field.
                    CompositionLocalProvider(LocalFlight provides flight.takeIf { front }) {
                        Box(if (landscape) Modifier.padding(end = SideTabsRoom) else Modifier) {
                            saved.SaveableStateProvider(shown) {
                                when (shown) {
                                    0 -> ChatsPage(chats, chatList, landscape = landscape, onShowAside = { asideOpen = true }, onNew = { meeting = true }, onOpen = onOpen)
                                    1 -> CallsPage(callList, onOpen)
                                    else -> YouPage(youScroll, onBlocked = { blockedOpen = true }) { licencesOpen = true }
                                }
                            }
                        }
                    }
                }
                CompositionLocalProvider(LocalFlight provides null) {
                    AnimatedVisibility(searching, room, enter = fadeIn(tween(200)), exit = fadeOut(tween(140))) {
                        Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
                            SearchPage(last.second, last.first, chats.orEmpty(), fieldAbove = landscape) {
                                stopSearching()
                                onOpen(it)
                            }
                        }
                    }
                }
            }
        }
        TopEdge(page)
        val overlays = if (landscape) 14.dp else 82.dp
        CallBar(page, Modifier.align(Alignment.BottomCenter).then(above).padding(bottom = overlays), below = true)
        UndoBar(page, Modifier.align(Alignment.BottomCenter).then(above).padding(bottom = overlays + callRoom()))
        val arrives = rememberTurn(landscape)
        // At the side the search grows out of its button at the top, below the tabs turn into it.
        AnimatedContent(
            searching, Modifier.fillMaxSize(),
            transitionSpec = {
                val comes = if (landscape && targetState) fadeIn(tween(180)) + slideInHorizontally(spring(0.9f, 520f)) { it / 12 } else fadeIn(tween(160))
                comes togetherWith fadeOut(tween(120)) using null
            },
            label = "bar",
        ) { asks ->
            Box(Modifier.fillMaxSize().then(sides).then(if (landscape) Modifier.statusBarsPadding().navigationBarsPadding() else above), if (landscape) Alignment.TopCenter else Alignment.BottomCenter) {
                if (asks) Row(
                    (if (landscape) Modifier.padding(top = 8.dp).widthIn(max = 640.dp) else Modifier.padding(bottom = 10.dp).widthIn(max = 420.dp)).fillMaxWidth().padding(horizontal = 20.dp).height(if (landscape) 56.dp else 64.dp),
                    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                ) {
                    SearchField(words, page, Modifier.weight(1f)) {
                        val first = found?.firstOrNull().takeIf { words.text.isNotBlank() } // without a word all of them are found
                        if (first == null) keyboard?.hide() else { stopSearching(); onOpen(first) }
                    }
                    LiquidButton(stopSearching, page, Modifier.semantics { contentDescription = "Close search" }, height = 56.dp, padding = 17.dp) {
                        Icon(Icons.Cross, null)
                    }
                } else {
                    val search: @Composable () -> Unit = {
                        LiquidButton({ searching = true }, page, Modifier.semantics { contentDescription = "Search" }, height = 64.dp, padding = 21.dp) {
                            Icon(Icons.Search, null)
                        }
                    }
                    val bar: @Composable (Modifier) -> Unit = { place ->
                        TabBar(selected, tab, unread, page, landscape, place, { tab = it }, ::top)
                    }
                    if (landscape) Column(
                        Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).width(64.dp).graphicsLayer {
                            alpha = arrives().coerceIn(0f, 1f)
                            translationX = (1f - arrives()) * 40.dp.toPx()
                        },
                        Arrangement.spacedBy(10.dp),
                    ) {
                        search()
                        bar(Modifier.weight(1f, fill = false).height(208.dp))
                    } else Row(
                        Modifier.padding(bottom = 10.dp).widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 20.dp).graphicsLayer {
                            alpha = arrives().coerceIn(0f, 1f)
                            translationY = (1f - arrives()) * 40.dp.toPx()
                        },
                        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                    ) {
                        bar(Modifier.weight(1f))
                        search()
                    }
                }
            }
        }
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

/** The glass bar with the three tabs: below the page, or [upright] beside it. */
@Composable
private fun TabBar(selected: () -> Int, tab: Int, unread: Int, page: Backdrop, upright: Boolean, modifier: Modifier, choose: (Int) -> Unit, top: (Int) -> Unit) = Box(modifier) {
    LiquidBottomTabs(selected, choose, page, 3, if (upright) Modifier else Modifier.fillMaxWidth(), onTap = top, upright = upright) {
        for ((index, entry) in TABS.withIndex()) {
            val waiting = if (index == 0 && unread > 0) Modifier.semantics { stateDescription = if (unread == 1) "1 unread chat" else "$unread unread chats" } else Modifier
            LiquidBottomTab(index == tab, { top(index); choose(index) }, waiting) {
                Icon(entry.first, null, size = if (upright) 21.dp else 23.dp)
                Text(entry.second, style = Type.tab, maxLines = 1)
            }
        }
    }
    // Lies above the glass, which would take its colour.
    if (upright) Badge(unread, Modifier.align(Alignment.TopCenter).padding(top = 9.dp).offset(x = 14.dp))
    else Row(Modifier.matchParentSize().padding(horizontal = 4.dp)) {
        Box(Modifier.weight(1f), Alignment.TopCenter) { Badge(unread, Modifier.padding(top = 5.dp).offset(x = 17.dp)) }
        Spacer(Modifier.weight(2f))
    }
}

private val TABS = listOf(Icons.Chats to "Chats", Icons.Call to "Calls", Icons.You to "You")

/** From 0 to 1 once the phone was turned, for what comes to another edge of the screen then. Android turns the rest. */
@Composable
private fun rememberTurn(landscape: Boolean): () -> Float {
    val was = remember { booleanArrayOf(landscape) }
    val way = remember(landscape) { Animatable(if (was[0] == landscape) 1f else 0f) }
    LaunchedEffect(way) {
        was[0] = landscape
        way.animateTo(1f, spring(0.86f, 300f))
    }
    return remember(way) { { way.value } }
}

/**
 * The pages behind the tabs. One that was shown stays, out of sight, so that coming back to it only moves a picture and builds nothing anew.
 * The others are made while nobody is busy, one by one. When the phone is turned, those out of sight go: only one page has to find its new
 * place in that moment. [shown] is null while something else covers them all.
 */
@Composable
private fun Tabs(shown: Int?, count: Int, landscape: Boolean, modifier: Modifier, idle: () -> Boolean, page: @Composable (index: Int, front: Boolean) -> Unit) {
    val made = remember { mutableStateListOf<Int>() }
    val quiet by rememberUpdatedState(idle)
    var from by remember { mutableIntStateOf(shown ?: 0) }
    var last by remember { mutableIntStateOf(shown ?: 0) }
    val turned = remember { booleanArrayOf(landscape) }
    if (turned[0] != landscape) {
        turned[0] = landscape
        made.retainAll { it == (shown ?: last) }
    }
    if (shown != null && shown !in made) made += shown
    LaunchedEffect(landscape) {
        delay(1500)
        for (index in 0 until count) {
            snapshotFlow { quiet() }.first { it }
            if (index !in made) made += index
            delay(400)
        }
    }
    if (shown != null && shown != last) {
        from = last
        last = shown
    }
    Box(modifier) {
        for (index in made.sorted()) key(index) {
            val front = index == shown
            val strength = remember { Animatable(if (front && made.size == 1) 1f else 0f) } // the very first page is simply there
            val aside = remember { Animatable(0f) }
            LaunchedEffect(front) {
                if (!front) strength.animateTo(0f, tween(140)) else {
                    // Another tab lies to the side it comes from. After a search the page was there all along.
                    if (strength.value == 0f && from != index) aside.snapTo(if (index > from) 1f else -1f)
                    launch { strength.animateTo(1f, tween(200)) }
                    aside.animateTo(0f, spring(1f, 700f))
                }
            }
            val seen by remember { derivedStateOf { strength.value > 0f } }
            Box(
                Modifier.zIndex(if (front) 1f else 0f).layout { measurable, limits ->
                    val placed = measurable.measure(limits)
                    // What isn't placed isn't drawn, can't be touched and isn't read out.
                    layout(placed.width, placed.height) { if (front || seen) placed.place(0, 0) }
                }.graphicsLayer {
                    alpha = strength.value
                    translationX = aside.value * size.width / 15
                },
            ) { page(index, front) }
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
fun bottomRoom() = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + (if (LocalSideTabs.current) 18.dp else BarRoom) + callRoom()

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
