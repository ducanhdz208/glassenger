@file:OptIn(ExperimentalSharedTransitionApi::class)

package io.github.ducanhdz208.glassenger.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.github.ducanhdz208.glassenger.Wanted
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Crowd
import io.github.ducanhdz208.glassenger.core.Member
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.media.VoiceBar
import io.github.ducanhdz208.glassenger.ui.parts.Clock
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Lift
import io.github.ducanhdz208.glassenger.ui.parts.LocalUnder
import io.github.ducanhdz208.glassenger.ui.parts.Repainting
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.DressedTheme
import io.github.ducanhdz208.glassenger.ui.theme.GlowTheme
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Tint
import io.github.ducanhdz208.glassenger.ui.theme.ground
import io.github.ducanhdz208.glassenger.ui.theme.isDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Lets the orb that was tapped fly into the chat, and back. */
@Immutable
data class Flight(val stage: SharedTransitionScope, val chat: String?, val home: Boolean, val inChat: Boolean)

val LocalFlight = compositionLocalOf<Flight?> { null }

/** Opens the page that asks for the PIN. */
val LocalUnlock = staticCompositionLocalOf<() -> Unit> { {} }

/** Opens the root-level photo gallery overlay. */
val LocalGallery = staticCompositionLocalOf<(Gallery) -> Unit> { {} }

/** The key of the photo currently flying in [PhotoGalleryViewer], so its bubble hides cleanly while in flight. */
val LocalOpenPhotoKey = compositionLocalOf<String?> { null }

@Composable
fun Modifier.flies(chat: String): Modifier {
    val flight = LocalFlight.current
    if (flight == null || flight.chat != chat) return this
    val path = remember { spring<Rect>(0.93f, 440f) }
    val visible = if (flight.inChat) !flight.home else flight.home
    return with(flight.stage) { this@flies.sharedElementWithCallerManagedVisibility(rememberSharedContentState(chat), visible = visible, boundsTransform = { _, _ -> path }) }
}

@Composable
fun Root() {
    val app = LocalContext.current.glassenger
    val settings by app.settings.state.collectAsStateWithLifecycle()
    Repainting { GlowTheme(settings.look, settings.light.isDark()) {
        // The clock and the battery have to be read on the ground of this theme, whatever the phone's own is.
        Clock(LocalPalette.current.dark)
        val seat by app.accounts.seat.collectAsStateWithLifecycle()
        val wanted by app.wanted.collectAsStateWithLifecycle()
        val asked by app.asked.collectAsStateWithLifecycle()
        // Another account is another app: nothing of the first may be left on the screen.
        BehindLock {
        // What a notification or another app asks for can bring another account forward, and that only once somebody is let in.
        LaunchedEffect(wanted) { wanted?.let { if (it.account != seat.key) app.accounts.show(it.account) } }
        LaunchedEffect(asked) {
            asked?.let {
                app.accounts.show(it)
                app.asked.value = null
            }
        }
        Announced { key(seat.key) {
            val loggedIn by seat.messenger.loggedIn.collectAsStateWithLifecycle()
            Crossfade(loggedIn, Modifier.fillMaxSize().ground(LocalPalette.current), tween(260), "login") { known ->
                when (known) {
                    null -> Unit // a few milliseconds
                    false -> Welcome()
                    true -> Pages(seat.key)
                }
            }
        } } }
    } }
}

