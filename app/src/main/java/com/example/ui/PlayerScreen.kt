package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BorderStyle
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.ViewAgenda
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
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
import com.example.capture.UvcCaptureEngine
import com.example.player.ColorGradePreset
import com.example.player.MjpegPlayer
import com.example.player.PlayerStats
import com.example.player.ScaleMode
import com.example.player.UpscaleMode
import com.example.player.UpscalerAlgorithm
import com.example.player.VideoEnhancementConfig
import com.example.studio.BackdropConfig
import com.example.studio.SceneRepository
import com.example.studio.StreamConfig
import com.example.studio.StreamPlatformPreset
import com.example.studio.StudioOutputStatus
import com.example.studio.StudioSceneStore
import com.example.studio.TextOverlayConfig
import kotlinx.coroutines.delay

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
    attachedDeviceName: String? = null,
    hasUsbPermission: Boolean = false,
    attachedDeviceVendorId: Int? = null,
    attachedDeviceProductId: Int? = null,
    onRequestUsbPermission: () -> Unit = {},
    onScanUsbDevices: () -> Unit = {},
    onOpenUsbSetupScreen: () -> Unit = {},
    onNavigateToStart: () -> Unit = {},
    videoEnhancement: VideoEnhancementConfig = VideoEnhancementConfig(),
    onSetVideoEnhancementEnabled: (Boolean) -> Unit = {},
    onSetVideoNoiseReduction: (Float) -> Unit = {},
    onSetVideoTemporalDenoise: (Boolean) -> Unit = {},
    onSetVideoSharpening: (Float) -> Unit = {},
    onSelectVideoUpscaleMode: (UpscaleMode) -> Unit = {},
    onSetVideoForceAspect43: (Boolean) -> Unit = {},
    onSelectVideoUpscalerAlgorithm: (UpscalerAlgorithm) -> Unit = {},
    onSetVideoCompositeCleanup: (Float) -> Unit = {},
    onSetVideoDebanding: (Float) -> Unit = {},
    onSelectVideoColorGradePreset: (ColorGradePreset) -> Unit = {},
    onSetVideoBlackLevelExpand: (Float) -> Unit = {},
    onSetVideoContrast: (Float) -> Unit = {},
    onSetVideoVibrance: (Float) -> Unit = {},
    onSetVideoWarmth: (Float) -> Unit = {},
    onSetVideoScanlines: (Float) -> Unit = {},
    onResetVideoEnhancement: () -> Unit = {},
    hasAudioPermission: Boolean = true,
    onRequestAudioPermission: () -> Unit = {},
    onRefreshAudioDevices: () -> Unit = {},
    sceneStore: StudioSceneStore = SceneRepository.defaultStore(),
    onSelectScene: (String) -> Unit = {},
    onCreateScene: (String) -> Unit = {},
    onRenameScene: (String, String) -> Unit = { _, _ -> },
    onDuplicateScene: (String) -> Unit = {},
    onDeleteScene: (String) -> Unit = {},
    onToggleHdmiSource: (Boolean) -> Unit = {},
    onPickLogoOverlay: () -> Unit = {},
    onToggleLogoOverlay: () -> Unit = {},
    onLogoOverlayTransformChanged: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onClearLogoOverlay: () -> Unit = {},
    onUpdateTextOverlay: (TextOverlayConfig) -> Unit = {},
    onUpdateBackdrop: (BackdropConfig) -> Unit = {},
    outputStatus: StudioOutputStatus = StudioOutputStatus(),
    streamConfig: StreamConfig = StreamConfig(),
    onToggleRecording: () -> Unit = {},
    onUpdateStreamPlatform: (StreamPlatformPreset) -> Unit = {},
    onUpdateStreamServerUrl: (String) -> Unit = {},
    onUpdateStreamKey: (String) -> Unit = {},
    onUpdateStreamBitrate: (Int) -> Unit = {},
    onUpdateStreamFps: (Int) -> Unit = {},
    onStartStreaming: () -> Unit = {},
    onStopStreaming: () -> Unit = {},
    isProgramFullscreen: Boolean = false,
    onToggleProgramFullscreen: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    var localAudioPermission by remember(hasAudioPermission) {
        mutableStateOf(hasAudioPermission)
    }

    val requestCameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    val requestAudioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        localAudioPermission = isGranted
        if (isGranted) {
            onRefreshAudioDevices()
        }
    }

    var usbPromptDismissed by remember(attachedDeviceName, hasUsbPermission) { mutableStateOf(false) }

    val isUsbAttached = attachedDeviceName != null
    val isUsbCaptureActive = isUsbAttached && hasUsbPermission
    val isCaptureCardPrimary = isUsbCaptureActive || (isUsbAttached && !usbPromptDismissed)

    val studioCameraState = rememberStudioCameraState(
        hasUsbCapture = isCaptureCardPrimary,
        mainFront = cameraFront,
        cameraLayout = if (isCaptureCardPrimary && !isUsbCaptureActive) CameraLayout.OFF else cameraLayout,
        hasCameraPermission = hasCameraPermission
    )

    LaunchedEffect(isCaptureCardPrimary, cameraLayout) {
        if (!hasCameraPermission && (!isCaptureCardPrimary || cameraLayout != CameraLayout.OFF)) {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Controls visibility with 4-second auto-hide
    var controlsVisible by remember { mutableStateOf(true) }
    var userTouchTimestamp by remember { mutableStateOf(System.currentTimeMillis()) }

    var showQualitySheet by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showCameraSheet by remember { mutableStateOf(false) }
    var showOverlaySheet by remember { mutableStateOf(false) }
    var showUsbSheet by remember { mutableStateOf(false) }
    var showScenesSheet by remember { mutableStateOf(false) }
    var showSourcesSheet by remember { mutableStateOf(false) }
    var showStreamSheet by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showQualitySheet -> showQualitySheet = false
            showAudioSheet -> showAudioSheet = false
            showCameraSheet -> showCameraSheet = false
            showOverlaySheet -> showOverlaySheet = false
            showUsbSheet -> showUsbSheet = false
            showScenesSheet -> showScenesSheet = false
            showSourcesSheet -> showSourcesSheet = false
            showStreamSheet -> showStreamSheet = false
            isProgramFullscreen -> onToggleProgramFullscreen()
            else -> onNavigateBack()
        }
    }

    val activeScene = sceneStore.activeScene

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
        showUsbSheet,
        showScenesSheet,
        showSourcesSheet,
        showStreamSheet
    ) {
        if (controlsVisible && !showQualitySheet && !showAudioSheet && !showCameraSheet &&
            !showOverlaySheet && !showUsbSheet && !showScenesSheet && !showSourcesSheet && !showStreamSheet
        ) {
            delay(4000L)
            controlsVisible = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures {
                    controlsVisible = !controlsVisible
                    userTouchTimestamp = System.currentTimeMillis()
                }
            }
    ) {
        // 1. Primary Full-Screen View:
        // - If active scene uses a Backdrop and hides HDMI (or backdrop replaces video), render SceneBackdropLayer
        // - If USB capture card is connected AND USB permission is granted: SurfaceView for MjpegPlayer (always primary)
        // - If USB capture card is detected and awaiting permission: dark capture standby view
        // - Otherwise (no capture card, or user explicitly dismissed USB prompt): Main Camera FULL SCREEN
        if (!activeScene.hdmiEnabled && activeScene.backdrop.enabled) {
            SceneBackdropLayer(
                backdrop = activeScene.backdrop,
                isLiveStreaming = outputStatus.isStreaming,
                isRecording = outputStatus.isRecording,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isUsbCaptureActive && activeScene.hdmiEnabled) {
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

            key(videoEnhancement.enabled) {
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
        } else if (isCaptureCardPrimary) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0F1D))
                    .testTag("usb_primary_standby_view")
            )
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
                    factory = {
                        (studioCameraState.primaryPreviewView.parent as? android.view.ViewGroup)?.removeView(studioCameraState.primaryPreviewView)
                        studioCameraState.primaryPreviewView
                    },
                    modifier = mainCameraModifier.testTag("main_camera_preview")
                )
            }
        }

        // 2. Secondary PiP View:
        // - In USB active mode: PiP displays the selected camera (cameraFront), never overriding primary USB full screen
        // - In Camera fallback mode: If user opts for PiP, PiP displays the OPPOSITE camera (!cameraFront)!
        val showPip = if (isCaptureCardPrimary) {
            isUsbCaptureActive && cameraLayout != CameraLayout.OFF && cameraLayout != CameraLayout.FULL_SCREEN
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
                        factory = {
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
                            factory = {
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

        // Optional Channel Logo Badge overlay
        PngOverlay(
            uri = activeScene.logoOverlay.uri,
            visible = activeScene.logoOverlay.enabled,
            centerX = activeScene.logoOverlay.cx,
            centerY = activeScene.logoOverlay.cy,
            widthFraction = activeScene.logoOverlay.widthFraction,
            onTransformChanged = onLogoOverlayTransformChanged
        )

        // Broadcast Text / Lower-Third Overlay
        TextLowerThirdOverlay(overlay = activeScene.textOverlay)

        // Real-time HUD Performance Stats Overlay (hidden in clean Program Fullscreen mode)
        StatsOverlay(
            stats = stats,
            resolution = when {
                isUsbCaptureActive -> "${currentQualityMode.targetWidth}x${currentQualityMode.targetHeight}"
                isCaptureCardPrimary -> "USB CAPTURE"
                cameraLayout != CameraLayout.OFF && studioCameraState.isConcurrentSupported ->
                    "DUAL CAM: ${if (cameraFront) "FRONT+BACK" else "BACK+FRONT"}"
                else -> "CAMERA: ${if (cameraFront) "FRONT" else "BACK"}"
            },
            isVisible = isStatsOverlayVisible && !isProgramFullscreen,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 16.dp, end = 16.dp)
        )

        // Minimal exit-fullscreen pill when user enters clean Fullscreen Program Output mode
        AnimatedVisibility(
            visible = isProgramFullscreen && controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(16.dp)
        ) {
            Surface(
                color = Color(0xFF0F172A).copy(alpha = 0.85f),
                shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF60A5FA)),
                modifier = Modifier
                    .clickable {
                        onToggleProgramFullscreen()
                        userTouchTimestamp = System.currentTimeMillis()
                    }
                    .testTag("exit_program_fullscreen_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.FullscreenExit,
                        contentDescription = "Exit Program Fullscreen",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${activeScene.name} • Show Studio",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Top Controls Overlay (hidden during Program Fullscreen mode)
        AnimatedVisibility(
            visible = controlsVisible && !isProgramFullscreen,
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
                    verticalAlignment = Alignment.CenterVertically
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

                    Spacer(modifier = Modifier.width(6.dp))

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

                    Spacer(modifier = Modifier.width(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState())
                            .padding(end = 6.dp)
                    ) {
                        // Current Mode Pill
                        Surface(
                            color = Color(0xFF1E293B).copy(alpha = 0.9f),
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                when {
                                    isUsbCaptureActive -> Color(0xFF3B82F6)
                                    isCaptureCardPrimary -> Color(0xFFF59E0B)
                                    else -> Color(0xFF10B981)
                                }
                            ),
                            modifier = Modifier
                                .clickable {
                                    when {
                                        isUsbCaptureActive -> showQualitySheet = true
                                        isCaptureCardPrimary -> onRequestUsbPermission()
                                        else -> onFlipCamera()
                                    }
                                    userTouchTimestamp = System.currentTimeMillis()
                                }
                                .testTag("player_mode_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when {
                                        isUsbCaptureActive -> Icons.Default.Videocam
                                        isCaptureCardPrimary -> Icons.Default.Usb
                                        else -> Icons.Default.Cameraswitch
                                    },
                                    contentDescription = when {
                                        isUsbCaptureActive -> "Quality mode"
                                        isCaptureCardPrimary -> "Grant USB Permission"
                                        else -> "Flip Camera Lens"
                                    },
                                    tint = when {
                                        isUsbCaptureActive -> Color(0xFF60A5FA)
                                        isCaptureCardPrimary -> Color(0xFFFBBF24)
                                        else -> Color(0xFF34D399)
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        isUsbCaptureActive -> currentQualityMode.label
                                        isCaptureCardPrimary -> "USB CAPTURE"
                                        else -> "CAMERA: ${if (cameraFront) "FRONT" else "BACK"}"
                                    },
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

                        if (outputStatus.isStreaming) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = Color(0xFF991B1B),
                                shape = RoundedCornerShape(20.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF87171)),
                                modifier = Modifier.testTag("top_live_indicator")
                            ) {
                                Text(
                                    text = "LIVE",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }

                        if (outputStatus.isRecording) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = Color(0xFF78350F),
                                shape = RoundedCornerShape(20.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFBBF24)),
                                modifier = Modifier.testTag("top_rec_indicator")
                            ) {
                                Text(
                                    text = String.format("REC %02d:%02d", outputStatus.recordingDurationSec / 60, outputStatus.recordingDurationSec % 60),
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))

                        // Top Action Icons (in the same scrollable strip so they never squash left nav)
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

                        Spacer(modifier = Modifier.width(2.dp))
                    }

                    // Clean Fullscreen Program Output toggle (always pinned on right)
                    IconButton(
                        onClick = {
                            onToggleProgramFullscreen()
                            userTouchTimestamp = System.currentTimeMillis()
                        },
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .testTag("toggle_program_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fullscreen,
                            contentDescription = "Fullscreen Program Output",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Bottom Controls Overlay (OBS-style Scene Strip + Studio Control Dock)
        AnimatedVisibility(
            visible = controlsVisible && !isProgramFullscreen,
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
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Quick Scene Switcher Strip (OBS-inspired)
                    Surface(
                        color = Color(0xFF0F172A).copy(alpha = 0.9f),
                        shape = RoundedCornerShape(18.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1E293B))
                    ) {
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            sceneStore.scenes.forEach { scene ->
                                val selected = scene.id == activeScene.id
                                Surface(
                                    color = if (selected) Color(0xFF2563EB) else Color(0xFF1E293B),
                                    shape = RoundedCornerShape(12.dp),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (selected) Color(0xFF93C5FD) else Color(0xFF334155)
                                    ),
                                    modifier = Modifier
                                        .clickable {
                                            onSelectScene(scene.id)
                                            userTouchTimestamp = System.currentTimeMillis()
                                        }
                                        .testTag("scene_strip_${scene.id}")
                                ) {
                                    Text(
                                        text = scene.name,
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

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
                            // Scenes Manager button
                            ControlBarPill(
                                icon = Icons.Default.ViewAgenda,
                                label = "SCENES",
                                isActive = showScenesSheet,
                                onClick = {
                                    showScenesSheet = true
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_scenes_button"
                            )

                            // Sources Manager button
                            ControlBarPill(
                                icon = Icons.Default.Tv,
                                label = "SOURCES",
                                isActive = showSourcesSheet,
                                onClick = {
                                    showSourcesSheet = true
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_sources_button"
                            )

                            // Recording pill with timer
                            val recMin = outputStatus.recordingDurationSec / 60
                            val recSec = outputStatus.recordingDurationSec % 60
                            ControlBarPill(
                                icon = if (outputStatus.isRecording) Icons.Default.Stop else Icons.Default.RadioButtonChecked,
                                label = if (outputStatus.isRecording) {
                                    String.format("REC %02d:%02d", recMin, recSec)
                                } else "REC",
                                isWarning = outputStatus.isRecording,
                                onClick = {
                                    onToggleRecording()
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_record_button"
                            )

                            // Live Stream / Platform destination pill
                            ControlBarPill(
                                icon = Icons.Default.LiveTv,
                                label = if (outputStatus.isStreaming) "LIVE" else "STREAM",
                                isWarning = outputStatus.isStreaming,
                                onClick = {
                                    showStreamSheet = true
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "bar_stream_button"
                            )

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

                            // Quality / Video Enhancement / Camera Lens button
                            ControlBarPill(
                                icon = if (isCaptureCardPrimary) Icons.Default.Videocam else Icons.Default.Cameraswitch,
                                label = when {
                                    isUsbCaptureActive && videoEnhancement.enabled ->
                                        "${currentQualityMode.id.uppercase()} · SD+"
                                    isCaptureCardPrimary -> currentQualityMode.id.uppercase()
                                    cameraFront -> "FRONT"
                                    else -> "BACK"
                                },
                                isActive = isUsbCaptureActive && videoEnhancement.enabled,
                                onClick = {
                                    when {
                                        isUsbCaptureActive -> showQualitySheet = true
                                        isCaptureCardPrimary -> onRequestUsbPermission()
                                        else -> onFlipCamera()
                                    }
                                    userTouchTimestamp = System.currentTimeMillis()
                                },
                                tag = "open_quality_sheet_button"
                            )

                            // Camera PiP settings pill
                            ControlBarPill(
                                icon = Icons.Default.CameraAlt,
                                label = if (isCaptureCardPrimary) {
                                    when (cameraLayout) {
                                        CameraLayout.OFF, CameraLayout.FULL_SCREEN -> "CAM OFF"
                                        else -> "CAM ${cameraPipSize.label.uppercase()} ${cameraAspectRatio.label}"
                                    }
                                } else {
                                    when (cameraLayout) {
                                        CameraLayout.OFF -> "PIP OFF"
                                        CameraLayout.FULL_SCREEN -> "PIP FULL"
                                        else -> "PIP (${if (!cameraFront) "FRONT" else "BACK"})"
                                    }
                                },
                                isActive = if (isCaptureCardPrimary) {
                                    cameraLayout != CameraLayout.OFF && cameraLayout != CameraLayout.FULL_SCREEN
                                } else {
                                    cameraLayout != CameraLayout.OFF
                                },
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
                                label = when {
                                    !localAudioPermission -> "AUDIO PERM"
                                    isAudioMuted -> "MUTED"
                                    !localMonitorEnabled -> "MON OFF"
                                    else -> "${(audioVolume * 100).toInt()}%"
                                },
                                isWarning = isAudioMuted || !localMonitorEnabled,
                                isAttention = !localAudioPermission,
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
                        text = "$attachedDeviceName is connected. Grant USB permission to show your capture card full screen.",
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

        // Quality & SD Video Enhancement Sheet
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
                },
                videoEnhancement = videoEnhancement,
                onSetEnhancementEnabled = onSetVideoEnhancementEnabled,
                onSetNoiseReduction = onSetVideoNoiseReduction,
                onSetTemporalDenoise = onSetVideoTemporalDenoise,
                onSetSharpening = onSetVideoSharpening,
                onSelectUpscaleMode = onSelectVideoUpscaleMode,
                onSetForceAspect43 = onSetVideoForceAspect43,
                onSelectUpscalerAlgorithm = onSelectVideoUpscalerAlgorithm,
                onSetCompositeCleanup = onSetVideoCompositeCleanup,
                onSetDebanding = onSetVideoDebanding,
                onSelectColorGradePreset = onSelectVideoColorGradePreset,
                onSetBlackLevelExpand = onSetVideoBlackLevelExpand,
                onSetContrast = onSetVideoContrast,
                onSetVibrance = onSetVideoVibrance,
                onSetWarmth = onSetVideoWarmth,
                onSetScanlines = onSetVideoScanlines,
                onResetEnhancement = onResetVideoEnhancement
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
                hasAudioPermission = localAudioPermission,
                onSelectDevice = onSelectAudioDevice,
                onVolumeChange = onAudioVolumeChange,
                onToggleMute = onToggleAudioMute,
                onToggleLocalMonitor = onToggleLocalMonitor,
                onRequestAudioPermission = {
                    requestAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    onRequestAudioPermission()
                },
                onRefreshAudioDevices = onRefreshAudioDevices,
                onDismiss = {
                    showAudioSheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }

        // Camera Settings Sheet
        if (showCameraSheet) {
            CameraSettingsSheet(
                cameraLayout = cameraLayout,
                cameraPipSize = cameraPipSize,
                cameraAspectRatio = cameraAspectRatio,
                cameraBorder = cameraBorder,
                cameraFront = cameraFront,
                hasUsbCapture = isCaptureCardPrimary,
                onSelectLayout = onSelectCameraLayout,
                onSelectSize = onSelectCameraPipSize,
                onSelectAspectRatio = onSelectCameraAspectRatio,
                onToggleBorder = { onToggleCameraBorder() },
                onFlipCamera = onFlipCamera,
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

        // Scenes Manager Sheet (OBS workflow)
        if (showScenesSheet) {
            ScenesManagerSheet(
                scenes = sceneStore.scenes,
                activeSceneId = sceneStore.activeSceneId,
                onSelectScene = { id ->
                    onSelectScene(id)
                    showScenesSheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                },
                onCreateScene = onCreateScene,
                onRenameScene = onRenameScene,
                onDuplicateScene = onDuplicateScene,
                onDeleteScene = onDeleteScene,
                onDismiss = {
                    showScenesSheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }

        // Sources Manager Sheet for Active Scene
        if (showSourcesSheet) {
            SourcesManagerSheet(
                scene = activeScene,
                hasUsbAttached = isUsbAttached,
                onToggleHdmi = onToggleHdmiSource,
                onToggleCamera = onCycleCameraLayout,
                onOpenCameraSheet = {
                    showSourcesSheet = false
                    showCameraSheet = true
                },
                onTogglePngOverlay = onToggleOverlay,
                onPickPngOverlay = onPickOverlay,
                onToggleLogoOverlay = onToggleLogoOverlay,
                onPickLogoOverlay = onPickLogoOverlay,
                onClearLogoOverlay = onClearLogoOverlay,
                onUpdateTextOverlay = onUpdateTextOverlay,
                onUpdateBackdrop = onUpdateBackdrop,
                onDismiss = {
                    showSourcesSheet = false
                    userTouchTimestamp = System.currentTimeMillis()
                }
            )
        }

        // Live Stream Destination Settings Sheet
        if (showStreamSheet) {
            StreamSettingsSheet(
                streamConfig = streamConfig,
                isStreaming = outputStatus.isStreaming,
                streamStatusText = outputStatus.streamStatusText,
                onSelectPlatform = onUpdateStreamPlatform,
                onUpdateServerUrl = onUpdateStreamServerUrl,
                onUpdateStreamKey = onUpdateStreamKey,
                onUpdateBitrate = onUpdateStreamBitrate,
                onUpdateFps = onUpdateStreamFps,
                onStartStreaming = onStartStreaming,
                onStopStreaming = onStopStreaming,
                onDismiss = {
                    showStreamSheet = false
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
