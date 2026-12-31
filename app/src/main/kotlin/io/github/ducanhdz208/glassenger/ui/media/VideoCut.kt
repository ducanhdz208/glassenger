package io.github.ducanhdz208.glassenger.ui.media

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.ducanhdz208.glassenger.core.Cut
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.OnceChip
import io.github.ducanhdz208.glassenger.ui.parts.Clock
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private const val FRAMES = 8

/** How long a video is, and small stills from all along it. */
private class Strip(val millis: Long, val stills: List<Bitmap>)

/**
 * A video that is about to be sent, over the whole screen: where it begins and ends, and whether it keeps its sound. Nothing is written here, that
 * happens when it goes out, see [squeeze].
 */
@Composable
internal fun VideoCut(video: Uri, onClose: () -> Unit) {
    val context = LocalContext.current
    val strip by produceState<Strip?>(null, video) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                MediaMetadataRetriever().use { film ->
                    film.setDataSource(context, video)
                    val millis = film.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                    Strip(millis, (0 until FRAMES).mapNotNull { film.getScaledFrameAtTime((millis * 1000 * it) / FRAMES, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160) })
                }
            }.getOrNull()?.takeIf { it.millis > 0 } ?: Strip(0, emptyList())
        }
        if (value?.millis == 0L) {
            Toast.makeText(context, "This video can't be edited", Toast.LENGTH_SHORT).show()
            onClose()
        }
    }
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, spring(0.9f, 420f)) }
    Clock(night = true)
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value.coerceIn(0f, 1f) }.background(Color.Black).pointerInput(Unit) { detectTapGestures {} }) {
        val ready = strip
        if (ready != null && ready.millis > 0) Desk(video, ready, onClose)
    }
}

@Composable
private fun Desk(video: Uri, strip: Strip, onClose: () -> Unit) {
    val context = LocalContext.current
    val film = remember(video) { Film(context.glassenger) }
    var cut by remember { mutableStateOf(Choices.cuts[video] ?: Cut(0, strip.millis)) }
    var dragging by remember { mutableStateOf(false) }
    DisposableEffect(film) {
        context.glassenger.voices.pause()
        film.open(video.toString(), play = true)
        onDispose { film.close() }
    }
    // Over and over, what is kept of it.
    val range by rememberUpdatedState(cut)
    LaunchedEffect(film) {
        while (true) {
            delay(60)
            if (dragging) continue
            film.readPosition()
            if (film.phase == Reel.Ended || film.phase == Reel.Playing && film.position >= range.to) {
                film.seek(range.from.toInt())
                film.play()
            }
        }
    }
    LaunchedEffect(film.ready, cut.mute) { if (film.ready && film.muted != cut.mute) film.mute() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { film.pause() }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Close without changes" }, Alignment.Center) {
                Icon(Icons.Cross, null, size = 18.dp, color = Color.White)
            }
            Box(
                Modifier.heightIn(min = 48.dp).widthIn(min = 84.dp).clip(CircleShape).background(Color.White).clickable(role = Role.Button) {
                    if (cut.whole(strip.millis)) Choices.cuts.remove(video) else Choices.cuts[video] = cut
                    onClose()
                }.padding(horizontal = 20.dp),
                Alignment.Center,
            ) { Text("Done", style = Type.headline, color = Color.Black, maxLines = 1) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clickable(null, null, onClickLabel = "Play or pause") { film.toggle() }, Alignment.Center) {
            FilmSurface(film, if (film.ratio > 0f) Modifier.aspectRatio(film.ratio) else Modifier.fillMaxSize())
        }
        Text(
            "${Measure.clock(cut.from)} – ${Measure.clock(cut.to)} · ${Measure.clock(cut.length)}", Modifier.padding(vertical = 8.dp),
            Type.footnoteStrong.copy(fontFeatureSettings = "tnum"), Color.White, maxLines = 1,
        )
        TrimBar(strip, cut, Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp), onHeld = { dragging = it; if (it) film.pause() else { film.seek(cut.from.toInt()); film.play() } }) { next, at ->
            cut = next
            film.seek(at.toInt())
        }
        Row(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            val fill by animateColorAsState(if (cut.mute) Color.White else Color.White.copy(alpha = 0.18f), spring(1f, 700f), label = "mute")
            val ink = if (cut.mute) Color.Black else Color.White
            Row(
                Modifier.heightIn(min = 48.dp).clip(CircleShape).background(fill).toggleable(cut.mute, role = Role.Switch) { cut = cut.copy(mute = it) }.padding(horizontal = 16.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Icon(if (cut.mute) Icons.Silent else Icons.Speaker, null, size = 17.dp, color = ink)
                Text(if (cut.mute) "Sound off" else "Sound on", style = Type.subheadStrong, color = ink, maxLines = 1)
            }
            if (context.glassenger.messenger.mayOnce) OnceChip(video, onDark = true)
        }
    }
}

