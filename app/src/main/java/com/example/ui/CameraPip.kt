package com.example.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class CameraLayout(val label: String, val isSplit: Boolean = false) {
    OFF("Camera Off", isSplit = false),
    PIP_TOP_LEFT("PiP Top Left", isSplit = false),
    PIP_TOP_RIGHT("PiP Top Right", isSplit = false),
    PIP_BOTTOM_LEFT("PiP Bottom Left", isSplit = false),
    PIP_BOTTOM_RIGHT("PiP Bottom Right", isSplit = false),
    SPLIT_CAMERA_TOP("Split Top", isSplit = true),
    SPLIT_CAMERA_BOTTOM("Split Bottom", isSplit = true),
    FULL_SCREEN("Full Screen", isSplit = false);

    fun next(): CameraLayout {
        val all = values()
        val nextIndex = (ordinal + 1) % all.size
        return all[nextIndex]
    }
}

enum class CameraPipSize(val label: String, val widthFraction: Float) {
    SMALL("Small", 0.18f),
    MEDIUM("Medium", 0.24f),
    LARGE("Large", 0.30f);

    fun next(): CameraPipSize {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }
}

enum class CameraAspectRatio(
    val label: String,
    val ratio: Float,
    val description: String
) {
    RATIO_16_9("16:9", 16f / 9f, "Widescreen"),
    RATIO_4_3("4:3", 4f / 3f, "Standard"),
    RATIO_1_1("1:1", 1f, "Square"),
    RATIO_9_16("9:16", 9f / 16f, "Vertical");

    fun next(): CameraAspectRatio {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }
}

/**
 * Safely unwrap Context to retrieve the nearest LifecycleOwner.
 */
fun Context.findLifecycleOwner(): LifecycleOwner? {
    var cur: Context? = this
    while (cur is android.content.ContextWrapper) {
        if (cur is LifecycleOwner) return cur
        cur = cur.baseContext
    }
    return null
}

/**
 * Manages CameraX bindings for both primary (full screen) and secondary (PiP) cameras.
 * Supports concurrent dual-camera streaming, pro optics controls (zoom, exposure, torch, focus),
 * and live ImageAnalysis frame streaming over Wi-Fi when broadcasting.
 */
