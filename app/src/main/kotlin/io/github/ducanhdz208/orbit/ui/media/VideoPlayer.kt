package io.github.ducanhdz208.orbit.ui.media

import android.app.Activity
import android.media.MediaPlayer
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ducanhdz208.orbit.core.Measure
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt
import io.github.ducanhdz208.orbit.ui.glass.LiquidButton
import io.github.ducanhdz208.orbit.ui.parts.rememberCardBackdrop

internal data class VideoSource(val path: String, val mime: String, val name: String) {
    companion object {
        val Saver = listSaver<VideoSource?, String>(
            save = { source -> source?.let { listOf(it.path, it.mime, it.name) }.orEmpty() },
            restore = { VideoSource(it[0], it[1], it[2]) },
        )
    }
}

@Composable
internal fun VideoPlayerOverlay(video: VideoSource?, onClose: () -> Unit) {
    val last = remember { mutableStateOf<VideoSource?>(null) }.apply { if (video != null) value = video }.value
    AnimatedVisibility(video != null, enter = fadeIn(tween(170)), exit = fadeOut(tween(150))) {
        last?.let { source -> key(source) { VideoScreen(source, video != null, onClose) } }
    }
}

@Composable
private fun VideoScreen(source: VideoSource, active: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val accessibility = LocalAccessibilityManager.current
    val scope = rememberCoroutineScope()
    val position = rememberSaveable { mutableIntStateOf(0) }
    val playWhenReady = rememberSaveable { mutableStateOf(true) }
    val player = remember { VideoPlayback(position, playWhenReady) }
    var showControls by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    val playing = player.phase == PlaybackPhase.Playing
    val scrubbing = scrub != null
    val duration = player.duration
    val shownPosition = scrub?.let { (it * duration).roundToInt() } ?: position.intValue

    BackHandler(active, onClose)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    LaunchedEffect(active, playing) {
        if (!active) {
            player.pause()
        } else if (playing) {
            while (true) {
                player.readPosition()
                delay(180)
            }
        } else {
            showControls = true
        }
    }
    LaunchedEffect(active, playing, showControls, interaction, scrubbing) {
        if (active && playing && showControls && !scrubbing) {
            delay(accessibility?.calculateRecommendedTimeoutMillis(
                3_400L, containsIcons = true, containsText = true, containsControls = true,
            ) ?: 3_400L)
            showControls = false
        }
    }
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val lightStatus = bars?.isAppearanceLightStatusBars
        val lightNav = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            if (lightStatus != null) bars.isAppearanceLightStatusBars = lightStatus
            if (lightNav != null) bars.isAppearanceLightNavigationBars = lightNav
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                val video = VideoView(ctx).apply {
                    setOnPreparedListener { player.ready(this, it) }
                    setOnCompletionListener { player.finish() }
                    setOnErrorListener { _, _, _ -> player.fail(); true }
                    setVideoURI(Uri.fromFile(File(source.path)))
                }
                // VideoView measures to the video's aspect ratio. Center its surface inside the available space.
                FrameLayout(ctx).apply {
                    addView(video, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))
                }
            },
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            onRelease = { container ->
                val video = container.getChildAt(0) as VideoView
                player.detach()
                video.stopPlayback()
            },
        )
        Box(
            Modifier.matchParentSize().clickable(
                interactionSource = null,
                indication = null,
                enabled = active,
                onClickLabel = if (showControls) "Hide playback controls" else "Show playback controls",
            ) { showControls = !showControls },
        )
        when (player.phase) {
            PlaybackPhase.Opening -> Text("Opening video…", Modifier.align(Alignment.Center), Type.subhead, Color.White)
            PlaybackPhase.Failed -> Text("Can't play this video", Modifier.align(Alignment.Center), Type.subhead, Color.White)
            else -> Unit
        }

        AnimatedVisibility(
            showControls, Modifier.align(Alignment.TopCenter),
            enter = fadeIn(tween(150)), exit = fadeOut(tween(180)),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.88f), Color.Transparent)))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) {
                VideoButton(Icons.Cross, "Close video", active, Color(0xB3262626), onClick = onClose)
                Row(Modifier.clip(CircleShape).background(Color(0xB3262626))) {
                    VideoButton(Icons.Save, "Save video", active) {
                        interaction++
                        scope.launch { saveMediaToDevice(context, source.path, source.mime, source.name) }
                    }
                    VideoButton(Icons.Share, "Share video", active) {
                        interaction++
                        scope.launch { shareMedia(context, source.path, source.mime, source.name) }
                    }
                }
            }
        }

        AnimatedVisibility(
            showControls && player.phase != PlaybackPhase.Opening && player.phase != PlaybackPhase.Failed,
            Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(150)), exit = fadeOut(tween(180)),
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.94f))))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                    if (duration > 0) VideoTimeline(
                        fraction = (shownPosition.toFloat() / duration).coerceIn(0f, 1f),
                        elapsed = Measure.clock(shownPosition.toLong()),
                        total = Measure.clock(duration.toLong()),
                        animate = playing && !scrubbing,
                        scrubbing = scrubbing,
                        enabled = active,
                        onPreview = { scrub = it },
                        onSeek = {
                            player.seek((it * duration).roundToInt())
                            scrub = null
                            interaction++
                        },
                    )
                    val time = Type.footnoteStrong.copy(fontFeatureSettings = "tnum")
                    Box(Modifier.fillMaxWidth(), Alignment.Center) {
                        Text(Measure.clock(shownPosition.toLong()), Modifier.align(Alignment.CenterStart).padding(start = 7.dp),
                            time, Color.White)
                        if (duration > 0) {
                            Text(Measure.clock(duration.toLong()), Modifier.align(Alignment.CenterEnd).padding(end = 7.dp),
                                time, Color.White.copy(alpha = 0.70f))
                        }
                        val ended = player.phase == PlaybackPhase.Ended
                        VideoButton(
                            if (playing) Icons.Pause else if (ended) Icons.Replay else Icons.Play,
                            if (playing) "Pause" else if (ended) "Replay" else "Play",
                            active, Color.White, Color.Black, 24.dp,
                        ) {
                            player.toggle()
                            interaction++
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    background: Color = Color.Transparent,
    ink: Color = Color.White,
    iconSize: Dp = 20.dp,
    onClick: () -> Unit,
) {
    if (background != Color.Transparent) {
        // A film is drawn by the phone itself, and glass can't look at it. The edge, the light and the press are there all the same.
        LiquidButton(onClick, rememberCardBackdrop(Color(0xFF3A3A3C)), Modifier.semantics { contentDescription = label }, enabled, 48.dp, (48.dp - iconSize) / 2, floats = false, surfaceColor = background) { Icon(icon, null, size = iconSize, color = ink) }
        return
    }
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Icon(icon, null, size = iconSize, color = ink)
    }
}

