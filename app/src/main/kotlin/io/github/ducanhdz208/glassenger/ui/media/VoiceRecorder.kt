package io.github.ducanhdz208.glassenger.ui.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.widget.Toast
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ducanhdz208.glassenger.core.Holding
import io.github.ducanhdz208.glassenger.core.Message
import io.github.ducanhdz208.glassenger.core.Piece
import io.github.ducanhdz208.glassenger.core.Wave
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Records a voice message, with its loudness for the picture of it. A pause ends one part, which can be listened to then, and going on
 * begins the next. In the end the parts are put together without encoding them anew.
 */
@Stable
class VoiceRecorder(private val context: Context, private val scope: CoroutineScope) {
    /** Whether there is a message in the making, also while it pauses. */
    var recording by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var playing by mutableStateOf(false)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set

    /** Where one is while listening. */
    var heardMs by mutableLongStateOf(0L)
        private set
    val liveBars = mutableStateListOf<Float>()

    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private val parts = ArrayList<File>()
    private var before = 0L // the length of the parts that are done
    private var startedAt = 0L
    private var ticker: Job? = null
    private var listening: Job? = null
    private val samples = ArrayList<Float>()

    // Music rests while somebody speaks or listens to what was said, and goes on afterwards.
    private val audio = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener { if (it < 0) pause() }.build()

    fun start(): Boolean {
        if (recording) return true
        clear()
        if (!begin()) return false
        recording = true
        return true
    }

    private fun begin(): Boolean {
        val file = File(context.cacheDir, "voice-${System.nanoTime()}.m4a")
        val rec = MediaRecorder(context)
        audio.requestAudioFocus(focus)
        runCatching {
            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(48_000)
                setAudioSamplingRate(44_100)
                setOutputFile(file.path)
                prepare()
                start()
            }
        }.onFailure {
            rec.release()
            file.delete()
            audio.abandonAudioFocusRequest(focus)
            return false
        }
        recorder = rec
        parts += file
        startedAt = SystemClock.elapsedRealtime()
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                elapsedMs = before + SystemClock.elapsedRealtime() - startedAt
                val amp = runCatching { (rec.maxAmplitude / 18_000f).coerceIn(0.08f, 1f) }.getOrDefault(0.15f)
                samples += amp
                liveBars += amp
                if (liveBars.size > 36) liveBars.removeAt(0)
                delay(80)
            }
        }
        return true
    }

    /** Ends the part that is being recorded. One that is too short to hold anything is left out. */
    private fun end() {
        ticker?.cancel()
        ticker = null
        val rec = recorder ?: return
        recorder = null
        audio.abandonAudioFocusRequest(focus)
        val long = SystemClock.elapsedRealtime() - startedAt
        val fine = runCatching { rec.stop() }.isSuccess
        runCatching { rec.release() }
        if (fine && parts.last().length() > 0) before += long else parts.removeAt(parts.lastIndex).delete()
        elapsedMs = before
    }

    /** Rests, also from being listened to. */
    fun pause() {
        hush()
        if (!recording || paused) return
        end()
        paused = true
    }

    fun goOn(): Boolean {
        if (!paused) return true
        hush()
        if (!begin()) return false
        paused = false
        return true
    }

    /** Plays what there is so far, or stops that. */
    fun listen() {
        if (playing) return hush()
        val file = whole() ?: return
        val made = MediaPlayer()
        player = made
        playing = true
        made.setOnCompletionListener { hush() }
        made.setOnErrorListener { _, _, _ -> hush(); true }
        made.setOnPreparedListener {
            if (player !== made) return@setOnPreparedListener
            audio.requestAudioFocus(focus)
            made.start()
            listening = scope.launch {
                while (isActive) {
                    heardMs = runCatching { made.currentPosition.toLong() }.getOrDefault(0)
                    delay(60)
                }
            }
        }
        runCatching { made.setDataSource(file.path); made.prepareAsync() }.onFailure { hush() }
    }

    private fun hush() {
        listening?.cancel()
        listening = null
        if (player != null) audio.abandonAudioFocusRequest(focus)
        runCatching { player?.release() }
        player = null
        playing = false
        heardMs = 0
    }

    fun cancel() {
        hush()
        end()
        clear()
    }

    private fun clear() {
        parts.forEach { it.delete() }
        parts.clear()
        samples.clear()
        liveBars.clear()
        before = 0
        elapsedMs = 0
        recording = false
        paused = false
    }

    fun finish(): Piece? {
        if (!recording) return null
        hush()
        end()
        val duration = before
        val file = whole()
        val wave = Wave.write(samples)
        parts.remove(file)
        clear()
        if (file == null || !file.exists() || file.length() == 0L || duration < Holding.LEAST) {
            file?.delete()
            Toast.makeText(context, "Hold to record", Toast.LENGTH_SHORT).show()
            return null
        }
        return Piece(kind = Message.VOICE, file = file.path, mime = "audio/mp4", wave = wave, duration = duration)
    }

    /** All parts as one, which then takes their place. */
    private fun whole(): File? {
        if (parts.size < 2) return parts.firstOrNull()
        val all = File(context.cacheDir, "voice-${System.nanoTime()}.m4a")
        val joined = runCatching { join(parts, all) }
        if (joined.isFailure) {
            all.delete()
            return parts.first()
        }
        parts.forEach { it.delete() }
        parts.clear()
        parts += all
        return all
    }

    private fun join(from: List<File>, to: File) {
        val muxer = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val room = ByteBuffer.allocate(256 * 1024)
            val about = MediaCodec.BufferInfo()
            var track = -1
            var begins = 0L
            for (file in from) {
                val reader = MediaExtractor()
                try {
                    reader.setDataSource(file.path)
                    val sound = (0 until reader.trackCount).first { reader.getTrackFormat(it).getString("mime").orEmpty().startsWith("audio/") }
                    reader.selectTrack(sound)
                    if (track < 0) {
                        track = muxer.addTrack(reader.getTrackFormat(sound))
                        muxer.start()
                    }
                    var last = begins
                    while (true) {
                        val size = reader.readSampleData(room, 0)
                        if (size < 0) break
                        last = begins + reader.sampleTime.coerceAtLeast(0)
                        about.set(0, size, last, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                        muxer.writeSampleData(track, room, about)
                        reader.advance()
                    }
                    begins = last + FRAME
                } finally {
                    reader.release()
                }
            }
            muxer.stop()
        } finally {
            muxer.release()
        }
    }

    private companion object {
        const val FRAME = 23_220L // so long is one piece of AAC at 44.1 kHz, in millionths of a second
    }
}
