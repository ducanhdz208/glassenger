@file:androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)

package io.github.ducanhdz208.glassenger.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CaptureVideo
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.glassenger.core.Measure
import io.github.ducanhdz208.glassenger.glassenger
import io.github.ducanhdz208.glassenger.ui.media.Choices
import io.github.ducanhdz208.glassenger.ui.media.Film
import io.github.ducanhdz208.glassenger.ui.media.FilmSurface
import io.github.ducanhdz208.glassenger.ui.media.Reel
import io.github.ducanhdz208.glassenger.ui.media.isVideo
import io.github.ducanhdz208.glassenger.ui.parts.Icon
import io.github.ducanhdz208.glassenger.ui.parts.Icons
import io.github.ducanhdz208.glassenger.ui.parts.StaysLit
import io.github.ducanhdz208.glassenger.ui.parts.Text
import io.github.ducanhdz208.glassenger.ui.theme.Type
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Glassenger's own camera over the whole screen, only for phones without a camera app: the button of a chat opens that app (see Composer).
 * A tap takes a photo and holding films, with the lenses of the phone, a timer, a light for the front camera, and what was taken can be changed
 * before it goes out.
 */
@Composable
fun CameraSheet(
    open: Boolean,
    onAdd: (Uri) -> Unit,
    onSendNow: (Uri) -> Unit,
    onClose: () -> Unit,
) {
    AnimatedVisibility(
        open,
        enter = fadeIn(tween(200)) + scaleIn(spring(0.88f, 440f), 0.94f),
        exit = fadeOut(tween(180)) + scaleOut(tween(180), 0.96f),
    ) {
        CameraContent(onAdd = onAdd, onSendNow = onSendNow, onClose = onClose)
    }
}

/** Where the cameras put what they take. It is the only part of the cache that the camera of the phone is given a file in. */
internal fun cameraFolder(context: Context): File = File(context.cacheDir, "camera").apply { mkdirs() }

private enum class ShotMode(val label: String, val extension: Int) {
    STANDARD("Standard", ExtensionMode.NONE),
    AUTO("Auto", ExtensionMode.AUTO),
    HDR("HDR", ExtensionMode.HDR),
    NIGHT("Night", ExtensionMode.NIGHT),
}

private val YELLOW = Color(0xFFFFD60A)
private val RED = Color(0xFFFF3B30)
private val DIM = Color.Black.copy(alpha = 0.45f)
private const val LONGEST_FILM = 10 * 60_000L

