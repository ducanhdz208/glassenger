package io.github.ducanhdz208.glassenger.ui.parts

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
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
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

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

/** Whatever moves here does so as fast as the screen can. From Android 15 on the phone would otherwise save on what it takes for unimportant. */
fun Window.swift() {
    if (Build.VERSION.SDK_INT >= 35) setFrameRatePowerSavingsBalanced(false)
}

/** For the technical log: how fast the screen is, and how many of the pictures of Glassenger came too late for it. */
object Frames {
    private val worker by lazy { Handler(HandlerThread("frames").apply { start() }.looper) }
    private val all = AtomicInteger()
    private val late = AtomicInteger()
    private var watched = WeakReference<Window>(null)
    @Volatile private var speed = ""

    fun watch(activity: Activity) {
        speed = activity.display?.run { "${refreshRate.roundToInt()} of ${supportedModes.map { it.refreshRate.roundToInt() }.distinct().sorted().joinToString(" ")} Hz" }.orEmpty()
        if (watched.get() === activity.window) return
        watched = WeakReference(activity.window)
        activity.window.addOnFrameMetricsAvailableListener({ _, one, lost ->
            all.addAndGet(1 + lost)
            if (one.getMetric(FrameMetrics.TOTAL_DURATION) > one.getMetric(FrameMetrics.DEADLINE)) late.incrementAndGet()
        }, worker)
    }

    fun report(): String = "screen: $speed, ${late.get()} of ${all.get()} pictures too late"
}
