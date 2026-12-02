package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.hardware.usb.UsbDevice
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioCaptureEngine
import com.example.audio.AudioInputDevice
import com.example.capture.QualityMode
import com.example.capture.ScreenRecordingService
import com.example.capture.UsbMonitorManager
import com.example.capture.UvcCaptureEngine
import com.example.net.AudioStreamer
import com.example.net.ButtonActionRegistry
import com.example.net.ConnectionStatus
import com.example.net.ControlClient
import com.example.net.ControlClientListener
import com.example.net.ControlServer
import com.example.net.ControlServerListener
import com.example.net.DiscoveredFeed
import com.example.net.LiveStreamStatus
import com.example.net.Protocol
import com.example.net.RemoteAudioPlayer
import com.example.net.RemoteAudioService
import com.example.net.RemoteAudioStats
import com.example.net.RtmpLiveStreamer
import com.example.net.ShortcutConfig
import com.example.net.StreamPreset
import com.example.net.StreamingPlatform
import com.example.player.MjpegPlayer
import com.example.player.PlayerStats
import com.example.player.ScaleMode
import com.serenegiant.usb.USBMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    // Pro Broadcast, RTMP/RTMPS Live Stream & Recording State
    val liveStreamStatus: LiveStreamStatus = LiveStreamStatus.IDLE,
    val isLiveStreaming: Boolean = false,
    val streamPlatform: StreamingPlatform = StreamingPlatform.YOUTUBE,
    val streamServerUrl: String = StreamingPlatform.YOUTUBE.defaultServerUrl,
    val streamKey: String = "",
    val streamPreset: StreamPreset = StreamPreset.P720_4500,
    val streamBitrateKbps: Int = 0,
    val streamElapsedSec: Int = 0,
    val streamError: String? = null,
    val isRecording: Boolean = false,
    val recordingDurationSec: Int = 0,
    val sceneMode: SceneSlateMode = SceneSlateMode.LIVE,
    val countdownSec: Int = 300,
    val streamTitle: String = "Capture Studio Live",
    val lowerThirdVisible: Boolean = false,
    val lowerThirdTitle: String = "Capture Studio Host",
    val lowerThirdSubtitle: String = "@CaptureStudio • Live",
    val lowerThirdAccent: LowerThirdAccent = LowerThirdAccent.ELECTRIC_BLUE,
    val tickerVisible: Boolean = false,
    val tickerText: String = "Welcome to Capture Studio! Follow along live for updates & Q&A.",
    val gridGuidesVisible: Boolean = false,
    val colorLook: CameraColorLook = CameraColorLook.NATURAL,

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
    val remoteAudioStats: RemoteAudioStats = RemoteAudioStats()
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
        private const val KEY_LOWER_THIRD_TITLE = "pref_lower_third_title"
        private const val KEY_LOWER_THIRD_SUBTITLE = "pref_lower_third_subtitle"
        private const val KEY_LOWER_THIRD_ACCENT = "pref_lower_third_accent"
        private const val KEY_TICKER_TEXT = "pref_ticker_text"
        private const val KEY_GRID_GUIDES = "pref_grid_guides"
        private const val KEY_COLOR_LOOK = "pref_color_look"
        private const val KEY_STREAM_TITLE = "pref_stream_title"
        private const val KEY_STREAM_PLATFORM = "pref_stream_platform"
        private const val KEY_STREAM_PRESET = "pref_stream_preset"
    }

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        UiState(
            currentScreen = if (isEulaAccepted(application)) CurrentScreen.START else CurrentScreen.EULA
        )
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    // Low-level engines for Feed
    val mjpegPlayer = MjpegPlayer { stats ->
        _uiState.update { it.copy(playerStats = stats.copy(audioStatus = it.playerStats.audioStatus)) }
    }

    private var activeCtrlBlock: USBMonitor.UsbControlBlock? = null

    val uvcCaptureEngine = UvcCaptureEngine(
        mjpegPlayer = mjpegPlayer,
        onStreamConfigured = { reqFps, negFps, width, height ->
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

    val audioCaptureEngine = AudioCaptureEngine(
        context = application,
        onDevicesUpdated = { devices, selected ->
            _uiState.update {
                it.copy(
                    availableAudioDevices = devices,
                    selectedAudioDevice = selected
                )
            }
        },
        onHowlRoundWarning = {
            _uiState.update { it.copy(isAudioMuted = true) }
        },
        onFeedbackDetected = {
            _uiState.update {
                it.copy(
                    isAudioMuted = true,
                    feedbackWarningVisible = true
                )
            }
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
        registerAction(ShortcutConfig.ACTION_START_STREAM) {
            startLiveStream()
        }
        registerAction(ShortcutConfig.ACTION_END_STREAM) {
            stopLiveStream()
        }
        registerAction(ShortcutConfig.ACTION_START_REC) {
            requestStartRecording()
        }
        registerAction(ShortcutConfig.ACTION_STOP_REC) {
            stopRecording()
        }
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
        registerAction(ShortcutConfig.ACTION_LOWER_THIRD) {
            toggleLowerThird()
        }
        registerAction(ShortcutConfig.ACTION_TICKER) {
            toggleTicker()
        }
        registerAction(ShortcutConfig.ACTION_SCENE_SLATE) {
            cycleSceneMode()
        }
        registerAction(ShortcutConfig.ACTION_SNAPSHOT) {
            triggerSnapshot()
        }
        registerAction(ShortcutConfig.ACTION_GRID_GUIDES) {
            toggleGridGuides()
        }
        registerAction(ShortcutConfig.ACTION_COLOR_LOOK) {
            cycleColorLook()
        }
    }

    // One-shot UI events (Activity/Screen hooks)
    private val _requestMediaProjectionEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val requestMediaProjectionEvent: SharedFlow<Unit> = _requestMediaProjectionEvent.asSharedFlow()

    private val _captureSnapshotEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val captureSnapshotEvent: SharedFlow<Unit> = _captureSnapshotEvent.asSharedFlow()

    private val _toastMessageEvent = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessageEvent: SharedFlow<String> = _toastMessageEvent.asSharedFlow()

    private val _openStreamSetupEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openStreamSetupEvent: SharedFlow<Unit> = _openStreamSetupEvent.asSharedFlow()

    // Hardware-accelerated RTMP/RTMPS Live Publisher (YouTube Live, Twitch, Kick, Facebook, etc.)
    val rtmpLiveStreamer = RtmpLiveStreamer()
    private var countdownJob: Job? = null

    // Wireless Feed Control Server & UDP Audio Streamer
    private val audioStreamer = AudioStreamer(application)
    private var controlServer: ControlServer? = null

    // Wireless Remote Client & Player
    private var controlClient: ControlClient? = null
    private var remoteAudioPlayer: RemoteAudioPlayer? = null

    init {
        restoreSettings()
        wireProStudioStreams()
    }

    private fun wireProStudioStreams() {
        mjpegPlayer.onFrameBitmapReady = { bmp ->
            rtmpLiveStreamer.pushBitmap(bmp)
        }

        viewModelScope.launch {
            var previousStatus = LiveStreamStatus.IDLE
            rtmpLiveStreamer.status.collect { status ->
                val isLive = status == LiveStreamStatus.LIVE
                _uiState.update {
                    it.copy(
                        liveStreamStatus = status,
                        isLiveStreaming = isLive
                    )
                }
                if (isLive && previousStatus != LiveStreamStatus.LIVE) {
                    _toastMessageEvent.tryEmit("ON AIR on ${_uiState.value.streamPlatform.displayName}")
                }
                previousStatus = status
                syncFeedStateToRemote()
            }
        }
        viewModelScope.launch {
            rtmpLiveStreamer.bitrateKbps.collect { kbps ->
                _uiState.update { it.copy(streamBitrateKbps = kbps) }
            }
        }
        viewModelScope.launch {
            rtmpLiveStreamer.elapsedSec.collect { secs ->
                _uiState.update { it.copy(streamElapsedSec = secs) }
            }
        }
        viewModelScope.launch {
            rtmpLiveStreamer.errorMessage.collect { err ->
                _uiState.update { it.copy(streamError = err) }
            }
        }

        viewModelScope.launch {
            ScreenRecordingService.isRecording.collect { rec ->
                _uiState.update { it.copy(isRecording = rec) }
                syncFeedStateToRemote()
            }
        }
        viewModelScope.launch {
            ScreenRecordingService.durationSec.collect { sec ->
                _uiState.update { it.copy(recordingDurationSec = sec) }
                if (_uiState.value.isRecording && sec % 2 == 0) {
                    syncFeedStateToRemote()
                }
            }
        }
        viewModelScope.launch {
            ScreenRecordingService.lastSavedMessage.collect { msg ->
                if (msg != null) {
                    _toastMessageEvent.tryEmit(msg)
                    ScreenRecordingService.clearTransientMessages()
                }
            }
        }
        viewModelScope.launch {
            ScreenRecordingService.errorMessage.collect { err ->
                if (err != null) {
                    _uiState.update { it.copy(errorMessage = err) }
                    ScreenRecordingService.clearTransientMessages()
                }
            }
        }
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

        val savedLowerThirdTitle = prefs.getString(KEY_LOWER_THIRD_TITLE, "Capture Studio Host") ?: "Capture Studio Host"
        val savedLowerThirdSubtitle = prefs.getString(KEY_LOWER_THIRD_SUBTITLE, "@CaptureStudio • Live") ?: "@CaptureStudio • Live"
        val savedAccentOrdinal = prefs.getInt(KEY_LOWER_THIRD_ACCENT, LowerThirdAccent.ELECTRIC_BLUE.ordinal)
        val savedLowerThirdAccent = LowerThirdAccent.values().getOrElse(savedAccentOrdinal) { LowerThirdAccent.ELECTRIC_BLUE }
        val savedTickerText = prefs.getString(
            KEY_TICKER_TEXT,
            "Welcome to Capture Studio! Follow along live for updates & Q&A."
        ) ?: "Welcome to Capture Studio! Follow along live for updates & Q&A."
        val savedGridGuides = prefs.getBoolean(KEY_GRID_GUIDES, false)
        val savedColorLookOrdinal = prefs.getInt(KEY_COLOR_LOOK, CameraColorLook.NATURAL.ordinal)
        val savedColorLook = CameraColorLook.values().getOrElse(savedColorLookOrdinal) { CameraColorLook.NATURAL }
        val savedStreamTitle = prefs.getString(KEY_STREAM_TITLE, "Capture Studio Live") ?: "Capture Studio Live"
        val savedPlatform = StreamingPlatform.fromId(prefs.getString(KEY_STREAM_PLATFORM, StreamingPlatform.YOUTUBE.id))
        val savedPreset = StreamPreset.fromId(prefs.getString(KEY_STREAM_PRESET, StreamPreset.P720_4500.id))
        val savedServerUrl = prefs.getString("pref_rtmp_url_${savedPlatform.id}", savedPlatform.defaultServerUrl)
            ?: savedPlatform.defaultServerUrl
        val savedStreamKey = prefs.getString("pref_rtmp_key_${savedPlatform.id}", "") ?: ""

        mjpegPlayer.setScaleMode(scale)
        mjpegPlayer.setColorMatrix(savedColorLook.toComposeColorMatrix()?.values)
        audioCaptureEngine.setVolume(savedVolume)
        audioCaptureEngine.setMute(savedMuted)

        val initialMode = when (savedQualityId) {
            QualityMode.ID_720P_30 -> QualityMode.DEFAULT_720P_30
            QualityMode.ID_480P_60 -> QualityMode.DEFAULT_480P_60
            QualityMode.ID_480P_30 -> QualityMode.DEFAULT_480P_30
            QualityMode.ID_1080P_30 -> QualityMode.DEFAULT_1080P_30
            else -> QualityMode.DEFAULT_720P_60
        }

        val initialScreen = when (lastMode) {
            "FEED", "CAMERA_ONLY" -> CurrentScreen.PLAYER
            "REMOTE" -> CurrentScreen.REMOTE
            else -> CurrentScreen.START
        }

        _uiState.update {
            it.copy(
                currentScreen = initialScreen,
                currentQualityMode = initialMode,
                scaleMode = scale,
                audioVolume = savedVolume,
                isAudioMuted = savedMuted,
                isStatsOverlayVisible = savedStats,
                feedPin = savedPin,
                remoteMonitorVolume = savedRemoteVol,
                isRemoteListening = savedRemoteListen,
                connectedFeedIp = prefs.getString(KEY_LAST_FEED_IP, null),
                overlayUri = prefs.getString("pref_overlay_uri", null),
                overlayVisible = prefs.getBoolean("pref_overlay_visible", false),
                overlayCx = prefs.getFloat("pref_overlay_cx", 0.5f),
                overlayCy = prefs.getFloat("pref_overlay_cy", 0.5f),
                overlayWidth = prefs.getFloat("pref_overlay_w", 0.3f),
                cameraLayout = savedCameraLayout,
                cameraFront = savedCameraFront,
                cameraPipSize = savedCameraPipSize,
                cameraAspectRatio = savedCameraAspectRatio,
                cameraBorder = savedCameraBorder,
                isCameraOnly = false,
                lowerThirdTitle = savedLowerThirdTitle,
                lowerThirdSubtitle = savedLowerThirdSubtitle,
                lowerThirdAccent = savedLowerThirdAccent,
                tickerText = savedTickerText,
                gridGuidesVisible = savedGridGuides,
                colorLook = savedColorLook,
                streamTitle = savedStreamTitle,
                streamPlatform = savedPlatform,
                streamPreset = savedPreset,
                streamServerUrl = savedServerUrl,
                streamKey = savedStreamKey
            )
        }

        if (initialScreen == CurrentScreen.CONNECT || initialScreen == CurrentScreen.PLAYER) {
            startFeedSubsystems()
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
        _uiState.update {
            it.copy(
                currentScreen = CurrentScreen.PLAYER,
                isCameraOnly = false
            )
        }
        startFeedSubsystems()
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

    // --- Feed Subsystems ---
    private fun startFeedSubsystems() {
        usbMonitorManager.start()
        audioCaptureEngine.start()
        mjpegPlayer.start()
        checkInitialUsbDevices()

        // Tap AudioStreamer & RTMP live AAC encoder into AudioCaptureEngine
        audioCaptureEngine.audioStreamer = audioStreamer
        audioCaptureEngine.onPcmAudioChunk = { pcm, count ->
            rtmpLiveStreamer.pushPcm48kStereo(pcm, count)
        }

        // Connect 20 Hz meters from AudioCaptureEngine to ControlServer
        audioCaptureEngine.onMetersCalculated = { mic, cap ->
            controlServer?.updateMeters(mic, cap)
        }

        // Live audio status line for the Feed HUD
        audioCaptureEngine.onStatus = { status ->
            _uiState.update { it.copy(playerStats = it.playerStats.copy(audioStatus = status)) }
        }

        // Start Control Server
        startControlServer()
    }

    private fun stopFeedSubsystems() {
        stopLiveStream()
        if (_uiState.value.isRecording) {
            ScreenRecordingService.stopRecording(getApplication())
        }
        countdownJob?.cancel()
        countdownJob = null
        stopControlServer()
        audioStreamer.stop()
        audioCaptureEngine.audioStreamer = null
        audioCaptureEngine.onPcmAudioChunk = null
        audioCaptureEngine.onMetersCalculated = null
        audioCaptureEngine.onStatus = null
        uvcCaptureEngine.close()
        activeCtrlBlock = null
        usbMonitorManager.stop()
        audioCaptureEngine.stop()
        mjpegPlayer.stop()
        try {
            androidx.camera.lifecycle.ProcessCameraProvider.getInstance(getApplication()).get().unbindAll()
        } catch (_: Throwable) {
        }
        _uiState.update {
            it.copy(
                isRemoteConnectedToFeed = false,
                isCameraOnly = false,
                overlayVisible = false,
                cameraLayout = CameraLayout.OFF,
                sceneMode = SceneSlateMode.LIVE,
                lowerThirdVisible = false,
                tickerVisible = false,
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
        return Protocol.FeedState(
            captureGain = audioCaptureEngine.getCaptureGain(),
            captureMuted = audioCaptureEngine.isCaptureMuted(),
            micGain = audioCaptureEngine.getMicGain(),
            micMuted = audioCaptureEngine.isMicMuted(),
            micAvailable = audioCaptureEngine.isMicAvailable(),
            localMonitor = audioCaptureEngine.isLocalMonitorEnabled(),
            audioStreaming = audioStreamer.isStreaming(),
            buttonLabels = buttonActionRegistry.getLabels(),
            isLiveStreaming = current.isLiveStreaming,
            streamPlatform = current.streamPlatform.displayName,
            streamBitrateKbps = current.streamBitrateKbps,
            isRecording = current.isRecording,
            recordingDurationSec = current.recordingDurationSec,
            lowerThirdVisible = current.lowerThirdVisible,
            tickerVisible = current.tickerVisible,
            activeScene = current.sceneMode.id,
            overlayVisible = current.overlayVisible,
            gridGuidesVisible = current.gridGuidesVisible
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
                    // Zero meters when connection drops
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

        // Auto-connect to last feed if saved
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

        // Also start foreground service to keep playing when app is backgrounded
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
            // Permission may have arrived after the audio pipeline already tried (and failed) to start
            audioCaptureEngine.ensureRunning()
        }
        if (hasCamera && _uiState.value.currentScreen != CurrentScreen.REMOTE) {
            checkInitialUsbDevices()
        }
    }

    private fun checkInitialUsbDevices() {
        if (_uiState.value.currentScreen == CurrentScreen.REMOTE) return
        val devices = usbMonitorManager.getConnectedUvcDevices()
        if (devices.isNotEmpty()) {
            val device = devices.first()
            val hasPerm = usbMonitorManager.hasPermission(device)
            _uiState.update {
                it.copy(
                    attachedDevice = device,
                    hasUsbPermission = hasPerm
                )
            }
            if (hasPerm && _uiState.value.currentScreen != CurrentScreen.START) {
                usbMonitorManager.requestPermission(device)
            }
        } else {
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
        val hasPerm = usbMonitorManager.hasPermission(device)
        _uiState.update {
            it.copy(
                attachedDevice = device,
                hasUsbPermission = hasPerm
            )
        }
        if (_uiState.value.currentScreen == CurrentScreen.PLAYER || hasPerm) {
            usbMonitorManager.requestPermission(device)
        }
        audioCaptureEngine.refreshDevices()
    }

    private fun onUsbDeviceDetached(device: UsbDevice) {
        if (_uiState.value.attachedDevice?.deviceId == device.deviceId) {
            uvcCaptureEngine.close()
            activeCtrlBlock = null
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
        _uiState.update {
            it.copy(
                attachedDevice = device,
                hasUsbPermission = true,
                currentScreen = if (it.currentScreen == CurrentScreen.REMOTE) it.currentScreen else CurrentScreen.PLAYER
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
            val hasPerm = usbMonitorManager.hasPermission(dev)
            _uiState.update {
                it.copy(
                    attachedDevice = dev,
                    hasUsbPermission = hasPerm
                )
            }
            val name = usbMonitorManager.getDeviceName(dev)
            _toastMessageEvent.tryEmit(
                if (hasPerm) "USB device ready: $name" else "Found USB device: $name — tap Grant USB Permission"
            )
        } else {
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
            val hasPerm = usbMonitorManager.hasPermission(device)
            _uiState.update {
                it.copy(
                    attachedDevice = device,
                    hasUsbPermission = hasPerm
                )
            }
            usbMonitorManager.requestPermission(device)
        } else {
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
        _uiState.update { it.copy(scaleMode = newScale) }
        prefs.edit().putString(KEY_SCALE_MODE, newScale.name).apply()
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
    }

    fun setAudioVolume(volume: Float) {
        audioCaptureEngine.setVolume(volume)
        _uiState.update { it.copy(audioVolume = volume) }
        prefs.edit().putFloat(KEY_AUDIO_VOLUME, volume).apply()
    }

    fun toggleAudioMute() {
        val newMute = !_uiState.value.isAudioMuted
        audioCaptureEngine.setMute(newMute)
        _uiState.update { it.copy(isAudioMuted = newMute) }
        prefs.edit().putBoolean(KEY_AUDIO_MUTED, newMute).apply()
    }

    // --- PNG overlay (Feed Player) ---
    fun setOverlayImage(uri: String) {
        prefs.edit().putString("pref_overlay_uri", uri).putBoolean("pref_overlay_visible", true).apply()
        _uiState.update { it.copy(overlayUri = uri, overlayVisible = true) }
        syncFeedStateToRemote()
    }

    fun toggleOverlay() {
        val visible = !_uiState.value.overlayVisible
        prefs.edit().putBoolean("pref_overlay_visible", visible).apply()
        _uiState.update { it.copy(overlayVisible = visible) }
        syncFeedStateToRemote()
    }

    fun saveOverlayTransform(cx: Float, cy: Float, width: Float) {
        prefs.edit()
            .putFloat("pref_overlay_cx", cx)
            .putFloat("pref_overlay_cy", cy)
            .putFloat("pref_overlay_w", width)
            .apply()
        _uiState.update { it.copy(overlayCx = cx, overlayCy = cy, overlayWidth = width) }
    }

    fun clearOverlay() {
        prefs.edit().remove("pref_overlay_uri").putBoolean("pref_overlay_visible", false).apply()
        _uiState.update { it.copy(overlayUri = null, overlayVisible = false) }
        syncFeedStateToRemote()
    }

    fun resetOverlayPosition() {
        saveOverlayTransform(0.5f, 0.5f, 0.35f)
    }

    fun dismissFeedbackWarning() {
        _uiState.update { it.copy(feedbackWarningVisible = false) }
    }

    fun navigateToConnect() {
        usbMonitorManager.start()
        checkInitialUsbDevices()
        _uiState.update { it.copy(currentScreen = CurrentScreen.CONNECT) }
    }

    fun setCameraLayout(layout: CameraLayout) {
        _uiState.update { it.copy(cameraLayout = layout) }
        prefs.edit().putInt(KEY_CAMERA_LAYOUT, layout.ordinal).apply()
    }

    fun cycleCameraLayout() {
        val next = _uiState.value.cameraLayout.next()
        setCameraLayout(next)
    }

    fun flipCamera() {
        val newFront = !_uiState.value.cameraFront
        _uiState.update { it.copy(cameraFront = newFront) }
        prefs.edit().putBoolean(KEY_CAMERA_FRONT, newFront).apply()
    }

    fun cycleCameraPipSize() {
        val next = _uiState.value.cameraPipSize.next()
        setCameraPipSize(next)
    }

    fun setCameraPipSize(size: CameraPipSize) {
        _uiState.update { it.copy(cameraPipSize = size) }
        prefs.edit().putInt(KEY_CAMERA_PIP_SIZE, size.ordinal).apply()
    }

    fun cycleCameraAspectRatio() {
        val next = _uiState.value.cameraAspectRatio.next()
        setCameraAspectRatio(next)
    }

    fun setCameraAspectRatio(ratio: CameraAspectRatio) {
        _uiState.update { it.copy(cameraAspectRatio = ratio) }
        prefs.edit().putInt(KEY_CAMERA_ASPECT_RATIO, ratio.ordinal).apply()
    }

    fun toggleCameraBorder() {
        setCameraBorder(!_uiState.value.cameraBorder)
    }

    fun setCameraBorder(enabled: Boolean) {
        _uiState.update { it.copy(cameraBorder = enabled) }
        prefs.edit().putBoolean(KEY_CAMERA_BORDER, enabled).apply()
    }

    // --- Pro Broadcast, RTMP/RTMPS Live Stream, Screen Recording & Graphics ---

    fun selectStreamingPlatform(platform: StreamingPlatform) {
        if (_uiState.value.liveStreamStatus == LiveStreamStatus.LIVE ||
            _uiState.value.liveStreamStatus == LiveStreamStatus.CONNECTING
        ) return
        val savedUrl = prefs.getString("pref_rtmp_url_${platform.id}", platform.defaultServerUrl)
            ?: platform.defaultServerUrl
        val savedKey = prefs.getString("pref_rtmp_key_${platform.id}", "") ?: ""
        prefs.edit().putString(KEY_STREAM_PLATFORM, platform.id).apply()
        rtmpLiveStreamer.clearError()
        _uiState.update {
            it.copy(
                streamPlatform = platform,
                streamServerUrl = savedUrl,
                streamKey = savedKey,
                streamError = null
            )
        }
        syncFeedStateToRemote()
    }

    fun updateStreamServerUrl(url: String) {
        val platform = _uiState.value.streamPlatform
        prefs.edit().putString("pref_rtmp_url_${platform.id}", url).apply()
        _uiState.update { it.copy(streamServerUrl = url) }
    }

    fun updateStreamKey(key: String) {
        val platform = _uiState.value.streamPlatform
        prefs.edit().putString("pref_rtmp_key_${platform.id}", key).apply()
        _uiState.update { it.copy(streamKey = key) }
    }

    fun selectStreamPreset(preset: StreamPreset) {
        if (_uiState.value.liveStreamStatus == LiveStreamStatus.LIVE ||
            _uiState.value.liveStreamStatus == LiveStreamStatus.CONNECTING
        ) return
        prefs.edit().putString(KEY_STREAM_PRESET, preset.id).apply()
        _uiState.update { it.copy(streamPreset = preset) }
    }

    fun clearStreamError() {
        rtmpLiveStreamer.clearError()
        _uiState.update { it.copy(streamError = null) }
    }

    fun startLiveStream() {
        val current = _uiState.value
        if (current.liveStreamStatus == LiveStreamStatus.LIVE ||
            current.liveStreamStatus == LiveStreamStatus.CONNECTING
        ) return

        if (current.streamKey.isBlank() || current.streamServerUrl.isBlank()) {
            _openStreamSetupEvent.tryEmit(Unit)
            _toastMessageEvent.tryEmit("Enter your ${current.streamPlatform.displayName} stream key to go live")
            return
        }

        rtmpLiveStreamer.updateBroadcastMeta(current.sceneMode, current.countdownSec, current.streamTitle)
        rtmpLiveStreamer.start(
            platform = current.streamPlatform,
            serverUrl = current.streamServerUrl,
            streamKey = current.streamKey,
            preset = current.streamPreset
        )
        syncFeedStateToRemote()
    }

    fun stopLiveStream() {
        val wasActive = _uiState.value.liveStreamStatus == LiveStreamStatus.LIVE ||
            _uiState.value.liveStreamStatus == LiveStreamStatus.CONNECTING
        rtmpLiveStreamer.stop()
        if (wasActive) {
            _toastMessageEvent.tryEmit("Broadcast ended")
        }
        syncFeedStateToRemote()
    }

    fun toggleLiveStream() {
        val status = _uiState.value.liveStreamStatus
        if (status == LiveStreamStatus.LIVE || status == LiveStreamStatus.CONNECTING) {
            stopLiveStream()
        } else {
            startLiveStream()
        }
    }

    fun pushLiveStreamBitmap(bitmap: Bitmap) {
        rtmpLiveStreamer.pushBitmap(bitmap)
    }

    fun requestStartRecording() {
        if (_uiState.value.isRecording) return
        _requestMediaProjectionEvent.tryEmit(Unit)
    }

    fun stopRecording() {
        if (!_uiState.value.isRecording) return
        ScreenRecordingService.stopRecording(getApplication())
    }

    fun toggleRecording() {
        if (_uiState.value.isRecording) {
            stopRecording()
        } else {
            requestStartRecording()
        }
    }

    fun setSceneMode(mode: SceneSlateMode) {
        _uiState.update { it.copy(sceneMode = mode) }
        countdownJob?.cancel()
        countdownJob = null
        if (mode == SceneSlateMode.STARTING_SOON) {
            countdownJob = viewModelScope.launch {
                while (_uiState.value.sceneMode == SceneSlateMode.STARTING_SOON && _uiState.value.countdownSec > 0) {
                    delay(1000L)
                    _uiState.update { s ->
                        val next = (s.countdownSec - 1).coerceAtLeast(0)
                        rtmpLiveStreamer.updateBroadcastMeta(s.sceneMode, next, s.streamTitle)
                        s.copy(countdownSec = next)
                    }
                }
            }
        }
        val state = _uiState.value
        rtmpLiveStreamer.updateBroadcastMeta(mode, state.countdownSec, state.streamTitle)
        syncFeedStateToRemote()
    }

    fun cycleSceneMode() {
        setSceneMode(_uiState.value.sceneMode.next())
    }

    fun setCountdownMinutes(minutes: Int) {
        val secs = (minutes.coerceAtLeast(1) * 60)
        _uiState.update { it.copy(countdownSec = secs) }
        val state = _uiState.value
        rtmpLiveStreamer.updateBroadcastMeta(state.sceneMode, secs, state.streamTitle)
    }

    fun toggleLowerThird() {
        val next = !_uiState.value.lowerThirdVisible
        _uiState.update { it.copy(lowerThirdVisible = next) }
        syncFeedStateToRemote()
    }

    fun updateLowerThirdTitle(title: String) {
        _uiState.update { it.copy(lowerThirdTitle = title) }
        prefs.edit().putString(KEY_LOWER_THIRD_TITLE, title).apply()
    }

    fun updateLowerThirdSubtitle(subtitle: String) {
        _uiState.update { it.copy(lowerThirdSubtitle = subtitle) }
        prefs.edit().putString(KEY_LOWER_THIRD_SUBTITLE, subtitle).apply()
    }

    fun selectLowerThirdAccent(accent: LowerThirdAccent) {
        _uiState.update { it.copy(lowerThirdAccent = accent) }
        prefs.edit().putInt(KEY_LOWER_THIRD_ACCENT, accent.ordinal).apply()
    }

    fun toggleTicker() {
        val next = !_uiState.value.tickerVisible
        _uiState.update { it.copy(tickerVisible = next) }
        syncFeedStateToRemote()
    }

    fun updateTickerText(text: String) {
        _uiState.update { it.copy(tickerText = text) }
        prefs.edit().putString(KEY_TICKER_TEXT, text).apply()
    }

    fun toggleGridGuides() {
        val next = !_uiState.value.gridGuidesVisible
        _uiState.update { it.copy(gridGuidesVisible = next) }
        prefs.edit().putBoolean(KEY_GRID_GUIDES, next).apply()
        syncFeedStateToRemote()
    }

    fun setColorLook(look: CameraColorLook) {
        _uiState.update { it.copy(colorLook = look) }
        prefs.edit().putInt(KEY_COLOR_LOOK, look.ordinal).apply()
        mjpegPlayer.setColorMatrix(look.toComposeColorMatrix()?.values)
    }

    fun cycleColorLook() {
        setColorLook(_uiState.value.colorLook.next())
    }

    fun triggerSnapshot() {
        _captureSnapshotEvent.tryEmit(Unit)
    }

    fun notifySnapshotSaved(message: String) {
        _toastMessageEvent.tryEmit(message)
    }

    override fun onCleared() {
        super.onCleared()
        stopFeedSubsystems()
        stopRemoteSubsystems()
        usbMonitorManager.destroy()
    }
}
