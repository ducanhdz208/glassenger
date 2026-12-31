@file:androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)

package io.github.ducanhdz208.orbit.ui

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.kyant.shapes.Capsule
import io.github.ducanhdz208.orbit.ui.parts.Icon
import io.github.ducanhdz208.orbit.ui.parts.Icons
import io.github.ducanhdz208.orbit.ui.parts.Text
import io.github.ducanhdz208.orbit.ui.theme.Type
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
 * Full-screen in-app camera supporting multi-lens optical zoom (0.5x/0.6x/1x/2x/tele),
 * vendor CameraX Extensions (Auto / HDR / Night) + high-quality Camera2 ISP hints,
 * 3D flip transition with double-tap, tap-to-focus, flash, system-camera shortcut,
 * and instant Retake / Add / Send review.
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

@Composable
private fun CameraContent(
    onAdd: (Uri) -> Unit,
    onSendNow: (Uri) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var availableModes by remember { mutableStateOf(listOf(ShotMode.STANDARD)) }
    var shotMode by remember { mutableStateOf(ShotMode.STANDARD) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(1f) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var lensStops by remember { mutableStateOf(listOf(1f)) }
    var hasFlash by remember { mutableStateOf(false) }
    var shutterFlash by remember { mutableStateOf(false) }
    var captured by remember { mutableStateOf<File?>(null) }
    var focusAt by remember { mutableStateOf<Offset?>(null) }
    var pinching by remember { mutableStateOf(false) }

    val flipAngle = remember { Animatable(0f) }
    var flipTurns by remember { mutableIntStateOf(0) }
    val flipIconSpin by animateFloatAsState(flipTurns * 180f, spring(0.72f, 380f), label = "cam-flip-icon")
    val zoomAnim = remember { Animatable(1f) }
    var flipping by remember { mutableStateOf(false) }
    var busyShot by remember { mutableStateOf(false) }

    // System stock camera fallback/shortcut (e.g. full vendor Zeiss app).
    var systemFile by remember { mutableStateOf<File?>(null) }
    val systemLauncher = rememberLauncherForActivityResult(TakePicture()) { ok ->
        val file = systemFile
        systemFile = null
        if (ok && file != null && file.exists() && file.length() > 0L) {
            captured = file
        } else {
            file?.delete()
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val flipCamera: () -> Unit = {
        if (!flipping && captured == null) {
            flipping = true
            flipTurns++
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            scope.launch {
                flipAngle.animateTo(90f, tween(135))
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                }
                flipAngle.snapTo(-90f)
                flipAngle.animateTo(0f, spring(0.76f, 400f))
                flipping = false
            }
        }
    }

    val closeAll: () -> Unit = {
        captured?.delete()
        captured = null
        onClose()
    }

    BackHandler(true) {
        if (captured != null) {
            captured?.delete()
            captured = null
        } else {
            closeAll()
        }
    }

    // Bind camera whenever lensFacing or shotMode changes.
    LaunchedEffect(lensFacing, shotMode) {
        val provider = runCatching { awaitCameraProvider(context) }.getOrNull() ?: return@LaunchedEffect
        val extensions = runCatching { awaitExtensionsManager(context, provider) }.getOrNull()
        val baseSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()

        // Discover available extensions for this facing lens.
        val foundModes = buildList {
            add(ShotMode.STANDARD)
            if (extensions != null) {
                for (m in listOf(ShotMode.AUTO, ShotMode.HDR, ShotMode.NIGHT)) {
                    if (runCatching { extensions.isExtensionAvailable(baseSelector, m.extension) }.getOrDefault(false)) {
                        add(m)
                    }
                }
            }
        }
        availableModes = foundModes

        val chosenMode = if (shotMode in foundModes) shotMode else ShotMode.STANDARD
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

        runCatching {
            provider.unbindAll()
            val bound = provider.bindToLifecycle(lifecycle, useSelector, preview, capture)
            camera = bound
            imageCapture = capture
            hasFlash = bound.cameraInfo.hasFlashUnit()
            val zState = bound.cameraInfo.zoomState.value
            val minZ = (zState?.minZoomRatio ?: 1f).coerceAtLeast(0.4f)
            val maxZ = (zState?.maxZoomRatio ?: 1f).coerceAtLeast(minZ)
            minZoom = minZ
            maxZoom = maxZ
            val stops = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                discoverLensStops(context, bound.cameraInfo, minZ, maxZ)
            } else {
                listOf(1f)
            }
            lensStops = stops
            zoomRatio = 1f.coerceIn(minZ, maxZ)
            zoomAnim.snapTo(zoomRatio)
            bound.cameraControl.setZoomRatio(zoomRatio)
        }.onFailure {
            Toast.makeText(context, "Could not open camera", Toast.LENGTH_SHORT).show()
        }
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
            runCatching {
                ProcessCameraProvider.getInstance(context).get().unbindAll()
            }
        }
    }

    val takeShot: () -> Unit = {
        val cap = imageCapture
        if (!busyShot && cap != null) {
            busyShot = true
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            scope.launch {
                shutterFlash = true
                delay(90)
                shutterFlash = false
            }
            val file = File(cameraFolder(context), "cam-${System.nanoTime()}.jpg")
            val metadata = ImageCapture.Metadata().apply {
                isReversedHorizontal = lensFacing == CameraSelector.LENS_FACING_FRONT
            }
            val output = ImageCapture.OutputFileOptions.Builder(file).setMetadata(metadata).build()
            cap.takePicture(
                output,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        busyShot = false
                        captured = file
                    }

                    override fun onError(exception: ImageCaptureException) {
                        busyShot = false
                        file.delete()
                        Toast.makeText(context, "Could not take photo", Toast.LENGTH_SHORT).show()
                    }
                },
            )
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

    val launchSystemCamera: () -> Unit = {
        val file = File(cameraFolder(context), "syscam-${System.nanoTime()}.jpg")
        val uri = runCatching { FileProvider.getUriForFile(context, "${context.packageName}.files", file) }.getOrNull()
        if (uri != null) {
            systemFile = file
            runCatching { systemLauncher.launch(uri) }.onFailure {
                file.delete()
                systemFile = null
                Toast.makeText(context, "No camera app found", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val review = captured
        AnimatedContent(
            review,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
            label = "cam-review",
        ) { file ->
            if (file != null) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AsyncImage(
                        Uri.fromFile(file), "Captured photo",
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                    Row(
                        Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        Arrangement.SpaceBetween,
                        Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.clip(Capsule())
                                .background(Color.White.copy(alpha = 0.18f))
                                .clickable(role = Role.Button) {
                                    file.delete()
                                    captured = null
                                }
                                .heightIn(min = 50.dp)
                                .padding(horizontal = 22.dp),
                            Alignment.Center,
                        ) { Text("Retake", style = Type.subheadStrong, color = Color.White) }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier.clip(Capsule())
                                    .background(Color.White.copy(alpha = 0.22f))
                                    .clickable(role = Role.Button) {
                                        onAdd(Uri.fromFile(file))
                                        onClose()
                                    }
                                    .heightIn(min = 50.dp)
                                    .padding(horizontal = 20.dp),
                                Alignment.Center,
                            ) { Text("Add", style = Type.subheadStrong, color = Color.White) }

                            Box(
                                Modifier.clip(Capsule())
                                    .background(Color.White)
                                    .clickable(role = Role.Button) {
                                        onSendNow(Uri.fromFile(file))
                                        onClose()
                                    }
                                    .heightIn(min = 50.dp)
                                    .padding(horizontal = 24.dp),
                                Alignment.Center,
                            ) { Text("Send", style = Type.subheadStrong, color = Color.Black) }
                        }
                    }
                }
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
                                    .border(1.5.dp, Color(0xFFFFD60A), CircleShape),
                            )
                        }
                    }

                    // Brief shutter flash
                    if (shutterFlash) {
                        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.72f)))
                    }

                    // Top bar: Close, Flash, Mode (Standard / Auto / HDR / Night), System camera
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp),
                        Arrangement.SpaceBetween,
                        Alignment.CenterVertically,
                    ) {
                        GlassCircleButton(Icons.Cross, "Close camera", onClick = closeAll)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (availableModes.size > 1 && lensFacing == CameraSelector.LENS_FACING_BACK) {
                                Box(
                                    Modifier.clip(Capsule())
                                        .background(if (shotMode == ShotMode.STANDARD) Color.Black.copy(alpha = 0.45f) else Color(0xFFFFD60A))
                                        .clickable(role = Role.Button) {
                                            val idx = availableModes.indexOf(shotMode).coerceAtLeast(0)
                                            shotMode = availableModes[(idx + 1) % availableModes.size]
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        shotMode.label,
                                        style = Type.caption,
                                        color = if (shotMode == ShotMode.STANDARD) Color.White else Color.Black,
                                    )
                                }
                            }
                            if (hasFlash) {
                                val (icon, label, tint) = when (flashMode) {
                                    ImageCapture.FLASH_MODE_ON -> Triple(Icons.Flash, "Flash on", Color(0xFFFFD60A))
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
                            Box(
                                Modifier.clip(Capsule())
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .clickable(role = Role.Button, onClick = launchSystemCamera)
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text("System", style = Type.caption, color = Color.White)
                            }
                        }
                    }

                    // Bottom controls: Lens pills (0.6x / 1x / 2x / 3.7x) + Shutter + Flip
                    Column(
                        Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 26.dp),
                        Arrangement.spacedBy(20.dp),
                        Alignment.CenterHorizontally,
                    ) {
                        if (lensFacing == CameraSelector.LENS_FACING_BACK && lensStops.size > 1) {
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
                                        Modifier.size(width = if (selected) 48.dp else 40.dp, height = 34.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                                            .clickable(role = Role.Button) {
                                                pinching = false
                                                selectLens(stop)
                                            },
                                        Alignment.Center,
                                    ) {
                                        Text(
                                            shown,
                                            style = Type.caption,
                                            color = if (selected) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.85f),
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 36.dp),
                            Arrangement.SpaceBetween,
                            Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(50.dp))
                            ShutterButton(enabled = !busyShot, onClick = takeShot)
                            Box(
                                Modifier.size(50.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .clickable(role = Role.Button, onClick = flipCamera)
                                    .semantics { contentDescription = "Flip camera" },
                                Alignment.Center,
                            ) {
                                Icon(Icons.Flip, null, Modifier.graphicsLayer { rotationZ = flipIconSpin }, size = 22.dp, color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(42.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) {
        Icon(icon, null, size = 19.dp, color = tint)
    }
}

@Composable
private fun ShutterButton(enabled: Boolean, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(0.6f, 900f), label = "shutter")
    Box(
        Modifier.size(78.dp)
            .border(4.dp, Color.White, CircleShape)
            .padding(6.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(Color.White)
            .clickable(touch, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Take photo" },
    )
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