@Composable
private fun CameraContent(
    onAdd: (Uri) -> Unit,
    onSendNow: (Uri) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var screenFlash by remember { mutableStateOf(false) } // the front camera has no flash, the screen lights the face
    var lit by remember { mutableStateOf(false) }
    var timer by remember { mutableIntStateOf(0) }
    var counting by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableStateOf<Job?>(null) }
    var availableModes by remember { mutableStateOf(listOf(ShotMode.STANDARD)) }
    var shotMode by remember { mutableStateOf(ShotMode.STANDARD) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var filmed by remember { mutableLongStateOf(0L) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(1f) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var lensStops by remember { mutableStateOf(listOf(1f)) }
    var hasFlash by remember { mutableStateOf(false) }
    var shutterFlash by remember { mutableStateOf(false) }
    // What was taken and waits to be looked at. A list of one, which the editor can put another in the place of.
    val taken = remember { mutableStateListOf<Uri>() }
    var focusAt by remember { mutableStateOf<Offset?>(null) }
    var pinching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val editing = remember { PhotoEditing() }

    val flipAngle = remember { Animatable(0f) }
    var flipTurns by remember { mutableIntStateOf(0) }
    val flipIconSpin by animateFloatAsState(flipTurns * 180f, spring(0.72f, 380f), label = "cam-flip-icon")
    val zoomAnim = remember { Animatable(1f) }
    var flipping by remember { mutableStateOf(false) }
    var busyShot by remember { mutableStateOf(false) }
    val front = lensFacing == CameraSelector.LENS_FACING_FRONT

    fun keep(file: File) {
        taken.clear()
        taken += Uri.fromFile(file)
    }

    fun throwAway() {
        taken.forEach { one -> one.path?.let { File(it).delete() } }
        Choices.forget(taken.toList())
        taken.clear()
    }

    // The camera app of the phone, for a photo or, held, for a video.
    // Kept over Glassenger being ended while that app is in front.
    var systemFile by rememberSaveable { mutableStateOf<String?>(null) }
    fun back(ok: Boolean) {
        val file = systemFile?.let { File(cameraFolder(context), it) }
        systemFile = null
        if (ok && file != null && file.length() > 0L) keep(file) else file?.delete()
    }
    val systemPhoto = rememberLauncherForActivityResult(TakePicture(), ::back)
    val systemVideo = rememberLauncherForActivityResult(CaptureVideo(), ::back)
    fun useSystem(film: Boolean) {
        runCatching {
            val file = File(cameraFolder(context), "syscam-${System.nanoTime()}.${if (film) "mp4" else "jpg"}")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            systemFile = file.name
            if (film) systemVideo.launch(uri) else systemPhoto.launch(uri)
        }.onFailure {
            systemFile = null
            Toast.makeText(context, "No camera app found", Toast.LENGTH_SHORT).show()
        }
    }
    // Once by itself, where Glassenger's own camera does not open.
    LaunchedEffect(failed) { if (failed) useSystem(film = false) }

    val previewView = remember {
        PreviewView(context).apply {
            // The faster way draws behind the window, and stays black below anything that turns or fades.
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val focus = remember { AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).build() }
    val askMicrophone = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        Toast.makeText(context, if (granted) "Hold again to film with sound" else "Videos are filmed without sound", Toast.LENGTH_SHORT).show()
    }
    var askedMicrophone by remember { mutableStateOf(false) }

    @SuppressLint("MissingPermission") // asked for right here
    fun startFilm() {
        if (recording != null) return
        val video = videoCapture ?: return Toast.makeText(context, if (shotMode != ShotMode.STANDARD) "Switch to Standard to film" else "This camera can't film here. Hold Phone to use its own app.", Toast.LENGTH_SHORT).show()
        val sound = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!sound && !askedMicrophone) {
            askedMicrophone = true
            return askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
        }
        val file = File(cameraFolder(context), "cam-${System.nanoTime()}.mp4")
        video.targetRotation = previewView.display?.rotation ?: video.targetRotation
        context.glassenger.voices.pause()
        if (sound) audio.requestAudioFocus(focus)
        if (flashMode == ImageCapture.FLASH_MODE_ON) camera?.cameraControl?.enableTorch(true)
        filmed = 0
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        runCatching {
            var pending = video.output.prepareRecording(context, FileOutputOptions.Builder(file).setDurationLimitMillis(LONGEST_FILM).build())
            if (sound) pending = pending.withAudioEnabled()
            recording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
                filmed = event.recordingStats.recordedDurationNanos / 1_000_000
                if (event is VideoRecordEvent.Finalize) {
                    recording = null
                    camera?.cameraControl?.enableTorch(false)
                    audio.abandonAudioFocusRequest(focus)
                    // Also what was cut off by leaving the app or by the length is kept, if there is something of it.
                    if (file.length() > 0 && filmed >= 500) keep(file) else {
                        file.delete()
                        Toast.makeText(context, if (filmed < 500) "Hold longer to film" else "Could not film", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.onFailure {
            file.delete()
            audio.abandonAudioFocusRequest(focus)
            Toast.makeText(context, "Could not film", Toast.LENGTH_SHORT).show()
        }
    }
    fun stopFilm() {
        recording?.stop()
    }

    val takeShot: () -> Unit = shot@{
        val cap = imageCapture
        if (busyShot || cap == null) return@shot
        busyShot = true
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch {
            val window = activity?.window
            val light = front && screenFlash && window != null
            val before = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            if (light) {
                lit = true
                window.attributes = window.attributes.apply { screenBrightness = 1f }
                delay(450) // the camera needs a moment to see the face in the new light
            }
            fun done() {
                busyShot = false
                if (light) {
                    lit = false
                    window.attributes = window.attributes.apply { screenBrightness = before }
                }
            }
            if (!light) scope.launch {
                shutterFlash = true
                delay(90)
                shutterFlash = false
            }
            val file = File(cameraFolder(context), "cam-${System.nanoTime()}.jpg")
            val metadata = ImageCapture.Metadata().apply { isReversedHorizontal = front }
            cap.targetRotation = previewView.display?.rotation ?: cap.targetRotation
            runCatching {
                cap.takePicture(
                    ImageCapture.OutputFileOptions.Builder(file).setMetadata(metadata).build(),
                    ContextCompat.getMainExecutor(context),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                            done()
                            keep(file)
                        }

                        override fun onError(exception: ImageCaptureException) {
                            done()
                            file.delete()
                            Toast.makeText(context, "Could not take photo", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }.onFailure { done() }
        }
    }

    /** Takes it now, or after the seconds of the timer. A tap while it counts takes that back. */
    fun shoot() {
        countdown?.let {
            it.cancel()
            countdown = null
            counting = 0
            return
        }
        if (recording != null) return stopFilm()
        if (timer == 0) return takeShot()
        countdown = scope.launch {
            for (left in timer downTo 1) {
                counting = left
                delay(1_000)
            }
            counting = 0
            countdown = null
            takeShot()
        }
    }

    val flipCamera: () -> Unit = {
        if (!flipping && taken.isEmpty() && recording == null) {
            flipping = true
            flipTurns++
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            scope.launch {
                flipAngle.animateTo(90f, tween(135))
                lensFacing = if (front) CameraSelector.LENS_FACING_BACK else CameraSelector.LENS_FACING_FRONT
                flipAngle.snapTo(-90f)
                flipAngle.animateTo(0f, spring(0.76f, 400f))
                flipping = false
            }
        }
    }

    val closeAll: () -> Unit = {
        countdown?.cancel()
        stopFilm()
        throwAway()
        onClose()
    }

    BackHandler(true) {
        if (countdown != null || recording != null) shoot() else if (taken.isNotEmpty()) throwAway() else closeAll()
    }
    StaysLit { recording != null || counting > 0 }

    // Bind camera whenever lensFacing or shotMode changes.
    LaunchedEffect(lensFacing, shotMode) {
        val provider = runCatching { awaitCameraProvider(context) }.getOrNull() ?: return@LaunchedEffect run { failed = true }
        val baseSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()

        // Which modes the vendor has for this lens. Asking takes a moment, so the usual one does not wait for it, see below.
        suspend fun look(): ExtensionsManager? {
            val extensions = runCatching { awaitExtensionsManager(context, provider) }.getOrNull()
            availableModes = listOf(ShotMode.STANDARD) + if (extensions == null) emptyList() else listOf(ShotMode.AUTO, ShotMode.HDR, ShotMode.NIGHT).filter { mode ->
                runCatching { extensions.isExtensionAvailable(baseSelector, mode.extension) }.getOrDefault(false)
            }
            return extensions
        }
        val extensions = if (shotMode == ShotMode.STANDARD) null else look()
        val chosenMode = if (extensions != null && shotMode in availableModes) shotMode else ShotMode.STANDARD
        val useSelector = if (chosenMode != ShotMode.STANDARD && extensions != null) {
            runCatching { extensions.getExtensionEnabledCameraSelector(baseSelector, chosenMode.extension) }.getOrDefault(baseSelector)
        } else {
            baseSelector
        }

        val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
        val captureBuilder = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setFlashMode(flashMode)
        if (chosenMode == ShotMode.STANDARD) {
            // Request the highest-quality ISP processing available on the logical camera.
            Camera2Interop.Extender(captureBuilder).apply {
                setCaptureRequestOption(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_HIGH_QUALITY)
                setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)
                setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)
            }
        }
        val capture = captureBuilder.build()
        // The camera of a vendor's mode can't film. A video of 1080p is as much as is ever sent.
        val video = if (chosenMode != ShotMode.STANDARD) null else VideoCapture.Builder(
            Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD))).build(),
        ).setMirrorMode(MirrorMode.MIRROR_MODE_ON_FRONT_ONLY).build()

        runCatching {
            provider.unbindAll()
            var films = video
            val bound = runCatching { if (video == null) null else provider.bindToLifecycle(lifecycle, useSelector, preview, capture, video) }.getOrNull()
                // Not every phone can do all three at once. Photos come first then.
                ?: provider.bindToLifecycle(lifecycle, useSelector, preview, capture).also { films = null }
            camera = bound
            imageCapture = capture
            videoCapture = films
            hasFlash = bound.cameraInfo.hasFlashUnit()
            val zState = bound.cameraInfo.zoomState.value
            val minZ = (zState?.minZoomRatio ?: 1f).coerceAtLeast(0.4f)
            val maxZ = (zState?.maxZoomRatio ?: 1f).coerceAtLeast(minZ)
            minZoom = minZ
            maxZoom = maxZ
            lensStops = if (lensFacing == CameraSelector.LENS_FACING_BACK) discoverLensStops(context, bound.cameraInfo, minZ, maxZ) else listOf(1f)
            zoomRatio = 1f.coerceIn(minZ, maxZ)
            zoomAnim.snapTo(zoomRatio)
            bound.cameraControl.setZoomRatio(zoomRatio)
        }.onFailure {
            context.glassenger.note("The camera could not be opened: ${it.javaClass.simpleName}")
            failed = true
        }
        if (shotMode == ShotMode.STANDARD) look()
    }

    LaunchedEffect(flashMode, imageCapture) {
        imageCapture?.flashMode = flashMode
    }

    LaunchedEffect(focusAt) {
        if (focusAt != null) {
            delay(1_100)
            focusAt = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            recording?.stop()
            runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }

    val selectLens: (Float) -> Unit = { target ->
        val clamped = target.coerceIn(minZoom, maxZoom)
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            zoomAnim.snapTo(zoomRatio)
            zoomAnim.animateTo(clamped, spring(0.84f, 460f)) {
                zoomRatio = value
                camera?.cameraControl?.setZoomRatio(value)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures {} }) {
        AnimatedContent(
            taken.firstOrNull(),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
            label = "cam-review",
        ) { shot ->
            if (shot != null) {
                Review(
                    shot, onRetake = ::throwAway, onEdit = { editing.open(shot) },
                    onAdd = { onAdd(shot); onClose() }, onSend = { onSendNow(shot); onClose() }, covered = editing.photo != null,
                )
            } else {
                Box(Modifier.fillMaxSize()) {
                    // Live viewfinder with 3D perspective flip, pinch zoom, double-tap flip & tap-to-focus.
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer {
                                rotationY = flipAngle.value
                                cameraDistance = 14f * density.density
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = { flipCamera() },
                                    onTap = { pt ->
                                        focusAt = pt
                                        val factory = previewView.meteringPointFactory
                                        val action = FocusMeteringAction.Builder(factory.createPoint(pt.x, pt.y)).build()
                                        camera?.cameraControl?.startFocusAndMetering(action)
                                    },
                                )
                            }
                            .pointerInput(minZoom, maxZoom) {
                                detectTransformGestures { _, _, zoom, _ ->
                                    if (zoom != 1f && maxZoom > minZoom) {
                                        pinching = true
                                        val next = (zoomRatio * zoom).coerceIn(minZoom, maxZoom)
                                        zoomRatio = next
                                        camera?.cameraControl?.setZoomRatio(next)
                                    }
                                }
                            },
                    ) {
                        AndroidView({ previewView }, Modifier.fillMaxSize())
                        focusAt?.let { pt ->
                            val sz = with(density) { 64.dp.roundToPx() }
                            Box(
                                Modifier.offset { IntOffset((pt.x - sz / 2).roundToInt(), (pt.y - sz / 2).roundToInt()) }
                                    .size(64.dp)
                                    .border(1.5.dp, YELLOW, CircleShape),
                            )
                        }
                    }

                    // Brief shutter flash, or the light for a face.
                    if (shutterFlash) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.72f)))
                    AnimatedVisibility(lit, enter = fadeIn(tween(120)), exit = fadeOut(tween(200))) { Box(Modifier.fillMaxSize().background(Color(0xFFFFF4E8))) }

                    AnimatedContent(counting, Modifier.align(Alignment.Center), transitionSpec = { fadeIn(tween(120)) + scaleIn(spring(0.6f, 500f), 1.6f) togetherWith fadeOut(tween(200)) }, label = "countdown") { left ->
                        if (left > 0) Text("$left", style = Type.title.copy(fontSize = 120.sp, lineHeight = 140.sp), color = Color.White, maxLines = 1)
                    }

                    if (failed) Column(Modifier.align(Alignment.Center).padding(horizontal = 40.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                        Text("Glassenger's camera could not be opened", style = Type.subhead, color = Color.White)
                        Pill("Use the phone's camera") { useSystem(film = false) }
                    }

                    // Top bar: close, and what changes how the next one is taken.
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp),
                        Arrangement.spacedBy(8.dp),
                        Alignment.CenterVertically,
                    ) {
                        GlassCircleButton(Icons.Cross, "Close camera", onClick = closeAll)
                        Box(Modifier.weight(1f), Alignment.CenterEnd) {
                            AnimatedContent(recording != null, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) }, label = "bar") { filming ->
                                if (filming) Box(Modifier.fillMaxWidth(), Alignment.Center) {
                                    Text(Measure.clock(filmed), Modifier.clip(Capsule()).background(RED).padding(horizontal = 14.dp, vertical = 6.dp), Type.subheadStrong.copy(fontFeatureSettings = "tnum"), Color.White, maxLines = 1)
                                } else Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                                    if (availableModes.size > 1 && !front) Chip(shotMode.label, shotMode != ShotMode.STANDARD, "Mode ${shotMode.label}") {
                                        val idx = availableModes.indexOf(shotMode).coerceAtLeast(0)
                                        shotMode = availableModes[(idx + 1) % availableModes.size]
                                    }
                                    if (front) GlassCircleButton(if (screenFlash) Icons.Flash else Icons.FlashOff, if (screenFlash) "Light for the face on" else "Light for the face off", tint = if (screenFlash) YELLOW else Color.White) { screenFlash = !screenFlash }
                                    else if (hasFlash) {
                                        val (icon, label, tint) = when (flashMode) {
                                            ImageCapture.FLASH_MODE_ON -> Triple(Icons.Flash, "Flash on", YELLOW)
                                            ImageCapture.FLASH_MODE_OFF -> Triple(Icons.FlashOff, "Flash off", Color.White)
                                            else -> Triple(Icons.Flash, "Flash auto", Color.White)
                                        }
                                        GlassCircleButton(icon, label, tint = tint) {
                                            flashMode = when (flashMode) {
                                                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                                ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
                                                else -> ImageCapture.FLASH_MODE_AUTO
                                            }
                                        }
                                    }
                                    Chip(if (timer == 0) "Timer off" else "$timer s", timer != 0, if (timer == 0) "Timer off" else "Timer $timer seconds") { timer = if (timer == 0) 3 else if (timer == 3) 10 else 0 }
                                    Box(
                                        Modifier.heightIn(min = 48.dp).clip(Capsule()).combinedClickable(
                                            role = Role.Button, onClickLabel = "Take a photo with the phone's camera app", onLongClickLabel = "Film with the phone's camera app",
                                            onLongClick = { useSystem(film = true) }, onClick = { useSystem(film = false) },
                                        ),
                                        Alignment.Center,
                                    ) { Text("Phone", Modifier.clip(Capsule()).background(DIM).padding(horizontal = 12.dp, vertical = 8.dp), Type.caption, Color.White, maxLines = 1) }
                                }
                            }
                        }
                    }

                    // Bottom controls: Lens pills (0.6x / 1x / 2x / 3.7x) + Shutter + Flip
                    Column(
                        Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 18.dp),
                        Arrangement.spacedBy(14.dp),
                        Alignment.CenterHorizontally,
                    ) {
                        if (!front && lensStops.size > 1) {
                            Row(
                                Modifier.clip(Capsule())
                                    .background(Color.Black.copy(alpha = 0.46f))
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                Arrangement.spacedBy(2.dp),
                                Alignment.CenterVertically,
                            ) {
                                val nearest = lensStops.minByOrNull { abs(it - zoomRatio) } ?: 1f
                                for (stop in lensStops) {
                                    val selected = abs(stop - nearest) < 0.01f
                                    val shown = if (selected && pinching) formatZoom(zoomRatio) else formatZoom(stop)
                                    Box(
                                        Modifier.size(width = 48.dp, height = 40.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                                            .clickable(role = Role.Button) {
                                                pinching = false
                                                selectLens(stop)
                                            },
                                        Alignment.Center,
                                    ) { Text(shown, style = Type.caption, color = if (selected) YELLOW else Color.White.copy(alpha = 0.85f)) }
                                }
                            }
                        }

                        Row(
                            Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 36.dp),
                            Arrangement.SpaceBetween,
                            Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(50.dp))
                            ShutterButton(
                                filming = recording != null, enabled = !busyShot && !failed,
                                onTap = ::shoot,
                                onHold = {
                                    countdown?.cancel()
                                    countdown = null
                                    counting = 0
                                    startFilm()
                                },
                                onRelease = ::stopFilm,
                            )
                            AnimatedContent(recording == null, Modifier.size(50.dp), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "flip") { can ->
                                if (can) Box(
                                    Modifier.size(50.dp)
                                        .clip(CircleShape)
                                        .background(DIM)
                                        .clickable(role = Role.Button, onClick = flipCamera)
                                        .semantics { contentDescription = "Flip camera" },
                                    Alignment.Center,
                                ) {
                                    Icon(Icons.Flip, null, Modifier.graphicsLayer { rotationZ = flipIconSpin }, size = 22.dp, color = Color.White)
                                }
                            }
                        }
                        Text(if (recording != null) " " else "Tap for a photo, hold to film", style = Type.caption, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
                    }
                }
            }
        }
        PhotoEditorOver(editing, taken)
    }
}