@Composable
private fun Pages(account: String) {
    val app = LocalContext.current.glassenger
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
    var sheet by remember { mutableStateOf<InfoSheet?>(null) }
    // Somebody who was met a moment ago and is in no list yet.
    var met by remember { mutableStateOf<Chat?>(null) }
    var held by remember { mutableStateOf<Held?>(null) }
    val hold = remember { { it: Held -> held = it } }
    val heldLine = remember { Lift() }
    var note by remember { mutableStateOf<NotePage?>(null) }
    val notes = remember { { page: NotePage -> note = page } }
    val unlock = remember { { unlocking = true } }
    val gallery = remember { GalleryMotion() }
    val showGallery = remember(gallery) { gallery::open }
    val hiddenPhotoKey = gallery.hiddenKey

    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val wanted by app.wanted.collectAsStateWithLifecycle()
    LaunchedEffect(wanted) {
        wanted?.takeIf { it.account == account }?.let {
            info = false
            unlocking = false
            note = null
            held = null
            sheet = null
            naming = null
            gallery.close(flyBack = false)
            app.bell.setup.value = false
            // What is typed now would still go into the search, or into whatever else was being written.
            keyboard?.hide()
            focus.clearFocus()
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
    fun known(id: String) = chats?.firstOrNull { it.id == id } ?: friends.firstOrNull { it.id == id }?.let(Crowd::asChat) ?: met?.takeIf { it.id == id }
    // Nor is one that was put away in a list, and once Android has ended Glassenger nobody was met any more.
    val lost = open?.takeIf { chats != null && known(it) == null }
    val away by produceState<Chat?>(null, lost) { value = lost?.let { id -> app.messenger.aside().firstOrNull { it.id == id } } }
    fun chatOf(id: String) = known(id) ?: away?.takeIf { it.id == id } ?: Chat(id)
    LaunchedEffect(open) {
        if (motion.currentState != open || motion.targetState != open) motion.animateTo(open)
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

    // A chat begins at its latest message, also one that was left further up the last time.
    var before by remember { mutableStateOf(open) }
    LaunchedEffect(motion.currentState, open) {
        val now = motion.currentState ?: open
        if (before != now) before?.let(saved::removeState)
        before = now
    }

    // Until the chat is really gone, a hasty second step back must not turn the page below it.
    BackHandler(open == null && motion.currentState != null) {}

    // For the glass of what opens above everything. Drawing it takes time, so only as long as there is any.
    val behind = rememberLayerBackdrop()
    val above = lingering(held != null || note != null || app.voices.said != null) // the voice player is glass too
    Box(Modifier.fillMaxSize()) {
    SharedTransitionLayout(Modifier.fillMaxSize().then(if (above) Modifier.layerBackdrop(behind) else Modifier).background(LocalPalette.current.ground)) {
        val stage = this
        LaunchedEffect(open, flying) {
            if (open == null && flying != null) {
                withFrameNanos { }
                snapshotFlow { motion.currentState == null && motion.targetState == null && !stage.isTransitionActive }.first { it }
                flying = null
            }
        }
        val pages = rememberTransition(motion, "pages")
        val homeCovered = open != null && motion.currentState == open && motion.targetState == open
        CompositionLocalProvider(
            LocalFlight provides Flight(this@SharedTransitionLayout, flying, open == null, inChat = false),
            LocalUnlock provides unlock, LocalNotes provides notes, LocalHold provides hold, LocalHeldLine provides heldLine, LocalHero provides hero, LocalGallery provides showGallery, LocalOpenPhotoKey provides hiddenPhotoKey,
        ) {
            // The list gives way a little to the page that comes over it. Not a part of [pages]: there the value stayed where it was, and the list
            // aside for good, when somebody went back while the chat was still coming in.
            val asideState = animateFloatAsState(if (open != null) 1f else 0f, tween(if (open != null) SLIDE else HOME, easing = if (open != null) Sliding else FastOutSlowInEasing), label = "aside")
            // Keep Home mounted so returning from a chat is instant (zero recomposition), skipping GPU draw while fully covered.
            Box(
                Modifier.fillMaxSize().graphicsLayer { translationX = -0.22f * size.width * asideState.value }
                    .drawWithContent {
                        val aside = asideState.value
                        if (!homeCovered || stage.isTransitionActive) drawContent()
                        if (aside > 0f && !homeCovered) drawRect(Color.Black, alpha = 0.16f * aside)
                    },
            ) {
                Home(chats, open == null && motion.currentState == null) { chat ->
                    met = chat
                    flying = chat.id
                    open = chat.id
                }
            }
        }
        // Filled from the beginning: next to a page that is not there the content would grow out of the corner, from no size at all.
        // From a chat into another one, as by a tap on somebody who is named there.
        val openChat = remember { { person: Chat -> met = person; info = false; flying = person.id; open = person.id } }
        pages.AnimatedContent(
            Modifier.fillMaxSize(),
            transitionSpec = {
                if (targetState != null) (slideInHorizontally(tween(SLIDE, easing = Sliding)) { it } togetherWith fadeOut(tween(TRAVEL / 2))) using null
                else (EnterTransition.None togetherWith slideOutHorizontally(tween(HOME, easing = FastOutSlowInEasing)) { it }) using null
            },
        ) { id ->
            if (id != null) {
                CompositionLocalProvider(
                    LocalFlight provides Flight(this@SharedTransitionLayout, flying, open == null, inChat = true),
                    LocalUnlock provides unlock, LocalNotes provides notes, LocalHold provides hold, LocalHeldLine provides heldLine, LocalHero provides hero, LocalGallery provides showGallery, LocalOpenPhotoKey provides hiddenPhotoKey,
                    LocalOpenChat provides openChat,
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
    InfoOverlay(
        chat = about?.let(::chatOf),
        shown = info && open != null,
        hero = hero,
        sheet = sheet,
        naming = naming,
        onSheet = { sheet = it },
        onNaming = { naming = it },
        onReopen = { info = true },
        onLeave = { if (info) info = false else open = null },
        onOpenChat = { person ->
            met = person
            info = false
            flying = person.id
            open = person.id
        },
        onUnlock = unlock,
    )
    CompositionLocalProvider(LocalUnder provides behind) {
    held?.let { one ->
        key(one) {
            HeldChat(one, heldLine, { chat ->
                flying = chat.id
                open = chat.id
            }) { held = null }
        }
    }
    NotePages(note, chats.orEmpty(), { note = it }) { id ->
        flying = id
        open = id
    }
    }
    VoiceBar(open, behind)
    AnimatedVisibility(unlocking, enter = fadeIn(tween(TRAVEL)) + slideInVertically(spring(0.9f, 420f)) { it / 6 }, exit = fadeOut(tween(200)) + slideOutVertically(spring(1f, 600f)) { it / 6 }) { PinPage(unlocking) { unlocking = false } }
    PhotoGalleryViewer(gallery)
    SharePage()
    }
}

/** Isolated overlay so the hero flight spring does not recompose [Pages] on every frame. */
@Composable
private fun InfoOverlay(
    chat: Chat?,
    shown: Boolean,
    hero: Hero,
    sheet: InfoSheet?,
    naming: Member?,
    onSheet: (InfoSheet?) -> Unit,
    onNaming: (Member?) -> Unit,
    onReopen: () -> Unit,
    onLeave: () -> Unit,
    onOpenChat: (Chat) -> Unit,
    onUnlock: () -> Unit,
) {
    val showGallery = LocalGallery.current
    val hiddenPhotoKey = LocalOpenPhotoKey.current
    var mounted by remember { mutableStateOf(false) }
    val kept = remember { mutableStateOf(chat) }.apply { if (chat != null) value = chat }.value
    LaunchedEffect(shown, chat?.id) {
        if (shown && chat != null) {
            if (!mounted) {
                hero.large = null
                mounted = true
                withTimeoutOrNull(80L) { snapshotFlow { hero.large }.first { it != null } }
                withFrameNanos { }
            } else if (hero.large == null) {
                withTimeoutOrNull(80L) { snapshotFlow { hero.large }.first { it != null } }
            }
            hero.progress.animateTo(1f, spring(0.92f, 460f, 0.004f))
        } else if (mounted) {
            hero.progress.animateTo(0f, spring(0.92f, 480f, 0.004f))
            hero.progress.snapTo(0f)
            mounted = false
            hero.large = null
        } else {
            hero.progress.snapTo(0f)
        }
    }
    if (!mounted || kept == null) return
    DressedTheme(rememberDress(kept, gently = shown), whole = false) {
        val page = rememberLayerBackdrop()
        val sheets = lingering(sheet != null || naming != null)
        CompositionLocalProvider(LocalHero provides hero, LocalGallery provides showGallery, LocalOpenPhotoKey provides hiddenPhotoKey) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = (hero.share * 1.5f).coerceAtMost(1f) }.then(if (sheets) Modifier.layerBackdrop(page) else Modifier)) {
                InfoPage(kept, shown, onLeave, onSheet, onOpenChat, onNaming)
            }
        }
        if (!shown) {
            Box(
                Modifier.fillMaxSize().pointerInput(hero, onReopen) {
                    detectTapGestures { pos ->
                        val avatarHit = hero.currentRect()?.inflate(16.dp.toPx())?.contains(pos) == true
                        val headerHit = hero.header?.inflate(8.dp.toPx())?.contains(pos) == true
                        if (avatarHit || headerHit) onReopen()
                    }
                },
            )
        }
        Travelling(hero, kept)
        val ground = LocalPalette.current.ground
        LiquidButton(
            onLeave, rememberCardBackdrop(ground),
            Modifier.statusBarsPadding().padding(start = 12.dp, top = 6.dp).graphicsLayer { alpha = (hero.share * 5f).coerceAtMost(1f) }.semantics { contentDescription = "Back" }, height = 52.dp, padding = 15.dp,
        ) { Icon(Icons.Back, null) }
        CompositionLocalProvider(LocalUnder provides page, LocalGallery provides showGallery, LocalOpenPhotoKey provides hiddenPhotoKey, LocalUnlock provides onUnlock) {
            InfoSheets(kept, shown, sheet, onSheet, onLeave, onNaming, onOpenChat)
            Naming(kept, naming.takeIf { shown }) { onNaming(null) }
        }
    }
}

/** Whether something is there, or was a moment ago and is still on its way out. */
@Composable
internal fun lingering(on: Boolean): Boolean {
    var still by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (!on) delay(700)
        still = on
    }
    return on || still
}

private const val TRAVEL = 260
private const val SLIDE = 400
private val Sliding = CubicBezierEasing(0.2f, 0.88f, 0.22f, 1f) // quick to leave, slow to arrive
private const val HOME = 320
