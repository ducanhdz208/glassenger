package io.github.ducanhdz208.glassenger.ui

import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Finding
import io.github.ducanhdz208.glassenger.core.People
import io.github.ducanhdz208.glassenger.core.search
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.LiveOrb
import io.github.ducanhdz208.glassenger.ui.parts.Orb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberNow
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.snapshotFlow

/** The longest name of a group. */
internal const val GROUP_NAME = 100

/** If there is no chat with [person] yet, Messenger makes one while the page is open already. */
internal fun meet(app: GlassengerApp, person: String) {
    val messenger = app.messenger
    if (messenger.chats.value.orEmpty().any { it.id == person }) return
    app.scope.launch(Dispatchers.Main) { messenger.meet(person)?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() } }
}

/** Whom to write to. A tap on somebody opens the chat with them, and several people become a group on the same sheet. */
@Composable
fun NewChatSheet(shown: Boolean, onClose: () -> Unit, onOpen: (Chat) -> Unit) = SheetOver(shown, onClose) {
    val app = LocalContext.current.glassenger
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val open by rememberUpdatedState(shown)
    val chosen = remember { mutableStateListOf<Chat>() }
    val name = remember { TextFieldState() }
    var group by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun back() {
        group = false
        chosen.clear()
    }
    // The sheet stays until there is a group to go to. It may be closed before that, and then a word has to do.
    fun create() {
        if (busy || chosen.size < People.FEWEST) return
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        busy = true
        val messenger = app.messenger
        val people = chosen.toList()
        val called = name.text.toString().trim()
        app.scope.launch(Dispatchers.Main) {
            val made = messenger.createGroup(people.map { it.id }, called)
            // The list hears of it a moment later, and knows more than what was chosen here.
            val listed = if (made.chat.isEmpty()) null else withTimeoutOrNull(1_500) { messenger.chats.first { all -> all.orEmpty().any { it.id == made.chat } } }?.firstOrNull { it.id == made.chat }
            busy = false
            when {
                made.chat.isEmpty() -> Toast.makeText(app, made.problem, Toast.LENGTH_LONG).show()
                scope.isActive && open -> onOpen(listed ?: Chat(made.chat, called.ifEmpty { People.nameOf(people) }, group = true))
                else -> Toast.makeText(app, "The group was created", Toast.LENGTH_SHORT).show()
            }
        }
    }
    BackHandler(shown && group && !busy) { back() }
    Choosing(
        shown, if (busy) "Creating the group…" else if (group) "New group" else "New chat", chosen.takeIf { group }, eager = true, back = group && !busy, onBack = { if (group && !busy) back() else onClose() },
        lead = if (group) null else ({ group = true }),
        onTap = { person ->
            if (!group) { onOpen(person); meet(app, person.id) } else if (!busy) chosen.turn(person)
        },
    ) { behind ->
        Foot(group && chosen.isNotEmpty()) {
            GlassBar(behind, Modifier.weight(1f).heightIn(min = 54.dp)) {
                OneLine(name, "Group name (optional)", Modifier.weight(1f).padding(horizontal = 20.dp), GROUP_NAME, KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)) { create() }
            }
            Main("Create", chosen.size >= People.FEWEST && !busy, behind, tap = ::create)
        }
    }
}

/** More people for a group. [inside] are those who are in it already. */
@Composable
fun AddPeopleSheet(chat: Chat, inside: Set<String>, shown: Boolean, onClose: () -> Unit) = SheetOver(shown, onClose) {
    val app = LocalContext.current.glassenger
    val haptics = LocalHapticFeedback.current
    val chosen = remember { mutableStateListOf<Chat>() }
    fun add() {
        if (chosen.isEmpty()) return
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        val messenger = app.messenger
        val people = chosen.toList()
        onClose()
        app.scope.launch(Dispatchers.Main) {
            val problem = messenger.addPeople(chat.id, people.map { it.id })
            Toast.makeText(app, problem ?: if (people.size == 1) "${people[0].short} was added" else "${people.size} people were added", Toast.LENGTH_SHORT).show()
        }
    }
    Choosing(shown, "Add people", chosen, eager = false, back = false, onBack = onClose, inside = inside, onTap = { chosen.turn(it) }) { behind ->
        Foot(chosen.isNotEmpty()) {
            // Stays what it was while it goes.
            val last = remember { mutableStateOf("") }.apply { if (chosen.isNotEmpty()) value = if (chosen.size == 1) "Add ${chosen[0].short}" else "Add ${chosen.size} people" }.value
            Main(last, true, behind, Modifier.weight(1f), wide = true, tap = ::add)
        }
    }
}

