package io.github.ducanhdz208.glassenger.call

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.PictureInPictureParams
import android.app.PictureInPictureUiState
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import io.github.ducanhdz208.glassenger.MainActivity
import io.github.ducanhdz208.glassenger.core.Chat
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.theme.GlowTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything that the call screen shows. */
data class CallState(
    val callee: Callee,
    val rings: Boolean = false, // somebody calls, and nobody has answered yet
    val now: CallPage.Reading = CallPage.Reading(CallPage.Phase.OPENING),
    val since: Long = 0, // when the other one came
    val muted: Boolean = false, // as the page has it
    val mute: Wish? = null, // as it was asked of the page, until that has caught up
    val film: Wish? = null,
    val place: CallAudio.Place? = null,
    val places: List<CallAudio.Place> = emptyList(), // where it can be heard
    val held: Boolean = false, // an ordinary call of the phone goes on: no microphone, and nothing is heard
    val over: String? = null,
    val brief: Boolean = false, // there is nothing to read or to decide, so the screen goes at once
    val incoming: Boolean = false,
    val asked: Long = 0, // when somebody called or answered here
    val rung: Long = 0, // when it began to ring over there
    val barred: Boolean = false, // Facebook turned it down, so it is not to be tried again
    val blind: Boolean = false, // the camera can only be allowed in the phone's settings
    val small: Boolean = false, // in a small window above everything else
    val shrinks: Boolean = false, // on its way there
    val other: String = "", // a line about somebody else who calls meanwhile
) {
    /** Whether the camera is on, or is about to be. */
    val filmed get() = film?.on ?: now.films
    val silent get() = mute?.on ?: muted

    /**
     * What is asked of the page's camera once it says [next]. [camera] is whether it is meant to be on. A page may begin with it off, or turn it off by itself,
     * while one's own picture is shown here: then it has to follow. It gets a second to do so without a press.
     */
    fun asks(next: CallPage.Reading, camera: Boolean, at: Long): Wish? =
        if (camera && next.switches && !next.films && (film == null || !now.switches)) Wish(true, at - Wish.CAMERA + 1_000, Wish.CAMERA, presses = 0) else film

    /** Whether the call goes on in a small window when somebody leaves its screen: where there is something to see, or will be in a moment. */
    val floats get() = over == null && !rings && (now.theirs || now.mine || callee.video && since == 0L)

    /** Whether the screen stays, to be read and answered, when the call is over. */
    val stays get() = over != null && over != CallPage.OVER && !brief
    val again get() = over != null && !barred && CallPage.mayRepeat(incoming, over)
    val settings get() = over == CallPage.SHUT
}

