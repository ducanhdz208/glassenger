package io.github.ducanhdz208.glassenger.ui

import android.app.Activity
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.shapes.RoundedRectangle
import io.github.ducanhdz208.glassenger.MainActivity
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.R
import io.github.ducanhdz208.glassenger.core.Lock
import io.github.ducanhdz208.glassenger.login.LoginActivity
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.glass.LiquidButton
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.parts.rememberCardBackdrop
import io.github.ducanhdz208.glassenger.ui.theme.LocalPalette
import io.github.ducanhdz208.glassenger.ui.theme.Type
import io.github.ducanhdz208.glassenger.ui.theme.ground
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The app lock of the phone's side: it asks the phone to make sure of the person, and hears what [Lock] needs to know. Calls have a
 * process of their own and are not held up.
 */
class AppLock(private val app: GlassengerApp) : ActivityCompat.PermissionCompatDelegate {

    private val lock = Lock()

    /** With the lock switched on, nothing of the chats may be there while this holds. */
    var shut by mutableStateOf(lock.shut)
        private set

    private var asking: CancellationSignal? = null

    private val curtain = MutableStateFlow(veils())

    /** Follows [veils], for what has to change when it does. */
    val veiled: StateFlow<Boolean> = curtain.asStateFlow()
    private var closing: Job? = null

    fun secure(): Boolean = app.getSystemService(KeyguardManager::class.java).isDeviceSecure

    /**
     * Whether nothing of the chats may be seen outside the app either, in notifications above all: the lock is on and shut. Unlike
     * [shut] this does not wait until somebody comes back.
     */
    fun veils(): Boolean = app.settings.value.let { it.lock && lock.due(SystemClock.elapsedRealtime(), it.lockAfter) == 0L }

    /** Looks again whether the lock has shut by now, and if it has not, comes back when it will have. */
    @Synchronized
    fun look() {
        val settings = app.settings.value
        val wait = if (settings.lock) lock.due(SystemClock.elapsedRealtime(), settings.lockAfter) else null
        curtain.value = wait == 0L
        closing?.cancel()
        closing = null
        if (wait != null && wait > 0) {
            closing = app.scope.launch {
                delay(wait)
                look()
            }
            Shutting.at(app, wait) // the coroutine stands still while the phone sleeps, and the process may be gone
        } else Shutting.none(app)
    }

    /** From the start of the app on. A phone that wakes up is looked at before anybody reads what stands on it. */
    fun watch() {
        val woke = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = look()
        }
        val news = IntentFilter(Intent.ACTION_SCREEN_ON).apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        app.registerReceiver(woke, news, Context.RECEIVER_NOT_EXPORTED)
        app.scope.launch { app.settings.state.map { it.lock to it.lockAfter }.distinctUntilChanged().collect { look() } }
    }

    fun left() {
        lock.left(SystemClock.elapsedRealtime())
        look()
    }

    fun back() {
        check()
        lock.back(SystemClock.elapsedRealtime(), app.settings.value.lockAfter)
        tell()
    }

    fun opened() {
        lock.opened()
        tell()
    }

    /** What is drawn next has to know, or the chats would be seen for a moment. */
    private fun tell() {
        shut = lock.shut
        Snapshot.sendApplyNotifications()
        look()
    }

    /** Somebody who has taken the screen lock off the phone must not be locked out: there would be nothing to unlock with. */
    fun check() {
        if (!app.settings.value.lock || secure()) return
        app.settings.update { it.copy(lock = false) }
        Toast.makeText(app, "Glassenger's lock is off, as this phone has no screen lock", Toast.LENGTH_LONG).show()
    }

    /** Glassenger has started something. What the person is expected back from must not lock the app. */
    fun started(intent: Intent, requestCode: Int) {
        val awaited = requestCode >= 0 || intent.action == Intent.ACTION_CHOOSER || intent.action?.startsWith("android.settings.") == true ||
            intent.component?.className == LoginActivity::class.java.name
        if (awaited) lock.errand()
    }

    /** The page that started it is in front again. */
    fun done() = lock.done()

    // A question for a permission does not pass through startActivityForResult, only through here.
    override fun requestPermissions(activity: Activity, permissions: Array<String>, requestCode: Int): Boolean {
        if (activity is MainActivity) lock.errand()
        return false // Android asks as usual
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?): Boolean = false

    /** Asks for the fingerprint, the face or the PIN. [then] hears whether it was the person, also when the question was put away. */
    fun ask(activity: Activity, title: String, then: (ok: Boolean, bySystem: Boolean) -> Unit) {
        if (asking != null) return
        val signal = CancellationSignal()
        asking = signal
        // On some phones the question is a page of its own.
        lock.errand()
        fun answer(ok: Boolean, bySystem: Boolean) {
            if (asking === signal) asking = null
            lock.done()
            then(ok, bySystem)
        }
        BiometricPrompt.Builder(activity).setTitle(title).setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
            .setConfirmationRequired(false).build()
            .authenticate(signal, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = answer(true, false)

                override fun onAuthenticationError(code: Int, message: CharSequence) {
                    when (code) {
                        BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL -> check()
                        BiometricPrompt.BIOMETRIC_ERROR_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED -> Unit
                        else -> Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
                    }
                    answer(false, code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED)
                }
            })
    }

    /** The page that the question was for is gone. */
    fun dismiss() {
        asking?.cancel()
        asking = null
    }
}

