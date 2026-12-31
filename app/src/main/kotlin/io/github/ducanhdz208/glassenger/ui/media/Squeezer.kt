package io.github.ducanhdz208.glassenger.ui.media

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import io.github.ducanhdz208.glassenger.core.Cut
import io.github.ducanhdz208.glassenger.core.Squeeze
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/**
 * Makes a video smaller as [plan] says, with the chips of the phone for that, and writes it to [to] as an MP4 that every phone can play. The sound
 * stays as it is, and [millis] is how long what is kept of it is. [cut] leaves out its ends or its sound. Null when it went well, otherwise what
 * the log may hold. [onShare] hears how much of a hundred is done. Cancelling stops it.
 */
@OptIn(UnstableApi::class)
suspend fun squeeze(context: Context, video: Uri, millis: Long, plan: Squeeze.Plan, to: File, cut: Cut? = null, onShare: (Int) -> Unit): String? = withContext(Dispatchers.Main) {
    coroutineScope {
        val transformer = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264)
            .setEncoderFactory(DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(plan.bits).build()).build())
            .build()
        val watch = launch {
            val holder = ProgressHolder()
            while (true) {
                delay(250)
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onShare(holder.progress)
            }
        }
        // A chip that hangs must not keep the video from being sent.
        val problem = withTimeoutOrNull(30_000 + 4 * millis) { suspendCancellableCoroutine<String> { done ->
            transformer.addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (done.isActive) done.resume("") }
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (done.isActive) done.resume(exportException.errorCodeName) }
            })
            val piece = MediaItem.Builder().setUri(video)
            if (cut != null) piece.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(cut.from).setEndPositionMs(cut.to).build())
            val item = EditedMediaItem.Builder(piece.build()).setRemoveAudio(cut?.mute == true).setEffects(Effects(emptyList(), listOf<Effect>(Presentation.createForShortSide(plan.short)))).build()
            // Colours that only the phone that filmed them can show would look pale on others.
            val whole = Composition.Builder(EditedMediaItemSequence.Builder(item).build()).setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build()
            runCatching { transformer.start(whole, to.path) }.onFailure { if (done.isActive) done.resume(it.javaClass.simpleName) }
            done.invokeOnCancellation { Handler(Looper.getMainLooper()).post { transformer.cancel() } }
        } } ?: "it took too long"
        watch.cancel()
        problem.ifEmpty { null }
    }
}
