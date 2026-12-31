package io.github.ducanhdz208.glassenger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.core.Finds
import io.github.ducanhdz208.glassenger.core.Messenger
import io.github.ducanhdz208.glassenger.core.MessageHit
import io.github.ducanhdz208.glassenger.ui.parts.Chips
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type

/** Somebody whose messages can be asked for. */
@Immutable
internal data class Author(val id: String, val name: String)

internal val ANYONE = Author("", "Anyone")

/** What a search for messages leaves out. */
@Stable
internal class Filtering {
    var author by mutableStateOf(ANYONE)
    var kind by mutableStateOf("")
    var since by mutableStateOf(Finds.Since.ALL)

    val none: Boolean get() = author.id.isEmpty() && kind.isEmpty() && since == Finds.Since.ALL

    /** What Messenger's side is asked. */
    suspend fun search(messenger: Messenger, words: String, chat: String, limit: Int): List<MessageHit> =
        if (none) messenger.searchMessages(words, chat, limit)
        else messenger.searchWith(words, chat, Finds.sieve(author.id, kind, since, System.currentTimeMillis()), limit)
}

/** From whom, what and from when. A tap on one of them shows what can be chosen below. */
@Composable
internal fun FilterRow(filtering: Filtering, authors: List<Author>, modifier: Modifier = Modifier) = Column(modifier) {
    var open by remember { mutableStateOf(0) } // 1 to 3, 0 for none
    // Stays what it was while it closes.
    val last = remember { mutableStateOf(1) }.apply { if (open != 0) value = open }.value
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        Filter(if (filtering.author.id.isEmpty()) ANYONE.name else "From ${filtering.author.name}", filtering.author.id.isNotEmpty(), open == 1) { open = if (open == 1) 0 else 1 }
        Filter(Finds.kinds.first { it.first == filtering.kind }.second, filtering.kind.isNotEmpty(), open == 2) { open = if (open == 2) 0 else 2 }
        Filter(filtering.since.title, filtering.since != Finds.Since.ALL, open == 3) { open = if (open == 3) 0 else 3 }
    }
    AnimatedVisibility(open != 0, enter = expandVertically(spring(0.86f, 480f)) + fadeIn(tween(160)), exit = shrinkVertically(spring(1f, 700f)) + fadeOut(tween(100))) {
        when (last) {
            1 -> Chips(listOf(ANYONE) + authors, filtering.author, { it.name }) { filtering.author = it; open = 0 }
            2 -> Chips(Finds.kinds, Finds.kinds.first { it.first == filtering.kind }, { it.second }) { filtering.kind = it.first; open = 0 }
            else -> Chips(Finds.Since.entries, filtering.since, { it.title }) { filtering.since = it; open = 0 }
        }
    }
}

@Composable
private fun Filter(name: String, set: Boolean, open: Boolean, tap: () -> Unit) {
    val palette = LocalPalette.current
    val ground by animateColorAsState(if (set) palette.ink else if (open) palette.pressed else palette.fill, tween(200), label = "filter")
    val words by animateColorAsState(if (set) palette.ground else palette.ink, tween(200), label = "filter words")
    // Looks 37 high and can be hit on 48.
    Box(Modifier.height(48.dp).clickable(null, null, role = Role.Button, onClick = tap).semantics { stateDescription = if (open) "Choices shown" else "Choices hidden" }, Alignment.Center) {
        Box(Modifier.height(37.dp).clip(Capsule()).background(ground).padding(horizontal = 16.dp), Alignment.Center) { Text(name, style = Type.subheadStrong, color = words, maxLines = 1) }
    }
}

/** A found text with the words that were sought standing out. */
@Composable
internal fun Marked(text: String, words: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 2) {
    val palette = LocalPalette.current
    val marked = remember(text, words, palette) {
        val line = Finds.around(text, words)
        val span = SpanStyle(color = palette.ink, fontWeight = FontWeight.Bold, background = palette.control.copy(alpha = 0.18f))
        AnnotatedString(line, Finds.marks(line, words).map { AnnotatedString.Range(span, it.first, it.last + 1) })
    }
    BasicText(marked, modifier, style.copy(color = palette.secondary), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
