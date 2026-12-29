@file:OptIn(ExperimentalSharedTransitionApi::class)

package io.github.ducanhdz208.orbit.ui

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.activity.compose.BackHandler
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.core.animateFloatAsState
import io.github.ducanhdz208.orbit.ui.parts.Repainting
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.Crossfade
import android.app.Activity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.ducanhdz208.orbit.Wanted
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Crowd
import io.github.ducanhdz208.orbit.core.Member
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.theme.GlowTheme
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Tint
import io.github.ducanhdz208.orbit.ui.theme.DressedTheme
import io.github.ducanhdz208.orbit.ui.theme.ground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Lets the orb that was tapped fly into the chat, and back. */
class Flight(val stage: SharedTransitionScope, val chat: String?, val home: Boolean, val inChat: Boolean)

val LocalFlight = staticCompositionLocalOf<Flight?> { null }

/** Opens the page that asks for the PIN. */
val LocalUnlock = staticCompositionLocalOf<() -> Unit> { {} }

/** Opens the root-level photo gallery overlay. */
val LocalGallery = staticCompositionLocalOf<(Gallery) -> Unit> { {} }

/** The key of the photo currently flying in [PhotoGalleryViewer], so its bubble hides cleanly while in flight. */
val LocalOpenPhotoKey = staticCompositionLocalOf<String?> { null }

@Composable
fun Modifier.flies(chat: String): Modifier {
    val flight = LocalFlight.current
    if (flight == null || flight.chat != chat) return this
    // On the way home it takes its time and swings a little into its place.
    val path = remember(flight.home) { if (flight.home) spring<Rect>(0.78f, 280f) else spring(0.86f, 420f) }
    val visible = if (flight.inChat) !flight.home else flight.home
    return with(flight.stage) { this@flies.sharedElementWithCallerManagedVisibility(rememberSharedContentState(chat), visible = visible, boundsTransform = { _, _ -> path }) }
}

@Composable
fun Root() {
    val app = LocalContext.current.orbit
    val settings by app.settings.state.collectAsStateWithLifecycle()
    Repainting { GlowTheme(settings.look) {
        // The clock and the battery have to be read on the ground of this theme, whatever the phone's own is.
        val dark = LocalPalette.current.dark
        val view = LocalView.current
        SideEffect {
            (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } }
        }
        val seat by app.accounts.seat.collectAsStateWithLifecycle()
        val wanted by app.wanted.collectAsStateWithLifecycle()
        LaunchedEffect(wanted) { wanted?.let { if (it.account != seat.key) app.accounts.show(it.account) } }
        // Another account is another app: nothing of the first may be left on the screen.
        Announced { key(seat.key) {
            val loggedIn by seat.messenger.loggedIn.collectAsStateWithLifecycle()
            Crossfade(loggedIn, Modifier.fillMaxSize().ground(LocalPalette.current), tween(260), "login") { known ->
                when (known) {
                    null -> Unit // a few milliseconds
                    false -> Welcome()
                    true -> Pages(seat.key)
                }
            }
        } }
    } }
}

