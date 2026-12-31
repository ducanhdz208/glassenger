package io.github.ducanhdz208.glassenger.ui.media

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.Backdrop
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.ui.parts.GlassBar
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** [Empty] before anybody has looked, [Offered] when it is not on this phone and waits for a tap. */
internal enum class Reel { Empty, Offered, Fetching, Opening, Playing, Paused, Ended, Failed }

/** One video of the viewer. It is drawn like any picture, so it can grow, move and shrink back into its bubble, and glass can look at it. */
@Stable
internal class Film(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(sound)
        .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause() }.build()
    private var media: MediaPlayer? = null
    private var surface: Surface? = null
    private var path: String? = null
    private var wanted = false
    private var seeking = false

    var phase by mutableStateOf(Reel.Empty)
    var duration by mutableIntStateOf(0)
        private set
    var position by mutableIntStateOf(0)
        private set
    /** Width by height as it is to be seen, or 0 until that is known. */
    var ratio by mutableFloatStateOf(0f)
        private set
    /** Whether there is a picture of it yet. Until then its still stands there. */
    var drawn by mutableStateOf(false)
        private set
    var muted by mutableStateOf(false)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    val ready: Boolean get() = phase == Reel.Playing || phase == Reel.Paused || phase == Reel.Ended

    fun open(path: String, play: Boolean) {
        close()
        this.path = path
        wanted = play
        phase = Reel.Opening
        prepare()
    }

    /** Where it is drawn. Without that nothing is opened: some players leave out the picture for good. */
    fun drawOn(place: Surface?) {
        surface = place
        if (place == null) drawn = false
        val player = media
        if (player != null) player.setSurface(place) else if (phase == Reel.Opening) prepare()
    }

    private fun prepare() {
        val file = path ?: return
        val place = surface ?: return
        val player = MediaPlayer()
        media = player
        runCatching {
            player.setAudioAttributes(sound)
            player.setSurface(place)
            player.setOnVideoSizeChangedListener { _, width, height -> if (width > 0 && height > 0) ratio = width.toFloat() / height }
            player.setOnPreparedListener {
                duration = it.duration.coerceAtLeast(0)
                phase = Reel.Paused
                if (muted) it.setVolume(0f, 0f)
                if (wanted) play()
            }
            player.setOnSeekCompleteListener {
                seeking = false
                readPosition()
            }
            player.setOnCompletionListener {
                position = duration
                seeking = false
                phase = Reel.Ended
            }
            player.setOnErrorListener { _, _, _ -> fail(); true }
            // What was chosen and not sent yet has an address of another app.
            if (file.startsWith("content:") || file.startsWith("file:")) player.setDataSource(context, Uri.parse(file)) else player.setDataSource(file)
            player.prepareAsync()
        }.onFailure { fail() }
    }

    fun shown() { drawn = true }

    fun toggle() = if (phase == Reel.Playing) pause() else play()

    fun play() {
        wanted = true
        if (phase != Reel.Paused && phase != Reel.Ended) return
        if (phase == Reel.Ended || duration > 0 && position >= duration) seek(0)
        audio.requestAudioFocus(focus)
        media?.start()
        phase = Reel.Playing
        pace()
    }

    fun faster() {
        speed = if (speed == 1f) 1.5f else if (speed == 1.5f) 2f else 1f
        pace()
    }

    /** Only while it plays: telling a player that rests how fast to go would start it. */
    private fun pace() {
        if (phase == Reel.Playing) runCatching { media?.let { it.playbackParams = it.playbackParams.setSpeed(speed) } }
    }

    fun pause() {
        wanted = false
        if (phase != Reel.Playing) return
        media?.pause()
        readPosition()
        phase = Reel.Paused
    }

    fun mute() {
        muted = !muted
        val loud = if (muted) 0f else 1f
        if (ready) media?.setVolume(loud, loud)
    }

    fun seek(millis: Int) {
        val player = media ?: return
        if (!ready || duration == 0) return
        position = millis.coerceIn(0, duration)
        seeking = true
        if (phase == Reel.Ended) phase = Reel.Paused
        player.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
    }

    fun readPosition() {
        if (seeking || phase != Reel.Playing && phase != Reel.Paused) return
        media?.let { position = it.currentPosition.coerceAtLeast(0) }
    }

    private fun fail() {
        letGo()
        phase = Reel.Failed
    }

    private fun letGo() {
        media?.release()
        media = null
        seeking = false
        audio.abandonAudioFocusRequest(focus)
    }

    fun close() {
        letGo()
        path = null
        wanted = false
        drawn = false
        position = 0
        duration = 0
        phase = Reel.Empty
    }
}