@Composable
private fun VideoTimeline(
    fraction: Float,
    elapsed: String,
    total: String,
    animate: Boolean,
    scrubbing: Boolean,
    enabled: Boolean,
    onPreview: (Float?) -> Unit,
    onSeek: (Float) -> Unit,
) {
    val seek by rememberUpdatedState(onSeek)
    val preview by rememberUpdatedState(onPreview)
    val displayed = animateFloatAsState(fraction, if (animate) tween(180, easing = LinearEasing) else snap(), label = "timeline")
    Box(
        Modifier.fillMaxWidth().height(44.dp)
            .drawBehind {
                val inset = 7.dp.toPx()
                val start = Offset(inset, center.y)
                val end = Offset(size.width - inset, center.y)
                val thumb = Offset(start.x + (end.x - start.x) * displayed.value, center.y)
                val thickness = if (scrubbing) 4.dp.toPx() else 3.dp.toPx()
                drawLine(Color.White.copy(alpha = 0.30f), start, end, thickness, StrokeCap.Round)
                if (thumb.x > start.x) drawLine(Color.White, start, thumb, thickness, StrokeCap.Round)
                drawCircle(Color.White, if (scrubbing) 7.dp.toPx() else 5.dp.toPx(), thumb)
            }
            .semantics {
                contentDescription = "Playback position"
                stateDescription = "$elapsed of $total"
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                if (enabled) setProgress { seek(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val inset = 7.dp.toPx()
                detectTapGestures { seek(trackFraction(it.x, size.width, inset)) }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val inset = 7.dp.toPx()
                var target = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        target = trackFraction(it.x, size.width, inset)
                        preview(target)
                    },
                    onDragEnd = { seek(target) },
                    onDragCancel = { preview(null) },
                ) { change, _ ->
                    target = trackFraction(change.position.x, size.width, inset)
                    preview(target)
                }
            },
    )
}

private fun trackFraction(x: Float, width: Int, inset: Float): Float =
    ((x - inset) / (width - 2f * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)

private enum class PlaybackPhase { Opening, Playing, Paused, Ended, Failed }

@Stable
private class VideoPlayback(private val position: MutableIntState, private val playWhenReady: MutableState<Boolean>) {
    private var view: VideoView? = null
    private var media: MediaPlayer? = null
    private var seeking = false
    var phase by mutableStateOf(PlaybackPhase.Opening)
        private set
    var duration by mutableIntStateOf(0)
        private set

    fun ready(view: VideoView, media: MediaPlayer) {
        this.view = view
        this.media = media
        duration = media.duration.coerceAtLeast(0)
        media.setOnSeekCompleteListener {
            if (it === this.media) {
                seeking = false
                readPosition()
            }
        }
        phase = PlaybackPhase.Paused
        if (position.intValue > 0) seek(position.intValue)
        if (duration > 0 && position.intValue == duration) phase = PlaybackPhase.Ended
        if (playWhenReady.value) toggle()
    }

    fun toggle() {
        val video = view ?: return
        when (phase) {
            PlaybackPhase.Playing -> pause()
            PlaybackPhase.Paused, PlaybackPhase.Ended -> {
                if (duration > 0 && position.intValue >= duration) seek(0)
                video.start()
                phase = PlaybackPhase.Playing
                playWhenReady.value = true
            }
            else -> Unit
        }
    }

    fun pause() {
        playWhenReady.value = false
        if (phase != PlaybackPhase.Playing) return
        view?.pause()
        readPosition()
        phase = PlaybackPhase.Paused
    }

    fun seek(millis: Int) {
        val player = media ?: return
        if (duration == 0) return
        val target = millis.coerceIn(0, duration)
        seeking = true
        position.intValue = target
        if (phase == PlaybackPhase.Ended && target < duration) phase = PlaybackPhase.Paused
        player.seekTo(target.toLong(), MediaPlayer.SEEK_CLOSEST)
    }

    fun readPosition() {
        if (seeking || (phase != PlaybackPhase.Playing && phase != PlaybackPhase.Paused)) return
        view?.let { position.intValue = it.currentPosition.coerceAtLeast(0) }
    }

    fun finish() {
        position.intValue = duration
        seeking = false
        playWhenReady.value = false
        phase = PlaybackPhase.Ended
    }

    fun fail() {
        seeking = false
        phase = PlaybackPhase.Failed
    }

    fun detach() {
        media?.setOnSeekCompleteListener(null)
        media = null
        view = null
    }
}
