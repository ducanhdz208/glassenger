package io.github.ducanhdz208.glassenger.ui.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.PowerManager
import android.widget.Toast
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import io.github.ducanhdz208.glassenger.GlassengerApp
import io.github.ducanhdz208.glassenger.core.Carrier
import io.github.ducanhdz208.glassenger.core.Message
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The voice message that is being heard, and where it is from. */
class Spoken(val account: String, val chat: String, val message: Message)

/**
 * Plays voice messages, one at a time and one after the other. Held to the ear, a message goes on in the earpiece, and it stops when the phone is
 * taken away from there: nobody else should hear the rest of it.
 */
@Stable
class Voices(private val app: GlassengerApp) {
    /** The message that is played or was stopped in between, by its key. */
    var current by mutableStateOf<String?>(null)
        private set
    var playing by mutableStateOf(false)
        private set

    /** The one of [current] as it stands in its chat. */
    var said by mutableStateOf<Spoken?>(null)
        private set

    /** It is being fetched. */
    var loading by mutableStateOf<String?>(null)
        private set
    var at by mutableLongStateOf(0L)
        private set
    var length by mutableLongStateOf(0L)
        private set
    var speed by mutableFloatStateOf(1f)
        private set

    /** How loud messages are for which Messenger has not told it, found in their files. */
    val drawn = mutableStateMapOf<String, String>()

    private val scope = CoroutineScope(app.scope.coroutineContext + Dispatchers.Main.immediate)
    private val audio = app.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private var file: String? = null
    private var next: () -> (() -> Unit)? = { null }
    private var clock: Job? = null
    private var fetching: Job? = null
    private var ready = false // the player has opened its file
    private var wanted = false // and is to play as soon as it has
    private var from = 0f // the share of the message at which it begins, where that was chosen before it was open

    /** Plays a message or stops it. [after] tells what follows a message when it is over. */
    fun toggle(chat: String, message: Message, after: (Message) -> Message?) {
        if (current == message.key && player != null) return toggle()
        if (loading == message.key) return app.messenger.cancel(chat, message.id)
        play(chat, message, after, stay = false)
    }

    /** Goes on or rests, as it is. */
    fun toggle() {
        if (player == null) return
        if (playing) pause() else resume()
    }

    /** A finger on the line of a message: from there on, also before it has played at all. */
    fun playFrom(chat: String, message: Message, after: (Message) -> Message?, share: Float) {
        if (current == message.key && player != null) return seek(share)
        if (loading != message.key) play(chat, message, after, stay = false)
        from = share
    }

    private fun play(chat: String, message: Message, after: (Message) -> Message?, stay: Boolean) {
        stop(stay)
        val account = app.accounts.seat.value.key
        loading = message.key
        fetching = scope.launch {
            val found = app.messenger.file(chat, message.id)
            if (loading != message.key) return@launch
            loading = null
            val path = found.path
            if (path == null) {
                stop()
                if (found.problem != Carrier.STOPPED) Toast.makeText(app, found.problem, Toast.LENGTH_SHORT).show()
                return@launch
            }
            said = Spoken(account, chat, message)
            start(message.key, path) { after(message)?.let { following -> { play(chat, following, after, stay = true) } } }
            if (message.wave.isEmpty() && message.key !in drawn) drawn[message.key] = withContext(Dispatchers.IO) { runCatching { Loudness.of(path) }.getOrDefault("") }
        }
    }

    private fun start(key: String, path: String, follow: () -> (() -> Unit)?) {
        current = key
        file = path
        next = follow
        at = 0
        length = 0
        open(path, 0, atEar)
    }