@Composable
private fun Pages(account: String) {
    val app = LocalContext.current.orbit
    val scope = rememberCoroutineScope()
    val friends by app.messenger.friends.collectAsStateWithLifecycle()
    val chats by app.messenger.chats.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    // Stays set on the way back, so that the orb knows where to land.
    var flying by remember { mutableStateOf(open) }
    val motion = remember { SeekableTransitionState(open) }
    val saved = rememberSaveableStateHolder()
    var info by rememberSaveable { mutableStateOf(false) }
    var unlocking by rememberSaveable { mutableStateOf(false) }
    val hero = remember { Hero() }
    var naming by remember { mutableStateOf<Member?>(null) }
    var held by remember { mutableStateOf<Held?>(null) }
    val hold = remember { { it: Held -> held = it } }
    var note by remember { mutableStateOf<NotePage?>(null) }
    val notes = remember { { page: NotePage -> note = page } }
    val unlock = remember { { unlocking = true } }
    var openGallery by remember { mutableStateOf<Gallery?>(null) }
    var hiddenPhotoKey by remember { mutableStateOf<String?>(null) }
    val showGallery = remember { { g: Gallery -> openGallery = g } }

    val wanted by app.wanted.collectAsStateWithLifecycle()
    LaunchedEffect(wanted) {
        wanted?.takeIf { it.account == account }?.let {
            info = false
            unlocking = false
            note = null
            held = null
            flying = it.chat
            open = it.chat
            app.wanted.value = null
        }
    }
    // What is said in the chat that is open needs no banner.
    DisposableEffect(open) {
        app.bell.open.value = open?.let { Wanted(account, it) }
        onDispose { app.bell.open.value = null }
    }
    // There may be no chat yet with somebody from the row of people.
    fun chatOf(id: String) = chats?.firstOrNull { it.id == id } ?: friends.firstOrNull { it.id == id }?.let(Crowd::asChat) ?: Chat(id)
    LaunchedEffect(open) {
        if (motion.currentState != open || motion.targetState != open) motion.animateTo(open)
        // It has landed. Still marked, it would fly between the tabs, which both have an orb for this chat.
        if (open == null) flying = null
    }
    PredictiveBackHandler(open != null) { progress ->
        try {
            progress.collect { motion.seekTo(it.progress * 0.3f, null) }
            open = null
        } catch (e: CancellationException) {
            scope.launch { motion.animateTo(open) }
            throw e
        }
    }

    // Until the chat is really gone, a hasty second step back must not turn the page below it.
    BackHandler(open == null && motion.currentState != null) {}

    Box(Modifier.fillMaxSize()) {
    SharedTransitionLayout(Modifier.fillMaxSize().background(LocalPalette.current.ground)) {
        val homeCovered = open != null && motion.currentState == open && motion.targetState == open
        CompositionLocalProvider(
            LocalFlight provides Flight(this@SharedTransitionLayout, flying, open == null, inChat = false),
            LocalUnlock provides unlock, LocalNotes provides notes, LocalHold provides hold, LocalHero provides hero, LocalGallery provides showGallery, LocalOpenPhotoKey provides hiddenPhotoKey,
        ) {
            // Keep Home mounted so returning from a chat is instant (zero recomposition), skipping GPU draw while fully covered.
            Box(
                Modifier.fillMaxSize()
                    .drawWithContent { if (!homeCovered) drawContent() }
                    .onTouch { if (open == null) flying = null },
            ) {
                Home(chats, open == null && motion.currentState == null) { chat ->
                    flying = chat.id
                    open = chat.id
                }
            }
        }
        rememberTransition(motion, "pages").AnimatedContent(
            transitionSpec = {
                if (targetState != null) fadeIn(tween(TRAVEL)) togetherWith fadeOut(tween(TRAVEL / 2))
                else fadeIn(tween(1)) togetherWith fadeOut(tween(HOME * 2 / 3))
            },
        ) { id ->
            if (id != null) {
                CompositionLocalProvider(
                    LocalFlight provides Flight(this@SharedTransitionLayout, flying, open == null, inChat = true),
                    LocalUnlock provides unlock, LocalNotes provides notes, LocalHold provides hold, LocalHero provides hero, LocalGallery provides showGallery, LocalOpenPhotoKey provides hiddenPhotoKey,
                ) {
                    saved.SaveableStateProvider(id) {
                        val chat = chatOf(id)
                        ChatDress(chat, covered = info || open != id) {
                            Conversation(chat, { info = true }) { open = null }
                        }
                    }
                }
            }
        }
    }
    // Above everything that flies: an orb on its way into the chat must not be seen on this page.
    val about = remember { mutableStateOf(open) }.apply { if (open != null) value = open }.value
    val share by animateFloatAsState(if (info && open != null) 1f else 0f, spring(0.9f, 330f, 0.002f), label = "about")
    hero.share = share.coerceIn(0f, 1f)
    if (about != null && (share > 0f || info && open != null)) DressedTheme(rememberDress(chatOf(about), gently = info), whole = false) {
        val chat = chatOf(about)
        val leave = { if (info) info = false else open = null }
        CompositionLocalProvider(LocalHero provides hero, LocalGallery provides showGallery, LocalOpenPhotoKey provides hiddenPhotoKey) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = (hero.share * 1.5f).coerceAtMost(1f) }) { InfoPage(chat, info, leave) { naming = it } }
        }
        Travelling(hero, chat)
        // The same button in the same place on both pages: it does not move, only what lies behind it changes.
        val ground = LocalPalette.current.ground
        LiquidButton(
            leave, rememberCanvasBackdrop { drawRect(ground) },
            Modifier.statusBarsPadding().padding(start = 12.dp, top = 6.dp).graphicsLayer { alpha = (hero.share * 5f).coerceAtMost(1f) }.semantics { contentDescription = "Back" }, height = 52.dp, padding = 15.dp,
        ) { Icon(Icons.Back, null) }
        Naming(chat, naming.takeIf { info }) { naming = null }
    }
    held?.let { one ->
        key(one) {
            HeldChat(one, { chat ->
                flying = chat.id
                open = chat.id
            }) { held = null }
        }
    }
    NotePages(note, chats.orEmpty(), { note = it }) { id ->
        flying = id
        open = id
    }
    AnimatedVisibility(unlocking, enter = fadeIn(tween(TRAVEL)) + slideInVertically(spring(0.9f, 420f)) { it / 6 }, exit = fadeOut(tween(200)) + slideOutVertically(spring(1f, 600f)) { it / 6 }) { PinPage(unlocking) { unlocking = false } }
    PhotoGalleryViewer(openGallery, onHiddenKeyChanged = { hiddenPhotoKey = it }) { openGallery = null }
    }
}

/** Tells when a finger comes down, without taking anything from whoever is below. */
private fun Modifier.onTouch(begins: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        begins()
    }
}

private const val TRAVEL = 260
private const val HOME = 320
