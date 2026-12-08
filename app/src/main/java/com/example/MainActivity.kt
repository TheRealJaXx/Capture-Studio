package com.example

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

    private val pickLogoLauncher = registerForActivityResult(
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
            viewModel.setLogoOverlayImage(uri.toString())
        }
    }

    private val pickDeckButtonImageLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importDeckButtonImage(uri)
        }
    }

    private val exportDeckLayoutLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = viewModel.exportActiveDeckLayoutJson()
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Exported controller layout JSON", Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) {
                Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val importDeckLayoutLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val rawJson = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                    it.readText()
                }
                if (!rawJson.isNullOrBlank()) {
                    viewModel.importDeckLayoutJson(rawJson)
                }
            } catch (e: Throwable) {
                Toast.makeText(this, "Import failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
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
                                onNavigateToStart = {
                                    viewModel.navigateToStart()
                                },
                                videoEnhancement = uiState.videoEnhancement,
                                onSetVideoEnhancementEnabled = {
                                    viewModel.setVideoEnhancementEnabled(it)
                                },
                                onSetVideoNoiseReduction = {
                                    viewModel.setVideoNoiseReduction(it)
                                },
                                onSetVideoTemporalDenoise = {
                                    viewModel.setVideoTemporalDenoise(it)
                                },
                                onSetVideoSharpening = {
                                    viewModel.setVideoSharpening(it)
                                },
                                onSelectVideoUpscaleMode = {
                                    viewModel.setVideoUpscaleMode(it)
                                },
                                onSetVideoForceAspect43 = {
                                    viewModel.setVideoForceAspect43(it)
                                },
                                onSelectVideoUpscalerAlgorithm = {
                                    viewModel.setVideoUpscalerAlgorithm(it)
                                },
                                onSetVideoCompositeCleanup = {
                                    viewModel.setVideoCompositeCleanup(it)
                                },
                                onSetVideoDebanding = {
                                    viewModel.setVideoDebanding(it)
                                },
                                onSelectVideoColorGradePreset = {
                                    viewModel.selectVideoColorGradePreset(it)
                                },
                                onSetVideoBlackLevelExpand = {
                                    viewModel.setVideoBlackLevelExpand(it)
                                },
                                onSetVideoContrast = {
                                    viewModel.setVideoContrast(it)
                                },
                                onSetVideoVibrance = {
                                    viewModel.setVideoVibrance(it)
                                },
                                onSetVideoWarmth = {
                                    viewModel.setVideoWarmth(it)
                                },
                                onSetVideoScanlines = {
                                    viewModel.setVideoScanlines(it)
                                },
                                onResetVideoEnhancement = {
                                    viewModel.resetVideoEnhancement()
                                },
                                hasAudioPermission = uiState.hasAudioPermission,
                                onRefreshAudioDevices = {
                                    viewModel.refreshAudioDevices()
                                },
                                sceneStore = uiState.sceneStore,
                                onSelectScene = { viewModel.selectScene(it) },
                                onCreateScene = { viewModel.createScene(it) },
                                onRenameScene = { id, name -> viewModel.renameScene(id, name) },
                                onDuplicateScene = { viewModel.duplicateScene(it) },
                                onDeleteScene = { viewModel.deleteScene(it) },
                                onToggleHdmiSource = { viewModel.setActiveSceneHdmiEnabled(it) },
                                onPickLogoOverlay = {
                                    pickLogoLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onToggleLogoOverlay = { viewModel.toggleLogoOverlay() },
                                onLogoOverlayTransformChanged = { cx, cy, w ->
                                    viewModel.saveLogoOverlayTransform(cx, cy, w)
                                },
                                onClearLogoOverlay = { viewModel.clearLogoOverlay() },
                                onUpdateTextOverlay = { viewModel.updateActiveTextOverlay(it) },
                                onUpdateBackdrop = { viewModel.updateActiveBackdrop(it) },
                                outputStatus = uiState.outputStatus,
                                streamConfig = uiState.streamConfig,
                                onToggleRecording = { viewModel.toggleRecording() },
                                onUpdateStreamPlatform = { viewModel.updateStreamPlatform(it) },
                                onUpdateStreamServerUrl = { viewModel.updateStreamServerUrl(it) },
                                onUpdateStreamKey = { viewModel.updateStreamKey(it) },
                                onUpdateStreamBitrate = { viewModel.updateStreamBitrate(it) },
                                onUpdateStreamFps = { viewModel.updateStreamFps(it) },
                                onStartStreaming = { viewModel.startStreaming() },
                                onStopStreaming = { viewModel.stopStreaming() },
                                isProgramFullscreen = uiState.isProgramFullscreen,
                                onToggleProgramFullscreen = { viewModel.toggleProgramFullscreen() }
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
                                },
                                deckStore = uiState.deckStore,
                                deckEditMode = uiState.deckEditMode,
                                lastCommandAck = uiState.lastRemoteCommandAck,
                                pendingButtonImagePath = uiState.pendingDeckButtonImagePath,
                                onToggleDeckEditMode = { viewModel.toggleDeckEditMode() },
                                onExecuteDeckButton = { viewModel.executeDeckButton(it) },
                                onSelectDeckPage = { viewModel.selectDeckPage(it) },
                                onSelectDeckLayout = { viewModel.selectDeckLayout(it) },
                                onCreateDeckLayout = { viewModel.createDeckLayout(it) },
                                onRenameDeckLayout = { id, name -> viewModel.renameDeckLayout(id, name) },
                                onDuplicateDeckLayout = { viewModel.duplicateDeckLayout(it) },
                                onDeleteDeckLayout = { viewModel.deleteDeckLayout(it) },
                                onAddDeckPage = { viewModel.addDeckPage(it) },
                                onDeleteDeckPage = { viewModel.deleteDeckPage(it) },
                                onSetDeckPageGridSize = { pageId, grid ->
                                    viewModel.setDeckPageGridSize(pageId, grid)
                                },
                                onUpsertDeckButton = { pageId, btn ->
                                    viewModel.upsertDeckButton(pageId, btn)
                                },
                                onRemoveDeckButton = { pageId, btnId ->
                                    viewModel.removeDeckButton(pageId, btnId)
                                },
                                onMoveOrSwapDeckButton = { pageId, from, to ->
                                    viewModel.moveOrSwapDeckButton(pageId, from, to)
                                },
                                onRequestPickButtonImage = {
                                    pickDeckButtonImageLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onClearPendingButtonImage = { viewModel.clearPendingDeckButtonImage() },
                                onExportDeckLayout = {
                                    val safeName = uiState.deckStore.activeLayout.name
                                        .lowercase()
                                        .replace(Regex("[^a-z0-9]+"), "_")
                                        .trim('_')
                                        .ifEmpty { "deck_layout" }
                                    exportDeckLayoutLauncher.launch("$safeName.json")
                                },
                                onImportDeckLayout = {
                                    importDeckLayoutLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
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

    override fun onResume() {
        super.onResume()
        if (com.example.ui.isEulaAccepted(this)) {
            val cameraGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            val audioGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            viewModel.setSystemPermissions(cameraGranted, audioGranted)
            viewModel.refreshUsbOnResume()
        }
    }
}
