package com.example.ui

import android.app.Application
import android.content.Context
import android.hardware.usb.UsbDevice
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioCaptureEngine
import com.example.audio.AudioInputDevice
import com.example.capture.QualityMode
import com.example.capture.UsbMonitorManager
import com.example.capture.UvcCaptureEngine
import com.example.deck.DeckActionType
import com.example.deck.DeckButtonConfig
import com.example.deck.DeckGridSize
import com.example.deck.DeckRepository
import com.example.deck.DeckStore
import com.example.net.AudioStreamer
import com.example.net.ButtonActionRegistry
import com.example.net.ConnectionStatus
import com.example.net.ControlClient
import com.example.net.ControlClientListener
import com.example.net.ControlServer
import com.example.net.ControlServerListener
import com.example.net.DiscoveredFeed
import com.example.net.Protocol
import com.example.net.RemoteAudioPlayer
import com.example.net.RemoteAudioService
import com.example.net.RemoteAudioStats
import com.example.net.ShortcutConfig
import com.example.player.ColorGradePreset
import com.example.player.MjpegPlayer
import com.example.player.PlayerStats
import com.example.player.ScaleMode
import com.example.player.UpscaleMode
import com.example.player.UpscalerAlgorithm
import com.example.player.VideoEnhancementConfig
import com.example.player.applyColorGradePreset
import com.example.studio.BackdropConfig
import com.example.studio.SceneConfig
import com.example.studio.SceneRepository
import com.example.studio.StreamConfig
import com.example.studio.StreamPlatformPreset
import com.example.studio.StudioCommandActions
import com.example.studio.StudioOutputEngine
import com.example.studio.StudioOutputStatus
import com.example.studio.StudioSceneStore
import com.example.studio.StudioSourceType
import com.example.studio.TextOverlayConfig
import com.serenegiant.usb.USBMonitor
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.InetAddress

enum class CurrentScreen {
    EULA,
    START,
    CONNECT,
    PLAYER,
    REMOTE
}