/** What was taken, to be kept, changed or taken again. */
@Composable
private fun Review(shot: Uri, onRetake: () -> Unit, onEdit: () -> Unit, onAdd: () -> Unit, onSend: () -> Unit, covered: Boolean) {
    val context = LocalContext.current
    val video = remember(shot) { isVideo(context, shot) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (video) {
            val film = remember(shot) { Film(context.glassenger) }
            val cut = Choices.cuts[shot]
            DisposableEffect(film) {
                film.open(shot.toString(), play = true)
                onDispose { film.close() }
            }
            LaunchedEffect(film, covered) { if (covered) film.pause() else film.play() }
            LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { film.pause() }
            // Over and over, what is kept of it.
            val range by rememberUpdatedState(cut)
            LaunchedEffect(film) {
                while (true) {
                    delay(80)
                    film.readPosition()
                    val now = range
                    if (film.phase == Reel.Ended || now != null && film.phase == Reel.Playing && film.position >= now.to) {
                        film.seek(now?.from?.toInt() ?: 0)
                        film.play()
                    }
                }
            }
            LaunchedEffect(film, film.ready, cut?.mute) { if (film.ready && film.muted != (cut?.mute == true)) film.mute() }
            Box(Modifier.fillMaxSize().clickable(null, null, onClickLabel = "Play or pause") { film.toggle() }, Alignment.Center) {
                FilmSurface(film, if (film.ratio > 0f) Modifier.aspectRatio(film.ratio) else Modifier.fillMaxSize())
            }
        } else {
            AsyncImage(shot, "Captured photo", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 18.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
        ) {
            if (context.glassenger.messenger.mayOnce) OnceChip(shot, onDark = true)
            Row(Modifier.widthIn(max = 480.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                Pill("Retake", onClick = onRetake)
                Pill("Edit", onClick = onEdit)
                Pill("Add", onClick = onAdd)
                Pill("Send", lit = true, onClick = onSend)
            }
        }
    }
}

@Composable
private fun Pill(label: String, lit: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.clip(Capsule()).background(if (lit) Color.White else Color(0x99202024)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 50.dp).padding(horizontal = 22.dp),
    Alignment.Center,
) { Text(label, style = Type.subheadStrong, color = if (lit) Color.Black else Color.White, maxLines = 1) }

@Composable
private fun Chip(label: String, on: Boolean, says: String, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clip(Capsule()).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = says }, Alignment.Center,
) { Text(label, Modifier.clip(Capsule()).background(if (on) YELLOW else DIM).padding(horizontal = 12.dp, vertical = 8.dp), Type.caption, if (on) Color.Black else Color.White, maxLines = 1) }

@Composable
private fun GlassCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(48.dp)
            .clip(CircleShape)
            .background(DIM)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Icon(icon, null, size = 19.dp, color = tint)
    }
}