    private fun open(path: String, from: Long, ear: Boolean) {
        release()
        if (!focus(true)) {
            current = null
            Toast.makeText(app, "Not during a call", Toast.LENGTH_SHORT).show()
            return
        }
        val new = MediaPlayer()
        player = new
        wanted = true
        runCatching {
            new.setAudioAttributes(AudioAttributes.Builder().setUsage(if (ear) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            new.setDataSource(path)
            new.setOnPreparedListener {
                if (player !== new) return@setOnPreparedListener
                length = new.duration.coerceAtLeast(0).toLong()
                ready = true
                val begin = if (this.from > 0f) (length * this.from).toLong() else from
                this.from = 0f
                if (begin > 0) {
                    at = begin
                    new.seekTo(begin, MediaPlayer.SEEK_CLOSEST)
                }
                if (app.inView && wanted) resume() else focus(false)
            }
            new.setOnCompletionListener { if (player === new) over() }
            new.setOnErrorListener { _, what, extra ->
                app.note("A sound could not be played: $what $extra")
                if (player === new) {
                    stop()
                    Toast.makeText(app, "This can't be played", Toast.LENGTH_SHORT).show()
                }
                true
            }
            new.prepareAsync()
        }.onFailure {
            app.note("A sound could not be opened: ${it.javaClass.simpleName}")
            stop()
            Toast.makeText(app, "This can't be played", Toast.LENGTH_SHORT).show()
        }
    }

    private fun resume() {
        val now = player ?: return
        wanted = true
        if (!ready || !focus(true)) return
        runCatching {
            now.playbackParams = now.playbackParams.setSpeed(speed) // this starts it as well
            now.start()
        }.onFailure { return stop() }
        playing = true
        listen(true)
        clock?.cancel()
        clock = scope.launch {
            while (playing) {
                at = runCatching { now.currentPosition.toLong() }.getOrDefault(at)
                delay(40)
            }
        }
    }

    fun pause() {
        if (loading != null) return stop() // or it would begin to play for somebody who has left
        wanted = false
        if (!playing) return
        playing = false
        clock?.cancel()
        runCatching { player?.pause() }
        toEar(false)
        listen(false)
        focus(false)
    }

    /** To a [share] from 0 to 1 of the message. */
    fun seek(share: Float) {
        if (!ready) {
            from = share.coerceIn(0f, 1f)
            return
        }
        val to = (length * share.coerceIn(0f, 1f)).toLong()
        at = to
        runCatching { player?.seekTo(to, MediaPlayer.SEEK_CLOSEST) }
    }

    fun faster() {
        speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]
        if (playing) runCatching { player?.let { it.playbackParams = it.playbackParams.setSpeed(speed) } }
    }

    /** At the end the next one begins, or it lies there again as if nobody had touched it. */
    private fun over() = next()?.invoke() ?: stop()

    /** [stay]: another one follows, and is heard where this one was. */
    fun stop(stay: Boolean = false) {
        fetching?.cancel()
        loading = null
        release()
        playing = false
        clock?.cancel()
        current = null
        said = null
        from = 0f
        file = null
        next = { null }
        if (stay) return
        toEar(false)
        listen(false)
        focus(false)
    }

    private fun release() {
        ready = false
        player?.let { old ->
            player = null
            runCatching { old.release() }
        }
    }

    // ---- Beside other sounds ----

    private var holding = false
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener { if (it < 0) { holding = false; pause() } }.build()

    /** Nothing is played over a call, and music goes on afterwards. */
    private fun focus(on: Boolean): Boolean {
        if (on == holding) return true
        if (!on) {
            audio.abandonAudioFocusRequest(request)
            holding = false
            return true
        }
        val busy = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_RINGTONE || audio.mode == AudioManager.MODE_IN_COMMUNICATION && !atEar
        holding = !busy && audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return holding
    }

    private var listening = false
    private val sensors = app.getSystemService(SensorManager::class.java)
    private val nearness = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val near = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(event: SensorEvent) {
            val close = event.values[0] < (nearness?.maximumRange ?: 0f).coerceAtMost(5f)
            if (close && playing && !atEar && !headset()) hold() else if (!close && atEar) pause()
        }
    }

    /** The headphones were pulled out. */
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = pause()
    }

    private fun listen(on: Boolean) {
        if (on == listening) return
        listening = on
        if (on) {
            nearness?.let { sensors?.registerListener(near, it, SensorManager.SENSOR_DELAY_NORMAL) }
            ContextCompat.registerReceiver(app, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            sensors?.unregisterListener(near)
            runCatching { app.unregisterReceiver(unplugged) }
        }
    }

    private fun headset() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type in setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
        )
    }

    private var atEar = false
    private val dark = app.getSystemService(PowerManager::class.java).run {
        if (isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "glassenger:ear") else null
    }

    /** The phone is at the ear: on with the earpiece, from a second before, because that was not heard well. */
    private fun hold() {
        val path = file ?: return
        val from = (at - 1000).coerceAtLeast(0)
        toEar(true)
        if (atEar) open(path, from, ear = true)
    }

    private fun toEar(on: Boolean) {
        if (on == atEar) return
        if (on) {
            val ear = audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE } ?: return
            if (!audio.setCommunicationDevice(ear)) return
            atEar = true
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            runCatching { dark?.acquire(10 * 60_000L) }
        } else {
            atEar = false
            audio.mode = AudioManager.MODE_NORMAL
            audio.clearCommunicationDevice()
            if (dark?.isHeld == true) dark.release()
            // The next sound belongs to the loudspeaker again, so what was stopped at the ear is opened anew there.
            val path = file ?: return
            val from = at
            release()
            if (current != null) reopen(path, from)
        }
    }

    /** Opens it without playing, so that a tap goes on where it was. */
    private fun reopen(path: String, from: Long) {
        val new = MediaPlayer()
        player = new
        wanted = false
        runCatching {
            new.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            new.setDataSource(path)
            new.setOnCompletionListener { if (player === new) over() }
            new.setOnPreparedListener {
                if (player !== new) return@setOnPreparedListener
                ready = true
                new.seekTo(from, MediaPlayer.SEEK_CLOSEST)
                if (wanted) resume()
            }
            new.prepareAsync()
        }.onFailure { stop() }
    }

    private companion object {
        val SPEEDS = listOf(1f, 1.5f, 2f)
    }
}