/** Chooses somebody, or no longer. */
private fun SnapshotStateList<Chat>.turn(person: Chat) {
    if (!removeAll { it.id == person.id }) add(person)
}

/**
 * Looks for people: what the phone knows is there at once, and Facebook is asked for the others. With [chosen] there may be
 * several, who stand above the words, and without it a tap is all. The list lies below the glass with the words.
 */
@Composable
private fun Choosing(
    shown: Boolean, title: String, chosen: SnapshotStateList<Chat>?, eager: Boolean, back: Boolean, onBack: () -> Unit, inside: Set<String> = emptySet(), lead: (() -> Unit)? = null,
    onTap: (Chat) -> Unit, foot: @Composable BoxScope.(Backdrop) -> Unit,
) {
    val messenger = LocalContext.current.glassenger.messenger
    val palette = LocalPalette.current
    val chats by messenger.chats.collectAsStateWithLifecycle()
    val friends by messenger.friends.collectAsStateWithLifecycle()
    val me by messenger.me.collectAsStateWithLifecycle()
    val behind = rememberLayerBackdrop()
    val plain = rememberCardBackdrop(palette.sheet)
    val list = rememberLazyListState()
    val head = remember { mutableIntStateOf(0) }
    val words = remember { TextFieldState() }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(shown) { if (!shown) keyboard?.hide() else if (eager) { delay(320); runCatching { focus.requestFocus() } } }

    val wanted = words.text.toString().trim()
    val ask = wanted.length >= People.SHORTEST
    val known = remember(chats, friends, me) { People.known(chats.orEmpty(), friends, me.id) }
    val here = remember(known, wanted) { search(known, wanted) }
    val heard = remember { HashMap<String, Finding>() } // nobody is asked twice about the same words
    var answer by remember { mutableStateOf("" to Finding()) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(wanted, tries) {
        if (list.firstVisibleItemIndex > 0) list.scrollToItem(0)
        if (!ask) {
            answer = "" to Finding()
            return@LaunchedEffect
        }
        val finding = heard[wanted] ?: run { delay(300); messenger.findPeople(wanted) }
        if (finding.problem.isEmpty()) heard[wanted] = finding
        answer = wanted to finding
    }
    val answered = answer.first == wanted
    val besides = remember(here, known, answer, wanted) { if (ask) People.besides(here, known, answer.second.people, wanted, answered) else emptyList() }
    val problem = answer.second.problem.takeIf { ask && answered }.orEmpty()
    fun take(person: Chat) {
        onTap(person)
        // The next one is looked for anew.
        if (chosen != null) words.clearText()
    }

    Box(Modifier.fillMaxWidth().tall(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp)) {
        // The first face makes the field higher. The people below stay where they are, or the next tap would hit somebody else.
        LaunchedEffect(list) {
            var was = 0
            snapshotFlow { head.intValue }.collect { now ->
                if (was > 0 && now != was) list.scrollBy((now - was).toFloat())
                was = now
            }
        }
        LazyColumn(
            // The sheet is glass, so there is no ground that what scrolls up could go behind. It fades away itself.
            Modifier.fillMaxSize().layerBackdrop(behind).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                val top = head.intValue - 14.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), top, top + 24.dp.toPx()), blendMode = BlendMode.DstIn)
                val foot = size.height - 84.dp.toPx()
                if (chosen != null) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), foot, foot + 22.dp.toPx()), blendMode = BlendMode.DstIn)
            }, list, PaddingValues(bottom = if (chosen != null) 92.dp else 16.dp)) {
            // As high as what lies above the list. Looked up while it is laid out, so nothing is drawn anew when that grows.
            item("room") { Spacer(Modifier.layout { _, room -> layout(room.maxWidth, head.intValue) {} }) }
            if (lead != null && wanted.isEmpty()) item("group") { NewGroup(moves(), lead) }
            if (wanted.isEmpty() && known.isNotEmpty()) item("known") { Title("People you talk to", moves()) }
            items(here, { it.id }, { "somebody" }) { one ->
                Somebody(one, if (one.id in inside) "Already in the group" else "", moves(), chosen != null, chosen?.any { it.id == one.id } == true, one.id !in inside) { take(one) }
            }
            if (ask && (!answered || besides.isNotEmpty() || problem.isNotEmpty())) item("others") { Title("On Messenger", moves()) }
            items(besides, { it.chat.id }, { "somebody" }) { (one, about) ->
                Somebody(one, if (one.id in inside) "Already in the group" else about, moves(), chosen != null, chosen?.any { it.id == one.id } == true, one.id !in inside) { take(one) }
            }
            if (ask && !answered && besides.isEmpty()) items(3, { "waiting $it" }, { "waiting" }) { Waiting(it, moves()) }
            if (problem.isNotEmpty()) item("problem") {
                Text(
                    "$problem. Tap to try again.",
                    moves().fillMaxWidth().clickable(role = Role.Button) { answer = "" to Finding(); tries++ }.padding(horizontal = 20.dp, vertical = 14.dp), Type.subhead, palette.secondary,
                )
            }
            if (here.isEmpty() && besides.isEmpty() && problem.isEmpty() && (wanted.isEmpty() || !ask || answered)) item("nobody") {
                Text(if (wanted.isEmpty()) "Type a name to find somebody" else "Nobody by that name", moves().fillMaxWidth().padding(horizontal = 40.dp, vertical = 32.dp), Type.subhead, palette.secondary, TextAlign.Center)
            }
        }
        Column(
            Modifier.fillMaxWidth().onSizeChanged { head.intValue = it.height }.pointerInput(Unit) {}
                .padding(horizontal = 14.dp).padding(top = 6.dp, bottom = 12.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LiquidButton(onBack, plain, Modifier.semantics { contentDescription = if (back) "Back" else "Close" }, height = 44.dp, padding = 12.dp) {
                    Crossfade(back, animationSpec = tween(200), label = "way back") { Icon(if (it) Icons.Back else Icons.Cross, null, size = 20.dp) }
                }
                Crossfade(title, Modifier.weight(1f), tween(200), "title") { Text(it, Modifier.fillMaxWidth().semantics { heading() }, Type.headline, align = TextAlign.Center, maxLines = 1) }
                Spacer(Modifier.width(44.dp)) // so that the title stands in the middle
            }
            GlassBar(behind, Modifier.fillMaxWidth(), { RoundedRectangle(26.dp) }) {
                Column(Modifier.weight(1f)) {
                    Faces(chosen)
                    Row(Modifier.heightIn(min = 52.dp).padding(start = 17.dp, end = 5.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
                        Icon(Icons.Search, null, size = 19.dp, color = palette.secondary)
                        OneLine(words, if (chosen == null) "Name" else "Whom to add", Modifier.weight(1f).focusRequester(focus), options = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Go)) {
                            if (wanted.isNotEmpty()) (here.firstOrNull() ?: besides.firstOrNull()?.chat)?.takeIf { it.id !in inside }?.let(::take)
                        }
                        // Keeps its place, or the words would jump.
                        Box(Modifier.size(42.dp), Alignment.Center) { Wipe(words.text.isNotEmpty()) { words.clearText() } }
                    }
                }
            }
        }
        foot(behind)
    }
}

