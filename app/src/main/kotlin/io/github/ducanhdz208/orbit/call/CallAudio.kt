package io.github.ducanhdz208.orbit.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/** Where a call is heard. A headset is used as soon as it is there, until something else is chosen. */
class CallAudio(context: Context, private var aloud: Boolean, private val onChange: (Place?, Boolean) -> Unit) {
    enum class Place(val label: String) { BLUETOOTH("Bluetooth"), HEADSET("Headset"), PHONE("Phone"), SPEAKER("Speaker") }

    private val manager = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var now: Place? = null
    private var known = emptySet<Place>()
    private var again = 0
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
    ).build()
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

    fun begin() {
        manager.requestAudioFocus(focus)
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        look()
        manager.registerAudioDeviceCallback(devices, main)
        manager.addOnCommunicationDeviceChangedListener(main::post, taken)
    }

    /** The next place in turn. */
    fun next() {
        val all = known.sorted()
        if (all.isNotEmpty()) choose(all[(all.indexOf(now) + 1) % all.size])
    }

    /** One looks at the phone in a video call, and does not hold it to the ear. */
    fun aloud(on: Boolean) {
        if (aloud == on) return
        aloud = on
        val to = if (on) Place.SPEAKER else Place.PHONE
        if (now != Place.BLUETOOTH && now != Place.HEADSET && to in known) choose(to)
    }

    fun end() {
        manager.unregisterAudioDeviceCallback(devices)
        manager.removeOnCommunicationDeviceChangedListener(taken)
        manager.clearCommunicationDevice()
        manager.mode = AudioManager.MODE_NORMAL
        manager.abandonAudioFocusRequest(focus)
    }

    private fun look() {
        val there = manager.availableCommunicationDevices.mapNotNullTo(LinkedHashSet(), ::place)
        val fresh = (there - known).firstOrNull { it == Place.BLUETOOTH || it == Place.HEADSET }
        known = there
        val next = fresh ?: now?.takeIf { it in there } ?: listOf(Place.BLUETOOTH, Place.HEADSET, if (aloud) Place.SPEAKER else Place.PHONE, Place.SPEAKER).firstOrNull { it in there }
        if (next != null && next != now) choose(next) else onChange(now, known.size > 1)
    }

    private fun choose(place: Place) {
        now = place
        again = 6
        set(place)
        onChange(place, known.size > 1)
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
}
