package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.capture.ScreenRecordingService
import com.example.ui.ConnectScreen
import com.example.ui.CurrentScreen
import com.example.ui.MainViewModel
import com.example.ui.PlayerScreen
import com.example.ui.RemoteScreen
import com.example.ui.StartScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val cameraGranted = permissions[Manifest.permission.CAMERA] == true
        val audioGranted = permissions[Manifest.permission.RECORD_AUDIO] == true

        viewModel.setSystemPermissions(cameraGranted, audioGranted)

        if (!cameraGranted) {
            Toast.makeText(
                this,
                "Camera permission is required for camera streaming and PiP.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val pickOverlayLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {
            }
            viewModel.setOverlayImage(uri.toString())
        }
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            val metrics = resources.displayMetrics
            val audioGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            ScreenRecordingService.startRecording(
                context = this,
                resultCode = result.resultCode,
                data = data,
                width = metrics.widthPixels,
                height = metrics.heightPixels,
                dpi = metrics.densityDpi,
                recordAudio = audioGranted
            )
        } else {
            Toast.makeText(this, "Screen recording permission cancelled.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReporter.install(this)
        enableEdgeToEdge()
        CrashReporter.showIfAny(this)

        if (com.example.ui.isEulaAccepted(this)) {
            checkAndRequestSystemPermissions()
        }

        setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                    LaunchedEffect(uiState.errorMessage) {
                        uiState.errorMessage?.let { msg ->
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                        }
                    }

                    LaunchedEffect(Unit) {
                        viewModel.toastMessageEvent.collect { msg ->
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                        }
                    }

                    LaunchedEffect(Unit) {
                        viewModel.requestMediaProjectionEvent.collect {
                            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            screenCaptureLauncher.launch(mgr.createScreenCaptureIntent())
                        }
                    }

                    when (uiState.currentScreen) {
                        CurrentScreen.EULA -> {
                            com.example.ui.EulaScreen(
                                readOnly = false,
                                onAccept = {
                                    viewModel.acceptEula()
                                    checkAndRequestSystemPermissions()
                                },
                                onDismiss = {
                                    finishAffinity()
                                }
                            )
                        }

                        CurrentScreen.START -> {
                            StartScreen(
                                attachedDeviceName = uiState.attachedDevice?.productName?.takeIf { it.isNotBlank() }
                                    ?: uiState.attachedDevice?.deviceName,
                                hasUsbPermission = uiState.hasUsbPermission,
                                onSelectFeed = {
                                    viewModel.selectFeedMode()
                                },
                                onSelectRemote = {
                                    viewModel.selectRemoteMode()
                                },
                                onOpenUsbSetup = {
                                    viewModel.navigateToConnect()
                                }
                            )
                        }

                        CurrentScreen.CONNECT -> {
                            ConnectScreen(
                                attachedDevice = uiState.attachedDevice,
                                hasUsbPermission = uiState.hasUsbPermission,
                                hasCameraPermission = uiState.hasCameraPermission,
                                hasAudioPermission = uiState.hasAudioPermission,
                                onRequestUsbPermission = {
                                    viewModel.requestUsbPermission()
                                },
                                onRequestSystemPermissions = {
                                    checkAndRequestSystemPermissions()
                                },
                                onStartPlayer = {
                                    viewModel.startPlayerManually()
                                },
                                onNavigateBack = {
                                    viewModel.navigateToStart()
                                }
                            )
                        }

                        CurrentScreen.PLAYER -> {
                            PlayerScreen(
                                uvcCaptureEngine = viewModel.uvcCaptureEngine,
                                mjpegPlayer = viewModel.mjpegPlayer,
                                stats = uiState.playerStats,
                                currentQualityMode = uiState.currentQualityMode,
                                supportedQualityModes = uiState.supportedQualityModes,
                                scaleMode = uiState.scaleMode,
                                isStatsOverlayVisible = uiState.isStatsOverlayVisible,
                                availableAudioDevices = uiState.availableAudioDevices,
                                selectedAudioDevice = uiState.selectedAudioDevice,
                                audioVolume = uiState.audioVolume,
                                isAudioMuted = uiState.isAudioMuted,
                                localMonitorEnabled = uiState.feedState.localMonitor,
                                feedServerIp = uiState.feedServerIp,
                                feedPin = uiState.feedPin,
                                isRemoteConnected = uiState.isRemoteConnectedToFeed,
                                feedbackWarningVisible = uiState.feedbackWarningVisible,
                                onSelectQualityMode = { mode ->
                                    viewModel.selectQualityMode(mode)
                                },
                                onToggleScaleMode = {
                                    viewModel.toggleScaleMode()
                                },
                                onToggleStatsOverlay = {
                                    viewModel.toggleStatsOverlay()
                                },
                                onSelectAudioDevice = { dev ->
                                    viewModel.selectAudioDevice(dev)
                                },
                                onAudioVolumeChange = { vol ->
                                    viewModel.setAudioVolume(vol)
                                },
                                onToggleAudioMute = {
                                    viewModel.toggleAudioMute()
                                },
                                onToggleLocalMonitor = {
                                    viewModel.feedToggleLocalMonitor()
                                },
                                onDismissFeedbackWarning = {
                                    viewModel.dismissFeedbackWarning()
                                },
                                onNavigateBack = {
                                    viewModel.navigateToStart()
                                },
                                overlayUri = uiState.overlayUri,
                                overlayVisible = uiState.overlayVisible,
                                overlayCx = uiState.overlayCx,
                                overlayCy = uiState.overlayCy,
                                overlayWidth = uiState.overlayWidth,
                                onOverlayTransformChanged = { cx, cy, w ->
                                    viewModel.saveOverlayTransform(cx, cy, w)
                                },
                                onPickOverlay = {
                                    pickOverlayLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onToggleOverlay = {
                                    viewModel.toggleOverlay()
                                },
                                onResetOverlayPosition = {
                                    viewModel.resetOverlayPosition()
                                },
                                onClearOverlay = {
                                    viewModel.clearOverlay()
                                },
                                cameraLayout = uiState.cameraLayout,
                                cameraFront = uiState.cameraFront,
                                cameraPipSize = uiState.cameraPipSize,
                                cameraAspectRatio = uiState.cameraAspectRatio,
                                cameraBorder = uiState.cameraBorder,
                                onCycleCameraLayout = {
                                    viewModel.cycleCameraLayout()
                                },
                                onSelectCameraLayout = {
                                    viewModel.setCameraLayout(it)
                                },
                                onFlipCamera = {
                                    viewModel.flipCamera()
                                },
                                onCycleCameraPipSize = {
                                    viewModel.cycleCameraPipSize()
                                },
                                onSelectCameraPipSize = {
                                    viewModel.setCameraPipSize(it)
                                },
                                onCycleCameraAspectRatio = {
                                    viewModel.cycleCameraAspectRatio()
                                },
                                onSelectCameraAspectRatio = {
                                    viewModel.setCameraAspectRatio(it)
                                },
                                onToggleCameraBorder = {
                                    viewModel.toggleCameraBorder()
                                },
                                isCameraOnly = uiState.isCameraOnly,
                                attachedDeviceName = uiState.attachedDevice?.productName?.takeIf { it.isNotBlank() }
                                    ?: uiState.attachedDevice?.deviceName,
                                hasUsbPermission = uiState.hasUsbPermission,
                                attachedDeviceVendorId = uiState.attachedDevice?.vendorId,
                                attachedDeviceProductId = uiState.attachedDevice?.productId,
                                onRequestUsbPermission = {
                                    viewModel.requestUsbPermission()
                                },
                                onScanUsbDevices = {
                                    viewModel.scanUsbDevices()
                                },
                                onOpenUsbSetupScreen = {
                                    viewModel.navigateToConnect()
                                },
                                onSwitchToCaptureMode = {
                                    viewModel.switchToCaptureMode()
                                },
                                onNavigateToStart = {
                                    viewModel.navigateToStart()
                                },
                                liveStreamStatus = uiState.liveStreamStatus,
                                isLiveStreaming = uiState.isLiveStreaming,
                                streamingPlatform = uiState.streamPlatform,
                                streamServerUrl = uiState.streamServerUrl,
                                streamKey = uiState.streamKey,
                                streamPreset = uiState.streamPreset,
                                streamBitrateKbps = uiState.streamBitrateKbps,
                                streamElapsedSec = uiState.streamElapsedSec,
                                streamError = uiState.streamError,
                                openStreamSetupTrigger = viewModel.openStreamSetupEvent,
                                isRecording = uiState.isRecording,
                                recordingDurationSec = uiState.recordingDurationSec,
                                sceneMode = uiState.sceneMode,
                                countdownSec = uiState.countdownSec,
                                streamTitle = uiState.streamTitle,
                                lowerThirdVisible = uiState.lowerThirdVisible,
                                lowerThirdTitle = uiState.lowerThirdTitle,
                                lowerThirdSubtitle = uiState.lowerThirdSubtitle,
                                lowerThirdAccent = uiState.lowerThirdAccent,
                                tickerVisible = uiState.tickerVisible,
                                tickerText = uiState.tickerText,
                                gridGuidesVisible = uiState.gridGuidesVisible,
                                colorLook = uiState.colorLook,
                                captureSnapshotTrigger = viewModel.captureSnapshotEvent,
                                onSelectStreamingPlatform = { platform ->
                                    viewModel.selectStreamingPlatform(platform)
                                },
                                onUpdateStreamServerUrl = { url ->
                                    viewModel.updateStreamServerUrl(url)
                                },
                                onUpdateStreamKey = { key ->
                                    viewModel.updateStreamKey(key)
                                },
                                onSelectStreamPreset = { preset ->
                                    viewModel.selectStreamPreset(preset)
                                },
                                onClearStreamError = {
                                    viewModel.clearStreamError()
                                },
                                onToggleLiveStream = {
                                    viewModel.toggleLiveStream()
                                },
                                onPushStreamBitmap = { bmp ->
                                    viewModel.pushLiveStreamBitmap(bmp)
                                },
                                onToggleRecording = {
                                    viewModel.toggleRecording()
                                },
                                onSelectScene = { mode ->
                                    viewModel.setSceneMode(mode)
                                },
                                onSetCountdownMinutes = { mins ->
                                    viewModel.setCountdownMinutes(mins)
                                },
                                onToggleLowerThird = {
                                    viewModel.toggleLowerThird()
                                },
                                onUpdateLowerThirdTitle = { title ->
                                    viewModel.updateLowerThirdTitle(title)
                                },
                                onUpdateLowerThirdSubtitle = { sub ->
                                    viewModel.updateLowerThirdSubtitle(sub)
                                },
                                onSelectLowerThirdAccent = { accent ->
                                    viewModel.selectLowerThirdAccent(accent)
                                },
                                onToggleTicker = {
                                    viewModel.toggleTicker()
                                },
                                onUpdateTickerText = { txt ->
                                    viewModel.updateTickerText(txt)
                                },
                                onToggleGridGuides = {
                                    viewModel.toggleGridGuides()
                                },
                                onSelectColorLook = { look ->
                                    viewModel.setColorLook(look)
                                },
                                onTriggerSnapshot = {
                                    viewModel.triggerSnapshot()
                                },
                                onSnapshotFeedback = { msg ->
                                    viewModel.notifySnapshotSaved(msg)
                                }
                            )
                        }

                        CurrentScreen.REMOTE -> {
                            RemoteScreen(
                                connectionStatus = uiState.remoteConnectionStatus,
                                discoveredFeeds = uiState.discoveredFeeds,
                                connectedFeedIp = uiState.connectedFeedIp,
                                latencyMs = uiState.remoteLatencyMs,
                                feedState = uiState.feedState,
                                micMeter = uiState.remoteMicMeter,
                                captureMeter = uiState.remoteCaptureMeter,
                                audioStats = uiState.remoteAudioStats,
                                isListening = uiState.isRemoteListening,
                                monitorVolume = uiState.remoteMonitorVolume,
                                onSetGain = { src, v ->
                                    viewModel.remoteSetGain(src, v)
                                },
                                onSetMute = { src, muted ->
                                    viewModel.remoteSetMute(src, muted)
                                },
                                onButtonClick = { id ->
                                    viewModel.remoteButtonClick(id)
                                },
                                onSetLocalMonitor = { enabled ->
                                    viewModel.remoteSetLocalMonitor(enabled)
                                },
                                onToggleListen = {
                                    viewModel.remoteToggleListen()
                                },
                                onSetMonitorVolume = { vol ->
                                    viewModel.remoteSetMonitorVolume(vol)
                                },
                                onConnectToFeed = { ip, pin ->
                                    viewModel.remoteConnect(ip, pin)
                                },
                                onReconnect = {
                                    viewModel.remoteReconnect()
                                },
                                onNavigateBack = {
                                    viewModel.navigateToStart()
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun checkAndRequestSystemPermissions() {
        val cameraGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val audioGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        viewModel.setSystemPermissions(cameraGranted, audioGranted)

        val permissionsToRequest = mutableListOf<String>()
        if (!cameraGranted) permissionsToRequest.add(Manifest.permission.CAMERA)
        if (!audioGranted) permissionsToRequest.add(Manifest.permission.RECORD_AUDIO)

        if (permissionsToRequest.isNotEmpty()) {
            requestPermissionsLauncher.launch(permissionsToRequest.toTypedArray())
        }
    }
}