/** As high as the screen, except for [above]. */
private fun Modifier.tall(above: Dp) = layout { page, room ->
    val height = (room.maxHeight - above.roundToPx()).coerceAtLeast(0)
    val one = page.measure(room.copy(minHeight = height, maxHeight = height))
    layout(one.width, height) { one.place(0, 0) }
}

/** How the lines of the list come, go and make room. */
private fun LazyItemScope.moves() = Modifier.animateItem(fadeInSpec = tween(200), placementSpec = spring(0.86f, 420f), fadeOutSpec = tween(120))

/** One line to write in, with [hint] while it is empty. The room above and below belongs to it, so that a tap there counts. */
@Composable
internal fun OneLine(words: TextFieldState, hint: String, modifier: Modifier = Modifier, most: Int = 200, options: KeyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done), onDone: () -> Unit) {
    val palette = LocalPalette.current
    BasicTextField(
        words, modifier.fillMaxWidth(), inputTransformation = InputTransformation.maxLength(most), textStyle = Type.body.copy(color = palette.ink), cursorBrush = SolidColor(palette.control),
        lineLimits = TextFieldLineLimits.SingleLine, keyboardOptions = options, onKeyboardAction = { onDone() },
        decorator = { field ->
            Box(Modifier.padding(vertical = 14.dp), Alignment.CenterStart) {
                if (words.text.isEmpty()) Text(hint, color = palette.secondary, maxLines = 1)
                field()
            }
        },
    )
}

