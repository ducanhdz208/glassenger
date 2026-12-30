package io.github.ducanhdz208.orbit.ui.parts

import android.app.Activity
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** What lies under the clock and the battery of a window. */
private class Ground(val window: Window) {
    var night by mutableStateOf(false)
}

/** All that is there now, the latest last: a page that is on its way out has no say any more. */
private val grounds = mutableStateListOf<Ground>()

/** The clock and the battery have to be read on a page that is dark, or [night], or not. */
@Composable
fun Clock(night: Boolean) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    val own = remember(window) { Ground(window).also { it.night = night } }
    SideEffect { own.night = night }
    DisposableEffect(own) {
        grounds += own
        onDispose { grounds -= own }
    }
    val white = grounds.lastOrNull { it.window === window }?.night ?: night
    SideEffect { WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !white; isAppearanceLightNavigationBars = !white } }
}

/**
 * The phone leaves its screen on while [on] says so: whoever speaks or listens touches nothing. Asked of the window and not of the view, whose
 * wish stayed for good when somebody left the app and came back at once.
 */
@Composable
fun StaysLit(on: () -> Boolean) {
    val window = (LocalView.current.context as? Activity)?.window ?: return
    val lit = on()
    DisposableEffect(window, lit) {
        if (lit) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { if (lit) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}