private val GRIP = 18.dp

/** Stills of the whole video between two handles. [onDrag] gets the new cut and the moment under the finger. */
@Composable
private fun TrimBar(strip: Strip, cut: Cut, modifier: Modifier, onHeld: (Boolean) -> Unit, onDrag: (Cut, Long) -> Unit) {
    val density = LocalDensity.current
    val now by rememberUpdatedState(cut)
    val held by rememberUpdatedState(onHeld)
    val drag by rememberUpdatedState(onDrag)
    BoxWithConstraints(modifier.height(56.dp)) {
        val grip = with(density) { GRIP.toPx() }
        val room = (constraints.maxWidth - 2 * grip).coerceAtLeast(1f)
        fun x(at: Long) = grip + room * at / strip.millis
        fun moment(x: Float) = ((x - grip) / room * strip.millis).toLong().coerceIn(0, strip.millis)
        Row(Modifier.fillMaxSize().padding(horizontal = GRIP).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.1f))) {
            for (still in strip.stills) Image(remember(still) { still.asImageBitmap() }, null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
        }
        // What is left out lies in the dark, and a frame holds what is kept.
        val left = with(density) { x(cut.from).toDp() }
        val right = with(density) { x(cut.to).toDp() }
        Box(Modifier.offset(x = GRIP).width((left - GRIP).coerceAtLeast(0.dp)).fillMaxHeight().background(Color.Black.copy(alpha = 0.62f)))
        Box(Modifier.offset(x = right).width((maxWidth - GRIP - right).coerceAtLeast(0.dp)).fillMaxHeight().background(Color.Black.copy(alpha = 0.62f)))
        Box(Modifier.offset(x = left).width((right - left).coerceAtLeast(0.dp)).fillMaxHeight().border(3.dp, Color.White))
        for (isLeft in listOf(true, false)) Box(
            Modifier.offset { IntOffset((x(if (isLeft) cut.from else cut.to) - if (isLeft) grip else 0f).roundToInt(), 0) }.width(GRIP).fillMaxHeight()
                .clip(if (isLeft) RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp) else RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)).background(Color.White)
                .semantics {
                    val at = if (isLeft) cut.from else cut.to
                    contentDescription = if (isLeft) "Beginning" else "End"
                    stateDescription = Measure.clock(at)
                    progressBarRangeInfo = ProgressBarRangeInfo(at / strip.millis.toFloat(), 0f..1f)
                    setProgress { share ->
                        val next = now.dragged(isLeft, (share * strip.millis).toLong(), strip.millis)
                        drag(next, if (isLeft) next.from else next.to)
                        true
                    }
                },
            Alignment.Center,
        ) { Box(Modifier.size(3.dp, 18.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))) }
        // The finger need not hit the handle: the nearer one comes along.
        Box(
            Modifier.fillMaxSize().pointerInput(strip) {
                var left = true
                var at = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        left = abs(it.x - x(now.from)) <= abs(it.x - x(now.to))
                        at = x(if (left) now.from else now.to)
                        held(true)
                    },
                    onDragEnd = { held(false) },
                    onDragCancel = { held(false) },
                ) { change, by ->
                    change.consume()
                    at += by
                    val next = now.dragged(left, moment(at), strip.millis)
                    drag(next, if (left) next.from else next.to)
                }
            },
        )
    }
}
