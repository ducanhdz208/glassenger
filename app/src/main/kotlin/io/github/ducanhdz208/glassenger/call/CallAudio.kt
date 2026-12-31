package io.github.ducanhdz208.glassenger.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper

/** What outlasts the screen of a call for a moment: its last sound, and the phone's setting for talking, without which that would come out loud. The next call does not wait for it. */
object Afterwards {
    private val main = Handler(Looper.getMainLooper())
    private var rest: (() -> Unit)? = null

    fun after(millis: Long, end: () -> Unit) {
        now()
        rest = end
        main.postDelayed(::now, millis)
    }

    fun now() {
        main.removeCallbacksAndMessages(null)
        rest.also { rest = null }?.invoke()
    }
}

/**
 * Where a call is heard. A headset is used as soon as it is there, until something else is chosen. Asking the phone's sound for anything can take
 * long, so all of it happens on a thread of its own, one for all calls: one must have let go before the next one begins.
 */
class CallAudio(context: Context, private var aloud: Boolean, private val onHeld: (Boolean) -> Unit, private val onChange: (Place?, List<Place>) -> Unit) {
    enum class Place(val label: String) { BLUETOOTH("Bluetooth"), HEADSET("Headset"), PHONE("Phone"), SPEAKER("Speaker") }

    private val manager = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var now: Place? = null
    private var known = emptySet<Place>()
    private var again = 0
    private var held = false // an ordinary call of the phone goes on
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
    ).setOnAudioFocusChangeListener({ phone() }, worker).build() // the browser may take the focus itself, so it only is a reason to look
    private val modes = AudioManager.OnModeChangedListener { phone(it) }
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = look()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = look()
    }

    /** The browser chooses a place by itself when the sound begins. It is told again a few times. */
    private val taken = AudioManager.OnCommunicationDeviceChangedListener { device ->
        val mine = now
        if (mine != null && device != null && place(device) != mine && again > 0) {
            again--
            set(mine)
        }
    }

    private fun work(what: () -> Unit) = worker.post { runCatching(what) }

    /** A call of the phone has its own mode, which Glassenger's calls and those of other apps don't use. */
    private fun phone(mode: Int = manager.mode) {
        val busy = mode == AudioManager.MODE_IN_CALL
        if (busy == held) return
        held = busy
        // It may have taken all of this with it.
        if (!busy) {
            manager.requestAudioFocus(focus)
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            again = 6
            now?.let(::set)
        }
        main.post { onHeld(busy) }
    }

    fun begin() = work {
        phone() // one may be going on already
        manager.addOnModeChangedListener(worker::post, modes)
        manager.requestAudioFocus(focus)
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        look()
        manager.registerAudioDeviceCallback(devices, worker)
        manager.addOnCommunicationDeviceChangedListener(worker::post, taken)
    }

    /** The person has chosen where to hear it. */
    fun use(place: Place) = work {
        if (place in known) choose(place)
    }

    /** One looks at the phone in a video call, and does not hold it to the ear. */
    fun aloud(on: Boolean) = work {
        if (aloud == on) return@work
        aloud = on
        val to = if (on) Place.SPEAKER else Place.PHONE
        if (now != Place.BLUETOOTH && now != Place.HEADSET && to in known) choose(to)
    }

    fun end() {
        work { manager.removeOnModeChangedListener(modes) }
        work { manager.unregisterAudioDeviceCallback(devices) }
        work { manager.removeOnCommunicationDeviceChangedListener(taken) }
        work { manager.clearCommunicationDevice() }
        work { manager.mode = AudioManager.MODE_NORMAL }
        work { manager.abandonAudioFocusRequest(focus) }
    }

    private fun look() {
        val there = manager.availableCommunicationDevices.mapNotNullTo(LinkedHashSet(), ::place)
        val fresh = (there - known).firstOrNull { it == Place.BLUETOOTH || it == Place.HEADSET }
        known = there
        val next = fresh ?: now?.takeIf { it in there } ?: listOf(Place.BLUETOOTH, Place.HEADSET, if (aloud) Place.SPEAKER else Place.PHONE, Place.SPEAKER).firstOrNull { it in there }
        if (next != null && next != now) choose(next) else tell()
    }

    private fun choose(place: Place) {
        now = place
        again = 6
        tell()
        set(place)
    }

    private fun tell() {
        val place = now
        val all = known.sorted()
        main.post { onChange(place, all) }
    }

    private fun set(place: Place) {
        manager.availableCommunicationDevices.firstOrNull { place(it) == place }?.let(manager::setCommunicationDevice)
    }

    private fun place(device: AudioDeviceInfo): Place? = when (device.type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> Place.PHONE
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> Place.SPEAKER
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET -> Place.HEADSET
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID -> Place.BLUETOOTH
        else -> null
    }

    private companion object {
        val worker by lazy { Handler(HandlerThread("sound of calls").apply { start() }.looper) }
    }
}