data class UiState(
    val currentScreen: CurrentScreen = CurrentScreen.START,
    // Feed State
    val attachedDevice: UsbDevice? = null,
    val hasUsbPermission: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val supportedQualityModes: List<QualityMode> = emptyList(),
    val currentQualityMode: QualityMode = QualityMode.DEFAULT_720P_60,
    val scaleMode: ScaleMode = ScaleMode.FIT,
    val isStatsOverlayVisible: Boolean = true,
    val playerStats: PlayerStats = PlayerStats(),
    val availableAudioDevices: List<AudioInputDevice> = emptyList(),
    val selectedAudioDevice: AudioInputDevice? = null,
    val audioVolume: Float = 1.0f,
    val isAudioMuted: Boolean = false,
    val feedbackWarningVisible: Boolean = false,
    val errorMessage: String? = null,
    val overlayUri: String? = null,
    val overlayVisible: Boolean = false,
    val overlayCx: Float = 0.5f,
    val overlayCy: Float = 0.5f,
    val overlayWidth: Float = 0.3f,
    val cameraLayout: CameraLayout = CameraLayout.OFF,
    val cameraFront: Boolean = false,
    val cameraPipSize: CameraPipSize = CameraPipSize.LARGE,
    val cameraAspectRatio: CameraAspectRatio = CameraAspectRatio.RATIO_4_3,
    val cameraBorder: Boolean = true,
    val isCameraOnly: Boolean = false,
    val videoEnhancement: VideoEnhancementConfig = VideoEnhancementConfig(),

    // Wireless Feed Server State
    val feedServerIp: String = "127.0.0.1",
    val feedPin: String = "1234",
    val isRemoteConnectedToFeed: Boolean = false,
    val feedState: Protocol.FeedState = Protocol.FeedState(),

    // Remote Mode State
    val remoteConnectionStatus: ConnectionStatus = ConnectionStatus.SEARCHING,
    val discoveredFeeds: List<DiscoveredFeed> = emptyList(),
    val connectedFeedIp: String? = null,
    val remoteLatencyMs: Long = 0,
    val remoteMicMeter: Protocol.SourceMeter = Protocol.SourceMeter.SILENCE,
    val remoteCaptureMeter: Protocol.SourceMeter = Protocol.SourceMeter.SILENCE,
    val isRemoteListening: Boolean = false,
    val remoteMonitorVolume: Float = 1.0f,
    val remoteAudioStats: RemoteAudioStats = RemoteAudioStats(),

    // OBS-style Production Studio State
    val sceneStore: StudioSceneStore = SceneRepository.defaultStore(),
    val streamConfig: StreamConfig = StreamConfig(),
    val outputStatus: StudioOutputStatus = StudioOutputStatus(),
    val isProgramFullscreen: Boolean = false,
    val lastRemoteCommandAck: Protocol.CommandAck? = null,

    // Stream Deck Remote Controller State
    val deckStore: DeckStore = DeckRepository.defaultStore(),
    val deckEditMode: Boolean = false,
    val pendingDeckButtonImagePath: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "MainViewModel"
        private const val PREFS_NAME = "capture_studio_prefs"
        private const val KEY_LAST_MODE = "pref_last_mode"
        private const val KEY_QUALITY_MODE = "pref_quality_mode"
        private const val KEY_SCALE_MODE = "pref_scale_mode"
        private const val KEY_AUDIO_VOLUME = "pref_audio_volume"
        private const val KEY_AUDIO_MUTED = "pref_audio_muted"
        private const val KEY_STATS_OVERLAY = "pref_stats_overlay"
        private const val KEY_PAIRING_PIN = "pref_pairing_pin"
        private const val KEY_SAVED_TOKEN = "pref_saved_token"
        private const val KEY_REMOTE_LISTEN = "pref_remote_listen"
        private const val KEY_REMOTE_VOL = "pref_remote_vol"
        private const val KEY_LAST_FEED_IP = "pref_last_feed_ip"
        private const val KEY_CAMERA_LAYOUT = "pref_camera_layout"
        private const val KEY_CAMERA_FRONT = "pref_camera_front"
        private const val KEY_CAMERA_PIP_SIZE = "pref_camera_pip_size"
        private const val KEY_CAMERA_ASPECT_RATIO = "pref_camera_aspect_ratio"
        private const val KEY_CAMERA_BORDER = "pref_camera_border"
        private const val KEY_ENHANCE_ENABLED = "pref_enhance_enabled"
        private const val KEY_ENHANCE_NOISE = "pref_enhance_noise"
        private const val KEY_ENHANCE_TEMPORAL = "pref_enhance_temporal"
        private const val KEY_ENHANCE_SHARP = "pref_enhance_sharp"
        private const val KEY_ENHANCE_UPSCALE = "pref_enhance_upscale"
        private const val KEY_ENHANCE_FORCE_43 = "pref_enhance_force_43"
        private const val KEY_ENHANCE_ALGO = "pref_enhance_algo"
        private const val KEY_ENHANCE_COMPOSITE = "pref_enhance_composite"
        private const val KEY_ENHANCE_DEBAND = "pref_enhance_deband"
        private const val KEY_ENHANCE_PRESET = "pref_enhance_preset"
        private const val KEY_ENHANCE_BLACK = "pref_enhance_black"
        private const val KEY_ENHANCE_CONTRAST = "pref_enhance_contrast"
        private const val KEY_ENHANCE_VIBRANCE = "pref_enhance_vibrance"
        private const val KEY_ENHANCE_WARMTH = "pref_enhance_warmth"
        private const val KEY_ENHANCE_SCANLINES = "pref_enhance_scanlines"
        private const val KEY_STREAM_PLATFORM = "pref_stream_platform"
        private const val KEY_STREAM_URL = "pref_stream_url"
        private const val KEY_STREAM_KEY = "pref_stream_key"
        private const val KEY_STREAM_BITRATE = "pref_stream_bitrate"
        private const val KEY_STREAM_FPS = "pref_stream_fps"
    }

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val sceneRepository = SceneRepository(application)
    private val deckRepository = DeckRepository.forContext(application)

    private val _uiState = MutableStateFlow(
        UiState(
            currentScreen = if (isEulaAccepted(application)) CurrentScreen.START else CurrentScreen.EULA
        )
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _toastMessageEvent = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessageEvent: SharedFlow<String> = _toastMessageEvent.asSharedFlow()

    // Low-level engines for Feed
    val mjpegPlayer = MjpegPlayer { stats ->
        _uiState.update { it.copy(playerStats = stats.copy(audioStatus = it.playerStats.audioStatus)) }
    }

    private var activeCtrlBlock: USBMonitor.UsbControlBlock? = null
    private var feedSubsystemsStarted = false
    private var autoRequestedPermissionDeviceId: Int? = null

    val uvcCaptureEngine = UvcCaptureEngine(
        mjpegPlayer = mjpegPlayer,
        onStreamConfigured = { reqFps, negFps, _, _ ->
            _uiState.update { current ->
                current.copy(
                    playerStats = current.playerStats.copy(
                        requestedFps = reqFps,
                        negotiatedFps = negFps
                    )
                )
            }
        },
        onError = { msg ->
            _uiState.update { it.copy(errorMessage = msg) }
        }
    )

    // Wireless Feed Control Server & UDP Audio Streamer
    private val audioStreamer = AudioStreamer(application)
    private var controlServer: ControlServer? = null

    val audioCaptureEngine: AudioCaptureEngine = AudioCaptureEngine(
        context = application,
        onDevicesUpdated = { devices, selected ->
            _uiState.update {
                it.copy(
                    availableAudioDevices = devices,
                    selectedAudioDevice = selected,
                    isAudioMuted = audioCaptureEngine.isMuted()
                )
            }
            syncFeedStateToRemote()
        },
        onHowlRoundWarning = {
            _uiState.update { it.copy(isAudioMuted = true) }
            syncFeedStateToRemote()
        },
        onFeedbackDetected = {
            _uiState.update {
                it.copy(
                    isAudioMuted = true,
                    feedbackWarningVisible = true
                )
            }
            syncFeedStateToRemote()
        },
        onError = { msg ->
            Log.e(TAG, "Audio error: $msg")
            _uiState.update { it.copy(errorMessage = msg) }
        }
    )

    private val usbMonitorManager = UsbMonitorManager(
        context = application,
        onDeviceAttached = { device -> onUsbDeviceAttached(device) },
        onDeviceDetached = { device -> onUsbDeviceDetached(device) },
        onDeviceOpened = { device, ctrlBlock -> onUsbDeviceOpened(device, ctrlBlock) },
        onDeviceClosed = { device -> onUsbDeviceClosed(device) },
        onPermissionDenied = { _uiState.update { it.copy(hasUsbPermission = false) } }
    )

    // Extensible Button Action Registry on Feed mapped to ShortcutConfig
    val buttonActionRegistry = ButtonActionRegistry().apply {
        registerAction(ShortcutConfig.ACTION_MUTE_MIC) {
            feedSetMicMute(!audioCaptureEngine.isMicMuted())
        }
        registerAction(ShortcutConfig.ACTION_LISTEN_MONITOR) {
            feedToggleLocalMonitor()
        }
        registerAction(ShortcutConfig.ACTION_PNG_OVERLAY) {
            toggleOverlay()
        }
        registerAction(ShortcutConfig.ACTION_FIT_FILL) {
            toggleScaleMode()
        }
        registerAction(ShortcutConfig.ACTION_CAMERA_PIP) {
            cycleCameraLayout()
        }
        registerAction(ShortcutConfig.ACTION_FLIP_CAMERA) {
            flipCamera()
        }
        registerAction(ShortcutConfig.ACTION_PIP_SIZE) {
            cycleCameraPipSize()
        }
        registerAction(ShortcutConfig.ACTION_ASPECT_RATIO) {
            cycleCameraAspectRatio()
        }
        registerAction(ShortcutConfig.ACTION_START_REC) {
            startRecording()
        }
        registerAction(ShortcutConfig.ACTION_STOP_REC) {
            stopRecording()
        }
        registerAction(ShortcutConfig.ACTION_START_STREAM) {
            startStreaming()
        }
        registerAction(ShortcutConfig.ACTION_END_STREAM) {
            stopStreaming()
        }
    }

    // Studio Recorder + RTMP Live Streamer
    val studioOutputEngine = StudioOutputEngine(
        context = application,
        mjpegPlayer = mjpegPlayer,
        sceneProvider = { _uiState.value.sceneStore.activeScene },
        hasUsbCaptureProvider = { _uiState.value.attachedDevice != null && _uiState.value.hasUsbPermission },
        onStatusChanged = { status ->
            _uiState.update { it.copy(outputStatus = status) }
            syncFeedStateToRemote()
        }
    )

    // Wireless Remote Client & Player
    private var controlClient: ControlClient? = null
    private var remoteAudioPlayer: RemoteAudioPlayer? = null

    init {
        restoreSettings()
    }

    private fun restoreSettings() {
        val savedQualityId = prefs.getString(KEY_QUALITY_MODE, QualityMode.ID_720P_60) ?: QualityMode.ID_720P_60
        val savedScale = prefs.getString(KEY_SCALE_MODE, ScaleMode.FIT.name)
        val scale = try {
            ScaleMode.valueOf(savedScale ?: ScaleMode.FIT.name)
        } catch (_: Throwable) {
            ScaleMode.FIT
        }
        val savedVolume = prefs.getFloat(KEY_AUDIO_VOLUME, 1.0f)
        val savedMuted = prefs.getBoolean(KEY_AUDIO_MUTED, false)
        val savedStats = prefs.getBoolean(KEY_STATS_OVERLAY, true)
        val savedPin = prefs.getString(KEY_PAIRING_PIN, "1234") ?: "1234"
        val savedRemoteVol = prefs.getFloat(KEY_REMOTE_VOL, 1.0f)
        val savedRemoteListen = prefs.getBoolean(KEY_REMOTE_LISTEN, false)
        val lastMode = prefs.getString(KEY_LAST_MODE, null)
        val savedLayoutOrdinal = prefs.getInt(KEY_CAMERA_LAYOUT, CameraLayout.OFF.ordinal)
        val savedCameraLayout = CameraLayout.values().getOrElse(savedLayoutOrdinal) { CameraLayout.OFF }
        val savedCameraFront = prefs.getBoolean(KEY_CAMERA_FRONT, false)
        val savedPipSizeOrdinal = prefs.getInt(KEY_CAMERA_PIP_SIZE, CameraPipSize.LARGE.ordinal)
        val savedCameraPipSize = CameraPipSize.values().getOrElse(savedPipSizeOrdinal) { CameraPipSize.LARGE }
        val savedAspectRatioOrdinal = prefs.getInt(KEY_CAMERA_ASPECT_RATIO, CameraAspectRatio.RATIO_4_3.ordinal)
        val savedCameraAspectRatio = CameraAspectRatio.values().getOrElse(savedAspectRatioOrdinal) { CameraAspectRatio.RATIO_4_3 }
        val savedCameraBorder = prefs.getBoolean(KEY_CAMERA_BORDER, true)
        val savedEnhanceEnabled = prefs.getBoolean(KEY_ENHANCE_ENABLED, false)
        val savedEnhanceNoise = prefs.getFloat(KEY_ENHANCE_NOISE, 0.35f).coerceIn(0f, 1f)
        val savedEnhanceTemporal = prefs.getBoolean(KEY_ENHANCE_TEMPORAL, true)
        val savedEnhanceSharp = prefs.getFloat(KEY_ENHANCE_SHARP, 0.40f).coerceIn(0f, 1f)
        val savedEnhanceUpscaleOrdinal = prefs.getInt(KEY_ENHANCE_UPSCALE, UpscaleMode.BICUBIC_2X.ordinal)
        val savedEnhanceUpscale = UpscaleMode.values().getOrElse(savedEnhanceUpscaleOrdinal) { UpscaleMode.BICUBIC_2X }
        val savedEnhanceForce43 = prefs.getBoolean(KEY_ENHANCE_FORCE_43, false)
        val savedEnhanceAlgoOrdinal = prefs.getInt(KEY_ENHANCE_ALGO, UpscalerAlgorithm.FSR_EASU.ordinal)
        val savedEnhanceAlgo = UpscalerAlgorithm.values().getOrElse(savedEnhanceAlgoOrdinal) { UpscalerAlgorithm.FSR_EASU }
        val savedEnhanceComposite = prefs.getFloat(KEY_ENHANCE_COMPOSITE, 0.35f).coerceIn(0f, 1f)
        val savedEnhanceDeband = prefs.getFloat(KEY_ENHANCE_DEBAND, 0.25f).coerceIn(0f, 1f)
        val savedEnhancePresetOrdinal = prefs.getInt(KEY_ENHANCE_PRESET, ColorGradePreset.SONY_PVM.ordinal)
        val savedEnhancePreset = ColorGradePreset.values().getOrElse(savedEnhancePresetOrdinal) { ColorGradePreset.SONY_PVM }
        val savedEnhanceBlack = prefs.getFloat(KEY_ENHANCE_BLACK, 0.45f).coerceIn(0f, 1f)
        val savedEnhanceContrast = prefs.getFloat(KEY_ENHANCE_CONTRAST, 1.08f).coerceIn(0.8f, 1.5f)
        val savedEnhanceVibrance = prefs.getFloat(KEY_ENHANCE_VIBRANCE, 0.25f).coerceIn(0f, 1f)
        val savedEnhanceWarmth = prefs.getFloat(KEY_ENHANCE_WARMTH, 0.0f).coerceIn(-1f, 1f)
        val savedEnhanceScanlines = prefs.getFloat(KEY_ENHANCE_SCANLINES, 0.0f).coerceIn(0f, 1f)
        val savedEnhancement = VideoEnhancementConfig(
            enabled = savedEnhanceEnabled,
            noiseReduction = savedEnhanceNoise,
            temporalDenoise = savedEnhanceTemporal,
            sharpening = savedEnhanceSharp,
            upscaleMode = savedEnhanceUpscale,
            forceAspect43 = savedEnhanceForce43,
            upscalerAlgorithm = savedEnhanceAlgo,
            compositeCleanup = savedEnhanceComposite,
            debanding = savedEnhanceDeband,
            colorGradePreset = savedEnhancePreset,
            blackLevelExpand = savedEnhanceBlack,
            contrast = savedEnhanceContrast,
            vibrance = savedEnhanceVibrance,
            warmth = savedEnhanceWarmth,
            scanlines = savedEnhanceScanlines
        )

        mjpegPlayer.setScaleMode(scale)
        mjpegPlayer.setVideoEnhancementConfig(savedEnhancement)
        audioCaptureEngine.setVolume(savedVolume)
        audioCaptureEngine.setMute(savedMuted)

        val initialMode = when (savedQualityId) {
            QualityMode.ID_720P_30 -> QualityMode.DEFAULT_720P_30
            QualityMode.ID_480P_60 -> QualityMode.DEFAULT_480P_60
            QualityMode.ID_480P_30 -> QualityMode.DEFAULT_480P_30
            QualityMode.ID_1080P_30 -> QualityMode.DEFAULT_1080P_30
            else -> QualityMode.DEFAULT_720P_60
        }

        val initialScreen = when {
            !isEulaAccepted(getApplication()) -> CurrentScreen.EULA
            lastMode == "FEED" || lastMode == "CAMERA_ONLY" -> CurrentScreen.PLAYER
            lastMode == "REMOTE" -> CurrentScreen.REMOTE
            else -> CurrentScreen.START
        }

        val loadedStore = sceneRepository.loadStore()
        val activeScene = loadedStore.activeScene

        val savedPlatformName = prefs.getString(KEY_STREAM_PLATFORM, StreamPlatformPreset.YOUTUBE.name)
        val savedPlatform = try {
            StreamPlatformPreset.valueOf(savedPlatformName ?: StreamPlatformPreset.YOUTUBE.name)
        } catch (_: Throwable) {
            StreamPlatformPreset.YOUTUBE
        }
        val savedStreamConfig = StreamConfig(
            platform = savedPlatform,
            serverUrl = prefs.getString(KEY_STREAM_URL, savedPlatform.defaultIngestUrl) ?: savedPlatform.defaultIngestUrl,
            streamKey = prefs.getString(KEY_STREAM_KEY, "") ?: "",
            videoBitrateKbps = prefs.getInt(KEY_STREAM_BITRATE, 3500),
            fps = prefs.getInt(KEY_STREAM_FPS, 30)
        )

        mjpegPlayer.setScaleMode(activeScene.hdmiScaleMode)
        _uiState.update {
            it.copy(
                currentScreen = initialScreen,
                currentQualityMode = initialMode,
                scaleMode = activeScene.hdmiScaleMode,
                audioVolume = savedVolume,
                isAudioMuted = savedMuted,
                isStatsOverlayVisible = savedStats,
                feedPin = savedPin,
                remoteMonitorVolume = savedRemoteVol,
                isRemoteListening = savedRemoteListen,
                connectedFeedIp = prefs.getString(KEY_LAST_FEED_IP, null),
                overlayUri = activeScene.pngOverlayUri ?: prefs.getString("pref_overlay_uri", null),
                overlayVisible = activeScene.pngOverlayEnabled,
                overlayCx = activeScene.pngOverlayCx,
                overlayCy = activeScene.pngOverlayCy,
                overlayWidth = activeScene.pngOverlayWidth,
                cameraLayout = activeScene.cameraLayout,
                cameraFront = activeScene.cameraFront,
                cameraPipSize = activeScene.cameraPipSize,
                cameraAspectRatio = activeScene.cameraAspectRatio,
                cameraBorder = activeScene.cameraBorder,
                isCameraOnly = false,
                videoEnhancement = savedEnhancement,
                sceneStore = loadedStore,
                streamConfig = savedStreamConfig,
                deckStore = deckRepository.loadStore()
            )
        }

        if (initialScreen == CurrentScreen.CONNECT || initialScreen == CurrentScreen.PLAYER) {
            startFeedSubsystems(scanUsb = true)
        } else if (initialScreen == CurrentScreen.REMOTE) {
            startRemoteSubsystems()
        } else {
            usbMonitorManager.start()
            checkInitialUsbDevices()
        }
    }

    // Mode Transitions
    fun selectFeedMode() {
        stopRemoteSubsystems()
        prefs.edit().putString(KEY_LAST_MODE, "FEED").apply()
        if (_uiState.value.attachedDevice != null) {
            coerceCameraLayoutForCaptureCard()
        }
        _uiState.update {
            it.copy(
                currentScreen = CurrentScreen.PLAYER,
                isCameraOnly = false
            )
        }
        startFeedSubsystems(scanUsb = true)
    }

    fun selectCameraOnlyMode() {
        selectFeedMode()
    }

    fun switchToCaptureMode() {
        _uiState.update { it.copy(isCameraOnly = false) }
        prefs.edit().putString(KEY_LAST_MODE, "FEED").apply()
        val dev = _uiState.value.attachedDevice
        if (dev != null && _uiState.value.hasUsbPermission) {
            val block = activeCtrlBlock
            if (block != null) {
                uvcCaptureEngine.startStream(_uiState.value.currentQualityMode)
            } else {
                usbMonitorManager.requestPermission(dev)
            }
        } else if (dev != null) {
            usbMonitorManager.requestPermission(dev)
        }
    }

    fun selectRemoteMode() {
        stopFeedSubsystems()
        prefs.edit().putString(KEY_LAST_MODE, "REMOTE").apply()
        _uiState.update {
            it.copy(
                currentScreen = CurrentScreen.REMOTE,
                isCameraOnly = false
            )
        }
        startRemoteSubsystems()
    }

    fun navigateToStart() {
        stopFeedSubsystems()
        stopRemoteSubsystems()
        prefs.edit().remove(KEY_LAST_MODE).apply()
        _uiState.update {
            it.copy(
                currentScreen = CurrentScreen.START,
                isCameraOnly = false,
                cameraLayout = CameraLayout.OFF,
                overlayVisible = false
            )
        }
        usbMonitorManager.start()
        checkInitialUsbDevices()
    }

    fun navigateToConnect() {
        usbMonitorManager.start()
        checkInitialUsbDevices()
        _uiState.update { it.copy(currentScreen = CurrentScreen.CONNECT) }
    }

    // --- Feed Subsystems ---
    private fun startFeedSubsystems(scanUsb: Boolean = true) {
        usbMonitorManager.start()
        if (!feedSubsystemsStarted) {
            feedSubsystemsStarted = true
            audioCaptureEngine.start()
            mjpegPlayer.start()
            audioCaptureEngine.audioStreamer = audioStreamer
            audioCaptureEngine.onProcessedPcmChunk = { samples, count, _ ->
                studioOutputEngine.offerAudioPcm(samples, count)
            }
            audioCaptureEngine.onMetersCalculated = { mic, cap ->
                controlServer?.updateMeters(mic, cap)
            }
            audioCaptureEngine.onStatus = { status ->
                _uiState.update { it.copy(playerStats = it.playerStats.copy(audioStatus = status)) }
            }
            startControlServer()
        }
        if (scanUsb) {
            checkInitialUsbDevices()
        }
    }

    private fun stopFeedSubsystems() {
        feedSubsystemsStarted = false
        autoRequestedPermissionDeviceId = null
        studioOutputEngine.release()
        stopControlServer()
        audioStreamer.stop()
        audioCaptureEngine.audioStreamer = null
        audioCaptureEngine.onProcessedPcmChunk = null
        audioCaptureEngine.onMetersCalculated = null
        audioCaptureEngine.onStatus = null
        uvcCaptureEngine.close()
        activeCtrlBlock = null
        usbMonitorManager.stop()
        audioCaptureEngine.stop()
        mjpegPlayer.stop()
        try {
            val cameraProviderFuture = androidx.camera.lifecycle.ProcessCameraProvider.getInstance(getApplication())
            if (cameraProviderFuture.isDone) {
                cameraProviderFuture.get().unbindAll()
            } else {
                cameraProviderFuture.addListener({
                    try {
                        if (!feedSubsystemsStarted) {
                            cameraProviderFuture.get().unbindAll()
                        }
                    } catch (_: Throwable) {
                    }
                }, androidx.core.content.ContextCompat.getMainExecutor(getApplication()))
            }
        } catch (_: Throwable) {
        }
        _uiState.update {
            it.copy(
                isRemoteConnectedToFeed = false,
                isCameraOnly = false,
                overlayVisible = false,
                cameraLayout = CameraLayout.OFF,
                isProgramFullscreen = false,
                outputStatus = StudioOutputStatus(),
                playerStats = PlayerStats()
            )
        }
    }

    private fun startControlServer() {
        if (controlServer != null) return

        val server = ControlServer(
            context = getApplication(),
            pairingPin = _uiState.value.feedPin,
            listener = object : ControlServerListener {
                override fun onRemoteConnected(remoteIp: String) {
                    _uiState.update { it.copy(isRemoteConnectedToFeed = true) }
                    try {
                        audioStreamer.setTargetAddress(InetAddress.getByName(remoteIp))
                    } catch (e: Throwable) {
                        Log.w(TAG, "Failed to resolve remote IP: ${e.message}")
                    }
                }

                override fun onRemoteDisconnected() {
                    _uiState.update { it.copy(isRemoteConnectedToFeed = false) }
                    audioStreamer.setStreamingEnabled(false)
                }

                override fun onSetGain(source: String, value: Float) {
                    if (source == Protocol.SRC_CAPTURE) {
                        feedSetCaptureGain(value)
                    } else if (source == Protocol.SRC_MIC) {
                        feedSetMicGain(value)
                    }
                }

                override fun onSetMute(source: String, muted: Boolean) {
                    if (source == Protocol.SRC_CAPTURE) {
                        feedSetCaptureMute(muted)
                    } else if (source == Protocol.SRC_MIC) {
                        feedSetMicMute(muted)
                    }
                }

                override fun onButtonClicked(actionId: String) {
                    buttonActionRegistry.execute(actionId)
                }

                override fun onSetLocalMonitor(enabled: Boolean) {
                    feedSetLocalMonitor(enabled)
                }

                override fun onAudioStartRequested(remoteIp: String) {
                    try {
                        audioStreamer.setTargetAddress(InetAddress.getByName(remoteIp))
                    } catch (_: Throwable) {
                    }
                    audioStreamer.setStreamingEnabled(true)
                    syncFeedStateToRemote()
                }

                override fun onAudioStopRequested() {
                    audioStreamer.setStreamingEnabled(false)
                    syncFeedStateToRemote()
                }

                override fun onCommandReceived(command: Protocol.CommandMessage): Pair<Boolean, String> {
                    return executeStudioCommand(command)
                }
            }
        )

        controlServer = server
        server.start()
        audioStreamer.start(server.getPairingToken())

        _uiState.update {
            it.copy(
                feedServerIp = server.getLocalIpAddress(),
                feedState = buildCurrentFeedState()
            )
        }
    }

    private fun stopControlServer() {
        controlServer?.stop()
        controlServer = null
        _uiState.update { it.copy(isRemoteConnectedToFeed = false) }
    }

    private fun buildCurrentFeedState(): Protocol.FeedState {
        val current = _uiState.value
        val activeScene = current.sceneStore.activeScene
        val out = current.outputStatus
        return Protocol.FeedState(
            captureGain = audioCaptureEngine.getCaptureGain(),
            captureMuted = audioCaptureEngine.isCaptureMuted(),
            micGain = audioCaptureEngine.getMicGain(),
            micMuted = audioCaptureEngine.isMicMuted(),
            micAvailable = audioCaptureEngine.isMicAvailable(),
            localMonitor = audioCaptureEngine.isLocalMonitorEnabled(),
            audioStreaming = audioStreamer.isStreaming(),
            buttonLabels = buttonActionRegistry.getLabels(),
            activeSceneId = activeScene.id,
            activeSceneName = activeScene.name,
            scenes = current.sceneStore.scenes.map { Protocol.SceneSummary(it.id, it.name) },
            hdmiVisible = activeScene.hdmiEnabled,
            cameraVisible = activeScene.cameraLayout != CameraLayout.OFF,
            cameraFront = activeScene.cameraFront,
            overlayVisible = activeScene.pngOverlayEnabled && activeScene.pngOverlayUri != null,
            logoVisible = activeScene.logoOverlay.enabled && activeScene.logoOverlay.uri != null,
            textOverlayVisible = activeScene.textOverlay.enabled,
            backdropVisible = activeScene.backdrop.enabled,
            isRecording = out.isRecording,
            recordingDurationSec = out.recordingDurationSec,
            isStreaming = out.isStreaming,
            streamStatusText = out.streamStatusText,
            enhancementEnabled = current.videoEnhancement.enabled,
            programFullscreen = current.isProgramFullscreen,
            scaleModeFill = activeScene.hdmiScaleMode == ScaleMode.FILL
        )
    }

    private fun syncFeedStateToRemote() {
        val state = buildCurrentFeedState()
        _uiState.update { it.copy(feedState = state) }
        controlServer?.updateState(state)
    }

    fun feedSetCaptureGain(gain: Float) {
        audioCaptureEngine.setCaptureGain(gain)
        syncFeedStateToRemote()
    }

    fun feedSetCaptureMute(muted: Boolean) {
        audioCaptureEngine.setCaptureMuted(muted)
        syncFeedStateToRemote()
    }

    fun feedSetMicGain(gain: Float) {
        audioCaptureEngine.setMicGain(gain)
        syncFeedStateToRemote()
    }

    fun feedSetMicMute(muted: Boolean) {
        audioCaptureEngine.setMicMuted(muted)
        syncFeedStateToRemote()
    }

    fun feedToggleLocalMonitor() {
        val newLocal = !audioCaptureEngine.isLocalMonitorEnabled()
        audioCaptureEngine.setLocalMonitorEnabled(newLocal)
        syncFeedStateToRemote()
    }

    fun feedSetLocalMonitor(enabled: Boolean) {
        audioCaptureEngine.setLocalMonitorEnabled(enabled)
        syncFeedStateToRemote()
    }

    // --- Remote Subsystems ---
    private fun startRemoteSubsystems() {
        if (controlClient != null) return

        val client = ControlClient(
            context = getApplication(),
            listener = object : ControlClientListener {
                override fun onStateReceived(state: Protocol.FeedState) {
                    _uiState.update { it.copy(feedState = state) }
                }

                override fun onMetersReceived(mic: Protocol.SourceMeter, capture: Protocol.SourceMeter) {
                    _uiState.update {
                        it.copy(
                            remoteMicMeter = mic,
                            remoteCaptureMeter = capture
                        )
                    }
                }

                override fun onAuthFailed(reason: String) {
                    _uiState.update { it.copy(errorMessage = "PIN Authentication Failed: $reason") }
                }

                override fun onTokenAcquired(token: String) {
                    prefs.edit().putString(KEY_SAVED_TOKEN, token).apply()
                }
            }
        )

        controlClient = client
        client.startDiscovery()

        viewModelScope.launch {
            client.connectionStatus.collect { status ->
                _uiState.update { it.copy(remoteConnectionStatus = status) }
                if (status == ConnectionStatus.LOST) {
                    _uiState.update {
                        it.copy(
                            remoteMicMeter = Protocol.SourceMeter.SILENCE,
                            remoteCaptureMeter = Protocol.SourceMeter.SILENCE
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            client.discoveredFeeds.collect { feeds ->
                _uiState.update { it.copy(discoveredFeeds = feeds) }
            }
        }

        viewModelScope.launch {
            client.latencyMs.collect { rtt ->
                _uiState.update { it.copy(remoteLatencyMs = rtt) }
            }
        }

        viewModelScope.launch {
            client.lastCommandAck.collect { ack ->
                _uiState.update { it.copy(lastRemoteCommandAck = ack) }
            }
        }

        val lastIp = prefs.getString(KEY_LAST_FEED_IP, null)
        val savedToken = prefs.getString(KEY_SAVED_TOKEN, null)
        if (!lastIp.isNullOrEmpty()) {
            remoteConnect(lastIp, "1234", savedToken)
        }
    }

    private fun stopRemoteSubsystems() {
        stopRemoteAudioStream()
        controlClient?.stop()
        controlClient = null
        _uiState.update {
            it.copy(
                isRemoteListening = false,
                remoteConnectionStatus = ConnectionStatus.SEARCHING,
                discoveredFeeds = emptyList(),
                remoteMicMeter = Protocol.SourceMeter.SILENCE,
                remoteCaptureMeter = Protocol.SourceMeter.SILENCE
            )
        }
    }

    fun remoteConnect(host: String, pin: String, token: String? = null) {
        prefs.edit().putString(KEY_LAST_FEED_IP, host).apply()
        _uiState.update { it.copy(connectedFeedIp = host) }
        val effectiveToken = token ?: prefs.getString(KEY_SAVED_TOKEN, null)
        controlClient?.connectTo(host, Protocol.CONTROL_PORT, pin, effectiveToken)
    }

    fun remoteReconnect() {
        controlClient?.reconnect()
    }

    fun remoteSetGain(source: String, value: Float) {
        controlClient?.setGain(source, value)
    }

    fun remoteSetMute(source: String, muted: Boolean) {
        controlClient?.setMute(source, muted)
    }

    fun remoteButtonClick(actionId: String) {
        controlClient?.sendButton(actionId)
    }

    fun remoteButtonClick(id: Int) {
        controlClient?.sendButton(id.toString())
    }

    fun remoteSetLocalMonitor(enabled: Boolean) {
        controlClient?.setLocalMonitor(enabled)
    }

    fun remoteSendCommand(
        action: String,
        targetId: String? = null,
        strArg: String? = null,
        floatArg: Float? = null,
        boolArg: Boolean? = null
    ) {
        controlClient?.sendCommand(action, targetId, strArg, floatArg, boolArg)
    }

    fun acceptEula() {
        com.example.ui.acceptEula(getApplication())
        _uiState.update { it.copy(currentScreen = CurrentScreen.START) }
    }

    fun remoteToggleListen() {
        val willListen = !_uiState.value.isRemoteListening
        _uiState.update { it.copy(isRemoteListening = willListen) }
        prefs.edit().putBoolean(KEY_REMOTE_LISTEN, willListen).apply()

        if (willListen) {
            controlClient?.startAudioStream()
            val host = _uiState.value.connectedFeedIp ?: "127.0.0.1"
            val token = prefs.getString(KEY_SAVED_TOKEN, "") ?: ""
            startRemoteAudioStream(host, token)
        } else {
            controlClient?.stopAudioStream()
            stopRemoteAudioStream()
        }
    }

    fun remoteSetMonitorVolume(volume: Float) {
        _uiState.update { it.copy(remoteMonitorVolume = volume) }
        prefs.edit().putFloat(KEY_REMOTE_VOL, volume).apply()
        remoteAudioPlayer?.setMonitorVolume(volume)
    }

    private fun startRemoteAudioStream(host: String, token: String) {
        RemoteAudioService.stopStreaming(getApplication())
        remoteAudioPlayer?.stop()
        remoteAudioPlayer = null
        val player = RemoteAudioPlayer(getApplication()) { stats ->
            _uiState.update { it.copy(remoteAudioStats = stats) }
        }
        remoteAudioPlayer = player
        player.setMonitorVolume(_uiState.value.remoteMonitorVolume)
        player.start(host, token)

        RemoteAudioService.startStreaming(getApplication(), host, token)
    }

    private fun stopRemoteAudioStream() {
        remoteAudioPlayer?.stop()
        remoteAudioPlayer = null
        RemoteAudioService.stopStreaming(getApplication())
    }

    // --- USB and Capture Methods (Feed Mode) ---
    fun setSystemPermissions(hasCamera: Boolean, hasAudio: Boolean) {
        _uiState.update {
            it.copy(
                hasCameraPermission = hasCamera,
                hasAudioPermission = hasAudio
            )
        }
        if (hasAudio && _uiState.value.currentScreen != CurrentScreen.REMOTE) {
            audioCaptureEngine.ensureRunning()
        }
        if (hasCamera && _uiState.value.currentScreen != CurrentScreen.REMOTE) {
            checkInitialUsbDevices()
        }
    }

    fun refreshUsbOnResume() {
        val screen = _uiState.value.currentScreen
        if (screen == CurrentScreen.EULA || screen == CurrentScreen.REMOTE) return
        usbMonitorManager.start()
        checkInitialUsbDevices()
    }

    private fun coerceCameraLayoutForCaptureCard() {
        if (_uiState.value.cameraLayout == CameraLayout.FULL_SCREEN) {
            _uiState.update { it.copy(cameraLayout = CameraLayout.OFF) }
            prefs.edit().putInt(KEY_CAMERA_LAYOUT, CameraLayout.OFF.ordinal).apply()
        }
    }

    private fun checkInitialUsbDevices() {
        val screen = _uiState.value.currentScreen
        if (screen == CurrentScreen.REMOTE || screen == CurrentScreen.EULA) return
        val devices = usbMonitorManager.getConnectedUvcDevices()
        if (devices.isNotEmpty()) {
            val device = devices.first()
            audioCaptureEngine.setActiveCaptureUsbDevice(device, usbMonitorManager.getDeviceName(device))
            val hasPerm = usbMonitorManager.hasPermission(device)
            val previousAttachedId = _uiState.value.attachedDevice?.deviceId
            coerceCameraLayoutForCaptureCard()
            _uiState.update {
                it.copy(
                    attachedDevice = device,
                    hasUsbPermission = hasPerm
                )
            }
            val alreadyOpened = activeCtrlBlock != null && previousAttachedId == device.deviceId
            if (!alreadyOpened) {
                if (screen == CurrentScreen.PLAYER && (hasPerm || autoRequestedPermissionDeviceId != device.deviceId)) {
                    autoRequestedPermissionDeviceId = device.deviceId
                    usbMonitorManager.requestPermission(device)
                } else if (screen == CurrentScreen.CONNECT && hasPerm) {
                    usbMonitorManager.requestPermission(device)
                }
            }
        } else {
            audioCaptureEngine.setActiveCaptureUsbDevice(null, null)
            _uiState.update {
                it.copy(
                    attachedDevice = null,
                    hasUsbPermission = false,
                    supportedQualityModes = emptyList()
                )
            }
        }
    }

    private fun onUsbDeviceAttached(device: UsbDevice) {
        if (_uiState.value.currentScreen == CurrentScreen.REMOTE) return
        if (!usbMonitorManager.isLikelyCaptureDevice(device)) return
        val existing = _uiState.value.attachedDevice
        if (existing != null && existing.deviceId != device.deviceId &&
            usbMonitorManager.isUvcDevice(existing) && !usbMonitorManager.isUvcDevice(device)
        ) {
            return
        }
        audioCaptureEngine.setActiveCaptureUsbDevice(device, usbMonitorManager.getDeviceName(device))
        val hasPerm = usbMonitorManager.hasPermission(device)
        coerceCameraLayoutForCaptureCard()
        _uiState.update {
            it.copy(
                attachedDevice = device,
                hasUsbPermission = hasPerm
            )
        }
        if (_uiState.value.currentScreen == CurrentScreen.PLAYER || hasPerm) {
            autoRequestedPermissionDeviceId = device.deviceId
            usbMonitorManager.requestPermission(device)
        }
        audioCaptureEngine.refreshDevices()
    }

    private fun onUsbDeviceDetached(device: UsbDevice) {
        if (autoRequestedPermissionDeviceId == device.deviceId) {
            autoRequestedPermissionDeviceId = null
        }
        if (_uiState.value.attachedDevice?.deviceId == device.deviceId) {
            uvcCaptureEngine.close()
            activeCtrlBlock = null
            audioCaptureEngine.setActiveCaptureUsbDevice(null, null)
            _uiState.update {
                it.copy(
                    attachedDevice = null,
                    hasUsbPermission = false,
                    supportedQualityModes = emptyList()
                )
            }
        }
        audioCaptureEngine.refreshDevices()
    }

    private fun onUsbDeviceOpened(device: UsbDevice, ctrlBlock: USBMonitor.UsbControlBlock) {
        activeCtrlBlock = ctrlBlock
        audioCaptureEngine.setActiveCaptureUsbDevice(device, usbMonitorManager.getDeviceName(device))
        val wasRemote = _uiState.value.currentScreen == CurrentScreen.REMOTE
        if (!wasRemote) {
            stopRemoteSubsystems()
            prefs.edit().putString(KEY_LAST_MODE, "FEED").apply()
            startFeedSubsystems(scanUsb = false)
            coerceCameraLayoutForCaptureCard()
        }

        _uiState.update {
            it.copy(
                attachedDevice = device,
                hasUsbPermission = true,
                currentScreen = if (wasRemote) it.currentScreen else CurrentScreen.PLAYER
            )
        }

        val modes = uvcCaptureEngine.open(ctrlBlock)
        _uiState.update { it.copy(supportedQualityModes = modes) }

        val savedQualityId = prefs.getString(KEY_QUALITY_MODE, QualityMode.ID_720P_60)
        val selected = modes.find { it.id == savedQualityId && it.isSupportedByCard }
            ?: modes.find { it.id == QualityMode.ID_720P_60 && it.isSupportedByCard }
            ?: modes.find { it.isSupportedByCard }
            ?: modes.firstOrNull()
            ?: QualityMode.DEFAULT_720P_60

        _uiState.update {
            it.copy(currentQualityMode = selected)
        }

        uvcCaptureEngine.startStream(selected)
        audioCaptureEngine.refreshDevices()
        audioCaptureEngine.ensureRunning()
        viewModelScope.launch {
            kotlinx.coroutines.delay(600L)
            if (feedSubsystemsStarted) {
                audioCaptureEngine.refreshDevices()
                audioCaptureEngine.ensureRunning()
            }
        }
    }

    private fun onUsbDeviceClosed(device: UsbDevice) {
        if (_uiState.value.attachedDevice?.deviceId == device.deviceId) {
            uvcCaptureEngine.close()
            activeCtrlBlock = null
        }
    }

    fun scanUsbDevices() {
        usbMonitorManager.start()
        val detected = usbMonitorManager.getConnectedUvcDevices()
        if (detected.isNotEmpty()) {
            val dev = detected.first()
            val name = usbMonitorManager.getDeviceName(dev)
            audioCaptureEngine.setActiveCaptureUsbDevice(dev, name)
            val hasPerm = usbMonitorManager.hasPermission(dev)
            coerceCameraLayoutForCaptureCard()
            _uiState.update {
                it.copy(
                    attachedDevice = dev,
                    hasUsbPermission = hasPerm
                )
            }
            _toastMessageEvent.tryEmit(
                if (hasPerm) "USB device ready: $name" else "Found USB device: $name — tap Grant USB Permission"
            )
        } else {
            audioCaptureEngine.setActiveCaptureUsbDevice(null, null)
            _uiState.update {
                it.copy(
                    attachedDevice = null,
                    hasUsbPermission = false,
                    supportedQualityModes = emptyList()
                )
            }
            _toastMessageEvent.tryEmit("No USB capture card detected. Check USB-C OTG adapter & power.")
        }
    }

    fun requestUsbPermission() {
        usbMonitorManager.start()
        val detected = usbMonitorManager.getConnectedUvcDevices()
        val device = detected.firstOrNull() ?: _uiState.value.attachedDevice
        if (device != null) {
            audioCaptureEngine.setActiveCaptureUsbDevice(device, usbMonitorManager.getDeviceName(device))
            val hasPerm = usbMonitorManager.hasPermission(device)
            coerceCameraLayoutForCaptureCard()
            autoRequestedPermissionDeviceId = device.deviceId
            _uiState.update {
                it.copy(
                    attachedDevice = device,
                    hasUsbPermission = hasPerm
                )
            }
            usbMonitorManager.requestPermission(device)
        } else {
            audioCaptureEngine.setActiveCaptureUsbDevice(null, null)
            _uiState.update {
                it.copy(
                    attachedDevice = null,
                    hasUsbPermission = false,
                    supportedQualityModes = emptyList()
                )
            }
            _toastMessageEvent.tryEmit("No USB capture device found. Please connect HDMI capture card via OTG.")
        }
    }

    fun startPlayerManually() {
        val block = activeCtrlBlock
        if (block != null) {
            stopRemoteSubsystems()
            prefs.edit().putString(KEY_LAST_MODE, "FEED").apply()
            startFeedSubsystems(scanUsb = false)
            coerceCameraLayoutForCaptureCard()
            val mode = _uiState.value.currentQualityMode
            uvcCaptureEngine.startStream(mode)
            _uiState.update { it.copy(currentScreen = CurrentScreen.PLAYER) }
        } else if (_uiState.value.attachedDevice != null) {
            requestUsbPermission()
        } else {
            selectFeedMode()
        }
    }

    fun selectQualityMode(mode: QualityMode) {
        if (!mode.isSupportedByCard) return
        _uiState.update { it.copy(currentQualityMode = mode) }
        prefs.edit().putString(KEY_QUALITY_MODE, mode.id).apply()
        uvcCaptureEngine.restartStreamWithMode(mode)
    }

    fun toggleScaleMode() {
        val newScale = if (_uiState.value.scaleMode == ScaleMode.FIT) ScaleMode.FILL else ScaleMode.FIT
        mjpegPlayer.setScaleMode(newScale)
        val updatedStore = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(hdmiScaleMode = newScale)
        }
        _uiState.update { it.copy(scaleMode = newScale, sceneStore = updatedStore) }
        prefs.edit().putString(KEY_SCALE_MODE, newScale.name).apply()
        syncFeedStateToRemote()
    }

    private fun updateVideoEnhancement(transform: (VideoEnhancementConfig) -> VideoEnhancementConfig) {
        val updated = transform(_uiState.value.videoEnhancement)
        mjpegPlayer.setVideoEnhancementConfig(updated)
        _uiState.update { it.copy(videoEnhancement = updated) }
        prefs.edit()
            .putBoolean(KEY_ENHANCE_ENABLED, updated.enabled)
            .putFloat(KEY_ENHANCE_NOISE, updated.noiseReduction)
            .putBoolean(KEY_ENHANCE_TEMPORAL, updated.temporalDenoise)
            .putFloat(KEY_ENHANCE_SHARP, updated.sharpening)
            .putInt(KEY_ENHANCE_UPSCALE, updated.upscaleMode.ordinal)
            .putBoolean(KEY_ENHANCE_FORCE_43, updated.forceAspect43)
            .putInt(KEY_ENHANCE_ALGO, updated.upscalerAlgorithm.ordinal)
            .putFloat(KEY_ENHANCE_COMPOSITE, updated.compositeCleanup)
            .putFloat(KEY_ENHANCE_DEBAND, updated.debanding)
            .putInt(KEY_ENHANCE_PRESET, updated.colorGradePreset.ordinal)
            .putFloat(KEY_ENHANCE_BLACK, updated.blackLevelExpand)
            .putFloat(KEY_ENHANCE_CONTRAST, updated.contrast)
            .putFloat(KEY_ENHANCE_VIBRANCE, updated.vibrance)
            .putFloat(KEY_ENHANCE_WARMTH, updated.warmth)
            .putFloat(KEY_ENHANCE_SCANLINES, updated.scanlines)
            .apply()
    }

    fun setVideoEnhancementEnabled(enabled: Boolean) {
        updateVideoEnhancement { it.copy(enabled = enabled) }
    }

    fun setVideoNoiseReduction(amount: Float) {
        updateVideoEnhancement { it.copy(noiseReduction = amount.coerceIn(0f, 1f)) }
    }

    fun setVideoTemporalDenoise(enabled: Boolean) {
        updateVideoEnhancement { it.copy(temporalDenoise = enabled) }
    }

    fun setVideoSharpening(amount: Float) {
        updateVideoEnhancement { it.copy(sharpening = amount.coerceIn(0f, 1f)) }
    }

    fun setVideoUpscaleMode(mode: UpscaleMode) {
        updateVideoEnhancement { it.copy(upscaleMode = mode) }
    }

    fun setVideoForceAspect43(force43: Boolean) {
        updateVideoEnhancement { it.copy(forceAspect43 = force43) }
    }

    fun setVideoUpscalerAlgorithm(algo: UpscalerAlgorithm) {
        updateVideoEnhancement { it.copy(upscalerAlgorithm = algo) }
    }

    fun setVideoCompositeCleanup(amount: Float) {
        updateVideoEnhancement { it.copy(compositeCleanup = amount.coerceIn(0f, 1f)) }
    }

    fun setVideoDebanding(amount: Float) {
        updateVideoEnhancement { it.copy(debanding = amount.coerceIn(0f, 1f)) }
    }

    fun selectVideoColorGradePreset(preset: ColorGradePreset) {
        updateVideoEnhancement { applyColorGradePreset(it, preset) }
    }

    fun setVideoBlackLevelExpand(amount: Float) {
        updateVideoEnhancement { it.copy(blackLevelExpand = amount.coerceIn(0f, 1f)) }
    }

    fun setVideoContrast(amount: Float) {
        updateVideoEnhancement { it.copy(contrast = amount.coerceIn(0.8f, 1.5f)) }
    }

    fun setVideoVibrance(amount: Float) {
        updateVideoEnhancement { it.copy(vibrance = amount.coerceIn(0f, 1f)) }
    }

    fun setVideoWarmth(amount: Float) {
        updateVideoEnhancement { it.copy(warmth = amount.coerceIn(-1f, 1f)) }
    }

    fun setVideoScanlines(amount: Float) {
        updateVideoEnhancement { it.copy(scanlines = amount.coerceIn(0f, 1f)) }
    }

    fun resetVideoEnhancement() {
        updateVideoEnhancement { current ->
            VideoEnhancementConfig(enabled = current.enabled)
        }
    }

    fun toggleVideoEnhancementEnabled() {
        setVideoEnhancementEnabled(!_uiState.value.videoEnhancement.enabled)
        syncFeedStateToRemote()
    }

    fun toggleStatsOverlay() {
        val newVisibility = !_uiState.value.isStatsOverlayVisible
        _uiState.update { it.copy(isStatsOverlayVisible = newVisibility) }
        prefs.edit().putBoolean(KEY_STATS_OVERLAY, newVisibility).apply()
    }

    fun selectAudioDevice(device: AudioInputDevice) {
        audioCaptureEngine.selectDevice(device)
        _uiState.update {
            it.copy(
                selectedAudioDevice = device,
                isAudioMuted = audioCaptureEngine.isMuted()
            )
        }
        syncFeedStateToRemote()
    }

    fun refreshAudioDevices() {
        val hasAudio = androidx.core.content.ContextCompat.checkSelfPermission(
            getApplication(),
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        audioCaptureEngine.refreshDevices()
        audioCaptureEngine.ensureRunning()
        _uiState.update {
            it.copy(
                hasAudioPermission = hasAudio,
                isAudioMuted = audioCaptureEngine.isMuted()
            )
        }
        syncFeedStateToRemote()
    }

    fun setAudioVolume(volume: Float) {
        audioCaptureEngine.setVolume(volume)
        _uiState.update { it.copy(audioVolume = volume) }
        prefs.edit().putFloat(KEY_AUDIO_VOLUME, volume).apply()
    }

    fun toggleAudioMute() {
        val newMute = !_uiState.value.isAudioMuted
        audioCaptureEngine.setMute(newMute)
        if (!newMute) {
            audioCaptureEngine.setCaptureMuted(false)
        }
        _uiState.update { it.copy(isAudioMuted = newMute) }
        prefs.edit().putBoolean(KEY_AUDIO_MUTED, newMute).apply()
        syncFeedStateToRemote()
    }

    // --- PNG overlay & Per-Scene Overlay/Source State ---
    private fun applyActiveSceneToUi(store: StudioSceneStore) {
        val active = store.activeScene
        val coercedCamLayout = if (_uiState.value.attachedDevice != null && active.cameraLayout == CameraLayout.FULL_SCREEN) {
            CameraLayout.OFF
        } else {
            active.cameraLayout
        }
        mjpegPlayer.setScaleMode(active.hdmiScaleMode)
        _uiState.update {
            it.copy(
                sceneStore = store,
                scaleMode = active.hdmiScaleMode,
                overlayUri = active.pngOverlayUri,
                overlayVisible = active.pngOverlayEnabled,
                overlayCx = active.pngOverlayCx,
                overlayCy = active.pngOverlayCy,
                overlayWidth = active.pngOverlayWidth,
                cameraLayout = coercedCamLayout,
                cameraFront = active.cameraFront,
                cameraPipSize = active.cameraPipSize,
                cameraAspectRatio = active.cameraAspectRatio,
                cameraBorder = active.cameraBorder
            )
        }
        syncFeedStateToRemote()
    }

    fun selectScene(sceneId: String) {
        val updated = sceneRepository.selectScene(_uiState.value.sceneStore, sceneId)
        applyActiveSceneToUi(updated)
    }

    fun createScene(name: String) {
        val updated = sceneRepository.createScene(_uiState.value.sceneStore, name)
        applyActiveSceneToUi(updated)
    }

    fun renameScene(sceneId: String, newName: String) {
        val updated = sceneRepository.renameScene(_uiState.value.sceneStore, sceneId, newName)
        applyActiveSceneToUi(updated)
    }

    fun duplicateScene(sceneId: String) {
        val updated = sceneRepository.duplicateScene(_uiState.value.sceneStore, sceneId)
        applyActiveSceneToUi(updated)
    }

    fun deleteScene(sceneId: String) {
        val updated = sceneRepository.deleteScene(_uiState.value.sceneStore, sceneId)
        applyActiveSceneToUi(updated)
    }

    fun setActiveSceneHdmiEnabled(enabled: Boolean) {
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(hdmiEnabled = enabled)
        }
        applyActiveSceneToUi(updated)
    }

    fun setLogoOverlayImage(uri: String) {
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(logoOverlay = it.logoOverlay.copy(uri = uri, enabled = true))
        }
        applyActiveSceneToUi(updated)
    }

    fun toggleLogoOverlay() {
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(logoOverlay = it.logoOverlay.copy(enabled = !it.logoOverlay.enabled))
        }
        applyActiveSceneToUi(updated)
    }

    fun saveLogoOverlayTransform(cx: Float, cy: Float, width: Float) {
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(logoOverlay = it.logoOverlay.copy(cx = cx, cy = cy, widthFraction = width))
        }
        applyActiveSceneToUi(updated)
    }

    fun clearLogoOverlay() {
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(logoOverlay = it.logoOverlay.copy(uri = null, enabled = false))
        }
        applyActiveSceneToUi(updated)
    }

    fun updateActiveTextOverlay(config: TextOverlayConfig) {
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(textOverlay = config)
        }
        applyActiveSceneToUi(updated)
    }

    fun updateActiveBackdrop(config: BackdropConfig) {
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(backdrop = config)
        }
        applyActiveSceneToUi(updated)
    }

    fun toggleProgramFullscreen() {
        _uiState.update { it.copy(isProgramFullscreen = !it.isProgramFullscreen) }
        syncFeedStateToRemote()
    }

    // --- Recording & RTMP Streaming Controls ---
    fun startRecording(): Pair<Boolean, String> {
        val res = studioOutputEngine.startRecording()
        _toastMessageEvent.tryEmit(res.second)
        syncFeedStateToRemote()
        return res
    }

    fun stopRecording(): Pair<Boolean, String> {
        val res = studioOutputEngine.stopRecording()
        _toastMessageEvent.tryEmit(res.second)
        syncFeedStateToRemote()
        return res
    }

    fun toggleRecording(): Pair<Boolean, String> {
        return if (_uiState.value.outputStatus.isRecording) stopRecording() else startRecording()
    }

    fun updateStreamPlatform(preset: StreamPlatformPreset) {
        val cur = _uiState.value.streamConfig
        val next = cur.copy(
            platform = preset,
            serverUrl = if (preset == StreamPlatformPreset.CUSTOM) cur.serverUrl else preset.defaultIngestUrl
        )
        saveStreamConfig(next)
    }

    fun updateStreamServerUrl(url: String) {
        saveStreamConfig(_uiState.value.streamConfig.copy(serverUrl = url))
    }

    fun updateStreamKey(key: String) {
        saveStreamConfig(_uiState.value.streamConfig.copy(streamKey = key))
    }

    fun updateStreamBitrate(kbps: Int) {
        saveStreamConfig(_uiState.value.streamConfig.copy(videoBitrateKbps = kbps))
    }

    fun updateStreamFps(fps: Int) {
        saveStreamConfig(_uiState.value.streamConfig.copy(fps = fps))
    }

    private fun saveStreamConfig(cfg: StreamConfig) {
        _uiState.update { it.copy(streamConfig = cfg) }
        prefs.edit()
            .putString(KEY_STREAM_PLATFORM, cfg.platform.name)
            .putString(KEY_STREAM_URL, cfg.serverUrl)
            .putString(KEY_STREAM_KEY, cfg.streamKey)
            .putInt(KEY_STREAM_BITRATE, cfg.videoBitrateKbps)
            .putInt(KEY_STREAM_FPS, cfg.fps)
            .apply()
    }

    fun startStreaming(): Pair<Boolean, String> {
        val res = studioOutputEngine.startStreaming(_uiState.value.streamConfig)
        _toastMessageEvent.tryEmit(res.second)
        syncFeedStateToRemote()
        return res
    }

    fun stopStreaming(): Pair<Boolean, String> {
        val res = studioOutputEngine.stopStreaming()
        _toastMessageEvent.tryEmit(res.second)
        syncFeedStateToRemote()
        return res
    }

    fun toggleStreaming(): Pair<Boolean, String> {
        return if (_uiState.value.outputStatus.isStreaming) stopStreaming() else startStreaming()
    }

    fun executeStudioCommand(command: Protocol.CommandMessage): Pair<Boolean, String> {
        return when (command.action) {
            StudioCommandActions.SWITCH_SCENE -> {
                val targetId = command.targetId ?: return Pair(false, "Missing scene ID")
                val scene = _uiState.value.sceneStore.scenes.firstOrNull { it.id == targetId }
                    ?: return Pair(false, "Scene not found")
                selectScene(targetId)
                Pair(true, "Scene: ${scene.name}")
            }
            StudioCommandActions.TOGGLE_SOURCE, StudioCommandActions.SET_SOURCE_VISIBLE -> {
                val src = StudioSourceType.fromKey(command.targetId)
                    ?: return Pair(false, "Unknown source: ${command.targetId}")
                val active = _uiState.value.sceneStore.activeScene
                val desired = command.boolArg
                when (src) {
                    StudioSourceType.HDMI_CAPTURE -> {
                        val next = desired ?: !active.hdmiEnabled
                        setActiveSceneHdmiEnabled(next)
                        Pair(true, "HDMI ${if (next) "shown" else "hidden"}")
                    }
                    StudioSourceType.CAMERA -> {
                        val nextOn = desired ?: (active.cameraLayout == CameraLayout.OFF)
                        setCameraLayout(if (nextOn) CameraLayout.PIP_BOTTOM_RIGHT else CameraLayout.OFF)
                        Pair(true, "Camera ${if (nextOn) "shown" else "hidden"}")
                    }
                    StudioSourceType.PNG_OVERLAY -> {
                        val nextOn = desired ?: !active.pngOverlayEnabled
                        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
                            it.copy(pngOverlayEnabled = nextOn)
                        }
                        applyActiveSceneToUi(updated)
                        Pair(true, "PNG Overlay ${if (nextOn) "shown" else "hidden"}")
                    }
                    StudioSourceType.LOGO_OVERLAY -> {
                        val nextOn = desired ?: !active.logoOverlay.enabled
                        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
                            it.copy(logoOverlay = it.logoOverlay.copy(enabled = nextOn))
                        }
                        applyActiveSceneToUi(updated)
                        Pair(true, "Logo ${if (nextOn) "shown" else "hidden"}")
                    }
                    StudioSourceType.TEXT_OVERLAY -> {
                        val nextOn = desired ?: !active.textOverlay.enabled
                        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
                            it.copy(textOverlay = it.textOverlay.copy(enabled = nextOn))
                        }
                        applyActiveSceneToUi(updated)
                        Pair(true, "Text Overlay ${if (nextOn) "shown" else "hidden"}")
                    }
                    StudioSourceType.SCENE_BACKDROP -> {
                        val nextOn = desired ?: !active.backdrop.enabled
                        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
                            it.copy(backdrop = it.backdrop.copy(enabled = nextOn))
                        }
                        applyActiveSceneToUi(updated)
                        Pair(true, "Backdrop ${if (nextOn) "shown" else "hidden"}")
                    }
                }
            }
            StudioCommandActions.TOGGLE_OVERLAY -> {
                when (command.targetId) {
                    "logo" -> {
                        toggleLogoOverlay()
                        Pair(true, "Toggled Logo Overlay")
                    }
                    "text" -> {
                        val active = _uiState.value.sceneStore.activeScene
                        updateActiveTextOverlay(active.textOverlay.copy(enabled = !active.textOverlay.enabled))
                        Pair(true, "Toggled Text Overlay")
                    }
                    else -> {
                        toggleOverlay()
                        Pair(true, "Toggled PNG Overlay")
                    }
                }
            }
            StudioCommandActions.MUTE_MIC -> {
                val targetMuted = command.boolArg ?: !audioCaptureEngine.isMicMuted()
                feedSetMicMute(targetMuted)
                Pair(true, if (targetMuted) "Mic muted" else "Mic unmuted")
            }
            StudioCommandActions.MUTE_CAPTURE -> {
                val targetMuted = command.boolArg ?: !audioCaptureEngine.isCaptureMuted()
                feedSetCaptureMute(targetMuted)
                Pair(true, if (targetMuted) "Capture muted" else "Capture unmuted")
            }
            StudioCommandActions.ADJUST_GAIN -> {
                val delta = command.floatArg ?: 0.1f
                if (command.targetId == Protocol.SRC_MIC) {
                    val next = (audioCaptureEngine.getMicGain() + delta).coerceIn(0f, 1f)
                    feedSetMicGain(next)
                    Pair(true, "Mic ${(next * 100).toInt()}%")
                } else {
                    val next = (audioCaptureEngine.getCaptureGain() + delta).coerceIn(0f, 1f)
                    feedSetCaptureGain(next)
                    Pair(true, "Game ${(next * 100).toInt()}%")
                }
            }
            StudioCommandActions.SET_GAIN -> {
                val valF = (command.floatArg ?: 1.0f).coerceIn(0f, 1f)
                if (command.targetId == Protocol.SRC_MIC) {
                    feedSetMicGain(valF)
                    Pair(true, "Mic ${(valF * 100).toInt()}%")
                } else {
                    feedSetCaptureGain(valF)
                    Pair(true, "Game ${(valF * 100).toInt()}%")
                }
            }
            StudioCommandActions.TOGGLE_LOCAL_MONITOR -> {
                val target = command.boolArg ?: !audioCaptureEngine.isLocalMonitorEnabled()
                feedSetLocalMonitor(target)
                Pair(true, if (target) "Monitor ON" else "Monitor OFF")
            }
            StudioCommandActions.START_REC -> startRecording()
            StudioCommandActions.STOP_REC -> stopRecording()
            StudioCommandActions.TOGGLE_REC -> toggleRecording()
            StudioCommandActions.START_STREAM -> startStreaming()
            StudioCommandActions.STOP_STREAM -> stopStreaming()
            StudioCommandActions.TOGGLE_STREAM -> toggleStreaming()
            StudioCommandActions.TOGGLE_CAMERA -> {
                cycleCameraLayout()
                Pair(true, "Camera: ${_uiState.value.cameraLayout.label}")
            }
            StudioCommandActions.FLIP_CAMERA -> {
                flipCamera()
                Pair(true, if (_uiState.value.cameraFront) "Front Camera" else "Back Camera")
            }
            StudioCommandActions.PIP_SIZE -> {
                cycleCameraPipSize()
                Pair(true, "PiP: ${_uiState.value.cameraPipSize.label}")
            }
            StudioCommandActions.ASPECT_RATIO -> {
                cycleCameraAspectRatio()
                Pair(true, "Aspect: ${_uiState.value.cameraAspectRatio.label}")
            }
            StudioCommandActions.CAMERA_BORDER -> {
                toggleCameraBorder()
                Pair(true, if (_uiState.value.cameraBorder) "Camera Border ON" else "Camera Border OFF")
            }
            StudioCommandActions.FIT_FILL -> {
                toggleScaleMode()
                Pair(true, "Scale: ${_uiState.value.scaleMode.name}")
            }
            StudioCommandActions.TOGGLE_ENHANCEMENT -> {
                toggleVideoEnhancementEnabled()
                Pair(true, if (_uiState.value.videoEnhancement.enabled) "SD+ Enhancement ON" else "SD+ Enhancement OFF")
            }
            StudioCommandActions.TOGGLE_FULLSCREEN_PROGRAM -> {
                toggleProgramFullscreen()
                Pair(true, if (_uiState.value.isProgramFullscreen) "Program Fullscreen" else "Studio UI Visible")
            }
            else -> Pair(false, "Unknown command: ${command.action}")
        }
    }

    fun setOverlayImage(uri: String) {
        prefs.edit().putString("pref_overlay_uri", uri).putBoolean("pref_overlay_visible", true).apply()
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(pngOverlayUri = uri, pngOverlayEnabled = true)
        }
        applyActiveSceneToUi(updated)
    }

    fun toggleOverlay() {
        val visible = !_uiState.value.overlayVisible
        prefs.edit().putBoolean("pref_overlay_visible", visible).apply()
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(pngOverlayEnabled = visible)
        }
        applyActiveSceneToUi(updated)
    }

    fun saveOverlayTransform(cx: Float, cy: Float, width: Float) {
        prefs.edit()
            .putFloat("pref_overlay_cx", cx)
            .putFloat("pref_overlay_cy", cy)
            .putFloat("pref_overlay_w", width)
            .apply()
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(pngOverlayCx = cx, pngOverlayCy = cy, pngOverlayWidth = width)
        }
        applyActiveSceneToUi(updated)
    }

    fun clearOverlay() {
        prefs.edit().remove("pref_overlay_uri").putBoolean("pref_overlay_visible", false).apply()
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(pngOverlayUri = null, pngOverlayEnabled = false)
        }
        applyActiveSceneToUi(updated)
    }

    fun resetOverlayPosition() {
        saveOverlayTransform(0.5f, 0.5f, 0.35f)
    }

    fun dismissFeedbackWarning() {
        _uiState.update { it.copy(feedbackWarningVisible = false) }
    }

    fun setCameraLayout(layout: CameraLayout) {
        val coerced = if (_uiState.value.attachedDevice != null && layout == CameraLayout.FULL_SCREEN) {
            CameraLayout.OFF
        } else {
            layout
        }
        prefs.edit().putInt(KEY_CAMERA_LAYOUT, coerced.ordinal).apply()
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(cameraLayout = coerced)
        }
        applyActiveSceneToUi(updated)
    }

    fun cycleCameraLayout() {
        var next = _uiState.value.cameraLayout.next()
        if (_uiState.value.attachedDevice != null && next == CameraLayout.FULL_SCREEN) {
            next = next.next()
        }
        setCameraLayout(next)
    }

    fun flipCamera() {
        val newFront = !_uiState.value.cameraFront
        prefs.edit().putBoolean(KEY_CAMERA_FRONT, newFront).apply()
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(cameraFront = newFront)
        }
        applyActiveSceneToUi(updated)
    }

    fun cycleCameraPipSize() {
        val next = _uiState.value.cameraPipSize.next()
        setCameraPipSize(next)
    }

    fun setCameraPipSize(size: CameraPipSize) {
        prefs.edit().putInt(KEY_CAMERA_PIP_SIZE, size.ordinal).apply()
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(cameraPipSize = size)
        }
        applyActiveSceneToUi(updated)
    }

    fun cycleCameraAspectRatio() {
        val next = _uiState.value.cameraAspectRatio.next()
        setCameraAspectRatio(next)
    }

    fun setCameraAspectRatio(ratio: CameraAspectRatio) {
        prefs.edit().putInt(KEY_CAMERA_ASPECT_RATIO, ratio.ordinal).apply()
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(cameraAspectRatio = ratio)
        }
        applyActiveSceneToUi(updated)
    }

    fun toggleCameraBorder() {
        setCameraBorder(!_uiState.value.cameraBorder)
    }

    fun setCameraBorder(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CAMERA_BORDER, enabled).apply()
        val updated = sceneRepository.updateScene(_uiState.value.sceneStore) {
            it.copy(cameraBorder = enabled)
        }
        applyActiveSceneToUi(updated)
    }

    // --- Stream Deck Remote Controller Customization & Execution ---

    fun toggleDeckEditMode() {
        _uiState.update { it.copy(deckEditMode = !it.deckEditMode) }
    }

    fun selectDeckLayout(layoutId: String) {
        val updated = deckRepository.selectLayout(_uiState.value.deckStore, layoutId)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun createDeckLayout(name: String) {
        val updated = deckRepository.createLayout(_uiState.value.deckStore, name)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun renameDeckLayout(layoutId: String, newName: String) {
        val updated = deckRepository.renameLayout(_uiState.value.deckStore, layoutId, newName)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun duplicateDeckLayout(layoutId: String) {
        val updated = deckRepository.duplicateLayout(_uiState.value.deckStore, layoutId)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun deleteDeckLayout(layoutId: String) {
        val updated = deckRepository.deleteLayout(_uiState.value.deckStore, layoutId)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun selectDeckPage(pageIndex: Int) {
        val updated = deckRepository.selectPage(_uiState.value.deckStore, pageIndex)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun addDeckPage(name: String) {
        val updated = deckRepository.addPage(_uiState.value.deckStore, name)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun deleteDeckPage(pageId: String) {
        val updated = deckRepository.deletePage(_uiState.value.deckStore, pageId)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun setDeckPageGridSize(pageId: String, gridSize: DeckGridSize) {
        val updated = deckRepository.setPageGridSize(_uiState.value.deckStore, pageId, gridSize)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun upsertDeckButton(pageId: String, button: DeckButtonConfig) {
        val updated = deckRepository.upsertButton(_uiState.value.deckStore, pageId, button)
        _uiState.update {
            it.copy(
                deckStore = updated,
                pendingDeckButtonImagePath = null
            )
        }
    }

    fun removeDeckButton(pageId: String, buttonId: String) {
        val updated = deckRepository.removeButton(_uiState.value.deckStore, pageId, buttonId)
        _uiState.update {
            it.copy(
                deckStore = updated,
                pendingDeckButtonImagePath = null
            )
        }
    }

    fun moveOrSwapDeckButton(pageId: String, fromSlot: Int, toSlot: Int) {
        val updated = deckRepository.moveOrSwapButton(_uiState.value.deckStore, pageId, fromSlot, toSlot)
        _uiState.update { it.copy(deckStore = updated) }
    }

    fun importDeckButtonImage(uri: Uri) {
        val path = deckRepository.importButtonImage(getApplication(), uri)
        if (path != null) {
            _uiState.update { it.copy(pendingDeckButtonImagePath = path) }
        } else {
            _toastMessageEvent.tryEmit("Failed to import button image")
        }
    }

    fun clearPendingDeckButtonImage() {
        _uiState.update { it.copy(pendingDeckButtonImagePath = null) }
    }

    fun exportActiveDeckLayoutJson(): String {
        return deckRepository.exportLayoutJson(_uiState.value.deckStore.activeLayout)
    }

    fun importDeckLayoutJson(rawJson: String) {
        deckRepository.importLayoutJson(_uiState.value.deckStore, rawJson)
            .onSuccess { updated ->
                _uiState.update { it.copy(deckStore = updated) }
                _toastMessageEvent.tryEmit("Imported layout: ${updated.activeLayout.name}")
            }
            .onFailure { err ->
                _toastMessageEvent.tryEmit("Import failed: ${err.message ?: "Invalid file"}")
            }
    }

    fun executeDeckButton(button: DeckButtonConfig) {
        val store = _uiState.value.deckStore
        when (button.actionType) {
            DeckActionType.NEXT_PAGE -> {
                val maxIdx = (store.activeLayout.pages.size - 1).coerceAtLeast(0)
                if (store.safePageIndex < maxIdx) selectDeckPage(store.safePageIndex + 1)
            }
            DeckActionType.PREV_PAGE -> {
                if (store.safePageIndex > 0) selectDeckPage(store.safePageIndex - 1)
            }
            DeckActionType.GO_TO_PAGE -> {
                val targetIdx = button.targetId?.toIntOrNull() ?: 0
                selectDeckPage(targetIdx)
            }
            DeckActionType.SWITCH_SCENE ->
                remoteSendCommand(StudioCommandActions.SWITCH_SCENE, targetId = button.targetId)
            DeckActionType.TOGGLE_SOURCE ->
                remoteSendCommand(StudioCommandActions.TOGGLE_SOURCE, targetId = button.targetId)
            DeckActionType.TOGGLE_OVERLAY ->
                remoteSendCommand(StudioCommandActions.TOGGLE_OVERLAY, targetId = button.targetId ?: "png")
            DeckActionType.MUTE_MIC ->
                remoteSendCommand(StudioCommandActions.MUTE_MIC)
            DeckActionType.MUTE_CAPTURE ->
                remoteSendCommand(StudioCommandActions.MUTE_CAPTURE)
            DeckActionType.ADJUST_GAIN_UP ->
                remoteSendCommand(
                    StudioCommandActions.ADJUST_GAIN,
                    targetId = button.targetId ?: Protocol.SRC_CAPTURE,
                    floatArg = button.floatArg ?: 0.10f
                )
            DeckActionType.ADJUST_GAIN_DOWN ->
                remoteSendCommand(
                    StudioCommandActions.ADJUST_GAIN,
                    targetId = button.targetId ?: Protocol.SRC_CAPTURE,
                    floatArg = button.floatArg ?: -0.10f
                )
            DeckActionType.TOGGLE_LOCAL_MONITOR ->
                remoteSendCommand(StudioCommandActions.TOGGLE_LOCAL_MONITOR)
            DeckActionType.TOGGLE_REC ->
                remoteSendCommand(StudioCommandActions.TOGGLE_REC)
            DeckActionType.START_REC ->
                remoteSendCommand(StudioCommandActions.START_REC)
            DeckActionType.STOP_REC ->
                remoteSendCommand(StudioCommandActions.STOP_REC)
            DeckActionType.TOGGLE_STREAM ->
                remoteSendCommand(StudioCommandActions.TOGGLE_STREAM)
            DeckActionType.START_STREAM ->
                remoteSendCommand(StudioCommandActions.START_STREAM)
            DeckActionType.STOP_STREAM ->
                remoteSendCommand(StudioCommandActions.STOP_STREAM)
            DeckActionType.TOGGLE_CAMERA ->
                remoteSendCommand(StudioCommandActions.TOGGLE_CAMERA)
            DeckActionType.FLIP_CAMERA ->
                remoteSendCommand(StudioCommandActions.FLIP_CAMERA)
            DeckActionType.PIP_SIZE ->
                remoteSendCommand(StudioCommandActions.PIP_SIZE)
            DeckActionType.ASPECT_RATIO ->
                remoteSendCommand(StudioCommandActions.ASPECT_RATIO)
            DeckActionType.FIT_FILL ->
                remoteSendCommand(StudioCommandActions.FIT_FILL)
            DeckActionType.TOGGLE_ENHANCEMENT ->
                remoteSendCommand(StudioCommandActions.TOGGLE_ENHANCEMENT)
            DeckActionType.TOGGLE_FULLSCREEN_PROGRAM ->
                remoteSendCommand(StudioCommandActions.TOGGLE_FULLSCREEN_PROGRAM)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopFeedSubsystems()
        stopRemoteSubsystems()
        usbMonitorManager.destroy()
    }
}