private const val HOLD = 250L

/** A tap takes a photo. Held, it films until it is let go. */
@Composable
private fun ShutterButton(filming: Boolean, enabled: Boolean, onTap: () -> Unit, onHold: () -> Unit, onRelease: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val release by rememberUpdatedState(onRelease)
    val scale by animateFloatAsState(if (filming) 1.18f else if (pressed) 0.9f else 1f, spring(0.6f, 700f), label = "shutter")
    val inner by animateDpAsState(if (filming) 34.dp else 66.dp, spring(0.7f, 500f), label = "inner")
    val corner by animateDpAsState(if (filming) 9.dp else 33.dp, spring(0.9f, 500f), label = "corner")
    Box(
        Modifier.size(78.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .border(4.dp, if (filming) RED else Color.White, CircleShape)
            .semantics {
                contentDescription = if (filming) "Stop filming" else "Take photo"
                role = Role.Button
                if (enabled) {
                    onClick { tap(); true }
                    onLongClick("Film") { hold(); true }
                }
            }
            .pointerInput(enabled) {
                if (!enabled && !filming) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    pressed = true
                    try {
                        val lifted = withTimeoutOrNull(HOLD) {
                            var result: Boolean? = null
                            while (result == null) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                if (change == null) result = false else if (!change.pressed) result = true
                            }
                            result
                        }
                        if (lifted == true) tap()
                        if (lifted != null) return@awaitEachGesture
                        hold()
                        try {
                            do {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                change?.consume()
                            } while (change != null && change.pressed)
                        } finally {
                            release()
                        }
                    } finally {
                        pressed = false
                    }
                }
            },
        Alignment.Center,
    ) {
        Box(Modifier.size(inner).clip(RoundedCornerShape(corner)).background(if (filming) RED else Color.White))
    }
}

