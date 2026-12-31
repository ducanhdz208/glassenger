package io.github.ducanhdz208.glassenger.ui

import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.ducanhdz208.glassenger.login.LoginActivity
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.ground

@Composable
fun Welcome() {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val plain = rememberCardBackdrop(palette.ground)
    Column(
        Modifier.fillMaxSize().ground(palette).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(top = topRoom()),
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Sign(112.dp)
            Text("Your chats, in glass", Modifier.fillMaxWidth().padding(top = 30.dp).semantics { heading() }, Type.largeTitle, align = TextAlign.Center)
            Text(
                "All your Messenger chats, without ads. They go straight between your phone and Messenger, with no server of ours in between.",
                Modifier.fillMaxWidth().padding(top = 12.dp), Type.body, palette.secondary, TextAlign.Center,
            )
            Text(
                "Glassenger isn't made by Meta, and Meta doesn't support apps like it. It may ask you to confirm your account. Turn on two-factor login first.",
                Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 20.dp), Type.footnote, palette.secondary, TextAlign.Center,
            )
        }
        LiquidButton(
            { LoginActivity.open(context) }, plain,
            Modifier.widthIn(max = 480.dp).fillMaxWidth(), height = 54.dp, lit = true,
        ) { Text("Log in with Facebook", style = Type.headline, color = palette.onAccent) }
        Text("Sign in directly or through Facebook's page", Modifier.padding(top = 12.dp), Type.footnote, palette.secondary)
    }
}