/** The screen of one call, in a process of its own. */
class CallActivity : ComponentActivity() {
    private var state by mutableStateOf<CallState?>(null)
    private val stage by lazy { Stage(this, { isInPictureInPictureMode }) { line?.part(it) } }
    private val canFloat by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    private var unseen = false // the small window was closed, or the phone put away
    private var rests = false // the camera is off for that reason only
    private var audio: CallAudio? = null
    private var sounds: LineSound? = null
    private var line: CallCarrier? = null // the one this screen took; [Carriers] may have the next one already
    private var released = false
    private var ear: PowerManager.WakeLock? = null
    private var unmutes = false // the microphone was turned off for a call of the phone, and comes back after it
    private var camera = false
    private var asked: (Boolean) -> Unit = {}
    private val permissions = registerForActivityResult(RequestMultiplePermissions()) { asked(has(Manifest.permission.RECORD_AUDIO)) }
    private val hears = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Whoever is elsewhere without a small window puts the phone away now.
            if (intent.action == SECOND) return second(intent.getStringExtra("name").orEmpty())
            if (intent.action == Intent.ACTION_SCREEN_OFF) return if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) Unit else seen(false)
            val now = state?.takeIf { it.over == null && it.callee.peer == intent.getStringExtra("peer") } ?: return
            if (now.rings) leave() else if (intent.getBooleanExtra(SURE, false)) ended(intent.getBooleanExtra(MISSED, false))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val callee = Callee.from(intent)
        val last = current
        // One call at a time, and one that Android closed for want of memory never calls again by itself.
        if (callee == null || savedInstanceState != null || last != null && !last.isFinishing && last.state?.over == null) return finish()
        current = this
        last?.release() // still on its way out
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setShowWhenLocked(true)
        setRecentsScreenshotEnabled(!glassenger.settings.value.lock) // as the rest of Glassenger does with the app lock on
        val incoming = intent.getBooleanExtra(INCOMING, false)
        setTurnScreenOn(incoming)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = if (incoming) AudioManager.STREAM_RING else AudioManager.STREAM_VOICE_CALL
        ContextCompat.registerReceiver(this, hears, IntentFilter(OVER).apply { addAction(SECOND); addAction(Intent.ACTION_SCREEN_OFF) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        state = CallState(callee, rings = incoming, incoming = incoming)
        if (incoming) {
            // It may have stopped ringing before anybody here could hear that.
            CallReceiver.ask(this, callee.peer)
            lifecycleScope.launch {
                delay(LONGEST_RING)
                if (state?.rings == true && state?.over == null) leave()
            }
        }
        setContent {
            GlowTheme(glassenger.settings.value.look, dark = true) {
                state?.let { CallScreen(it, stage, ::act, { place -> audio?.use(place) }) { top, bottom -> (line ?: Carriers.current)?.edges(top, bottom) } }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (state?.over == null) away(chats = false) else leave() } // a call goes on
        })
        if (canFloat) lifecycleScope.launch { snapshotFlow { look() }.collect { frame() } }
        if (!incoming || intent.getBooleanExtra(ANSWER, false)) take()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (state?.over != null && Callee.from(intent) != null) {
            // Called again while this still says goodbye: the next call has a screen of its own.
            finish()
            startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else if (intent.getBooleanExtra(ANSWER, false) && state?.rings == true) take()
    }

    /** The phone is quiet, and the call still waits for an answer. */
    private fun hush() = CallReceiver.hush(this)

    override fun onKeyDown(code: Int, event: KeyEvent): Boolean {
        if (state?.rings != true || code != KeyEvent.KEYCODE_VOLUME_DOWN && code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_MUTE) return super.onKeyDown(code, event)
        hush()
        return true
    }

    override fun onStart() {
        super.onStart()
        seen(true)
    }

    override fun onStop() {
        super.onStop()
        val dark = !getSystemService(PowerManager::class.java).isInteractive
        // The screen stays on by itself while it rings, so somebody turned it off.
        if (state?.rings == true && dark) hush()
        // The small window was closed, or the phone was put away. Whoever only goes elsewhere is still seen by the other one.
        val put = dark || isInPictureInPictureMode
        if (state?.floats == true) CallReceiver.note(this, "its screen is away, " + if (dark) "the phone is dark" else if (put) "the small window was closed" else "without a small window, allowed: ${mayFloat()}")
        if (put) seen(false)
    }

    // ---- The small window ----

    private fun look(): Floating.Look? = state?.run {
        val (wide, high) = Floating.shape(now.shape)
        Floating.Look(floats, wide, high, silent, filmed, films = has(Manifest.permission.CAMERA), callee.name, callee.video || now.theirs || now.mine)
    }

    private fun params(look: Floating.Look): PictureInPictureParams =
        Floating.params(this, look, (if (isInPictureInPictureMode) windowManager.maximumWindowMetrics else windowManager.currentWindowMetrics).bounds)

    private fun mayFloat() = canFloat && getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED

    /** Android opens the window by itself when somebody goes elsewhere, so it has to know beforehand what it looks like. */
    private fun frame() {
        if (canFloat) runCatching { look()?.let { setPictureInPictureParams(params(it)) } }
    }

    /** Away from this screen. The call goes on, in the small window if there is something to see. */
    private fun away(chats: Boolean) {
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val look = look()?.takeIf { it.floats && canFloat && !locked }
        // It may have been forbidden in the phone's settings.
        val floating = look != null && runCatching { enterPictureInPictureMode(params(look)) }.getOrDefault(false)
        if (floating && state?.small == false) shrinks(true)
        if (chats && !locked) startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else if (!floating) moveTaskToBack(true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        frame()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        state = state?.copy(small = isInPictureInPictureMode, shrinks = false)
        if (isInPictureInPictureMode) CallReceiver.note(this, "goes on in a small window")
        // While it grows it is still seen above the rest of Glassenger, which needs no other way back meanwhile.
        if (isInPictureInPictureMode || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) tell() else lifecycleScope.launch {
            delay(GROWING)
            tell()
        }
    }

    /** From Android 15 on it says beforehand that the screen is about to shrink, so that the buttons can go in time. */
    override fun onPictureInPictureUiStateChanged(pipState: PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        if (Build.VERSION.SDK_INT >= 35) shrinks(pipState.isTransitioningToPip)
    }

    private fun shrinks(yes: Boolean) {
        if (state?.shrinks == yes) return
        state = state?.copy(shrinks = yes)
        tell()
    }

    override fun onResume() {
        super.onResume()
        shrinks(false) // it was let go again halfway
    }

    /** Nobody is filmed who can't see that they are: the camera rests meanwhile, and comes back with the screen. */
    private fun seen(yes: Boolean) {
        unseen = !yes
        val now = state ?: return
        if (now.over != null || now.rings) return
        if (yes && rests || !yes && (now.filmed || now.film == null && now.now.mine)) {
            rests = !yes
            film(yes)
        }
        wake()
    }

    /** The page of a video call must not know that its screen is away: it would stop the pictures. */
    private fun wake() {
        line?.awake(state?.floats == true && !unseen)
    }

    private fun film(on: Boolean) {
        camera = on
        if (on) {
            line?.camera(true)
            line?.tap(CallPage.Tap.CAMERA_ON)
        } else {
            line?.tap(CallPage.Tap.CAMERA_OFF)
            line?.camera(false)
        }
        state = state?.copy(film = Wish(on, SystemClock.elapsedRealtime(), Wish.CAMERA))
    }

    private fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Whether Android no longer asks, so that only the settings can allow it. Known right after it was asked for. */
    private fun shut(permission: String) = !has(permission) && !shouldShowRequestPermissionRationale(permission)

    private fun blind() {
        state = state?.copy(blind = true)
        lifecycleScope.launch {
            delay(8_000)
            state = state?.copy(blind = false)
        }
    }

    /** Answers, or calls. Without the microphone there is no call. */
    private fun take() {
        val callee = state?.callee ?: return
        if (state?.rings == true) hush()
        val wanted = listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA.takeIf { callee.video }).filterNot(::has)
        asked = { heard ->
            if (heard) {
                begin()
                if (callee.video && shut(Manifest.permission.CAMERA)) blind()
            } else over(if (shut(Manifest.permission.RECORD_AUDIO)) CallPage.SHUT else CallPage.DEAF)
        }
        if (wanted.isEmpty()) begin() else permissions.launch(wanted.toTypedArray())
    }

    private fun begin() {
        val was = state ?: return
        val callee = was.callee
        val line = Carriers.open(this, callee.account, callee.self, callee.peer, was.rings, callee.video, callee.room) ?: return over(CallPage.UNSTARTED)
        this.line = line
        Carriers.taken = true
        volumeControlStream = AudioManager.STREAM_VOICE_CALL
        state = was.copy(rings = false, asked = System.currentTimeMillis())
        // The page first: the other one waits for it.
        camera = callee.video && has(Manifest.permission.CAMERA)
        line.camera(camera)
        if (camera) state = state?.copy(film = Wish(true, SystemClock.elapsedRealtime(), Wish.CAMERA)) // its button is on from the beginning, as the picture comes in a moment
        line.tune { sounds?.learn(it) }
        line.show(stage, ::read) { over(it) }
        if (state?.over != null) return // it had failed already
        line.answer()
        // Also for one's own call: whoever rings meanwhile has to fall silent.
        CallReceiver.answered(this, was.incoming)
        CallService.begin(this, callee.name, 0)
        tell()
        Afterwards.now()
        sounds = LineSound(this)
        audio = CallAudio(this, callee.video, ::held) { place, places ->
            state = state?.copy(place = place, places = places)
            nearEar()
        }.apply { begin() }
        if (!was.incoming) sounds?.ringback()
    }

    private var saying: Job? = null

    /** Somebody else calls, and is told for a moment. They can't be answered from here. */
    private fun second(name: String) {
        state = state?.copy(other = if (name.isEmpty()) "Somebody else is calling" else "$name is calling too")
        saying?.cancel()
        saying = lifecycleScope.launch {
            delay(7_000)
            state = state?.copy(other = "")
        }
    }

    /** An ordinary call of the phone began or ended. This one stays meanwhile. */
    private fun held(yes: Boolean) {
        val now = state?.takeIf { it.over == null && it.held != yes } ?: return
        state = now.copy(held = yes)
        line?.deafen(yes)
        sounds?.hold(yes)
        // Who had turned the microphone off before keeps it off afterwards.
        if (yes) unmutes = !now.silent
        if (unmutes) mute(yes)
        CallReceiver.note(this, if (yes) "paused for a call of the phone" else "goes on after a call of the phone")
    }

    /** Shown at once. The page confirms it a moment later, and is pressed again where it missed it. */
    private fun mute(on: Boolean) {
        line?.tap(if (on) CallPage.Tap.MUTE else CallPage.Tap.UNMUTE)
        state = state?.copy(mute = Wish(on, SystemClock.elapsedRealtime(), Wish.MICROPHONE))
    }

    private fun read(now: CallPage.Reading) {
        val was = state ?: return
        if (was.over != null) return
        val talks = now.end || now.on
        var next = was.copy(
            now = now.copy(sight = CallPage.Sight()), // nothing for the screen, which would only be drawn anew for it
            muted = now.muted, rung = if (was.rung == 0L && now.phase == CallPage.Phase.CALLING) SystemClock.elapsedRealtime() else was.rung,
            mute = was.mute?.follow(now.muted, talks) { line?.tap(if (it) CallPage.Tap.MUTE else CallPage.Tap.UNMUTE) },
            film = was.asks(now, camera, SystemClock.elapsedRealtime())?.follow(now.films, now.switches) { line?.tap(if (it) CallPage.Tap.CAMERA_ON else CallPage.Tap.CAMERA_OFF) },
        )
        if (now.phase == CallPage.Phase.TALKING && was.since == 0L) {
            next = next.copy(since = System.currentTimeMillis())
            CallService.begin(this, was.callee.name, next.since)
            sounds?.comes()
        }
        state = next
        // The page would not turn it on, so the other one sees nothing. Then it does not run here either.
        if (was.film?.on == true && !next.filmed) {
            camera = false
            line?.camera(false)
            CallReceiver.note(this, "the page did not turn the camera on")
        }
        tell()
        wake()
        if (now.theirs != was.now.theirs || now.mine != was.now.mine) {
            audio?.aloud(now.theirs || now.mine)
            nearEar()
        }
        // A page that says it is over before anything began was turned down by Facebook.
        if (now.phase == CallPage.Phase.ENDED) over(ending(now.reason), barred = now.reason == CallPage.UNSTARTED)
    }

    /** Presses once more what the page has missed. Null once it does what was asked, or won't. */
    private fun Wish.follow(shows: Boolean, there: Boolean, press: (Boolean) -> Unit): Wish? {
        val now = SystemClock.elapsedRealtime()
        return when (next(shows, there, now)) {
            Wish.Step.WAIT -> this
            Wish.Step.DONE -> null
            Wish.Step.PRESS -> pressed(now).also { press(on) }
        }
    }

    private fun ending(reason: String?): CallPage.Ending = state.let { now ->
        CallPage.ending(reason, now?.incoming == true, talked = now != null && now.since > 0, rang = if (now == null || now.rung == 0L) 0 else SystemClock.elapsedRealtime() - now.rung)
    }

    /** Facebook says over the other connection that this call is over, mostly before its page does. [missed] is whether they never talked. */
    private fun ended(missed: Boolean) {
        // What one has answered is that call. One's own has to have left the phone, or the word is about the one before.
        if (state?.incoming == true || line?.reached == true) over(ending(if (missed) CallPage.DECLINED else null))
    }

    /** The rest of Glassenger shows a way back to the call. */
    private fun tell() {
        val now = state
        CallService.tell(now?.takeIf { !it.rings && it.over == null }?.run {
            Running(callee.peer, callee.name, callee.picture, callee.video, since, this.now.phase == CallPage.Phase.CALLING, small || shrinks, callee.account, incoming, asked)
        })
    }

    fun act(what: CallDeed) {
        val now = state ?: return
        val line = line
        when (what) {
            CallDeed.CLOSE -> leave()
            // To call somebody is more than to answer.
            CallDeed.AGAIN -> unlocked {
                if (!isFinishing) {
                    finish()
                    startActivity(intent(this, now.callee, incoming = false, answer = false))
                }
            }
            CallDeed.SETTINGS -> {
                val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(page) }
                if (now.over != null) leave() else state = now.copy(blind = false)
            }
            CallDeed.ANSWER -> take()
            CallDeed.DECLINE -> {
                CallReceiver.declined(this)
                leave()
            }
            CallDeed.END -> hangUp()
            CallDeed.LEAVE -> away(chats = true)
            CallDeed.MUTE -> if (!now.held) mute(!now.silent) // Android gives the microphone to the call of the phone anyway
            CallDeed.FLIP -> line?.flip()
            CallDeed.CAMERA -> {
                if (now.filmed) film(false) else {
                    asked = {
                        if (has(Manifest.permission.CAMERA)) {
                            film(true)
                            CallService.begin(this, now.callee.name, now.since)
                        } else if (shut(Manifest.permission.CAMERA)) blind()
                    }
                    if (has(Manifest.permission.CAMERA)) asked(true) else permissions.launch(arrayOf(Manifest.permission.CAMERA))
                }
            }
        }
    }

    /** Does [then] at once, or asks for the phone to be unlocked first: a call is answered above the lock screen, the rest is not. */
    private fun unlocked(then: () -> Unit) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) return then()
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = then()
        })
    }

    /** The screen goes dark at the ear, or the cheek would press the buttons. */
    @SuppressLint("WakelockTimeout")
    private fun nearEar() {
        val now = state ?: return
        val wanted = now.over == null && now.place == CallAudio.Place.PHONE && !now.now.theirs && !now.now.mine
        val power = getSystemService(PowerManager::class.java)
        if (ear == null && power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) ear = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "glassenger:call")
        ear?.run { if (wanted && !isHeld) acquire() else if (!wanted && isHeld) release() }
    }

    private fun hangUp() = over(CallPage.OVER, wait = 0)

    private fun over(end: CallPage.Ending, barred: Boolean = false) = over(end.why, barred, end.brief)

    /** [wait] is how long the word about it stands there where the screen goes by itself. Whoever hung up knows it. */
    private fun over(why: String, barred: Boolean = false, brief: Boolean = false, wait: Long = READ) {
        val was = state ?: return
        if (was.over != null) return
        if (CallPage.neverLeft(was.incoming, line?.reached == true, why, was.now.offline)) CallReceiver.failed(this, was.callee, was.asked.takeIf { it > 0 } ?: System.currentTimeMillis())
        // Whatever the reason: a page left to itself might still ring somebody. It says goodbye out of sight.
        line?.let {
            line = null
            it.stop()
            Carriers.drop(it)
        }
        val now = was.copy(over = why, barred = barred, brief = brief)
        val unheard = now.stays && (why == CallPage.UNHEARD || why == CallPage.BUSY)
        if (!was.held) sounds?.goes(unheard) // not into the call of the phone
        state = now
        rest(if (unheard) Tones.LONGEST else Tones.SHORT)
        nearEar()
        if (!now.stays && wait == 0L) return leave()
        lifecycleScope.launch {
            delay(if (!now.stays) wait else if (was.small) SAID else if (now.again || now.settings) STAYS else TOLD) // nobody can press anything in the small window
            leave()
        }
    }

    /** The call is over for the rest of Glassenger and for the phone, whatever the screen still says: somebody else can ring. */
    private fun rest(sounding: Long) {
        tell()
        CallService.end(this)
        val sounds = sounds
        val audio = audio
        this.sounds = null
        this.audio = null
        if (sounds != null || audio != null) Afterwards.after(sounding) {
            sounds?.end()
            audio?.end()
        }
    }

    private fun leave() {
        if (isFinishing) return
        finishAndRemoveTask()
        release()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (state != null) release()
    }

    /** Lets go of the call, once. */
    private fun release() {
        if (released) return
        released = true
        if (current === this) current = null
        unregisterReceiver(hears)
        ear?.run { if (isHeld) release() }
        // Somebody closed the screen while they still talked.
        line?.let {
            line = null
            it.stop()
            Carriers.drop(it)
            state = state?.copy(over = CallPage.OVER)
            rest(0)
        }
        Carriers.leave(this)
    }

    companion object {
        private const val OVER = "io.github.ducanhdz208.glassenger.RING_OVER"
        private const val SECOND = "io.github.ducanhdz208.glassenger.SECOND_CALL"
        const val SURE = "sure"
        const val MISSED = "missed"
        private const val INCOMING = "incoming"
        private const val ANSWER = "answer"
        private const val LONGEST_RING = 60_000L // the ringer itself gives up a little sooner
        private const val READ = 400L
        private const val SAID = 2_000L
        private const val TOLD = 6_000L
        private const val STAYS = 20_000L
        private const val GROWING = 900L

        /** The only one, in this process. */
        var current: CallActivity? = null
            private set

        fun intent(context: Context, callee: Callee, incoming: Boolean, answer: Boolean): Intent =
            callee.into(Intent(context, CallActivity::class.java)).putExtra(INCOMING, incoming).putExtra(ANSWER, answer).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Tells the screen of a call with [peer] that it rings no longer, or, with [SURE], that the call is over even if they talk. */
        fun over(context: Context, peer: String): Intent = Intent(OVER).setPackage(context.packageName).putExtra("peer", peer).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)

        fun second(context: Context, name: String): Intent = Intent(SECOND).setPackage(context.packageName).putExtra("name", name).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)

        /** Whether Glassenger itself can call: one person, in an encrypted chat. */
        fun canCall(context: Context, chat: Chat): Boolean = !chat.group && chat.encrypted && chat.id != context.glassenger.messenger.me.value.id

        fun callee(context: Context, chat: Chat, video: Boolean): Callee =
            context.glassenger.accounts.seat.value.let { Callee(it.key, it.messenger.me.value.id, chat.id, chat.title, chat.picture.ifEmpty { chat.spare }, video) }

        fun call(context: Context, chat: Chat, video: Boolean) {
            val app = context.glassenger
            val callee = callee(context, chat, video)
            app.headStart.remember(callee)
            app.headStart.end(after = 60_000) // the call says when it has the page; Android may ask for the microphone first
            app.scope.launch(Dispatchers.Main) {
                val ended = CallProcess.clear(app, callee.account)
                val screen = intent(app, callee, incoming = false, answer = false)
                // A screen that went with its process would be brought back in the place of the new one.
                app.startActivity(if (ended) screen.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) else screen)
            }
        }
    }
}