class StudioCameraState(
    val context: Context,
    val lifecycleOwner: LifecycleOwner?
) {
    var isConcurrentSupported by mutableStateOf(false)
        private set
    var cameraFailed by mutableStateOf(false)
        private set
    var permissionDenied by mutableStateOf(false)
        private set
    var noCameraAvailable by mutableStateOf(false)
        private set

    // Pro Camera Hardware Optics state
    var zoomRatio by mutableFloatStateOf(1f)
        private set
    var minZoomRatio by mutableFloatStateOf(1f)
        private set
    var maxZoomRatio by mutableFloatStateOf(1f)
        private set
    var exposureIndex by mutableIntStateOf(0)
        private set
    var minExposureIndex by mutableIntStateOf(0)
        private set
    var maxExposureIndex by mutableIntStateOf(0)
        private set
    var torchEnabled by mutableStateOf(false)
        private set
    var hasFlashUnit by mutableStateOf(false)
        private set

    @Volatile
    var onAnalysisBitmapReady: ((Bitmap) -> Unit)? = null

    private var activePrimaryCamera: Camera? = null
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var lastAnalysisPushMs = 0L

    val primaryPreviewView = PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }

    val secondaryPreviewView = PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
    }

    fun updateBinding(
        hasUsbCapture: Boolean,
        mainFront: Boolean,
        cameraLayout: CameraLayout,
        isLiveStreaming: Boolean = false
    ) {
        val owner = lifecycleOwner ?: context.findLifecycleOwner() ?: return

        // 1. Verify Camera Permission
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            permissionDenied = true
            cameraFailed = true
            return
        }
        permissionDenied = false

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                cameraProvider.unbindAll()
                activePrimaryCamera = null

                val hasFront = try { cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) } catch (_: Throwable) { false }
                val hasBack = try { cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) } catch (_: Throwable) { false }

                if (!hasFront && !hasBack) {
                    noCameraAvailable = true
                    cameraFailed = true
                    return@addListener
                }
                noCameraAvailable = false

                if (hasUsbCapture) {
                    // USB capture active: main background is USB video.
                    // Camera is only bound if PiP is active.
                    if (cameraLayout != CameraLayout.OFF) {
                        val selector = if (mainFront) {
                            if (hasFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                        } else {
                            if (hasBack) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                        }
                        val preview = Preview.Builder().build()
                        preview.setSurfaceProvider(secondaryPreviewView.surfaceProvider)
                        val cam = cameraProvider.bindToLifecycle(owner, selector, preview)
                        syncCameraCapabilities(cam)
                    }
                } else {
                    // No USB capture: Camera is ALWAYS full-screen main.
                    val primarySelector = if (mainFront) {
                        if (hasFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        if (hasBack) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                    }
                    val primaryPreview = Preview.Builder().build()
                    primaryPreview.setSurfaceProvider(primaryPreviewView.surfaceProvider)

                    val analysisUseCase = if (isLiveStreaming) {
                        ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .apply {
                                setAnalyzer(analysisExecutor) { imageProxy ->
                                    try {
                                        val callback = onAnalysisBitmapReady
                                        val now = System.currentTimeMillis()
                                        if (callback != null && now - lastAnalysisPushMs >= 45L) {
                                            lastAnalysisPushMs = now
                                            val bmp = imageProxy.toBitmap()
                                            callback(bmp)
                                            bmp.recycle()
                                        }
                                    } catch (_: Throwable) {
                                    } finally {
                                        imageProxy.close()
                                    }
                                }
                            }
                    } else null

                    if (cameraLayout == CameraLayout.OFF || cameraLayout == CameraLayout.FULL_SCREEN || !hasFront || !hasBack) {
                        // Single camera: only primary full screen
                        val cam = if (analysisUseCase != null) {
                            cameraProvider.bindToLifecycle(owner, primarySelector, primaryPreview, analysisUseCase)
                        } else {
                            cameraProvider.bindToLifecycle(owner, primarySelector, primaryPreview)
                        }
                        syncCameraCapabilities(cam)
                        isConcurrentSupported = false
                    } else {
                        // PiP requested without USB: PiP must be the OPPOSITE camera!
                        val secondarySelector = if (mainFront) {
                            CameraSelector.DEFAULT_BACK_CAMERA
                        } else {
                            CameraSelector.DEFAULT_FRONT_CAMERA
                        }

                        val hasConcurrent = checkConcurrentSupport(cameraProvider, primarySelector, secondarySelector)
                        isConcurrentSupported = hasConcurrent

                        if (hasConcurrent) {
                            try {
                                val secondaryPreview = Preview.Builder().build()
                                secondaryPreview.setSurfaceProvider(secondaryPreviewView.surfaceProvider)

                                val primaryGroupBuilder = UseCaseGroup.Builder().addUseCase(primaryPreview)
                                if (analysisUseCase != null) {
                                    primaryGroupBuilder.addUseCase(analysisUseCase)
                                }

                                val primaryConfig = ConcurrentCamera.SingleCameraConfig(
                                    primarySelector,
                                    primaryGroupBuilder.build(),
                                    owner
                                )
                                val secondaryConfig = ConcurrentCamera.SingleCameraConfig(
                                    secondarySelector,
                                    UseCaseGroup.Builder().addUseCase(secondaryPreview).build(),
                                    owner
                                )
                                val concurrent = cameraProvider.bindToLifecycle(listOf(primaryConfig, secondaryConfig))
                                syncCameraCapabilities(concurrent.cameras.firstOrNull())
                            } catch (e: Throwable) {
                                Log.w("StudioCameraState", "Concurrent camera binding failed, falling back to primary", e)
                                isConcurrentSupported = false
                                cameraProvider.unbindAll()
                                val cam = if (analysisUseCase != null) {
                                    cameraProvider.bindToLifecycle(owner, primarySelector, primaryPreview, analysisUseCase)
                                } else {
                                    cameraProvider.bindToLifecycle(owner, primarySelector, primaryPreview)
                                }
                                syncCameraCapabilities(cam)
                            }
                        } else {
                            // If hardware cannot run concurrent cameras, bind primary live
                            val cam = if (analysisUseCase != null) {
                                cameraProvider.bindToLifecycle(owner, primarySelector, primaryPreview, analysisUseCase)
                            } else {
                                cameraProvider.bindToLifecycle(owner, primarySelector, primaryPreview)
                            }
                            syncCameraCapabilities(cam)
                        }
                    }
                }
                cameraFailed = false
            } catch (e: Throwable) {
                Log.e("StudioCameraState", "Failed to bind camera: ${e.message}", e)
                cameraFailed = true
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun syncCameraCapabilities(cam: Camera?) {
        activePrimaryCamera = cam
        if (cam == null) {
            hasFlashUnit = false
            torchEnabled = false
            minZoomRatio = 1f
            maxZoomRatio = 1f
            zoomRatio = 1f
            minExposureIndex = 0
            maxExposureIndex = 0
            exposureIndex = 0
            return
        }
        val zoomState = cam.cameraInfo.zoomState.value
        minZoomRatio = zoomState?.minZoomRatio ?: 1f
        maxZoomRatio = (zoomState?.maxZoomRatio ?: 1f).coerceAtLeast(1f)
        zoomRatio = (zoomState?.zoomRatio ?: 1f).coerceIn(minZoomRatio, maxZoomRatio)

        val expState = cam.cameraInfo.exposureState
        minExposureIndex = expState.exposureCompensationRange.lower
        maxExposureIndex = expState.exposureCompensationRange.upper
        exposureIndex = expState.exposureCompensationIndex

        hasFlashUnit = cam.cameraInfo.hasFlashUnit()
        if (!hasFlashUnit) {
            torchEnabled = false
        }
    }

    fun setZoom(ratio: Float) {
        val cam = activePrimaryCamera ?: return
        val clamped = ratio.coerceIn(minZoomRatio, maxZoomRatio)
        zoomRatio = clamped
        try {
            cam.cameraControl.setZoomRatio(clamped)
        } catch (_: Throwable) {
        }
    }

    fun setExposure(index: Int) {
        val cam = activePrimaryCamera ?: return
        if (minExposureIndex == 0 && maxExposureIndex == 0) return
        val clamped = index.coerceIn(minExposureIndex, maxExposureIndex)
        exposureIndex = clamped
        try {
            cam.cameraControl.setExposureCompensationIndex(clamped)
        } catch (_: Throwable) {
        }
    }

    fun setTorch(enabled: Boolean) {
        val cam = activePrimaryCamera ?: return
        if (!hasFlashUnit) return
        torchEnabled = enabled
        try {
            cam.cameraControl.enableTorch(enabled)
        } catch (_: Throwable) {
        }
    }

    fun focusAt(x: Float, y: Float) {
        val cam = activePrimaryCamera ?: return
        try {
            val factory = primaryPreviewView.meteringPointFactory
            val point = factory.createPoint(x, y)
            val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                .build()
            cam.cameraControl.startFocusAndMetering(action)
        } catch (_: Throwable) {
        }
    }

    fun capturePrimaryBitmap(): Bitmap? {
        return try {
            primaryPreviewView.bitmap ?: secondaryPreviewView.bitmap
        } catch (_: Throwable) {
            null
        }
    }

    private fun checkConcurrentSupport(
        provider: ProcessCameraProvider,
        primary: CameraSelector,
        secondary: CameraSelector
    ): Boolean {
        return try {
            val concurrentList = provider.availableConcurrentCameraInfos
            for (combination in concurrentList) {
                val hasPrimary = primary.filter(combination).isNotEmpty()
                val hasSecondary = secondary.filter(combination).isNotEmpty()
                if (hasPrimary && hasSecondary) return true
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    fun release() {
        try {
            ProcessCameraProvider.getInstance(context).get().unbindAll()
        } catch (_: Throwable) {
        }
        try {
            analysisExecutor.shutdownNow()
        } catch (_: Throwable) {
        }
    }
}

@Composable
fun rememberStudioCameraState(
    hasUsbCapture: Boolean,
    mainFront: Boolean,
    cameraLayout: CameraLayout,
    hasCameraPermission: Boolean = true,
    isLiveStreaming: Boolean = false
): StudioCameraState {
    val context = LocalContext.current
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current

    val state = remember(context, lifecycleOwner) {
        StudioCameraState(context, lifecycleOwner)
    }

    LaunchedEffect(hasUsbCapture, mainFront, cameraLayout, hasCameraPermission, isLiveStreaming, lifecycleOwner) {
        state.updateBinding(hasUsbCapture, mainFront, cameraLayout, isLiveStreaming)
    }

    DisposableEffect(state) {
        onDispose {
            state.release()
        }
    }

    return state
}

/**
 * Fallback card shown in PiP when the hardware device does not support concurrent dual cameras.
 */
@Composable
fun DualCameraUnavailablePip(
    oppositeCameraFront: Boolean,
    onFlipCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(Color(0xFF161B2C))
            .clipToBounds()
            .testTag("dual_camera_unavailable_box"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Cameraswitch,
                contentDescription = null,
                tint = Color(0xFF60A5FA),
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (oppositeCameraFront) "Front Lens" else "Back Lens",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Dual stream requires hardware concurrent cameras",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = Color(0xFF94A3B8),
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onFlipCamera,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                modifier = Modifier.height(26.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text(
                    text = "Switch to ${if (oppositeCameraFront) "Front" else "Back"}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
