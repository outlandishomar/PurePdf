/*
 * Copyright 2025-2026 The FairScan authors
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by the Free
 * Software Foundation, either version 3 of the License, or (at your option)
 * any later version.
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * Modified for PurePdf: the camera setup and capture follow FairScan's CameraPreview.kt;
 * the screen around it is PurePdf's own.
 */
package com.outlandishomar.purepdf.tools.scan

import android.app.Activity
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.util.Size
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import com.outlandishomar.purepdf.sfProFontFamily
import com.outlandishomar.purepdf.tools.PureRed
import com.outlandishomar.purepdf.tools.pressScale
import com.outlandishomar.purepdf.tools.scan.processing.CameraIntrinsics
import com.outlandishomar.purepdf.tools.scan.processing.OpticalMeasures
import com.outlandishomar.purepdf.tools.scan.processing.Quad
import com.outlandishomar.purepdf.tools.scan.processing.cameraIntrinsics
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The camera: the page's outline follows it live, one big button takes the photo, and the last
 * page waits in the corner with how many there are.
 */
@Composable
fun ScanCameraScreen(session: ScanSession, onClose: () -> Unit, onReview: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { CaptureController(session.captureExecutor) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var cameraFailed by remember { mutableStateOf(false) }
    var focusAt by remember { mutableStateOf<Offset?>(null) }
    val flash = remember { Animatable(0f) }
    var flashKey by remember { mutableStateOf(0) }
    var askDiscard by remember { mutableStateOf(false) }

    BackHandler {
        if (session.pages.isEmpty()) onClose() else askDiscard = true
    }

    LightBarsWhileShown()

    LaunchedEffect(previewView) {
        val pv = previewView ?: return@LaunchedEffect
        cameraFailed = try {
            val p = cameraProvider(context)
            provider = p
            val analyzer = object : ImageAnalysis.Analyzer {
                override fun analyze(image: ImageProxy) {
                    try {
                        if (session.engineReady == true && session.finder.available && !session.capturing) {
                            val bitmap = image.toBitmap()
                            session.analyzeFrame(bitmap, image.imageInfo.rotationDegrees)
                            bitmap.recycle()
                        }
                    } catch (e: Throwable) {
                        // a frame that can't be read is just skipped
                    } finally {
                        image.close()
                    }
                }
            }
            bindCamera(lifecycleOwner, p, session.analysisExecutor, pv, controller, analyzer)
            false
        } catch (e: Throwable) {
            true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { provider?.unbindAll() }
            session.resetLive()
        }
    }

    // CameraX turns the torch off whenever the camera closes; put it back each time it opens
    val camera = controller.camera
    DisposableEffect(camera, lifecycleOwner, session.torchOn) {
        val cam = camera
        if (cam == null) {
            onDispose { }
        } else {
            val on = session.torchOn
            val observer = Observer<CameraState> { state ->
                if (state.type == CameraState.Type.OPEN) runCatching { cam.cameraControl.enableTorch(on) }
            }
            cam.cameraInfo.cameraState.observe(lifecycleOwner, observer)
            onDispose { cam.cameraInfo.cameraState.removeObserver(observer) }
        }
    }
    val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true

    LaunchedEffect(flashKey) {
        if (flashKey == 0) return@LaunchedEffect
        flash.snapTo(0.85f)
        flash.animateTo(0f, tween(260))
    }

    val onShutter: () -> Unit = shutter@{
        if (!session.startCapture()) return@shutter
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        flashKey++
        val started = controller.takePicture { proxy, optics ->
            if (proxy == null) {
                session.captureFailed()
            } else {
                try {
                    val bitmap = proxy.toBitmap()
                    val rotation = proxy.imageInfo.rotationDegrees
                    proxy.close()
                    session.onPhoto(bitmap, rotation, optics)
                } catch (e: Throwable) {
                    runCatching { proxy.close() }
                    session.captureFailed()
                }
            }
        }
        if (!started) session.captureFailed()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .systemBarsPadding()
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassButton(Icons.Filled.Close, "Close", onClick = {
                    if (session.pages.isEmpty()) onClose() else askDiscard = true
                })
                Spacer(Modifier.weight(1f))
                if (hasFlash) {
                    GlassButton(
                        if (session.torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        if (session.torchOn) "Turn flash off" else "Turn flash on",
                        active = session.torchOn,
                        onClick = { session.torchOn = !session.torchOn },
                    )
                }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF111114)),
                ) {
                    AndroidView(
                        factory = {
                            PreviewView(it).apply {
                                // a TextureView, so the rounded corners and the outline sit on it
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                scaleType = PreviewView.ScaleType.FIT_CENTER
                                controller.previewView = this
                                previewView = this
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    LiveOutline(
                        session.liveQuad,
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    focusAt = offset
                                    controller.focusAt(offset)
                                }
                            },
                    )
                    FocusRing(focusAt)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = flash.value }
                            .background(Color.White)
                    )
                    if (session.engineReady == null) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 3.dp,
                            modifier = Modifier
                                .size(32.dp)
                                .align(Alignment.Center),
                        )
                    }
                    if (cameraFailed) {
                        Text(
                            "The camera isn't available right now.",
                            color = Color.White,
                            fontSize = 15.sp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = session.pages.isEmpty() && !cameraFailed,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text(
                    "Hold the phone over the page",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(124.dp)
                    .padding(horizontal = 28.dp),
            ) {
                LastPage(session, onClick = onReview, modifier = Modifier.align(Alignment.CenterStart))
                Shutter(
                    enabled = !session.capturing && session.engineReady == true && !cameraFailed,
                    onClick = onShutter,
                    modifier = Modifier.align(Alignment.Center),
                )
                // the plain one: inside this Box, the Column's own version can't be used
                androidx.compose.animation.AnimatedVisibility(
                    visible = session.pages.isNotEmpty(),
                    enter = fadeIn(tween(200)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    Text(
                        "Done",
                        fontFamily = sfProFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = Color.White,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onReview)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }

    if (askDiscard) {
        DiscardDialog(
            pageCount = session.pages.size,
            onKeep = { askDiscard = false },
            onDiscard = {
                askDiscard = false
                onClose()
            },
        )
    }
}

/** White status and navigation bar icons over the black camera; the theme's again afterwards. */
@Composable
private fun LightBarsWhileShown() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val status = bars?.isAppearanceLightStatusBars
        val nav = bars?.isAppearanceLightNavigationBars
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            if (bars != null && status != null && nav != null) {
                bars.isAppearanceLightStatusBars = status
                bars.isAppearanceLightNavigationBars = nav
            }
        }
    }
}

