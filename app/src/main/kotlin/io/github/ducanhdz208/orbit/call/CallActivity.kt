package io.github.ducanhdz208.orbit.call

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.github.ducanhdz208.orbit.MainActivity
import io.github.ducanhdz208.orbit.core.Chat
import io.github.ducanhdz208.orbit.orbit
import io.github.ducanhdz208.orbit.ui.theme.GlowTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything that the call screen shows. */
data class CallState(
    val callee: Callee,
    val rings: Boolean = false, // somebody calls, and nobody has answered yet
    val now: CallPage.Reading = CallPage.Reading(CallPage.Phase.OPENING),
    val since: Long = 0, // when the other one came
    val muted: Boolean = false,
    val cameraPending: Boolean? = null,
    val place: CallAudio.Place? = null,
    val places: Boolean = false,
    val over: String? = null,
    val incoming: Boolean = false,
    val barred: Boolean = false, // Facebook turned it down, so it is not to be tried again
    val blind: Boolean = false, // the camera can only be allowed in the phone's settings
) {
    /** Whether the screen stays, to be read and answered, when the call is over. */
    val stays get() = over != null && over != CallPage.OVER
    val again get() = over != null && !barred && CallPage.mayRepeat(incoming, over)
    val settings get() = over == CallPage.SHUT
}

