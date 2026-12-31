package io.github.ducanhdz208.glassenger.call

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
    const val RATE = 44_100

    /** How long the sound at the end of a call takes, in milliseconds: when nobody answered, and otherwise. */
    const val LONGEST = 2_900L
    const val SHORT = 450L

    /** A tone of [hertz] for [millis], or silence at 0 Hz. */
    data class Note(val hertz: Int, val millis: Int)

    /** A key struck [at] so many milliseconds, which fades by itself. */
    data class Stroke(val at: Int, val hertz: Int, val loud: Double)

    /**
     * From the tap until somebody answers: a soft chord, struck twice, and a pause. No tune, since a tune gets on one's nerves the third time. High
     * enough for the speaker at the ear.
     */
    val RINGBACK = listOf(0, 520).flatMap { at -> listOf(Stroke(at, 440, 0.15), Stroke(at, 554, 0.11), Stroke(at, 659, 0.12)) }
    const val RINGING = 3_200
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

    private val ROOM = listOf(0.0 to 1.0, 0.061 to 0.30, 0.113 to 0.22, 0.177 to 0.16, 0.251 to 0.10) // a sound comes back from walls

    /** What is struck, in a piece of [millis] that can be played over and over: warm, a little apart from itself, in a small room. */
    fun samples(strokes: List<Stroke>, millis: Int): ShortArray {
        val all = DoubleArray(millis * RATE / 1_000)
        // The same keys sound the same whenever they are struck, and however late they come back: whoever calls waits for this.
        val struck = HashMap<List<Pair<Int, Double>>, DoubleArray>()
        for ((at, together) in strokes.groupBy { it.at }) {
            val chord = struck.getOrPut(together.map { it.hertz to it.loud }) { chord(together, all.size) }
            for ((late, share) in ROOM) {
                val from = at * RATE / 1_000 + (late * RATE).toInt()
                for (i in from until all.size) all[i] += chord[i - from] * share
            }
        }
        return ShortArray(all.size) { (all[it].coerceIn(-1.0, 1.0) * minOf(1.0, (all.size - 1 - it) / (RATE * 0.12)) * Short.MAX_VALUE).toInt().toShort() }
    }

    private fun chord(strokes: List<Stroke>, length: Int) = DoubleArray(length) { i ->
        val t = i / RATE.toDouble()
        val rise = minOf(1.0, t / 0.045)
        val swell = rise * rise * (3 - 2 * rise) * exp(-t * 3.4)
        val over = 0.22 * exp(-t * 6)
        strokes.sumOf { stroke ->
            val turn = 2 * PI * stroke.hertz * t
            (sin(turn * 0.9985) + sin(turn * 1.0015) + over * sin(2 * turn)) / 2 * swell * stroke.loud
        }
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

    /** From the moment that somebody calls, as Messenger does it: one sound until there is an answer. */
    fun ringback() {
        if (rings) return
        rings = true
        worker.execute { if (!sing()) sound(true, Tones.samples(Tones.RINGBACK, Tones.RINGING)) }
    }

    /** The page's own ringing, as Messenger has it. It takes the place of Glassenger's at once, and comes first from the next call on. */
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
        // One that was kept by an earlier version was never looked at.
        if (!runCatching { CallPage.isSound(tune.readBytes()) }.getOrDefault(false)) {
            tune.delete()
            return false
        }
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

    private var waited = false

    /** Nothing of Glassenger's own is played into a call of the phone, and what rang over there is heard again after it. */
    fun hold(on: Boolean) {
        if (on) {
            waited = rings
            rings = false
            worker.execute(::hush)
        } else if (waited) {
            waited = false
            ringback()
        }
    }

    fun comes() {
        waited = false
        rings = false
        play { Tones.samples(Tones.COMES) }
        feel(longArrayOf(0, 55))
    }

    /** [unheard] is whether nobody answered. */
    fun goes(unheard: Boolean) {
        waited = false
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