/** The page's outline, gliding to where the model sees it and fading when it loses it. */
@Composable
private fun LiveOutline(target: Quad?, modifier: Modifier) {
    var shown by remember { mutableStateOf<Quad?>(null) }
    val alpha by animateFloatAsState(if (target != null) 1f else 0f, tween(180), label = "outline")
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        // after it faded out, it reappears where the page is instead of sliding in from the old place
        if (shown == null || alpha < 0.05f) shown = target
        while (isActive) {
            val current = shown ?: target
            shown = lerpQuad(current, target, 0.25f)
            withFrameNanos { }
        }
    }
    Canvas(modifier) {
        val q = shown ?: return@Canvas
        if (alpha <= 0f) return@Canvas
        val path = Path().apply {
            moveTo((q.topLeft.x * size.width).toFloat(), (q.topLeft.y * size.height).toFloat())
            lineTo((q.topRight.x * size.width).toFloat(), (q.topRight.y * size.height).toFloat())
            lineTo((q.bottomRight.x * size.width).toFloat(), (q.bottomRight.y * size.height).toFloat())
            lineTo((q.bottomLeft.x * size.width).toFloat(), (q.bottomLeft.y * size.height).toFloat())
            close()
        }
        drawPath(path, PureRed.copy(alpha = 0.18f * alpha))
        drawPath(path, PureRed.copy(alpha = alpha), style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round))
    }
}

/** A ring where the user tapped to focus, gone after a moment. */
@Composable
private fun FocusRing(at: Offset?) {
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(at) {
        if (at == null) return@LaunchedEffect
        alpha.snapTo(1f)
        scale.snapTo(1.4f)
        scale.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 500f))
        delay(700)
        alpha.animateTo(0f, tween(250))
    }
    if (at == null) return
    val half = 30.dp
    Box(
        Modifier
            .offset { IntOffset((at.x - half.toPx()).roundToInt(), (at.y - half.toPx()).roundToInt()) }
            .size(half * 2)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value
            }
            .border(1.5.dp, Color.White, CircleShape)
    )
}

@Composable
private fun Shutter(enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val dim by animateFloatAsState(if (enabled) 1f else 0.45f, tween(150), label = "shutter")
    Box(
        modifier
            .size(78.dp)
            .pressScale(interaction, 0.9f)
            .graphicsLayer { alpha = dim }
            .border(4.dp, Color.White, CircleShape)
            .padding(8.dp)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick)
    )
}

