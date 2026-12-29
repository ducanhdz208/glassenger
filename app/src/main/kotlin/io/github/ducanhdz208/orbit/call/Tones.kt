package io.github.ducanhdz208.orbit.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** The sounds of a line, calculated: what one hears while it rings over there, and when somebody comes or goes. */
object Tones {
    const val RATE = 16_000

    /** A tone of [hertz] for [millis], or silence at 0 Hz. */
    data class Note(val hertz: Int, val millis: Int)

    /** A key struck [at] so many milliseconds, which fades by itself. */
    data class Stroke(val at: Int, val hertz: Int, val loud: Double)

    /** While the call is on its way and no phone rings yet: two quiet beats, unlike the ringing. */
    val WAITS = listOf(Stroke(0, 523, 0.11), Stroke(230, 523, 0.07))
    const val WAITING = 1_700

    /** While it rings over there. A small tune of Orbit's own, high enough for the speaker at the ear. */
    val RINGBACK = listOf(
        Stroke(0, 587, 0.24), Stroke(190, 740, 0.22), Stroke(380, 880, 0.24), Stroke(760, 740, 0.20), Stroke(950, 988, 0.24),
        Stroke(1_330, 880, 0.18), Stroke(1_330, 587, 0.12),
    )
    const val RINGING = 3_600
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

    /** What is struck, in a piece of [millis] that can be played over and over. The last strokes fade out before its end. */
    fun samples(strokes: List<Stroke>, millis: Int): ShortArray {
        val all = DoubleArray(millis * RATE / 1_000)
        for (stroke in strokes) {
            val from = stroke.at * RATE / 1_000
            for (i in from until all.size) {
                val t = (i - from) / RATE.toDouble()
                val swell = minOf(1.0, t / 0.008) * exp(-t * 4.6) * minOf(1.0, (all.size - 1 - i) / (RATE * 0.03))
                val turn = 2 * PI * stroke.hertz * t
                all[i] += (sin(turn) + 0.32 * exp(-t * 5) * sin(2 * turn) + 0.10 * exp(-t * 9) * sin(3 * turn)) * swell * stroke.loud
            }
        }
        return ShortArray(all.size) { (all[it].coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort() }
    }
}

/** Plays them where the call is heard, and lets the phone be felt. Works apart from the main thread: letting go of a sound can wait for the speaker. */
class LineSound(context: Context) {
    private val worker = Executors.newSingleThreadExecutor()
    private val shaker = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private var playing: AudioTrack? = null
    private var file: MediaPlayer? = null
    private val tune = File(context.filesDir, "ringback") // what Facebook's page plays while it rings, kept for the next call
    @Volatile private var ended = false
    @Volatile private var rings = false

    /** From the moment that somebody calls: it is on its way, which takes some seconds. */
    fun waits() = play(again = true) { Tones.samples(Tones.WAITS, Tones.WAITING) }

    /** It rings over there. */
    fun ringback() {
        if (rings) return
        rings = true
        worker.execute { if (!sing()) sound(true, Tones.samples(Tones.RINGBACK, Tones.RINGING)) }
    }

    /** The page's own ringing, as Messenger has it. It takes the place of Orbit's at once, and comes first from the next call on. */
    fun learn(sound: ByteArray) {
        if (!ended) worker.execute {
            val new = runCatching { tune.length() != sound.size.toLong() || !tune.readBytes().contentEquals(sound) }.getOrDefault(true)
            if (new) runCatching { tune.writeBytes(sound) }
            if (rings && (new || file == null)) sing()
        }
    }

    /** Plays that file over and over. False when there is none, or none that the phone can play. */
    private fun sing(): Boolean {
        if (!tune.exists()) return false
        val next = MediaPlayer()
        return runCatching {
            next.setAudioAttributes(attributes)
            next.setDataSource(tune.path)
            next.isLooping = true
            next.prepare()
            hush()
            file = next
            next.start()
        }.onFailure {
            next.release()
            file = null
            tune.delete()
        }.isSuccess
    }

    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    fun comes() {
        rings = false
        play { Tones.samples(Tones.COMES) }
        feel(longArrayOf(0, 55))
    }

    /** [unheard] is whether nobody answered. */
    fun goes(unheard: Boolean) {
        rings = false
        play { Tones.samples(if (unheard) Tones.BUSY else Tones.GOES) }
        feel(if (unheard) longArrayOf(0, 90, 120, 90, 120, 90) else longArrayOf(0, 60, 90, 60))
    }

    fun end() {
        ended = true
        worker.execute(::hush)
        worker.shutdown()
    }

    private fun play(again: Boolean = false, make: () -> ShortArray) = worker.execute { sound(again, make()) }

    private fun sound(again: Boolean, samples: ShortArray) {
        hush()
        // Where there is nothing to play on, the screen still says it.
        runCatching {
            val track = AudioTrack.Builder().setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2)
                .setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(Tones.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).build()
            playing = track
            track.write(samples, 0, samples.size)
            if (again) track.setLoopPoints(0, samples.size, -1)
            track.play()
        }
    }

    private fun hush() {
        file?.runCatching { release() }
        file = null
        playing?.runCatching {
            setVolume(0f) // cut off in the middle it would click
            Thread.sleep(30)
            pause()
            release()
        }
        playing = null
    }

    private fun feel(pattern: LongArray) {
        runCatching { shaker.vibrate(VibrationEffect.createWaveform(pattern, -1), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_COMMUNICATION_REQUEST)) }
    }
}
