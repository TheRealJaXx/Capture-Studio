package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.os.Build
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BorderStyle
import androidx.compose.material.icons.filled.BroadcastOnPersonal
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.audio.AudioInputDevice
import com.example.capture.QualityMode
import com.example.capture.SnapshotManager
import com.example.capture.UvcCaptureEngine
import com.example.net.LiveStreamStatus
import com.example.net.StreamPreset
import com.example.net.StreamingPlatform
import com.example.player.MjpegPlayer
import com.example.player.PlayerStats
import com.example.player.ScaleMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext

@Composable
fun PlayerScreen(
    uvcCaptureEngine: UvcCaptureEngine,
    mjpegPlayer: MjpegPlayer,
    stats: PlayerStats,
    currentQualityMode: QualityMode,
    supportedQualityModes: List<QualityMode>,
    scaleMode: ScaleMode,
    isStatsOverlayVisible: Boolean,
    availableAudioDevices: List<AudioInputDevice>,
    selectedAudioDevice: AudioInputDevice?,
    audioVolume: Float,
    isAudioMuted: Boolean,
    localMonitorEnabled: Boolean,
    feedServerIp: String,
    feedPin: String,
    isRemoteConnected: Boolean,
    feedbackWarningVisible: Boolean,
    onSelectQualityMode: (QualityMode) -> Unit,
    onToggleScaleMode: () -> Unit,
    onToggleStatsOverlay: () -> Unit,
    onSelectAudioDevice: (AudioInputDevice) -> Unit,
    onAudioVolumeChange: (Float) -> Unit,
    onToggleAudioMute: () -> Unit,
    onToggleLocalMonitor: () -> Unit,
    onDismissFeedbackWarning: () -> Unit,
    onNavigateBack: () -> Unit,
    overlayUri: String? = null,
    overlayVisible: Boolean = false,
    overlayCx: Float = 0.5f,
    overlayCy: Float = 0.5f,
    overlayWidth: Float = 0.3f,
    onOverlayTransformChanged: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onPickOverlay: () -> Unit = {},
    onToggleOverlay: () -> Unit = {},
    onResetOverlayPosition: () -> Unit = {},
    onClearOverlay: () -> Unit = {},
    cameraLayout: CameraLayout = CameraLayout.OFF,
    cameraFront: Boolean = false,
    cameraPipSize: CameraPipSize = CameraPipSize.LARGE,
    cameraAspectRatio: CameraAspectRatio = CameraAspectRatio.RATIO_4_3,
    cameraBorder: Boolean = true,
    onCycleCameraLayout: () -> Unit = {},
    onSelectCameraLayout: (CameraLayout) -> Unit = {},
    onFlipCamera: () -> Unit = {},
    onCycleCameraPipSize: () -> Unit = {},
    onSelectCameraPipSize: (CameraPipSize) -> Unit = {},
    onCycleCameraAspectRatio: () -> Unit = {},
    onSelectCameraAspectRatio: (CameraAspectRatio) -> Unit = {},
    onToggleCameraBorder: () -> Unit = {},
    isCameraOnly: Boolean = false,
    attachedDeviceName: String? = null,
    hasUsbPermission: Boolean = false,
    attachedDeviceVendorId: Int? = null,
    attachedDeviceProductId: Int? = null,
    onRequestUsbPermission: () -> Unit = {},
    onScanUsbDevices: () -> Unit = {},
    onOpenUsbSetupScreen: () -> Unit = {},
    onSwitchToCaptureMode: () -> Unit = {},
    onNavigateToStart: () -> Unit = {},
    // Pro Broadcast, RTMP/RTMPS Live Stream, Screen Recording, Snapshot & Graphics
    liveStreamStatus: LiveStreamStatus = LiveStreamStatus.IDLE,
    isLiveStreaming: Boolean = false,
    streamingPlatform: StreamingPlatform = StreamingPlatform.YOUTUBE,
    streamServerUrl: String = StreamingPlatform.YOUTUBE.defaultServerUrl,
    streamKey: String = "",
    streamPreset: StreamPreset = StreamPreset.P720_4500,
    streamBitrateKbps: Int = 0,
    streamElapsedSec: Int = 0,
    streamError: String? = null,
    openStreamSetupTrigger: SharedFlow<Unit>? = null,
    isRecording: Boolean = false,
    recordingDurationSec: Int = 0,
    sceneMode: SceneSlateMode = SceneSlateMode.LIVE,
    countdownSec: Int = 300,
    streamTitle: String = "Capture Studio Live",
    lowerThirdVisible: Boolean = false,
    lowerThirdTitle: String = "Capture Studio Host",
    lowerThirdSubtitle: String = "@CaptureStudio • Live",
    lowerThirdAccent: LowerThirdAccent = LowerThirdAccent.ELECTRIC_BLUE,
    tickerVisible: Boolean = false,
    tickerText: String = "",
    gridGuidesVisible: Boolean = false,
    colorLook: CameraColorLook = CameraColorLook.NATURAL,
    captureSnapshotTrigger: SharedFlow<Unit>? = null,
    onSelectStreamingPlatform: (StreamingPlatform) -> Unit = {},
    onUpdateStreamServerUrl: (String) -> Unit = {},
    onUpdateStreamKey: (String) -> Unit = {},
    onSelectStreamPreset: (StreamPreset) -> Unit = {},
    onClearStreamError: () -> Unit = {},
    onToggleLiveStream: () -> Unit = {},
    onPushStreamBitmap: (Bitmap) -> Unit = {},
    onToggleRecording: () -> Unit = {},
    onSelectScene: (SceneSlateMode) -> Unit = {},
    onSetCountdownMinutes: (Int) -> Unit = {},
    onToggleLowerThird: () -> Unit = {},
    onUpdateLowerThirdTitle: (String) -> Unit = {},
    onUpdateLowerThirdSubtitle: (String) -> Unit = {},
    onSelectLowerThirdAccent: (LowerThirdAccent) -> Unit = {},
    onToggleTicker: () -> Unit = {},
    onUpdateTickerText: (String) -> Unit = {},
    onToggleGridGuides: () -> Unit = {},
    onSelectColorLook: (CameraColorLook) -> Unit = {},
    onTriggerSnapshot: () -> Unit = {},
    onSnapshotFeedback: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val requestCameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    val isUsbAttached = attachedDeviceName != null
    val isUsbCaptureActive = isUsbAttached && hasUsbPermission
    val streamActive = liveStreamStatus == LiveStreamStatus.CONNECTING || liveStreamStatus == LiveStreamStatus.LIVE

    val studioCameraState = rememberStudioCameraState(
        hasUsbCapture = isUsbCaptureActive,
        mainFront = cameraFront,
        cameraLayout = cameraLayout,
        hasCameraPermission = hasCameraPermission,
        isLiveStreaming = streamActive
    )

    DisposableEffect(studioCameraState, isUsbCaptureActive, streamActive) {
        studioCameraState.onAnalysisBitmapReady = if (!isUsbCaptureActive && streamActive) {
            { bmp -> onPushStreamBitmap(bmp) }
        } else {
            null
        }
        onDispose {
            studioCameraState.onAnalysisBitmapReady = null
        }
    }

    LaunchedEffect(colorLook, studioCameraState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val matrix = colorLook.toComposeColorMatrix()
            val effect = matrix?.let {
                RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(it.values))
            }
            studioCameraState.primaryPreviewView.setRenderEffect(effect)
            studioCameraState.secondaryPreviewView.setRenderEffect(effect)
        }
    }

    LaunchedEffect(isUsbCaptureActive) {
        if (!hasCameraPermission && !isUsbCaptureActive) {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    BackHandler {
        onNavigateBack()
    }

    // Controls visibility with 4-second auto-hide
    var controlsVisible by remember { mutableStateOf(true) }
    var userTouchTimestamp by remember { mutableStateOf(System.currentTimeMillis()) }

    var showQualitySheet by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showCameraSheet by remember { mutableStateOf(false) }
    var showOverlaySheet by remember { mutableStateOf(false) }
    var showBroadcastSheet by remember { mutableStateOf(false) }
    var showStreamSheet by remember { mutableStateOf(false) }
    var showUsbSheet by remember { mutableStateOf(false) }
    var usbPromptDismissed by remember(attachedDeviceName, hasUsbPermission) { mutableStateOf(false) }

    var focusOffset by remember { mutableStateOf<Offset?>(null) }
    var showShutterFlash by remember { mutableStateOf(false) }

    LaunchedEffect(openStreamSetupTrigger) {
        openStreamSetupTrigger?.collect {
            showStreamSheet = true
            controlsVisible = true
            userTouchTimestamp = System.currentTimeMillis()
        }
    }

    LaunchedEffect(focusOffset) {
        if (focusOffset != null) {
            delay(1100L)
            focusOffset = null
        }
    }

    LaunchedEffect(captureSnapshotTrigger, isUsbCaptureActive, studioCameraState) {
        captureSnapshotTrigger?.collect {
            val bitmap = if (isUsbCaptureActive) {
                mjpegPlayer.captureLatestBitmap()
            } else {
                studioCameraState.capturePrimaryBitmap()
            }
            if (bitmap != null) {
                showShutterFlash = true
                val result = withContext(Dispatchers.IO) {
                    val saved = SnapshotManager.saveBitmap(context, bitmap)
                    bitmap.recycle()
                    saved
                }
                delay(120L)
                showShutterFlash = false
                if (result.success) {
                    onSnapshotFeedback("Snapshot saved: ${result.displayName}")
                } else {
                    onSnapshotFeedback(result.error ?: "Snapshot failed")
                }
            } else {
                onSnapshotFeedback("No active video frame to capture")
            }
        }
    }

    // Keep screen on and apply immersive fullscreen mode
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        activity?.window?.let { win ->
            val controller = WindowCompat.getInsetsController(win, win.decorView)
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.let { win ->
                val controller = WindowCompat.getInsetsController(win, win.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Auto-hide controls after 4 seconds of inactivity
    LaunchedEffect(
        controlsVisible,
        userTouchTimestamp,
        showQualitySheet,
        showAudioSheet,
        showCameraSheet,
        showOverlaySheet,
        showBroadcastSheet,
        showStreamSheet,
        showUsbSheet
    ) {
        if (controlsVisible && !showQualitySheet && !showAudioSheet && !showCameraSheet && !showOverlaySheet && !showBroadcastSheet && !showStreamSheet && !showUsbSheet) {
            delay(4000L)
            controlsVisible = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(isUsbCaptureActive, hasCameraPermission, sceneMode) {
                detectTapGestures { offset ->
                    controlsVisible = !controlsVisible
                    userTouchTimestamp = System.currentTimeMillis()
                    if (!isUsbCaptureActive && hasCameraPermission && sceneMode == SceneSlateMode.LIVE) {
                        studioCameraState.focusAt(offset.x, offset.y)
                        focusOffset = offset
                    }
                }
            }
            .pointerInput(isUsbCaptureActive) {
                detectTransformGestures { _, _, zoomChange, _ ->
                    if (!isUsbCaptureActive && kotlin.math.abs(zoomChange - 1f) > 0.01f) {
                        studioCameraState.setZoom(studioCameraState.zoomRatio * zoomChange)
                        userTouchTimestamp = System.currentTimeMillis()
                    }
                }
            }
    ) {
        // 1. Primary Full-Screen View:
        // - If USB capture card is connected AND USB permission is granted: SurfaceView for MjpegPlayer
        // - Otherwise (no USB card, or awaiting USB permission): Main Camera stays rendered FULL SCREEN
        if (isUsbCaptureActive) {
            val surfaceModifier = when (cameraLayout) {
                CameraLayout.SPLIT_CAMERA_TOP -> Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .align(Alignment.BottomCenter)
                CameraLayout.SPLIT_CAMERA_BOTTOM -> Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .align(Alignment.TopCenter)
                else -> Modifier.fillMaxSize()
            }

            if (cameraLayout != CameraLayout.FULL_SCREEN) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    mjpegPlayer.onSurfaceCreated(holder)
                                }

                                override fun surfaceChanged(
                                    holder: SurfaceHolder,
                                    format: Int,
                                    width: Int,
                                    height: Int
                                ) {
                                    mjpegPlayer.onSurfaceChanged(holder, width, height)
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    mjpegPlayer.onSurfaceDestroyed()
                                }
                            })
                        }
                    },
                    modifier = surfaceModifier.testTag("surface_player_view")
                )
            }
        } else {
            // Main camera is full screen when no USB device is connected
            val mainCameraModifier = when (cameraLayout) {
                CameraLayout.SPLIT_CAMERA_TOP -> Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .align(Alignment.BottomCenter)
                CameraLayout.SPLIT_CAMERA_BOTTOM -> Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .align(Alignment.TopCenter)
                else -> Modifier.fillMaxSize()
            }

            if (!hasCameraPermission || studioCameraState.permissionDenied) {
                Box(
                    modifier = mainCameraModifier
                        .background(Color(0xFF0A0F1D))
                        .testTag("camera_permission_required_box"),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF161B2C)),
                        shape = RoundedCornerShape(20.dp),
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFF2563EB)),
                        modifier = Modifier
                            .padding(24.dp)
                            .widthIn(max = 420.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1E3A8A)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CameraAlt,
                                    contentDescription = null,
                                    tint = Color(0xFF93C5FD),
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Camera Permission Required",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                ),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Enable camera permission to stream with your phone's camera lenses and overlays.",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = { requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("grant_camera_permission_button")
                            ) {
                                Text(
                                    text = "Grant Camera Permission",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            } else if (studioCameraState.noCameraAvailable) {
                Box(
                    modifier = mainCameraModifier
                        .background(Color(0xFF0A0F1D)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideocamOff,
                            contentDescription = null,
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No Camera Hardware Found",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Connect a USB capture card or test on a physical Android device with cameras.",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Color(0xFF94A3B8),
                                textAlign = TextAlign.Center
                            )
                        )
                    }
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        (studioCameraState.primaryPreviewView.parent as? android.view.ViewGroup)?.removeView(studioCameraState.primaryPreviewView)
                        studioCameraState.primaryPreviewView
                    },
                    modifier = mainCameraModifier.testTag("main_camera_preview")
                )
            }
        }

        // 2. Secondary PiP View:
        // - In USB active mode: PiP displays the selected camera (cameraFront)
        // - In Camera-only / fallback mode: If user opts for PiP, PiP displays the OPPOSITE camera (!cameraFront)!
        val showPip = if (isUsbCaptureActive) {
            cameraLayout != CameraLayout.OFF
        } else {
            cameraLayout != CameraLayout.OFF && cameraLayout != CameraLayout.FULL_SCREEN
        }

        if (showPip) {
            val cornerShape = RoundedCornerShape(12.dp)
            val pipModifier = when (cameraLayout) {
                CameraLayout.SPLIT_CAMERA_TOP -> Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .align(Alignment.TopCenter)
                    .clipToBounds()
                CameraLayout.SPLIT_CAMERA_BOTTOM -> Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .align(Alignment.BottomCenter)
                    .clipToBounds()
                CameraLayout.PIP_TOP_LEFT -> Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .fillMaxWidth(cameraPipSize.widthFraction)
                    .aspectRatio(cameraAspectRatio.ratio)
                    .clip(cornerShape)
                    .then(if (cameraBorder) Modifier.border(1.dp, Color.White, cornerShape) else Modifier)
                CameraLayout.PIP_TOP_RIGHT -> Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .fillMaxWidth(cameraPipSize.widthFraction)
                    .aspectRatio(cameraAspectRatio.ratio)
                    .clip(cornerShape)
                    .then(if (cameraBorder) Modifier.border(1.dp, Color.White, cornerShape) else Modifier)
                CameraLayout.PIP_BOTTOM_LEFT -> Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .fillMaxWidth(cameraPipSize.widthFraction)
                    .aspectRatio(cameraAspectRatio.ratio)
                    .clip(cornerShape)
                    .then(if (cameraBorder) Modifier.border(1.dp, Color.White, cornerShape) else Modifier)
                CameraLayout.PIP_BOTTOM_RIGHT -> Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .fillMaxWidth(cameraPipSize.widthFraction)
                    .aspectRatio(cameraAspectRatio.ratio)
                    .clip(cornerShape)
                    .then(if (cameraBorder) Modifier.border(1.dp, Color.White, cornerShape) else Modifier)
                else -> Modifier
            }

            Box(
                modifier = pipModifier
                    .background(Color(0xFF161B2C), cornerShape)
                    .clipToBounds()
            ) {
                if (isUsbCaptureActive) {
                    AndroidView(
                        factory = { ctx ->
                            (studioCameraState.secondaryPreviewView.parent as? android.view.ViewGroup)?.removeView(studioCameraState.secondaryPreviewView)
                            studioCameraState.secondaryPreviewView
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("camera_pip_preview")
                    )
                } else {
                    if (studioCameraState.isConcurrentSupported) {
                        AndroidView(
                            factory = { ctx ->
                                (studioCameraState.secondaryPreviewView.parent as? android.view.ViewGroup)?.removeView(studioCameraState.secondaryPreviewView)
                                studioCameraState.secondaryPreviewView
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("camera_pip_preview")
                        )
                    } else {
                        DualCameraUnavailablePip(
                            oppositeCameraFront = !cameraFront,
                            onFlipCamera = onFlipCamera,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Quick Swap Lens chip on PiP when in dual-camera mode
                if (!isUsbCaptureActive && studioCameraState.isConcurrentSupported) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clickable {
                                onFlipCamera()
                                userTouchTimestamp = System.currentTimeMillis()
                            }
                            .testTag("pip_swap_lens_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapHoriz,
                            contentDescription = "Swap Main & PiP Lenses",
                            tint = Color.White,
                            modifier = Modifier
                                .padding(5.dp)
                                .size(15.dp)
                        )
                    }
                }
            }
        }

        // User PNG overlay: drag with one finger, pinch to resize
        PngOverlay(
            uri = overlayUri,
            visible = overlayVisible,
            centerX = overlayCx,
            centerY = overlayCy,
            widthFraction = overlayWidth,
            onTransformChanged = onOverlayTransformChanged
        )

        // Pro Broadcast Graphics & Framing Layers
        BroadcastSafeGuidesOverlay(visible = gridGuidesVisible)

        SceneSlateOverlay(
            scene = sceneMode,
            countdownSec = countdownSec,
            streamTitle = streamTitle
        )

        FocusReticleOverlay(focusOffset = focusOffset)

        LowerThirdBanner(
            visible = lowerThirdVisible,
            title = lowerThirdTitle,
            subtitle = lowerThirdSubtitle,
            accent = lowerThirdAccent,
            isLive = isLiveStreaming,
            hasTickerBelow = tickerVisible
        )

        ScrollingNewsTicker(
            visible = tickerVisible,
            text = tickerText,
            accent = lowerThirdAccent
        )

        // Camera shutter flash feedback on snapshot
        if (showShutterFlash) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.72f))
            )
        }

        // Persistent Always-On Tally Badges (ON AIR + REC timer)
        if (streamActive || isRecording) {
            val tallyInfinite = rememberInfiniteTransition(label = "tally")
            val tallyAlpha by tallyInfinite.animateFloat(
                initialValue = 1f,
                targetValue = 0.3f,
                animationSpec = infiniteRepeatable(
                    animation = tween(800, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "tally_alpha"
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = if (controlsVisible) 68.dp else 16.dp, start = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (streamActive) {
                    val isConn = liveStreamStatus == LiveStreamStatus.CONNECTING
                    val tallyText = if (isConn) {
                        "CONNECTING • ${streamingPlatform.shortLabel}..."
                    } else {
                        String.format(
                            "ON AIR • %s • %d kbps • %02d:%02d",
                            streamingPlatform.shortLabel,
                            streamBitrateKbps,
                            streamElapsedSec / 60,
                            streamElapsedSec % 60
                        )
                    }
                    Surface(
                        color = if (isConn) Color(0xFFD97706).copy(alpha = 0.92f) else Color(0xFFDC2626).copy(alpha = 0.92f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .clickable {
                                showStreamSheet = true
                                userTouchTimestamp = System.currentTimeMillis()
                            }
                            .testTag("player_on_air_tally")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = tallyAlpha))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tallyText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 10.sp
                                )
                            )
                        }
                    }
                }
                if (isRecording) {
                    Surface(
                        color = Color(0xFF0F172A).copy(alpha = 0.90f),
                        shape = RoundedCornerShape(999.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEF4444)),
                        modifier = Modifier
                            .clickable {
                                onToggleRecording()
                                userTouchTimestamp = System.currentTimeMillis()
                            }
                            .testTag("player_rec_tally")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEF4444).copy(alpha = tallyAlpha))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = String.format("REC %02d:%02d", recordingDurationSec / 60, recordingDurationSec % 60),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color.White,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                )
                            )
                        }
                    }
                }
            }
        }

        // Floating USB Capture Permission Prompt Card when a USB capture device is plugged in without permission
        if (isUsbAttached && !hasUsbPermission && !usbPromptDismissed) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF141928).copy(alpha = 0.96f)),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFFF59E0B)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 420.dp)
                    .testTag("usb_permission_card")
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF78350F)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Usb,
                            contentDescription = "USB Capture Device",
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "USB Capture Device Detected",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        ),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$attachedDeviceName is connected. Grant USB permission to switch from camera fallback to live HDMI capture.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = Color(0xFFCBD5E1),
                            fontSize = 12.sp
                        ),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            onRequestUsbPermission()
                            userTouchTimestamp = System.currentTimeMillis()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF2563EB),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("grant_usb_permission_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Usb,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Grant USB Permission",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            usbPromptDismissed = true
                            userTouchTimestamp = System.currentTimeMillis()
                        },
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF475569)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFCBD5E1)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("dismiss_usb_prompt_button")
                    ) {
                        Text("Later (Keep Using Camera)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Real-time HUD Performance Stats Overlay
        StatsOverlay(
            stats = stats,
            resolution = if (isUsbCaptureActive) {
                "${currentQualityMode.targetWidth}x${currentQualityMode.targetHeight}"
            } else {
                if (cameraLayout != CameraLayout.OFF && studioCameraState.isConcurrentSupported) {
                    "DUAL CAM: ${if (cameraFront) "FRONT+BACK" else "BACK+FRONT"}"
                } else {
                    "CAMERA: ${if (cameraFront) "FRONT" else "BACK"}"
                }
            },
            isVisible = isStatsOverlayVisible,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 16.dp, end = 16.dp)
        )

        // Top Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState())
                            .padding(end = 8.dp)
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("player_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Switch role / Home button
                        IconButton(
                            onClick = onNavigateToStart,
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("player_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Home,
                                contentDescription = "Switch role",
                                tint = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        // Current Mode Pill
                        Surface(
                            color = Color(0xFF1E293B).copy(alpha = 0.9f),
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isUsbCaptureActive) Color(0xFF3B82F6) else Color(0xFF10B981)
                            ),
                            modifier = Modifier
                                .clickable {
                                    if (isUsbCaptureActive) {
                                        showQualitySheet = true
                                        userTouchTimestamp = System.currentTimeMillis()
                                    } else {
                                        onFlipCamera()
                                        userTouchTimestamp = System.currentTimeMillis()
                                    }
                                }
                                .testTag("player_mode_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isUsbCaptureActive) Icons.Default.Videocam else Icons.Default.Cameraswitch,
                                    contentDescription = if (isUsbCaptureActive) "Quality mode" else "Flip Camera Lens",
                                    tint = if (isUsbCaptureActive) Color(0xFF60A5FA) else Color(0xFF34D399),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isUsbCaptureActive) currentQualityMode.label else "CAMERA: ${if (cameraFront) "FRONT" else "BACK"}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Persistent USB Capture / Grant USB Permission Status Pill
                        Surface(
                            color = when {
                                isUsbAttached && !hasUsbPermission -> Color(0xFF78350F).copy(alpha = 0.92f)
                                isUsbCaptureActive -> Color(0xFF065F46).copy(alpha = 0.92f)
                                else -> Color(0xFF1E293B).copy(alpha = 0.9f)
                            },
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                when {
                                    isUsbAttached && !hasUsbPermission -> Color(0xFFF59E0B)
                                    isUsbCaptureActive -> Color(0xFF10B981)
                                    else -> Color(0xFF60A5FA)
                                }
                            ),
                            modifier = Modifier
                                .clickable {
                                    if (isUsbAttached && !hasUsbPermission) {
                                        onRequestUsbPermission()
                                    } else {
                                        showUsbSheet = true
                                    }
                                    userTouchTimestamp = System.currentTimeMillis()
                                }
                                .testTag("player_usb_status_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Usb,
                                    contentDescription = "USB Capture Status",
                                    tint = when {
                                        isUsbAttached && !hasUsbPermission -> Color(0xFFFBBF24)
                                        isUsbCaptureActive -> Color(0xFF34D399)
                                        else -> Color(0xFF93C5FD)
                                    },
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        isUsbAttached && !hasUsbPermission -> "Grant USB"
                                        isUsbCaptureActive -> "USB HDMI"
                                        else -> "USB Capture"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Wireless Feed Server IP & PIN Pill
                        Surface(
                            color = Color(0xFF161B28).copy(alpha = 0.9f),
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isRemoteConnected) Color(0xFF10B981) else Color(0xFF475569)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = null,
                                    tint = if (isRemoteConnected) Color(0xFF34D399) else Color(0xFF94A3B8),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "$feedServerIp  PIN:$feedPin",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color(0xFFE2E8F0),
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                )
                            }
                        }
                    }

                    // Top Action Icons
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Fit/Fill quick button
                        IconButton(
                            onClick = {
                                onToggleScaleMode()
                                userTouchTimestamp = System.currentTimeMillis()
                            },
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("toggle_scale_mode_button")
                        ) {
                            Icon(
                                imageVector = if (scaleMode == ScaleMode.FIT) Icons.Default.AspectRatio else Icons.Default.FitScreen,
                                contentDescription = if (scaleMode == ScaleMode.FIT) "Fit Letterbox" else "Fill Screen",
                                tint = if (scaleMode == ScaleMode.FILL) Color(0xFF60A5FA) else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Camera layout cycling button
                        IconButton(
                            onClick = {
                                onCycleCameraLayout()
                                userTouchTimestamp = System.currentTimeMillis()
                            },
                            modifier = Modifier
                                .background(
                                    if (cameraLayout != CameraLayout.OFF) Color(0xFF1E3A8A).copy(alpha = 0.8f) else Color.Black.copy(alpha = 0.5f),
                                    CircleShape
                                )
                                .testTag("toggle_camera_layout_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PictureInPictureAlt,
                                contentDescription = "Camera layout: ${cameraLayout.label}",
                                tint = if (cameraLayout != CameraLayout.OFF) Color(0xFF93C5FD) else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Quick buttons for Size, Aspect Ratio, and Border when PiP is active
                        if (cameraLayout != CameraLayout.OFF && !cameraLayout.isSplit && cameraLayout != CameraLayout.FULL_SCREEN) {
                            IconButton(
                                onClick = {
                                    onCycleCameraPipSize()
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                    .testTag("toggle_camera_pip_size_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PhotoSizeSelectLarge,
                                    contentDescription = "PiP size: ${cameraPipSize.label}",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    onCycleCameraAspectRatio()
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                    .testTag("toggle_camera_aspect_ratio_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Crop,
                                    contentDescription = "Aspect ratio: ${cameraAspectRatio.label}",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    onToggleCameraBorder()
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                modifier = Modifier
                                    .background(
                                        if (cameraBorder) Color(0xFF1E3A8A).copy(alpha = 0.8f) else Color.Black.copy(alpha = 0.5f),
                                        CircleShape
                                    )
                                    .testTag("toggle_camera_border_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BorderStyle,
                                    contentDescription = if (cameraBorder) "Border: ON" else "Border: OFF",
                                    tint = if (cameraBorder) Color(0xFF93C5FD) else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Camera settings sheet button
                        if (cameraLayout != CameraLayout.OFF) {
                            IconButton(
                                onClick = {
                                    showCameraSheet = true
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                    .testTag("open_camera_settings_sheet_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Camera settings",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Flip camera button (shown when layout is not OFF)
                        if (cameraLayout != CameraLayout.OFF) {
                            IconButton(
                                onClick = {
                                    onFlipCamera()
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                    .testTag("flip_camera_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Cameraswitch,
                                    contentDescription = if (cameraFront) "Front camera" else "Back camera",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Choose the PNG overlay image
                        IconButton(
                            onClick = {
                                showOverlaySheet = true
                                userTouchTimestamp = System.currentTimeMillis()
                            },
                            modifier = Modifier
                                .background(
                                    if (overlayVisible && overlayUri != null) Color(0xFF1E3A8A).copy(alpha = 0.8f) else Color.Black.copy(alpha = 0.5f),
                                    CircleShape
                                )
                                .testTag("pick_overlay_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Layers,
                                contentDescription = "Stream Overlay & Watermark",
                                tint = if (overlayVisible && overlayUri != null) Color(0xFF93C5FD) else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Performance HUD dynamic toggle
                        IconButton(
                            onClick = {
                                onToggleStatsOverlay()
                                userTouchTimestamp = System.currentTimeMillis()
                            },
                            modifier = Modifier
                                .background(
                                    if (isStatsOverlayVisible) Color(0xFF1E3A8A).copy(alpha = 0.8f) else Color.Black.copy(alpha = 0.5f),
                                    CircleShape
                                )
                                .testTag("toggle_stats_hud_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.BarChart,
                                contentDescription = "Performance HUD",
                                tint = if (isStatsOverlayVisible) Color(0xFF93C5FD) else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Audio mute quick toggle
                        IconButton(
                            onClick = {
                                onToggleAudioMute()
                                userTouchTimestamp = System.currentTimeMillis()
                            },
                            modifier = Modifier
                                .background(
                                    if (isAudioMuted) Color(0xFF7F1D1D).copy(alpha = 0.8f) else Color.Black.copy(alpha = 0.5f),
                                    CircleShape
                                )
                                .testTag("player_mute_toggle")
                        ) {
                            Icon(
                                imageVector = if (isAudioMuted) Icons.Default.VolumeMute else Icons.Default.VolumeUp,
                                contentDescription = if (isAudioMuted) "Unmute Audio" else "Mute Audio",
                                tint = if (isAudioMuted) Color(0xFFFCA5A5) else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Surface(
                        color = Color(0xFF1E2232).copy(alpha = 0.95f),
                        shape = RoundedCornerShape(24.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF334155)),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // USB Capture / Grant USB Permission pill
                            ControlBarPill(
                                icon = Icons.Default.Usb,
                                label = when {
                                    isUsbAttached && !hasUsbPermission -> "GRANT USB"
                                    isUsbCaptureActive -> "USB HDMI"
                                    else -> "USB"
                                },
                                isActive = isUsbCaptureActive,
                                isAttention = isUsbAttached && !hasUsbPermission,
                                onClick = {
                                    if (isUsbAttached && !hasUsbPermission) {
                                        onRequestUsbPermission()
                                    } else {
                                        showUsbSheet = true
                                    }
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_usb_capture_button"
                            )

                            // GO LIVE / ON AIR pill (opens YouTube & Streaming Sites RTMP setup sheet)
                            ControlBarPill(
                                icon = Icons.Default.BroadcastOnPersonal,
                                label = when (liveStreamStatus) {
                                    LiveStreamStatus.LIVE -> "ON AIR"
                                    LiveStreamStatus.CONNECTING -> "CONN..."
                                    else -> "GO LIVE"
                                },
                                isActive = liveStreamStatus == LiveStreamStatus.CONNECTING,
                                isWarning = liveStreamStatus == LiveStreamStatus.LIVE,
                                onClick = {
                                    showStreamSheet = true
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_go_live_toggle"
                            )

                            // Screen + Audio Recording pill
                            ControlBarPill(
                                icon = if (isRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                                label = if (isRecording) {
                                    String.format("%02d:%02d", recordingDurationSec / 60, recordingDurationSec % 60)
                                } else {
                                    "REC"
                                },
                                isWarning = isRecording,
                                onClick = {
                                    onToggleRecording()
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_record_toggle"
                            )

                            // Broadcast Studio Graphics (Scenes, Lower Thirds, Ticker, Color Look)
                            ControlBarPill(
                                icon = Icons.Default.AutoAwesome,
                                label = "GFX",
                                isActive = lowerThirdVisible || tickerVisible || gridGuidesVisible || sceneMode != SceneSlateMode.LIVE || colorLook != CameraColorLook.NATURAL,
                                onClick = {
                                    showBroadcastSheet = true
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_broadcast_gfx_toggle"
                            )

                            // 1-Tap Freeze-Frame Snapshot pill
                            ControlBarPill(
                                icon = Icons.Default.PhotoCamera,
                                label = "SNAP",
                                onClick = {
                                    onTriggerSnapshot()
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_snapshot_button"
                            )

                            // Quality / Camera Lens button
                            ControlBarPill(
                                icon = if (isUsbCaptureActive) Icons.Default.Videocam else Icons.Default.Cameraswitch,
                                label = if (isUsbCaptureActive) currentQualityMode.id.uppercase() else if (cameraFront) "FRONT" else "BACK",
                                onClick = {
                                    if (isUsbCaptureActive) {
                                        showQualitySheet = true
                                        userTouchTimestamp = System.currentTimeMillis()
                                    } else {
                                        onFlipCamera()
                                        userTouchTimestamp = System.currentTimeMillis()
                                    }
                                },
                                tag = "open_quality_sheet_button"
                            )

                            // Camera & Pro Optics settings pill
                            ControlBarPill(
                                icon = Icons.Default.CameraAlt,
                                label = if (isUsbCaptureActive) {
                                    when (cameraLayout) {
                                        CameraLayout.OFF -> "CAM OFF"
                                        CameraLayout.FULL_SCREEN -> "CAM FULL"
                                        else -> "CAM ${cameraPipSize.label.uppercase()} ${cameraAspectRatio.label}"
                                    }
                                } else {
                                    when (cameraLayout) {
                                        CameraLayout.OFF -> "PIP OFF"
                                        CameraLayout.FULL_SCREEN -> "PIP FULL"
                                        else -> "PIP (${if (!cameraFront) "FRONT" else "BACK"})"
                                    }
                                },
                                isActive = cameraLayout != CameraLayout.OFF,
                                onClick = {
                                    showCameraSheet = true
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_camera_settings_toggle"
                            )

                            // Overlay pill
                            ControlBarPill(
                                icon = Icons.Default.Layers,
                                label = when {
                                    overlayUri == null -> "+ OVERLAY"
                                    overlayVisible -> "OVERLAY ON"
                                    else -> "OVERLAY OFF"
                                },
                                isActive = overlayVisible && overlayUri != null,
                                onClick = {
                                    showOverlaySheet = true
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_overlay_settings_toggle"
                            )

                            // Audio button
                            ControlBarPill(
                                icon = Icons.Default.Headphones,
                                label = if (isAudioMuted) "MUTED" else "${(audioVolume * 100).toInt()}%",
                                isWarning = isAudioMuted,
                                onClick = {
                                    showAudioSheet = true
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "open_audio_sheet_button"
                            )

                            // Fit / Fill toggle button
                            ControlBarPill(
                                icon = if (scaleMode == ScaleMode.FIT) Icons.Default.AspectRatio else Icons.Default.FitScreen,
                                label = if (scaleMode == ScaleMode.FIT) "FIT" else "FILL",
                                isActive = scaleMode == ScaleMode.FILL,
                                onClick = {
                                    onToggleScaleMode()
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_fit_fill_toggle"
                            )

                            // Stats HUD toggle button
                            ControlBarPill(
                                icon = Icons.Default.BarChart,
                                label = if (isStatsOverlayVisible) "HUD ON" else "HUD OFF",
                                isActive = isStatsOverlayVisible,
                                onClick = {
                                    onToggleStatsOverlay()
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_stats_toggle"
                            )
                        }
                    }
                }
            }
        }

        // Acoustic Feedback / Howl-round Alert Dialog
        if (feedbackWarningVisible) {
            AlertDialog(
                onDismissRequest = onDismissFeedbackWarning,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = {
                    Text("Acoustic Feedback Detected")
                },
                text = {
                    Text("Anti-feedback protection was triggered. Audio output has been muted automatically to prevent speaker howling.")
                },
                confirmButton = {
                    Button(
                        onClick = onDismissFeedbackWarning,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                    ) {
                        Text("Understood")
                    }
                },
                containerColor = Color(0xFF1E2232),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFCBD5E1)
            )
        }

        // Quality Sheet
        if (showQualitySheet) {
            QualitySelectorSheet(
                modes = supportedQualityModes,
                currentMode = currentQualityMode,
                stats = stats,
                onSelectMode = { newMode ->
                    onSelectQualityMode(newMode)
                },
                onDismiss = {
                    showQualitySheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }

        // Audio Sheet with Local Monitor toggle
        if (showAudioSheet) {
            AudioControlsSheet(
                devices = availableAudioDevices,
                selectedDevice = selectedAudioDevice,
                volume = audioVolume,
                isMuted = isAudioMuted,
                localMonitorEnabled = localMonitorEnabled,
                onSelectDevice = onSelectAudioDevice,
                onVolumeChange = onAudioVolumeChange,
                onToggleMute = onToggleAudioMute,
                onToggleLocalMonitor = onToggleLocalMonitor,
                onDismiss = {
                    showAudioSheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }

        // Camera Settings Sheet (with Pro Optics)
        if (showCameraSheet) {
            CameraSettingsSheet(
                cameraLayout = cameraLayout,
                cameraPipSize = cameraPipSize,
                cameraAspectRatio = cameraAspectRatio,
                cameraBorder = cameraBorder,
                cameraFront = cameraFront,
                hasUsbCapture = isUsbCaptureActive,
                isCameraOnly = isCameraOnly,
                zoomRatio = studioCameraState.zoomRatio,
                minZoomRatio = studioCameraState.minZoomRatio,
                maxZoomRatio = studioCameraState.maxZoomRatio,
                exposureIndex = studioCameraState.exposureIndex,
                minExposureIndex = studioCameraState.minExposureIndex,
                maxExposureIndex = studioCameraState.maxExposureIndex,
                torchEnabled = studioCameraState.torchEnabled,
                hasFlashUnit = studioCameraState.hasFlashUnit,
                colorLook = colorLook,
                onSelectLayout = onSelectCameraLayout,
                onSelectSize = onSelectCameraPipSize,
                onSelectAspectRatio = onSelectCameraAspectRatio,
                onToggleBorder = { onToggleCameraBorder() },
                onFlipCamera = onFlipCamera,
                onZoomChange = { studioCameraState.setZoom(it) },
                onExposureChange = { studioCameraState.setExposure(it) },
                onToggleTorch = { studioCameraState.setTorch(it) },
                onSelectColorLook = onSelectColorLook,
                onDismiss = {
                    showCameraSheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }

        // Overlay Settings Sheet
        if (showOverlaySheet) {
            OverlaySettingsSheet(
                overlayUri = overlayUri,
                overlayVisible = overlayVisible,
                onPickOverlay = onPickOverlay,
                onToggleOverlay = onToggleOverlay,
                onResetPosition = onResetOverlayPosition,
                onClearOverlay = onClearOverlay,
                onDismiss = {
                    showOverlaySheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }

        // Broadcast Studio Graphics Sheet (Scenes, Lower Thirds, Ticker, Color Look, Guides)
        if (showBroadcastSheet) {
            BroadcastStudioSheet(
                sceneMode = sceneMode,
                countdownSec = countdownSec,
                lowerThirdVisible = lowerThirdVisible,
                lowerThirdTitle = lowerThirdTitle,
                lowerThirdSubtitle = lowerThirdSubtitle,
                lowerThirdAccent = lowerThirdAccent,
                tickerVisible = tickerVisible,
                tickerText = tickerText,
                gridGuidesVisible = gridGuidesVisible,
                colorLook = colorLook,
                onSelectScene = onSelectScene,
                onSetCountdownMinutes = onSetCountdownMinutes,
                onToggleLowerThird = onToggleLowerThird,
                onUpdateLowerThirdTitle = onUpdateLowerThirdTitle,
                onUpdateLowerThirdSubtitle = onUpdateLowerThirdSubtitle,
                onSelectLowerThirdAccent = onSelectLowerThirdAccent,
                onToggleTicker = onToggleTicker,
                onUpdateTickerText = onUpdateTickerText,
                onToggleGridGuides = onToggleGridGuides,
                onSelectColorLook = onSelectColorLook,
                onDismiss = {
                    showBroadcastSheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }

        // YouTube Live & Popular Streaming Sites RTMP/RTMPS Sheet
        if (showStreamSheet) {
            StreamDestinationSheet(
                liveStreamStatus = liveStreamStatus,
                selectedPlatform = streamingPlatform,
                serverUrl = streamServerUrl,
                streamKey = streamKey,
                streamPreset = streamPreset,
                bitrateKbps = streamBitrateKbps,
                elapsedSec = streamElapsedSec,
                streamError = streamError,
                onSelectPlatform = onSelectStreamingPlatform,
                onServerUrlChange = onUpdateStreamServerUrl,
                onStreamKeyChange = onUpdateStreamKey,
                onSelectPreset = onSelectStreamPreset,
                onClearError = onClearStreamError,
                onToggleBroadcast = onToggleLiveStream,
                onDismiss = {
                    showStreamSheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }

        // USB HDMI Capture & Permission Sheet
        if (showUsbSheet) {
            UsbCaptureSheet(
                attachedDeviceName = attachedDeviceName,
                deviceVendorId = attachedDeviceVendorId,
                deviceProductId = attachedDeviceProductId,
                hasUsbPermission = hasUsbPermission,
                qualityLabel = currentQualityMode.label,
                onRequestUsbPermission = onRequestUsbPermission,
                onScanUsbDevices = onScanUsbDevices,
                onOpenQualitySettings = {
                    showQualitySheet = true
                    userTouchTimestamp = System.currentTimeMillis()
                },
                onOpenFullSetupScreen = onOpenUsbSetupScreen,
                onDismiss = {
                    showUsbSheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }
    }
}

@Composable
private fun ControlBarPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isActive: Boolean = false,
    isWarning: Boolean = false,
    isAttention: Boolean = false,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        color = when {
            isWarning -> Color(0xFF7F1D1D).copy(alpha = 0.8f)
            isAttention -> Color(0xFF78350F).copy(alpha = 0.9f)
            isActive -> Color(0xFF2563EB).copy(alpha = 0.8f)
            else -> Color(0xFF0F172A).copy(alpha = 0.7f)
        },
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            when {
                isAttention -> Color(0xFFF59E0B)
                isActive -> Color(0xFF60A5FA)
                else -> Color(0xFF334155)
            }
        ),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    isWarning -> Color(0xFFFCA5A5)
                    isAttention -> Color(0xFFFCD34D)
                    isActive -> Color(0xFF93C5FD)
                    else -> Color(0xFFCBD5E1)
                },
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontSize = 11.sp
                )
            )
        }
    }
}
