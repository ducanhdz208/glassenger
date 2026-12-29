package io.github.ducanhdz208.orbit.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.sin

/** The sounds of a line, calculated: what one hears while it rings over there, and when somebody comes or goes. */
object Tones {
    const val RATE = 16_000

    /** A tone of [hertz] for [millis], or silence at 0 Hz. */
    data class Note(val hertz: Int, val millis: Int)

    /** As the phone network has it in Vietnam and most of the world. */
    val RINGBACK = listOf(Note(425, 1_000), Note(0, 3_000))
    val BUSY = List(4) { listOf(Note(425, 350), Note(0, 350)) }.flatten()
    val COMES = listOf(Note(587, 90), Note(0, 25), Note(880, 140))
    val GOES = listOf(Note(587, 100), Note(0, 25), Note(392, 180))

    /** Each tone swells and fades for a moment, or it would click. */
    fun samples(notes: List<Note>, loud: Double = 0.28): ShortArray {
        val all = ShortArray(notes.sumOf { it.millis * RATE / 1_000 })
        var at = 0
        for (note in notes) {
            val length = note.millis * RATE / 1_000
            val edge = minOf(length / 4, RATE * 14 / 1_000).coerceAtLeast(1)
            if (note.hertz > 0) for (i in 0 until length) {
                val swell = minOf(1.0, i / edge.toDouble(), (length - 1 - i) / edge.toDouble())
                all[at + i] = (sin(2 * PI * note.hertz * i / RATE) * swell * loud * Short.MAX_VALUE).toInt().toShort()
            }
            at += length
        }
        return all
    }
}

/** Plays them where the call is heard, and lets the phone be felt. Works apart from the main thread: letting go of a sound can wait for the speaker. */
class LineSound(context: Context) {
    private val worker = Executors.newSingleThreadExecutor()
    private val shaker = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private var playing: AudioTrack? = null
    private var rings = false

    fun ringback(on: Boolean) {
        if (on == rings) return
        rings = on
        if (on) play(Tones.RINGBACK, again = true) else worker.execute(::hush)
    }

    fun comes() {
        rings = false
        play(Tones.COMES)
        feel(longArrayOf(0, 55))
    }

    /** [unheard] is whether nobody answered. */
    fun goes(unheard: Boolean) {
        rings = false
        play(if (unheard) Tones.BUSY else Tones.GOES)
        feel(if (unheard) longArrayOf(0, 90, 120, 90, 120, 90) else longArrayOf(0, 60, 90, 60))
    }

    fun end() {
        worker.execute(::hush)
        worker.shutdown()
    }

    private fun play(notes: List<Tones.Note>, again: Boolean = false) = worker.execute {
        hush()
        val samples = Tones.samples(notes)
        // Where there is nothing to play on, the screen still says it.
        runCatching {
            val track = AudioTrack.Builder().setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(Tones.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).build()
            playing = track
            track.write(samples, 0, samples.size)
            if (again) track.setLoopPoints(0, samples.size, -1)
            track.play()
        }
    }

    private fun hush() {
        playing?.runCatching {
            pause()
            release()
        }
        playing = null
    }

    private fun feel(pattern: LongArray) {
        runCatching { shaker.vibrate(VibrationEffect.createWaveform(pattern, -1), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_COMMUNICATION_REQUEST)) }
    }
}