/** The last page taken, with how many there are; opens the review. */
@Composable
private fun LastPage(session: ScanSession, onClick: () -> Unit, modifier: Modifier) {
    val last = session.pages.lastOrNull()
    val count = session.pages.size
    val pop = remember { Animatable(1f) }
    LaunchedEffect(count) {
        if (count == 0) return@LaunchedEffect
        pop.snapTo(0.8f)
        pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f))
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(64.dp)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
            .pressScale(interaction, 0.92f)
            .clickable(interaction, indication = null, enabled = count > 0, onClick = onClick),
    ) {
        if (last != null) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF26262B))
                    .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val thumb = last.image?.thumb
                if (thumb != null) {
                    Image(thumb.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                if (last.working) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(PureRed),
                contentAlignment = Alignment.Center,
            ) {
                Text("$count", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun GlassButton(icon: ImageVector, description: String, active: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(42.dp)
            .pressScale(interaction, 0.9f)
            .clip(CircleShape)
            .background(if (active) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.14f))
            .clickable(interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (active) Color.Black else Color.White, modifier = Modifier.size(21.dp))
    }
}

// ── CameraX ──

private suspend fun cameraProvider(context: Context): ProcessCameraProvider =
    suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                cont.resume(future.get())
            } catch (e: Exception) {
                cont.resumeWithException(e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

@OptIn(ExperimentalCamera2Interop::class)
private fun bindCamera(
    lifecycleOwner: LifecycleOwner,
    provider: ProcessCameraProvider,
    executor: ExecutorService,
    previewView: PreviewView,
    controller: CaptureController,
    analyzer: ImageAnalysis.Analyzer,
) {
    provider.unbindAll()

    val ratio43 = ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .build()
    val preview = Preview.Builder().setResolutionSelector(ratio43).build()
    preview.surfaceProvider = previewView.surfaceProvider

    // small frames are enough to find the page, and keep older phones smooth
    val analysis = ImageAnalysis.Builder()
        .setResolutionSelector(ratio43)
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        .build()
    analysis.setAnalyzer(executor, analyzer)

    // about 8 MP: sharp enough for a page, light enough for older phones' memory
    val captureBuilder = ImageCapture.Builder()
        .setResolutionSelector(
            ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(3264, 2448), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()
        )
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
    Camera2Interop.Extender(captureBuilder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            result.get(CaptureResult.LENS_FOCUS_DISTANCE)?.let { controller.lastFocusDiopters = it }
        }
    })
    val capture = captureBuilder.build()
    controller.imageCapture = capture

    val selector = CameraSelector.Builder().requireLensFacing(CameraSelector.LENS_FACING_BACK).build()
    val camera = provider.bindToLifecycle(lifecycleOwner, selector, analysis, preview, capture)
    controller.camera = camera
    runCatching { controller.readOptics(Camera2CameraInfo.from(camera.cameraInfo)) }
}

/** Takes photos, and knows the lens well enough to tell the paper's real size. */
private class CaptureController(private val executor: ExecutorService) {
    var camera by mutableStateOf<Camera?>(null)
    var imageCapture: ImageCapture? = null
    var previewView: PreviewView? = null
    private var intrinsics: CameraIntrinsics? = null
    private var canUseFocusDistance = false

    @Volatile
    var lastFocusDiopters: Float? = null

    /** False when the camera isn't ready, so nothing will be called back. */
    fun takePicture(onDone: (ImageProxy?, OpticalMeasures?) -> Unit): Boolean {
        val capture = imageCapture ?: return false
        if (executor.isShutdown) return false
        capture.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val diopters = lastFocusDiopters
                val distanceMm = if (canUseFocusDistance && diopters != null && abs(diopters) > 0f) 1000 / diopters else null
                onDone(image, intrinsics?.let { OpticalMeasures(it, distanceMm) })
            }

            override fun onError(exception: ImageCaptureException) {
                onDone(null, null)
            }
        })
        return true
    }

    fun focusAt(point: Offset) {
        val view = previewView ?: return
        val control = camera?.cameraControl ?: return
        val metering = view.meteringPointFactory.createPoint(point.x, point.y)
        val action = FocusMeteringAction.Builder(metering).setAutoCancelDuration(5, TimeUnit.SECONDS).build()
        runCatching { control.startFocusAndMetering(action) }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun readOptics(info: Camera2CameraInfo) {
        val focalLengths = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
        val sensor = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        intrinsics = if (focalLengths == null || focalLengths.size != 1 || sensor == null) {
            null
        } else {
            cameraIntrinsics(focalLengths[0], max(sensor.width, sensor.height))
        }
        val calibration = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)
        canUseFocusDistance =
            calibration == CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_CALIBRATED ||
                calibration == CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_APPROXIMATE
    }
}
