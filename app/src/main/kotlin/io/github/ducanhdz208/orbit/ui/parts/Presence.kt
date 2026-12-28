package io.github.ducanhdz208.orbit.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.core.Talk
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import kotlinx.coroutines.delay

/** The time, renewed twice a minute: being there wears off by itself. */
@Composable
fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** An orb with a green dot while the person is there. */
@Composable
fun LiveOrb(chat: Chat, size: Dp, now: Long, modifier: Modifier = Modifier, lit: Boolean = false) = Box {
    Orb(chat, size, modifier, lit)
    if (Talk.isHere(chat.seen, now)) HereDot(size)
}

@Composable
private fun BoxScope.HereDot(size: Dp) = Box(
    Modifier.align(Alignment.BottomEnd).size(size * 0.27f).clip(CircleShape).background(LocalPalette.current.ground).padding(size * 0.045f)
        .clip(CircleShape).background(Color(0xFF31B454)).semantics { contentDescription = "active now" },
)
