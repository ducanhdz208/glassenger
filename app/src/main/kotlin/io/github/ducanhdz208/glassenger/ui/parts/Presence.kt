package io.github.ducanhdz208.glassenger.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import io.github.ducanhdz208.glassenger.ui.theme.Type
import androidx.compose.ui.unit.dp
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.core.Talk
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

private val clockScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private val sharedNow = flow {
    while (true) {
        emit(System.currentTimeMillis())
        delay(30_000)
    }
}.stateIn(clockScope, SharingStarted.WhileSubscribed(1_000), System.currentTimeMillis())

/** The time, renewed twice a minute across one shared clock: being there wears off by itself. */
@Composable
fun rememberNow(): Long {
    val now by sharedNow.collectAsState()
    return now
}

/** The day it is in [zone]. It changes at midnight, also while nothing else happens on the page. */
@Composable
fun rememberToday(zone: ZoneId): LocalDate {
    val now = sharedNow.collectAsState()
    return remember(zone) { derivedStateOf { Instant.ofEpochMilli(now.value).atZone(zone).toLocalDate() } }.value
}

/** An orb with a green dot while the person is there. */
@Composable
fun LiveOrb(chat: Chat, size: Dp, now: Long, modifier: Modifier = Modifier, lit: Boolean = false, ago: Boolean = false, around: Modifier = Modifier, crossfade: Boolean = true) = Box(around) {
    Orb(chat, size, modifier, lit, crossfade)
    if (Talk.isHere(chat.seen, now)) HereDot(size)
    else if (ago && chat.seen > 0 && now - chat.seen < 60 * 60_000L) Ago(((now - chat.seen) / 60_000).toInt())
}

/** "13m" in the place of the dot, for somebody who has just left. */
@Composable
private fun BoxScope.Ago(minutes: Int) {
    val palette = LocalPalette.current
    Text(
        "${minutes}m", Modifier.align(Alignment.BottomEnd).clip(CircleShape).background(palette.ground).padding(2.dp).clip(CircleShape)
            .background(if (palette.dark) Color(0xFF14361D) else Color(0xFFDFF5E4)).padding(horizontal = 5.dp),
        Type.tab, if (palette.dark) Color(0xFF7BE08F) else Color(0xFF1B6B30), maxLines = 1,
    )
}

@Composable
private fun BoxScope.HereDot(size: Dp) = Box(
    Modifier.align(Alignment.BottomEnd).size(size * 0.27f).clip(CircleShape).background(LocalPalette.current.ground).padding(size * 0.045f)
        .clip(CircleShape).background(Color(0xFF31B454)).semantics { contentDescription = "active now" },
)
