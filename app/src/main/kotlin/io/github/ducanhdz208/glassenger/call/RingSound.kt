package io.github.ducanhdz208.glassenger.call

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.database.ContentObserver
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings

/** How an incoming call makes itself heard. */
data class Ringing(val sound: Boolean, val shake: Boolean, val system: Boolean) {
    companion object {
        /**
         * [ringer] and [filter] are how the phone is set (AudioManager.RINGER_MODE_*, NotificationManager.INTERRUPTION_FILTER_*).
         * [system] leaves the sound to Android, which alone knows who may ring during Do Not Disturb.
         */
        fun of(ringer: Int, filter: Int, talking: Boolean): Ringing {
            if (filter > NotificationManager.INTERRUPTION_FILTER_ALL) return Ringing(sound = false, shake = false, system = true)
            return Ringing(sound = ringer == AudioManager.RINGER_MODE_NORMAL && !talking, shake = ringer != AudioManager.RINGER_MODE_SILENT, system = false)
        }
    }
}

/**
 * Rings and shakes by itself, in the main process. Some makers of phones keep the channels of notifications silent, or play their
 * sound only once. A volume key quiets it, as with any call.
 */
class RingSound(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val shaker = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).build()
    private val awake = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "glassenger:ring").apply { setReferenceCounted(false) }
    private var tone: Ringtone? = null
    private var on = false
    private var volume = 0

    private val keys = object : ContentObserver(main) {
        override fun onChange(self: Boolean) {
            if (audio.getStreamVolume(AudioManager.STREAM_RING) != volume) end()
        }
    }

    /** [alone] is whether it is only Glassenger's own last call for which the phone may still be set. */
    fun plan(alone: Boolean = false): Ringing = Ringing.of(
        audio.ringerMode, context.getSystemService(NotificationManager::class.java).currentInterruptionFilter,
        talking = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION && !alone,
    )

    /** Rings until [end], or for [longest]. Returns what came of it, for the technical log. */
    @SuppressLint("MissingPermission")
    fun begin(plan: Ringing, longest: Long): String {
        end()
        if (plan.system) return "left to Android"
        on = true
        awake.acquire(longest)
        volume = audio.getStreamVolume(AudioManager.STREAM_RING)
        if (plan.sound) {
            audio.requestAudioFocus(focus)
            tone = ringtone()?.apply {
                audioAttributes = attributes
                isLooping = true
                runCatching { play() }
            }
        }
        if (plan.shake) runCatching { shaker.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 1_100), 0), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_RINGTONE)) }
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, keys)
        main.postDelayed(::end, longest)
        return (if (!plan.sound) "no sound" else if (tone == null) "no ringtone chosen" else "own sound at $volume") + if (plan.shake && shaker.hasVibrator()) ", shaking" else ", not shaking"
    }

    /** What the person chose for calls, or null where that is silence. */
    private fun ringtone(): Ringtone? {
        val chosen = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE) ?: return null
        return runCatching { RingtoneManager.getRingtone(context, chosen) }.getOrNull() ?: runCatching { RingtoneManager.getRingtone(context, Settings.System.DEFAULT_RINGTONE_URI) }.getOrNull()
    }

    fun end() {
        if (!on) return
        on = false
        main.removeCallbacksAndMessages(null)
        context.contentResolver.unregisterContentObserver(keys)
        runCatching { tone?.stop() }
        tone = null
        shaker.cancel()
        audio.abandonAudioFocusRequest(focus)
        if (awake.isHeld) awake.release()
    }
}