@Composable
private fun Wipe(shown: Boolean, tap: () -> Unit) {
    val palette = LocalPalette.current
    AnimatedVisibility(shown, enter = fadeIn(tween(120)) + scaleIn(spring(0.6f, 900f), 0.5f), exit = fadeOut(tween(100)) + scaleOut(tween(120), 0.5f)) {
        Box(Modifier.size(42.dp).clickable(null, null, role = Role.Button, onClick = tap).semantics { contentDescription = "Clear" }, Alignment.Center) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(palette.fill), Alignment.Center) { Icon(Icons.Cross, null, size = 12.dp, color = palette.secondary) }
        }
    }
}

/** Who was chosen so far. A tap leaves one out again. */
@Composable
private fun Faces(chosen: SnapshotStateList<Chat>?) {
    // Stay while the row closes.
    val last = remember { mutableStateOf(emptyList<Chat>()) }.apply { if (!chosen.isNullOrEmpty()) value = chosen.toList() }.value
    val row = rememberLazyListState()
    val count = chosen?.size ?: 0
    val before = remember { intArrayOf(0) }
    LaunchedEffect(count) {
        if (count > before[0]) row.animateScrollToItem(count - 1)
        before[0] = count
    }
    AnimatedVisibility(count > 0, enter = expandVertically(spring(0.86f, 480f)) + fadeIn(), exit = shrinkVertically(spring(1f, 700f)) + fadeOut()) {
        LazyRow(Modifier.fillMaxWidth(), row, PaddingValues(start = 8.dp, end = 8.dp, top = 11.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            items(if (chosen.isNullOrEmpty()) last else chosen, { it.id }) { one ->
                val grown = remember { Animatable(0.4f) }
                LaunchedEffect(Unit) { grown.animateTo(1f, spring(0.6f, 520f)) }
                Column(
                    Modifier.animateItem(fadeInSpec = tween(140), placementSpec = spring(0.82f, 480f), fadeOutSpec = tween(110)).width(64.dp).graphicsLayer { scaleX = grown.value; scaleY = grown.value }
                        .clip(RoundedRectangle(18.dp)).clickable(role = Role.Button, onClickLabel = "Leave out") { chosen?.turn(one) }.padding(vertical = 3.dp),
                    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
                ) {
                    Box {
                        Orb(one, 46.dp)
                        Box(
                            Modifier.align(Alignment.TopEnd).graphicsLayer { translationX = 5.dp.toPx(); translationY = -3.dp.toPx() }.size(20.dp).clip(CircleShape).background(LocalPalette.current.sheet).padding(2.dp)
                                .clip(CircleShape).background(LocalPalette.current.ink),
                            Alignment.Center,
                        ) { Icon(Icons.Cross, null, size = 9.dp, color = LocalPalette.current.ground) }
                    }
                    Text(one.short, Modifier.padding(horizontal = 3.dp), Type.caption, align = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun NewGroup(modifier: Modifier, tap: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedRectangle(20.dp)).clickable(role = Role.Button, onClick = tap).heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(palette.fill), Alignment.Center) { Icon(Icons.People, null, size = 23.dp, color = palette.control) }
        Text("New group", Modifier.weight(1f))
        Icon(Icons.Forward, null, size = 13.dp, color = palette.faint)
    }
}

@Composable
private fun Title(text: String, modifier: Modifier) = Text(text, modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 5.dp).semantics { heading() }, Type.footnoteStrong, LocalPalette.current.secondary)

@Composable
private fun Somebody(one: Chat, about: String, modifier: Modifier, several: Boolean, on: Boolean, free: Boolean, tap: () -> Unit) {
    val palette = LocalPalette.current
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedRectangle(20.dp))
            .then(if (several) Modifier.toggleable(on, free, Role.Checkbox) { tap() } else Modifier.clickable(role = Role.Button, onClick = tap))
            .heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 6.dp).graphicsLayer { alpha = if (free) 1f else 0.5f },
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        LiveOrb(one, 46.dp, rememberNow())
        Column(Modifier.weight(1f)) {
            Text(one.title, maxLines = 1)
            if (about.isNotEmpty()) Text(about, style = Type.footnote, color = palette.secondary, maxLines = 1)
        }
        AnimatedVisibility(several && free, enter = fadeIn() + scaleIn(spring(0.6f, 700f), 0.4f), exit = fadeOut() + scaleOut(targetScale = 0.4f)) { Tick(on) }
    }
}

