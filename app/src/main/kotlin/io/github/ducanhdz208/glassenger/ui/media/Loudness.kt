package io.github.ducanhdz208.glassenger.ui.media

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import io.github.ducanhdz208.glassenger.core.Wave
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/** Listens through a sound file, much faster than it plays, to find out how loud it is where. */
object Loudness {
    private const val MOMENTS = 10 // in a second
    private const val LONGEST = 15 * 60 // seconds

    fun of(path: String): String {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(path)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") } ?: return ""
            val format = extractor.getTrackFormat(track)
            if (format.containsKey(MediaFormat.KEY_DURATION) && format.getLong(MediaFormat.KEY_DURATION) > LONGEST * 1_000_000L) return ""
            extractor.selectTrack(track)
            format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).apply { configure(format, null, null, 0); start() }
            return Wave.write(listen(extractor, codec))
        } finally {
            codec?.release()
            extractor.release()
        }
    }

    private fun listen(extractor: MediaExtractor, codec: MediaCodec): List<Float> {
        val loud = ArrayList<Float>()
        val info = MediaCodec.BufferInfo()
        var perMoment = 4_410 // samples of all channels, corrected as soon as the decoder knows
        var highest = 0
        var counted = 0
        var fed = false
        while (true) {
            if (!fed) {
                val slot = codec.dequeueInputBuffer(10_000)
                if (slot >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(slot)!!, 0)
                    fed = size < 0
                    codec.queueInputBuffer(slot, 0, max(size, 0), extractor.sampleTime.coerceAtLeast(0), if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!fed) extractor.advance()
                }
            }
            val out = codec.dequeueOutputBuffer(info, 10_000)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val now = codec.outputFormat
                perMoment = max(1, now.getInteger(MediaFormat.KEY_SAMPLE_RATE) * now.getInteger(MediaFormat.KEY_CHANNEL_COUNT) / MOMENTS)
            }
            if (out < 0) continue
            val samples = codec.getOutputBuffer(out)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
            samples.position(info.offset / 2)
            samples.limit((info.offset + info.size) / 2)
            while (samples.hasRemaining()) {
                highest = max(highest, abs(samples.get().toInt()))
                if (++counted == perMoment) {
                    loud += highest / 32768f
                    highest = 0
                    counted = 0
                }
            }
            codec.releaseOutputBuffer(out, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        if (counted > perMoment / 3) loud += highest / 32768f
        return loud
    }
}
