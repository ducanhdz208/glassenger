package io.github.ducanhdz208.orbit.notify

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import io.github.ducanhdz208.orbit.R
import io.github.ducanhdz208.orbit.core.Noise
import io.github.ducanhdz208.orbit.core.Quiet
import io.github.ducanhdz208.orbit.core.Sound
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Listens whether the phone makes a sound for a notification, and makes one of its own. */
class Chime(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val shaker get() = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private var playing: Ringtone? = null // or it would be cleared away while it can still be heard

    fun quiet(): Quiet {
        val filter = context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
        return Quiet(
            silent = audio.ringerMode == AudioManager.RINGER_MODE_SILENT, vibrates = audio.ringerMode == AudioManager.RINGER_MODE_VIBRATE,
            disturb = filter == NotificationManager.INTERRUPTION_FILTER_ALL || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
            talking = audio.mode != AudioManager.MODE_NORMAL,
        )
    }

    /** No app is told whether its notification was heard. But Android tells everybody that a sound for notifications is being played. */
    inner class Listening : AudioManager.AudioPlaybackCallback() {
        private val heard = CompletableDeferred<Unit>()

        init { audio.registerAudioPlaybackCallback(this, main) }

        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
            if (configs.any { it.audioAttributes.usage in NOTICES }) heard.complete(Unit)
        }

        suspend fun end(): Boolean = try {
            withTimeoutOrNull(1_600) { heard.await() } != null
        } finally {
            audio.unregisterAudioPlaybackCallback(this)
        }
    }

    /** As the phone would have done it. Both are held back by the phone's own volume and settings for notifications. */
    fun ring(noise: Noise) {
        if (noise == Noise.NOTHING) return
        runCatching { shaker.vibrate(VibrationEffect.createWaveform(Channels.PATTERN, -1), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION)) }
        if (noise != Noise.RING) return
        val sound = context.getSystemService(NotificationManager::class.java).getNotificationChannel(Channels.MESSAGES)?.sound ?: Channels.SOUND
        playing?.stop()
        playing = runCatching { RingtoneManager.getRingtone(context, sound) }.getOrNull()?.apply {
            audioAttributes = Channels.AS_MESSAGE
            play()
        }
    }

    /** For somebody who is looking at Orbit already. */
    fun soft() {
        val fit = Sound.fit(quiet())
        if (fit == Noise.NOTHING) return
        runCatching { shaker.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION)) }
        if (fit == Noise.RING) runCatching { MediaPlayer.create(context, R.raw.soft, SOFT, audio.generateAudioSessionId())?.apply { setOnCompletionListener { it.release() }; start() } }
    }

    private companion object {
        val SOFT: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val NOTICES = setOf(
            AudioAttributes.USAGE_NOTIFICATION, AudioAttributes.USAGE_NOTIFICATION_EVENT, AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT,
            AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_DELAYED, AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_REQUEST,
        )
    }
}
