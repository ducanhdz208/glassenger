package io.github.ducanhdz208.glassenger

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Things for messages to carry, made on the phone itself. */
object MakeMedia {
    /** [seconds] of a voice that is only a tone, going up and down like one. [pitch] tells one from the other. */
    fun voice(context: Context, name: String, seconds: Int, pitch: Double): File {
        val file = File(context.cacheDir, "$name.m4a")
        if (file.exists()) return file
        val rate = 44_100
        val part = File(context.cacheDir, "$name.part")
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply { configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start() }
        val muxer = MediaMuxer(part.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val info = MediaCodec.BufferInfo()
        val all = rate * seconds
        var done = 0
        var fed = false
        var track = -1
        while (true) {
            if (!fed) codec.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { slot ->
                val room = codec.getInputBuffer(slot)!!.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                val from = done
                while (room.hasRemaining() && done < all) {
                    val at = done / rate.toDouble()
                    val loud = abs(sin(at * 2.6)) * (0.35 + 0.65 * abs(sin(at * 0.7 + pitch)))
                    room.put((sin(2 * PI * (pitch * 60 + 40 * sin(at * 5)) * at) * loud * 9_000).toInt().toShort())
                    done++
                }
                fed = done >= all
                codec.queueInputBuffer(slot, 0, (done - from) * 2, from * 1_000_000L / rate, if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
            }
            val out = codec.dequeueOutputBuffer(info, 10_000)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.outputFormat)
                muxer.start()
            }
            if (out < 0) continue
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) muxer.writeSampleData(track, codec.getOutputBuffer(out)!!, info)
            codec.releaseOutputBuffer(out, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        muxer.stop()
        muxer.release()
        codec.release()
        part.renameTo(file)
        return file
    }
}
