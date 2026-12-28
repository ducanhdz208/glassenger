package io.github.ducanhdz208.orbit.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import io.github.ducanhdz208.orbit.login.LoginActivity
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.Halo
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.parts.ball
import io.github.ducanhdz208.orbit.ui.theme.LocalPalette
import io.github.ducanhdz208.orbit.ui.theme.Tint
import io.github.ducanhdz208.orbit.ui.theme.Type
import io.github.ducanhdz208.orbit.ui.theme.ground

@Composable
fun Welcome() {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val plain = rememberCanvasBackdrop { drawRect(palette.ground) }
    Column(
        Modifier.fillMaxSize().ground(palette).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(top = topRoom()),
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            System()
            Text("Your people, not an inbox", Modifier.fillMaxWidth().padding(top = 34.dp), Type.largeTitle)
            Text(
                "Your Messenger chats, floating around you. Whoever wrote last comes closest.",
                Modifier.fillMaxWidth().padding(top = 10.dp), Type.body, palette.secondary,
            )
            Text(
                "Orbit isn't made by Meta, and Meta doesn't support apps like it. It may ask you to confirm your account. Turn on two-factor login first.",
                Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 20.dp), Type.subhead, palette.secondary,
            )
        }
        LiquidButton(
            { context.startActivity(Intent(context, LoginActivity::class.java)) }, plain,
            Modifier.widthIn(max = 480.dp).fillMaxWidth(), height = 54.dp, lit = true,
        ) { Text("Log in with Facebook", style = Type.headline, color = palette.onAccent) }
        Text("You type your password on Facebook's own page", Modifier.padding(top = 12.dp), Type.footnote, palette.secondary)
    }
}

@Composable
private fun System() {
    val palette = LocalPalette.current
    Box(
        Modifier.size(250.dp).clearAndSetSemantics {}.drawBehind {
            for (share in listOf(0.62f, 1f)) drawCircle(palette.rule, size.minDimension / 2 * share - 1.dp.toPx(), style = Stroke(1.dp.toPx()))
        },
        Alignment.Center,
    ) {
        Halo(Modifier.size(92.dp))
        Ball(82.dp, null)
        Ball(46.dp, Tint.SKY, (-68).dp, (-38).dp)
        Ball(38.dp, Tint.LEAF, 62.dp, 48.dp)
        Ball(30.dp, Tint.AMBER, 92.dp, (-84).dp)
        Ball(26.dp, Tint.PINK, (-88).dp, 88.dp)
    }
}

@Composable
private fun Ball(size: Dp, tint: Tint?, x: Dp = 0.dp, y: Dp = 0.dp) {
    val palette = LocalPalette.current
    val colors = tint?.let { listOf(it.from, it.to) } ?: palette.accent.let { if (it.size == 1) it + it else it }
    Box(Modifier.offset(x, y).size(size).clip(CircleShape).ball(colors))
}