/** The screen of one call, in a process of its own. */
class CallActivity : ComponentActivity() {
    private var state by mutableStateOf<CallState?>(null)
    private val stage by lazy { FrameLayout(this) }
    private var audio: CallAudio? = null
    private var sounds: LineSound? = null
    private var line: CallCarrier? = null // the one this screen took; [Carriers] may have the next one already
    private var released = false
    private var ear: PowerManager.WakeLock? = null
    private var camera = false
    private var asked: (Boolean) -> Unit = {}
    private val permissions = registerForActivityResult(RequestMultiplePermissions()) { asked(has(Manifest.permission.RECORD_AUDIO)) }
    private val hears = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val peer = intent.getStringExtra("peer")
            if (state?.rings == true && state?.over == null && (peer == null || peer == state?.callee?.peer)) leave()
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
        val incoming = intent.getBooleanExtra(INCOMING, false)
        setTurnScreenOn(incoming)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = if (incoming) AudioManager.STREAM_RING else AudioManager.STREAM_VOICE_CALL
        ContextCompat.registerReceiver(this, hears, IntentFilter(OVER), ContextCompat.RECEIVER_NOT_EXPORTED)
        state = CallState(callee, rings = incoming, incoming = incoming)
        if (incoming) {
            // It may have stopped ringing before anybody here could hear that.
            sendBroadcast(Intent(this, CallReceiver::class.java).setAction(CallReceiver.ASK).putExtra("peer", callee.peer))
            lifecycleScope.launch {
                delay(LONGEST_RING)
                if (state?.rings == true && state?.over == null) leave()
            }
        }
        setContent {
            GlowTheme(orbit.settings.value.look, dark = true) {
                state?.let { CallScreen(it, stage, ::act) { top, bottom -> Carriers.current?.edges(top, bottom) } }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (state?.over == null) moveTaskToBack(true) else leave() } // a call goes on
        })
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
    private fun hush() = sendBroadcast(Intent(this, CallReceiver::class.java).setAction(CallReceiver.HUSH))

    override fun onKeyDown(code: Int, event: KeyEvent): Boolean {
        if (state?.rings != true || code != KeyEvent.KEYCODE_VOLUME_DOWN && code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_MUTE) return super.onKeyDown(code, event)
        hush()
        return true
    }

    override fun onStop() {
        super.onStop()
        // The screen stays on by itself while it rings, so somebody turned it off.
        if (state?.rings == true && !getSystemService(PowerManager::class.java).isInteractive) hush()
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
        val line = Carriers.open(this, callee.account, callee.self, callee.peer, was.rings, callee.video) ?: return over(CallPage.UNSTARTED)
        this.line = line
        Carriers.taken = true
        volumeControlStream = AudioManager.STREAM_VOICE_CALL
        // Also for one's own call: whoever rings meanwhile has to fall silent.
        sendBroadcast(Intent(this, CallReceiver::class.java).setAction(CallReceiver.ANSWERED))
        state = was.copy(rings = false)
        CallService.begin(this, callee.name, 0)
        tell()
        sounds = LineSound(this)
        audio = CallAudio(this, callee.video) { place, several ->
            state = state?.copy(place = place, places = several)
            nearEar()
        }.apply { begin() }
        if (!was.incoming) sounds?.waits()
        camera = callee.video && has(Manifest.permission.CAMERA)
        line.camera(camera)
        line.tune { sounds?.learn(it) }
        line.answer()
        line.show(stage, ::read, ::over)
    }

    private fun read(now: CallPage.Reading) {
        val was = state ?: return
        if (was.over != null) return
        val reportedCam = now.camera || now.mine
        val pending = was.cameraPending?.takeIf { it != reportedCam }
        var next = was.copy(now = now, muted = now.muted, cameraPending = pending)
        if (now.phase == CallPage.Phase.TALKING && was.since == 0L) {
            next = next.copy(since = System.currentTimeMillis())
            CallService.begin(this, was.callee.name, next.since)
            sounds?.comes()
        }
        if (now.phase == CallPage.Phase.CALLING && !was.incoming) sounds?.ringback()
        state = next
        tell()
        if (now.theirs != was.now.theirs || now.mine != was.now.mine) {
            audio?.aloud(now.theirs || now.mine)
            nearEar()
        }
        // A page that says it is over before anything began was turned down by Facebook.
        if (now.phase == CallPage.Phase.ENDED) over(now.reason ?: CallPage.OVER, barred = now.reason == CallPage.UNSTARTED)
    }

    /** The rest of Orbit shows a way back to the call. */
    private fun tell() {
        val now = state
        CallService.tell(now?.takeIf { !it.rings && it.over == null }?.run { Running(callee.peer, callee.name, callee.picture, callee.video, since, this.now.phase == CallPage.Phase.CALLING) })
    }

    private fun act(what: CallDeed) {
        val now = state ?: return
        val line = line
        when (what) {
            CallDeed.CLOSE -> leave()
            CallDeed.AGAIN -> if (!isFinishing) {
                finish()
                startActivity(intent(this, now.callee, incoming = false, answer = false))
            }
            CallDeed.SETTINGS -> {
                val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(page) }
                if (now.over != null) leave() else state = now.copy(blind = false)
            }
            CallDeed.ANSWER -> take()
            CallDeed.DECLINE -> {
                sendBroadcast(Intent(this, CallReceiver::class.java).setAction(CallReceiver.DECLINED))
                leave()
            }
            CallDeed.END -> hangUp()
            CallDeed.LEAVE -> if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) moveTaskToBack(true) else startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            CallDeed.MUTE -> {
                line?.tap(if (now.muted) CallPage.Tap.UNMUTE else CallPage.Tap.MUTE)
                state = now.copy(muted = !now.muted) // at once; the page confirms it a moment later
            }
            CallDeed.PLACE -> audio?.next()
            CallDeed.FLIP -> line?.flip()
            CallDeed.CAMERA -> {
                val currentlyOn = now.cameraPending ?: (now.now.camera || now.now.mine)
                if (currentlyOn) {
                    camera = false
                    line?.tap(CallPage.Tap.CAMERA_OFF)
                    line?.camera(false)
                    state = now.copy(cameraPending = false)
                } else {
                    asked = {
                        if (has(Manifest.permission.CAMERA)) {
                            camera = true
                            line?.camera(true)
                            line?.tap(CallPage.Tap.CAMERA_ON)
                            state = state?.copy(cameraPending = true)
                            CallService.begin(this, now.callee.name, now.since)
                        } else if (shut(Manifest.permission.CAMERA)) blind()
                    }
                    if (has(Manifest.permission.CAMERA)) asked(true) else permissions.launch(arrayOf(Manifest.permission.CAMERA))
                }
            }
        }
    }

    /** The screen goes dark at the ear, or the cheek would press the buttons. */
    @SuppressLint("WakelockTimeout")
    private fun nearEar() {
        val now = state ?: return
        val wanted = now.over == null && now.place == CallAudio.Place.PHONE && !now.now.theirs && !now.now.mine
        val power = getSystemService(PowerManager::class.java)
        if (ear == null && power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) ear = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "orbit:call")
        ear?.run { if (wanted && !isHeld) acquire() else if (!wanted && isHeld) release() }
    }

    fun hangUp() = over(CallPage.OVER)

    private fun over(why: String, barred: Boolean = false) {
        val was = state ?: return
        if (was.over != null) return
        // Whatever the reason: a page left to itself might still ring somebody.
        line?.takeIf { it === Carriers.current }?.stop()
        sounds?.goes(unheard = why == CallPage.UNHEARD || why == CallPage.BUSY)
        val now = was.copy(over = why, barred = barred)
        state = now
        tell()
        nearEar()
        lifecycleScope.launch {
            if (!now.stays) {
                delay(1_500)
                return@launch leave()
            }
            delay(SAID)
            if (released) return@launch
            letGo()
            delay(STAYS - SAID)
            leave()
        }
    }

    /** Only the words are left on the screen: the sounds, the page and the sign of a running call go, so that somebody can ring. */
    private fun letGo() {
        sounds?.end()
        sounds = null
        audio?.end()
        audio = null
        val mine = line ?: return
        Carriers.drop(mine)
        CallService.end(this)
    }

    private fun leave() {
        if (!isFinishing) finishAndRemoveTask()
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
        sounds?.end()
        audio?.end()
        val mine = line
        // Another line is the one that rings, or the next call's: it is not to be touched.
        if (Carriers.current != null && Carriers.current !== mine) {
            if (mine != null) {
                CallService.tell(null)
                CallService.end(this)
            }
            return
        }
        CallService.tell(null)
        mine?.takeIf { it === Carriers.current }?.stop()
        Carriers.leave(applicationContext)
    }

    companion object {
        const val OVER = "io.github.ducanhdz208.orbit.RING_OVER"
        private const val INCOMING = "incoming"
        private const val ANSWER = "answer"
        private const val LONGEST_RING = 60_000L // the ringer itself gives up a little sooner
        private const val SAID = 3_000L // the tones and the page's goodbye take no longer
        private const val STAYS = 20_000L

        /** The only one, in this process. */
        var current: CallActivity? = null
            private set

        fun intent(context: Context, callee: Callee, incoming: Boolean, answer: Boolean): Intent =
            callee.into(Intent(context, CallActivity::class.java)).putExtra(INCOMING, incoming).putExtra(ANSWER, answer).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Whether Orbit itself can call: one person, in an encrypted chat. */
        fun canCall(context: Context, chat: Chat): Boolean = !chat.group && chat.encrypted && chat.id != context.orbit.messenger.me.value.id

        fun callee(context: Context, chat: Chat, video: Boolean): Callee =
            context.orbit.accounts.seat.value.let { Callee(it.key, it.messenger.me.value.id, chat.id, chat.title, chat.picture.ifEmpty { chat.spare }, video) }

        fun call(context: Context, chat: Chat, video: Boolean) {
            val app = context.orbit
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