private fun formatZoom(ratio: Float): String {
    val rounded = (ratio * 10f).roundToInt() / 10f
    return if (abs(rounded - rounded.roundToInt()) < 0.05f) "${rounded.roundToInt()}×"
    else String.format(Locale.US, "%.1f×", rounded)
}

/**
 * Inspects physical cameras behind the logical back camera to discover optical zoom stops
 * (ultrawide ~0.5x/0.6x, main 1x, 2x crop, telephoto e.g. 3.7x) within [minZoom..maxZoom].
 */
private fun discoverLensStops(context: Context, info: CameraInfo, minZoom: Float, maxZoom: Float): List<Float> {
    val manager = context.getSystemService(CameraManager::class.java)
    val equivs = mutableListOf<Float>()
    runCatching {
        val logical = Camera2CameraInfo.from(info)
        val ids = logical.cameraId
        val chars = manager.getCameraCharacteristics(ids)
        val physIds = chars.physicalCameraIds
        for (pid in physIds) {
            val pc = manager.getCameraCharacteristics(pid)
            val focals = pc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS) ?: continue
            val sensor = pc.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: continue
            val focal = focals.firstOrNull() ?: continue
            val diag = hypot(sensor.width.toDouble(), sensor.height.toDouble()).toFloat()
            if (diag > 0f && focal > 0f) {
                // 35mm full-frame diagonal is 43.27mm.
                equivs += focal * (43.27f / diag)
            }
        }
    }

    val result = mutableListOf<Float>()
    if (equivs.size >= 2) {
        equivs.sort()
        // Main 1x lens is typically the wide lens closest to 24mm equivalent.
        val mainEq = equivs.minByOrNull { abs(it - 24f) } ?: equivs.first()
        for (eq in equivs) {
            val ratio = ((eq / mainEq) * 10f).roundToInt() / 10f
            if (ratio in minZoom..maxZoom && result.none { abs(it - ratio) < 0.2f }) {
                result += ratio
            }
        }
    }
    if (minZoom < 0.85f && result.none { it < 0.85f }) {
        result += (minZoom * 10f).roundToInt() / 10f
    }
    if (result.none { abs(it - 1f) < 0.15f }) result += 1f
    if (maxZoom >= 2f && result.none { it in 1.7f..2.3f }) result += 2f
    if (maxZoom >= 3f && result.none { it > 2.5f }) result += minOf(3f, maxZoom)
    return result.filter { it in minZoom..maxZoom }.distinctBy { (it * 10f).roundToInt() }.sorted()
}

private suspend fun awaitCameraProvider(context: Context): ProcessCameraProvider =
    suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching { future.get() }.onSuccess { if (cont.isActive) cont.resume(it) }
                .onFailure { if (cont.isActive) cont.resumeWith(Result.failure(it)) }
        }, ContextCompat.getMainExecutor(context))
    }

private suspend fun awaitExtensionsManager(context: Context, provider: ProcessCameraProvider): ExtensionsManager =
    suspendCancellableCoroutine { cont ->
        val future = ExtensionsManager.getInstanceAsync(context, provider)
        future.addListener({
            runCatching { future.get() }.onSuccess { if (cont.isActive) cont.resume(it) }
                .onFailure { if (cont.isActive) cont.resumeWith(Result.failure(it)) }
        }, ContextCompat.getMainExecutor(context))
    }
