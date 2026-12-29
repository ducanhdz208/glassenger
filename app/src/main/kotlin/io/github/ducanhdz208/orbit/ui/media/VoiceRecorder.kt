package io.github.ducanhdz208.orbit.ui.media

import android.content.Context
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ducanhdz208.orbit.core.Message
import io.github.ducanhdz208.orbit.core.Piece
import io.github.ducanhdz208.orbit.core.Wave
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** Records voice messages into an `.m4a` cache file while sampling live amplitude bars. */
@Stable
class VoiceRecorder(private val context: Context, private val scope: CoroutineScope) {
    var recording by mutableStateOf(false)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set
    val liveBars = mutableStateListOf<Float>()

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAt = 0L
    private var ticker: Job? = null
    private val samples = ArrayList<Float>()

    fun start(): Boolean {
        if (recording) return true
        val file = File(context.cacheDir, "voice-${System.nanoTime()}.m4a")
        val rec = MediaRecorder(context)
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
            return false
        }
        recorder = rec
        outputFile = file
        startedAt = SystemClock.elapsedRealtime()
        elapsedMs = 0L
        samples.clear()
        liveBars.clear()
        recording = true
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive && recording) {
                elapsedMs = SystemClock.elapsedRealtime() - startedAt
                val amp = runCatching { (rec.maxAmplitude / 18_000f).coerceIn(0.08f, 1f) }.getOrDefault(0.15f)
                samples += amp
                liveBars += amp
                if (liveBars.size > 36) liveBars.removeAt(0)
                delay(80)
            }
        }
        return true
    }

    fun cancel() {
        ticker?.cancel()
        ticker = null
        recording = false
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        outputFile?.delete()
        outputFile = null
        samples.clear()
        liveBars.clear()
        elapsedMs = 0L
    }

    fun finish(): Piece? {
        if (!recording) return null
        val duration = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(elapsedMs)
        val file = outputFile
        val wave = Wave.write(samples)
        ticker?.cancel()
        ticker = null
        recording = false
        val stoppedOk = runCatching { recorder?.stop(); true }.getOrDefault(false)
        runCatching { recorder?.release() }
        recorder = null
        outputFile = null
        samples.clear()
        liveBars.clear()
        elapsedMs = 0L
        if (!stoppedOk || file == null || !file.exists() || file.length() == 0L || duration < 600L) {
            file?.delete()
            return null
        }
        return Piece(
            kind = Message.VOICE,
            file = file.path,
            mime = "audio/mp4",
            wave = wave,
            duration = duration,
        )
    }
}