@Composable
internal fun FilmSurface(film: Film, modifier: Modifier) = AndroidView(
    factory = { context ->
        TextureView(context).apply {
            isOpaque = false // its still lies below until the first picture is there
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                private var place: Surface? = null

                override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                    place = Surface(texture).also(film::drawOn)
                }

                override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = film.shown()
                override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                    film.drawOn(null)
                    place?.release()
                    place = null
                    return true
                }
            }
        }
    },
    modifier = modifier,
)

/** Plays, tells how far it is, and lets the finger go anywhere in it. [onTouch] says that somebody is busy with it. */
@Composable
internal fun FilmBar(film: Film, behind: Backdrop, tint: Color, enabled: Boolean, modifier: Modifier = Modifier, onTouch: (Boolean) -> Unit) {
    var scrub by remember(film) { mutableStateOf<Float?>(null) }
    val playing = film.phase == Reel.Playing
    LaunchedEffect(film, playing) {
        while (playing) {
            film.readPosition()
            delay(180)
        }
    }
    val duration = film.duration
    val at = scrub?.let { (it * duration).roundToInt() } ?: film.position
    val time = Type.footnoteStrong.copy(fontFeatureSettings = "tnum")
    GlassBar(behind, modifier.widthIn(max = 560.dp).fillMaxWidth().height(52.dp), tint = tint) {
        val ended = film.phase == Reel.Ended
        BarButton(if (playing) Icons.Pause else if (ended) Icons.Replay else Icons.Play, if (playing) "Pause" else if (ended) "Replay" else "Play", enabled && film.ready) {
            film.toggle()
            onTouch(false)
        }
        Text(Measure.clock(at.toLong()), style = time, color = Color.White)
        Timeline(
            fraction = if (duration > 0) (at.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            told = "${Measure.clock(at.toLong())} of ${Measure.clock(duration.toLong())}",
            smooth = playing && scrub == null,
            held = scrub != null,
            enabled = enabled && film.ready && duration > 0,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            onPreview = {
                scrub = it
                onTouch(it != null)
            },
            onSeek = {
                film.seek((it * duration).roundToInt())
                scrub = null
                onTouch(false)
            },
        )
        Text(Measure.clock(duration.toLong()), style = time, color = Color.White.copy(alpha = 0.68f))
        Box(
            Modifier.size(40.dp, 52.dp).clickable(null, null, enabled, role = Role.Button) { film.faster(); onTouch(false) }.semantics { contentDescription = "Speed" }, Alignment.Center,
        ) { Text((if (film.speed == 1.5f) "1.5" else "${film.speed.toInt()}") + "×", style = time, color = Color.White, maxLines = 1) }
        BarButton(if (film.muted) Icons.Silent else Icons.Speaker, if (film.muted) "Turn the sound on" else "Turn the sound off", enabled) {
            film.mute()
            onTouch(false)
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(52.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    Alignment.Center,
) { Icon(icon, null, size = 20.dp, color = Color.White) }

/** A line that grows under the finger. */
@Composable
private fun Timeline(
    fraction: Float, told: String, smooth: Boolean, held: Boolean, enabled: Boolean, modifier: Modifier,
    onPreview: (Float?) -> Unit, onSeek: (Float) -> Unit,
) {
    val seek by rememberUpdatedState(onSeek)
    val preview by rememberUpdatedState(onPreview)
    val shown = animateFloatAsState(fraction, if (smooth) tween(180, easing = LinearEasing) else snap(), label = "timeline")
    val thick = animateFloatAsState(if (held) 10f else 5f, spring(0.8f, 600f), label = "thick")
    Box(
        modifier.height(52.dp)
            .drawBehind {
                val line = thick.value.dp.toPx()
                val start = Offset(line / 2, center.y)
                val end = Offset(size.width - line / 2, center.y)
                drawLine(Color.White.copy(alpha = 0.26f), start, end, line, StrokeCap.Round)
                if (shown.value > 0f) drawLine(Color.White, start, Offset(start.x + (end.x - start.x) * shown.value, center.y), line, StrokeCap.Round)
            }
            .semantics {
                contentDescription = "Playback position"
                stateDescription = told
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                if (enabled) setProgress { seek(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                var target = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        target = (it.x / size.width).coerceIn(0f, 1f)
                        preview(target)
                    },
                    onDragEnd = { seek(target) },
                    onDragCancel = { preview(null) },
                ) { change, _ ->
                    target = (change.position.x / size.width).coerceIn(0f, 1f)
                    preview(target)
                }
            },
    )
}
