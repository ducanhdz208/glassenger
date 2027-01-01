package io.github.ducanhdz208.glassenger.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import io.github.ducanhdz208.glassenger.Sought
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Finding
import io.github.ducanhdz208.glassenger.core.MessageHit
import io.github.ducanhdz208.glassenger.core.People
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.core.search
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.parts.LiveOrb
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberNow
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay

/**
 * What a search has found: the chats and people by their names, those that were put away, whom Facebook knows by that name, and the
 * messages with the words.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchPage(found: List<Chat>, query: String, allChats: List<Chat>, fieldAbove: Boolean, modifier: Modifier = Modifier, onOpen: (Chat) -> Unit) {
    val app = LocalContext.current.glassenger
    val messenger = app.messenger
    val palette = LocalPalette.current
    val me by messenger.me.collectAsStateWithLifecycle()
    val friends by messenger.friends.collectAsStateWithLifecycle()
    val trimmed = query.trim()
    val zone = remember { ZoneId.systemDefault() }

    // Something may have been said in a chat that was put away, and somebody may be asked for by name there.
    val away by produceState(emptyList<Chat>()) { value = messenger.aside() }
    val known = remember(allChats, friends, me) { People.known(allChats, friends, me.id) }
    // People of the row above the chats with whom nothing was written yet are on this phone too.
    val fresh = remember(known, found, trimmed) {
        val there = allChats.mapTo(HashSet()) { it.id }
        if (trimmed.isEmpty()) emptyList() else search(known, trimmed).filter { it.id !in there }
    }
    val put = remember(away, found, trimmed) { if (trimmed.isEmpty()) emptyList() else search(away, trimmed).filter { one -> found.none { it.id == one.id } } }

    // Facebook is asked for the others, a moment after the last letter and only once for the same words.
    val ask = trimmed.length >= People.SHORTEST
    val heard = remember { HashMap<String, Finding>() }
    var answer by remember { mutableStateOf("" to Finding()) }
    var tries by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(trimmed, tries) {
        if (!ask) {
            answer = "" to Finding()
            return@LaunchedEffect
        }
        val finding = heard[trimmed] ?: run {
            delay(400)
            owner.lifecycle.withResumed {}
            messenger.findPeople(trimmed)
        }
        if (finding.problem.isEmpty()) heard[trimmed] = finding
        answer = trimmed to finding
    }
    val answered = answer.first == trimmed
    val besides = remember(found, fresh, put, known, answer, trimmed) {
        if (ask) People.besides(found + fresh + put, known, answer.second.people.filter { it.id != me.id }, trimmed, answered, groups = true) else emptyList()
    }
    val problem = answer.second.problem.takeIf { ask && answered }.orEmpty()

    val filtering = remember { Filtering() }
    val authors = remember(known, me) { listOf(Author(me.id, "You")) + known.take(12).map { Author(it.id, it.short) } }
    var hits by remember { mutableStateOf<List<MessageHit>>(emptyList()) }
    var sought by remember { mutableStateOf("") } // the words that they belong to
    val wanted = "$trimmed ${filtering.author.id} ${filtering.kind} ${filtering.since}"
    LaunchedEffect(wanted) {
        if (trimmed.length < 2) {
            hits = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        hits = filtering.search(messenger, trimmed, "", 30)
        sought = wanted
    }
    val byId = remember(allChats, away) { (away + allChats).associateBy { it.id } }
    fun meetAndOpen(chat: Chat) {
        onOpen(chat)
        meet(app, chat.id)
    }

    // Room for the keyboard is made once, and not anew with every step of its way.
    val keys = with(LocalDensity.current) { (WindowInsets.imeAnimationTarget.getBottom(this) - WindowInsets.navigationBars.getBottom(this)).coerceAtLeast(0).toDp() }
    LazyColumn(modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = PaddingValues(top = topRoom() + if (fieldAbove) FieldRoom else 0.dp, bottom = bottomRoom() + keys)) {
        // Something always stands first, or what comes above the results would come above the edge.
        item("title") { if (fieldAbove) Spacer(Modifier.height(1.dp)) else PageTitle("Search", Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp)) }
        // Beside a phone's short side the keyboard leaves room for a line or two, and those belong to the results.
        if (trimmed.length >= 2 && !(fieldAbove && keys > 0.dp)) item("filters") { FilterRow(filtering, authors, moves()) }
        if (found.isEmpty() && fresh.isEmpty() && put.isEmpty() && besides.isEmpty() && hits.isEmpty() && problem.isEmpty()) item("empty") {
            val searching = ask && !answered || trimmed.length >= 2 && sought != wanted
            Text(if (searching) "Searching…" else "Nothing found", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = palette.secondary)
        }
        rows(found, onOpen)
        items(fresh, { "fresh ${it.id}" }) { one -> PersonLine(one, "", moves()) { meetAndOpen(one) } }
        if (put.isNotEmpty()) {
            item("put-head") { Heading("Archived and requests", moves()) }
            items(put, { "put ${it.id}" }) { chat ->
                val label = chat.copy(snippet = folderName(chat.folder), mine = false, sender = "", mark = "")
                Column(moves()) { ChatRow(label, Talk.shortTime(chat.activity, zone, LocalDate.now(zone)), { onOpen(chat) }) }
            }
        }
        if (ask && (besides.isNotEmpty() || !answered || problem.isNotEmpty())) item("others-head") { Heading("On Messenger", moves()) }
        items(besides, { "other ${it.chat.id}" }) { (chat, about) -> PersonLine(chat, about, moves()) { meetAndOpen(chat) } }
        if (ask && !answered && besides.isEmpty()) item("asking") { Text("Asking Facebook…", moves().padding(horizontal = 20.dp, vertical = 8.dp), Type.subhead, palette.secondary) }
        if (problem.isNotEmpty()) item("problem") {
            Text(
                "$problem. Tap to try again.",
                moves().fillMaxWidth().clickable(role = Role.Button) { answer = "" to Finding(); tries++ }.heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 14.dp), Type.subhead, palette.secondary,
            )
        }
        if (hits.isNotEmpty()) {
            item("msg-head") { Heading("Messages", moves()) }
            items(hits, { "hit ${it.chat}:${it.id}" }) { hit ->
                val target = byId[hit.chat] ?: Chat(hit.chat)
                Row(
                    moves().fillMaxWidth().clickable(role = Role.Button) {
                        app.sought.value = Sought(hit.chat, hit.id)
                        onOpen(target)
                    }.padding(horizontal = 20.dp, vertical = 10.dp),
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    LiveOrb(target, 42.dp, rememberNow())
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                            Text(target.title, Modifier.weight(1f, fill = false), Type.subheadStrong, maxLines = 1)
                            Text(Talk.shortTime(hit.ts, zone, LocalDate.now(zone)), style = Type.caption, color = palette.secondary)
                        }
                        Marked(if (hit.sender.isNotEmpty() && target.group) "${hit.sender}: ${hit.text}" else hit.text, trimmed, Type.footnote)
                    }
                }
            }
        }
    }
}

private fun LazyItemScope.moves() = Modifier.animateItem(fadeInSpec = tween(200), placementSpec = null, fadeOutSpec = tween(120))

@Composable
private fun Heading(text: String, modifier: Modifier) =
    Text(text, modifier.padding(horizontal = 20.dp, vertical = 12.dp).semantics { heading() }, Type.title3)

/** Somebody to write to, and what is known about them. */
@Composable
private fun PersonLine(chat: Chat, about: String, modifier: Modifier, tap: () -> Unit) = Row(
    modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tap).heightIn(min = 60.dp).padding(horizontal = 20.dp, vertical = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    LiveOrb(chat, 46.dp, rememberNow())
    Column(Modifier.weight(1f)) {
        Text(chat.title, maxLines = 1)
        if (about.isNotEmpty()) Text(about, style = Type.footnote, color = LocalPalette.current.secondary, maxLines = 1)
    }
}