@Composable
private fun Tick(on: Boolean) {
    val palette = LocalPalette.current
    val full = animateFloatAsState(if (on) 1f else 0f, spring(0.55f, 800f), label = "tick")
    Box(Modifier.size(25.dp).border(1.75.dp, palette.faint, CircleShape), Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = full.value; scaleY = full.value; alpha = full.value.coerceIn(0f, 1f) }.clip(CircleShape).background(palette.control), Alignment.Center) {
            Icon(Icons.Check, null, size = 14.dp, color = if (palette.dark) Color.Black else Color.White)
        }
    }
}

/** The place of somebody while Facebook is asked. It breathes. */
@Composable
private fun Waiting(place: Int, modifier: Modifier) {
    val palette = LocalPalette.current
    val breath = rememberInfiniteTransition("people").animateFloat(0.4f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), "breath")
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 6.dp).graphicsLayer { alpha = breath.value }.clearAndSetSemantics {}, Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(palette.fill))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size((142 - place * 21).dp, 13.dp).clip(Capsule()).background(palette.fill))
            Box(Modifier.size((78 + place * 13).dp, 10.dp).clip(Capsule()).background(palette.fill))
        }
    }
}

/** What floats above the end of the list, as soon as there is something to do with those who were chosen. */
@Composable
private fun BoxScope.Foot(shown: Boolean, content: @Composable RowScope.() -> Unit) = AnimatedVisibility(
    shown, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(spring(0.78f, 420f)) { it } + fadeIn(tween(160)), exit = slideOutVertically(spring(1f, 700f)) { it } + fadeOut(tween(140)),
) { Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 16.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically, content) }

/** The button that everything on a sheet leads to. It lights up when it can be used. */
@Composable
private fun Main(name: String, ready: Boolean, behind: Backdrop, modifier: Modifier = Modifier, wide: Boolean = false, tap: () -> Unit) {
    val palette = LocalPalette.current
    Crossfade(ready, modifier, tween(220), "ready") { lit ->
        LiquidButton(tap, behind, if (wide) Modifier.fillMaxWidth() else Modifier, lit, height = 54.dp, padding = 22.dp, lit = lit) { Text(name, style = Type.headline, color = if (lit) palette.onAccent else palette.secondary, maxLines = 1) }
    }
}