/** The time of the lock has run out while nobody looked. What stands outside the app must not give anything away from now on. */
class Shutting : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.glassenger.lock.look()
        context.glassenger.bell.draw() // here and now: the process may be gone again in a moment
    }

    companion object {
        private fun way(context: Context) = PendingIntent.getBroadcast(context, 0, Intent(context, Shutting::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        fun at(context: Context, wait: Long) {
            runCatching { context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + wait, way(context)) }
        }

        fun none(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(way(context))
    }
}

/** The app, or the page that stands before it while it is locked. Locked, nothing of [content] is composed. */
@Composable
fun BehindLock(content: @Composable () -> Unit) {
    val app = LocalContext.current.glassenger
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val shut = app.lock.shut && settings.lock
    // Keeps the place in the app, so that unlocking leads back to it.
    val saved = rememberSaveableStateHolder()
    val come = remember { Animatable(if (shut) 0f else 1f) }
    var drawn by remember { mutableStateOf(!shut) }
    LaunchedEffect(shut) {
        if (shut) {
            drawn = false
            come.snapTo(0f)
        } else {
            // Building the app again takes a moment. The spring begins once it is there, or it would be over before anybody saw it.
            repeat(3) { withFrameNanos { } }
            drawn = true
            come.animateTo(1f, spring(0.8f, 260f))
        }
    }
    Box(Modifier.fillMaxSize().background(LocalPalette.current.ground)) {
        if (!shut) saved.SaveableStateProvider("app") {
            Box(
                Modifier.fillMaxSize()
                    // The first picture after coming back may be drawn before the page is taken away.
                    .drawWithContent { if (!(app.lock.shut && app.settings.value.lock)) drawContent() }
                    .graphicsLayer {
                        // Not quite nothing under the lock page, so that the first drawing is done there.
                        alpha = if (drawn) come.value.coerceIn(0f, 1f) else 0.01f
                        val size = 0.92f + 0.08f * come.value
                        scaleX = size
                        scaleY = size
                    },
            ) { content() }
        }
        AnimatedVisibility(shut || !drawn, enter = EnterTransition.None, exit = fadeOut(spring(1f, 500f)) + scaleOut(spring(1f, 500f), 1.08f)) { LockPage(shut) }
    }
}

@Composable
private fun LockPage(shut: Boolean) {
    val app = LocalContext.current.glassenger
    val activity = LocalActivity.current ?: return
    val palette = LocalPalette.current
    val keyboard = LocalSoftwareKeyboardController.current
    val plain = rememberCardBackdrop(palette.ground)
    var asked by remember { mutableStateOf(false) }
    fun unlock() = app.lock.ask(activity, "Unlock Glassenger") { ok, bySystem ->
        if (ok) app.lock.opened()
        // Android takes the question away when the app is left. Then it comes again with the person.
        else if (bySystem) asked = false
    }
    // Once by itself. Somebody who puts it away is left in peace.
    LifecycleResumeEffect(Unit) {
        keyboard?.hide()
        app.lock.check()
        if (!asked && shut && app.settings.value.lock) {
            asked = true
            unlock()
        }
        onPauseOrDispose {}
    }
    DisposableEffect(Unit) { onDispose { app.lock.dismiss() } }
    val come = remember { Animatable(0f) }
    LaunchedEffect(Unit) { come.animateTo(1f, spring(0.65f, 220f)) }
    Column(
        // Swallows touches while it fades over the app.
        Modifier.fillMaxSize().ground(palette).pointerInput(Unit) {}.systemBarsPadding().padding(horizontal = 24.dp).padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).graphicsLayer {
                alpha = come.value.coerceIn(0f, 1f)
                val size = 0.85f + 0.15f * come.value
                scaleX = size
                scaleY = size
            },
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Sign()
            Text("Glassenger is locked", Modifier.padding(top = 26.dp).semantics { heading() }, Type.title, align = TextAlign.Center)
        }
        LiquidButton(::unlock, plain, Modifier.widthIn(max = 480.dp).fillMaxWidth(), height = 54.dp, floats = false, lit = true) {
            Text("Unlock", style = Type.headline, color = palette.onAccent)
        }
    }
}

/** The icon of the app, as it stands on the phone's home screen. */
@Composable
internal fun Sign(size: Dp = 104.dp) {
    Box(Modifier.size(size).clip(RoundedRectangle(size * 0.29f)), Alignment.Center) {
        // An adaptive icon shows the middle two thirds of its layers.
        Image(painterResource(R.drawable.icon_ground), null, Modifier.requiredSize(size * 1.5f))
        Image(painterResource(R.drawable.icon_front), null, Modifier.requiredSize(size * 1.5f))
    }
}
