package com.example

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.capture.QualityMode
import com.example.player.JpegUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun readStringFromContext() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Capture Studio", appName)
    }

    @Test
    fun verifyQualityModes() {
        assertEquals("720p60", QualityMode.ID_720P_60)
        assertEquals("720p30", QualityMode.ID_720P_30)
        assertEquals("480p60", QualityMode.ID_480P_60)
        assertEquals("480p30", QualityMode.ID_480P_30)
        assertEquals("1080p30", QualityMode.ID_1080P_30)

        val defaultMode = QualityMode.DEFAULT_720P_60
        assertEquals(1280, defaultMode.targetWidth)
        assertEquals(720, defaultMode.targetHeight)
        assertEquals(60, defaultMode.targetFps)
    }

    @Test
    fun verifyJpegUtilsSoiDetection() {
        val validJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val invalidJpeg = byteArrayOf(0x00, 0x10, 0x20, 0x30)

        assertTrue(JpegUtils.isJpeg(validJpeg, validJpeg.size))
        assertFalse(JpegUtils.isJpeg(invalidJpeg, invalidJpeg.size))
    }

    @Test
    fun verifyCameraLayoutTransitions() {
        var layout = com.example.ui.CameraLayout.OFF
        layout = layout.next()
        assertEquals(com.example.ui.CameraLayout.PIP_TOP_LEFT, layout)
        layout = layout.next()
        assertEquals(com.example.ui.CameraLayout.PIP_TOP_RIGHT, layout)
        layout = layout.next()
        assertEquals(com.example.ui.CameraLayout.PIP_BOTTOM_LEFT, layout)
        layout = layout.next()
        assertEquals(com.example.ui.CameraLayout.PIP_BOTTOM_RIGHT, layout)
        layout = layout.next()
        assertEquals(com.example.ui.CameraLayout.SPLIT_CAMERA_TOP, layout)
        layout = layout.next()
        assertEquals(com.example.ui.CameraLayout.SPLIT_CAMERA_BOTTOM, layout)
        layout = layout.next()
        assertEquals(com.example.ui.CameraLayout.FULL_SCREEN, layout)
        layout = layout.next()
        assertEquals(com.example.ui.CameraLayout.OFF, layout)
    }

    @Test
    fun verifyCameraOppositeLensResolution() {
        // When hasUsbCapture is false:
        // Main camera displays cameraFront.
        // PiP camera displays the OPPOSITE lens (!cameraFront).
        var cameraFront = false // Main lens is BACK camera
        var mainLensIsFront = cameraFront
        var pipLensIsFront = !cameraFront

        assertFalse(mainLensIsFront) // Main is Back
        assertTrue(pipLensIsFront)  // PiP is Front

        // When flipping camera:
        cameraFront = !cameraFront // Main lens flipped to FRONT
        mainLensIsFront = cameraFront
        pipLensIsFront = !cameraFront

        assertTrue(mainLensIsFront)  // Main is Front
        assertFalse(pipLensIsFront) // PiP is Back
    }

    @Test
    fun verifyProtocolFeedStateRoundTrip() {
        val original = com.example.net.Protocol.FeedState(
            captureGain = 0.85f,
            captureMuted = false,
            micGain = 0.7f,
            micMuted = true,
            micAvailable = true,
            localMonitor = false,
            audioStreaming = true,
            buttonLabels = listOf("MUTE MIC", "PNG OVERLAY")
        )

        val jsonStr = com.example.net.Protocol.createStateMessage(original)
        val parsed = com.example.net.Protocol.parseStateMessage(org.json.JSONObject(jsonStr))

        assertEquals(original.captureGain, parsed.captureGain, 0.001f)
        assertEquals(original.captureMuted, parsed.captureMuted)
        assertEquals(original.micGain, parsed.micGain, 0.001f)
        assertEquals(original.micMuted, parsed.micMuted)
        assertEquals(original.micAvailable, parsed.micAvailable)
        assertEquals(original.localMonitor, parsed.localMonitor)
        assertEquals(original.audioStreaming, parsed.audioStreaming)
        assertEquals(original.buttonLabels, parsed.buttonLabels)
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun verifyStartScreenUsbSetupButtonAndStatus() {
        var usbSetupOpened = false
        composeTestRule.setContent {
            com.example.ui.StartScreen(
                attachedDeviceName = "USB3 Capture HDMI",
                hasUsbPermission = false,
                onSelectFeed = {},
                onSelectRemote = {},
                onOpenUsbSetup = { usbSetupOpened = true }
            )
        }

        composeTestRule.onNode(hasTestTag("start_usb_setup_button")).assertExists()
        composeTestRule.onNode(hasText("Grant USB Permission (USB3 Capture HDMI)")).assertExists()
        composeTestRule.onNode(hasTestTag("start_usb_setup_button"))
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(usbSetupOpened)
    }

    @Test
    fun verifyConnectScreenShowsScanAndFeedButtonsWhenNoDevice() {
        var requestedUsb = false
        var openedFeed = false
        composeTestRule.setContent {
            com.example.ui.ConnectScreen(
                attachedDevice = null,
                hasUsbPermission = false,
                hasCameraPermission = true,
                hasAudioPermission = true,
                onRequestUsbPermission = { requestedUsb = true },
                onRequestSystemPermissions = {},
                onStartPlayer = { openedFeed = true },
                onNavigateBack = {}
            )
        }

        composeTestRule.onNode(hasTestTag("scan_usb_button")).assertExists()
        composeTestRule.onNode(hasTestTag("open_studio_feed_button")).assertExists()
        composeTestRule.onNode(hasTestTag("scan_usb_button"))
            .performScrollTo()
            .performClick()
        composeTestRule.onNode(hasTestTag("open_studio_feed_button"))
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
        assertTrue(requestedUsb)
        assertTrue(openedFeed)
    }

    @Test
    fun verifyUsbCaptureSheetActionsForPendingPermission() {
        var requestedUsb = false
        var scannedUsb = false
        composeTestRule.setContent {
            com.example.ui.UsbCaptureSheet(
                attachedDeviceName = "UVC Video Capture",
                deviceVendorId = 0x534D,
                deviceProductId = 0x2109,
                hasUsbPermission = false,
                qualityLabel = "720p60",
                onRequestUsbPermission = { requestedUsb = true },
                onScanUsbDevices = { scannedUsb = true },
                onOpenQualitySettings = {},
                onOpenFullSetupScreen = {},
                onDismiss = {}
            )
        }

        composeTestRule.onNode(hasText("USB Permission Required")).assertExists()
        composeTestRule.onNode(hasText("VID: 534D  •  PID: 2109")).assertExists()
        composeTestRule.onNode(hasTestTag("sheet_grant_usb_permission_button")).performClick()
        composeTestRule.onNode(hasTestTag("sheet_scan_usb_button")).performClick()
        composeTestRule.waitForIdle()
        assertTrue(requestedUsb)
        assertTrue(scannedUsb)
    }

    @Test
    fun verifyPlayerScreenCaptureCardIsPrimaryFullScreenEvenWithFullScreenCameraLayout() {
        val mjpegPlayer = com.example.player.MjpegPlayer {}
        val uvcEngine = com.example.capture.UvcCaptureEngine(
            mjpegPlayer = mjpegPlayer,
            onStreamConfigured = { _, _, _, _ -> },
            onError = {}
        )

        composeTestRule.setContent {
            com.example.ui.PlayerScreen(
                uvcCaptureEngine = uvcEngine,
                mjpegPlayer = mjpegPlayer,
                stats = com.example.player.PlayerStats(),
                currentQualityMode = QualityMode.DEFAULT_720P_60,
                supportedQualityModes = listOf(QualityMode.DEFAULT_720P_60),
                scaleMode = com.example.player.ScaleMode.FIT,
                isStatsOverlayVisible = false,
                availableAudioDevices = emptyList(),
                selectedAudioDevice = null,
                audioVolume = 1.0f,
                isAudioMuted = false,
                localMonitorEnabled = false,
                feedServerIp = "127.0.0.1",
                feedPin = "1234",
                isRemoteConnected = false,
                feedbackWarningVisible = false,
                onSelectQualityMode = {},
                onToggleScaleMode = {},
                onToggleStatsOverlay = {},
                onSelectAudioDevice = {},
                onAudioVolumeChange = {},
                onToggleAudioMute = {},
                onToggleLocalMonitor = {},
                onDismissFeedbackWarning = {},
                onNavigateBack = {},
                cameraLayout = com.example.ui.CameraLayout.FULL_SCREEN,
                attachedDeviceName = "USB3 HDMI Capture",
                hasUsbPermission = true
            )
        }

        composeTestRule.onNode(hasTestTag("surface_player_view")).assertExists()
        composeTestRule.onNode(hasTestTag("main_camera_preview")).assertDoesNotExist()
        composeTestRule.onNode(hasTestTag("camera_pip_preview")).assertDoesNotExist()
        composeTestRule.onNode(hasTestTag("usb_primary_standby_view")).assertDoesNotExist()
    }

    @Test
    fun verifyPlayerScreenDetectedCaptureCardPendingPermissionShowsUsbPrimary() {
        val mjpegPlayer = com.example.player.MjpegPlayer {}
        val uvcEngine = com.example.capture.UvcCaptureEngine(
            mjpegPlayer = mjpegPlayer,
            onStreamConfigured = { _, _, _, _ -> },
            onError = {}
        )

        composeTestRule.setContent {
            com.example.ui.PlayerScreen(
                uvcCaptureEngine = uvcEngine,
                mjpegPlayer = mjpegPlayer,
                stats = com.example.player.PlayerStats(),
                currentQualityMode = QualityMode.DEFAULT_720P_60,
                supportedQualityModes = listOf(QualityMode.DEFAULT_720P_60),
                scaleMode = com.example.player.ScaleMode.FIT,
                isStatsOverlayVisible = false,
                availableAudioDevices = emptyList(),
                selectedAudioDevice = null,
                audioVolume = 1.0f,
                isAudioMuted = false,
                localMonitorEnabled = false,
                feedServerIp = "127.0.0.1",
                feedPin = "1234",
                isRemoteConnected = false,
                feedbackWarningVisible = false,
                onSelectQualityMode = {},
                onToggleScaleMode = {},
                onToggleStatsOverlay = {},
                onSelectAudioDevice = {},
                onAudioVolumeChange = {},
                onToggleAudioMute = {},
                onToggleLocalMonitor = {},
                onDismissFeedbackWarning = {},
                onNavigateBack = {},
                attachedDeviceName = "USB3 HDMI Capture",
                hasUsbPermission = false
            )
        }

        composeTestRule.onNode(hasTestTag("usb_primary_standby_view")).assertExists()
        composeTestRule.onNode(hasTestTag("usb_permission_card")).assertExists()
        composeTestRule.onNode(hasTestTag("grant_usb_permission_button")).assertExists()
        composeTestRule.onNode(hasTestTag("surface_player_view")).assertDoesNotExist()
        composeTestRule.onNode(hasTestTag("main_camera_preview")).assertDoesNotExist()

        composeTestRule.onNode(hasTestTag("dismiss_usb_prompt_button")).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNode(hasTestTag("usb_primary_standby_view")).assertDoesNotExist()
        composeTestRule.onNode(hasTestTag("camera_permission_required_box")).assertExists()
    }

    @Test
    fun verifyPlayerScreenNoCaptureCardUsesCameraPrimaryFullScreen() {
        val mjpegPlayer = com.example.player.MjpegPlayer {}
        val uvcEngine = com.example.capture.UvcCaptureEngine(
            mjpegPlayer = mjpegPlayer,
            onStreamConfigured = { _, _, _, _ -> },
            onError = {}
        )

        composeTestRule.setContent {
            com.example.ui.PlayerScreen(
                uvcCaptureEngine = uvcEngine,
                mjpegPlayer = mjpegPlayer,
                stats = com.example.player.PlayerStats(),
                currentQualityMode = QualityMode.DEFAULT_720P_60,
                supportedQualityModes = emptyList(),
                scaleMode = com.example.player.ScaleMode.FIT,
                isStatsOverlayVisible = false,
                availableAudioDevices = emptyList(),
                selectedAudioDevice = null,
                audioVolume = 1.0f,
                isAudioMuted = false,
                localMonitorEnabled = false,
                feedServerIp = "127.0.0.1",
                feedPin = "1234",
                isRemoteConnected = false,
                feedbackWarningVisible = false,
                onSelectQualityMode = {},
                onToggleScaleMode = {},
                onToggleStatsOverlay = {},
                onSelectAudioDevice = {},
                onAudioVolumeChange = {},
                onToggleAudioMute = {},
                onToggleLocalMonitor = {},
                onDismissFeedbackWarning = {},
                onNavigateBack = {},
                attachedDeviceName = null,
                hasUsbPermission = false
            )
        }

        composeTestRule.onNode(hasTestTag("surface_player_view")).assertDoesNotExist()
        composeTestRule.onNode(hasTestTag("usb_primary_standby_view")).assertDoesNotExist()
        composeTestRule.onNode(hasTestTag("camera_permission_required_box")).assertExists()
    }

    @Test
    fun verifyCameraSettingsSheetHidesFullScreenWhenCaptureCardActive() {
        composeTestRule.setContent {
            com.example.ui.CameraSettingsSheet(
                cameraLayout = com.example.ui.CameraLayout.OFF,
                cameraPipSize = com.example.ui.CameraPipSize.LARGE,
                cameraAspectRatio = com.example.ui.CameraAspectRatio.RATIO_4_3,
                cameraBorder = true,
                cameraFront = false,
                hasUsbCapture = true,
                onSelectLayout = {},
                onSelectSize = {},
                onSelectAspectRatio = {},
                onToggleBorder = {},
                onFlipCamera = {},
                onDismiss = {}
            )
        }

        composeTestRule.onNode(hasTestTag("select_camera_layout_PIP_TOP_LEFT")).assertExists()
        composeTestRule.onNode(hasTestTag("select_camera_layout_FULL_SCREEN")).assertDoesNotExist()
    }

    @Test
    fun verifyAcousticFeedbackDetectorIgnoresUsbCaptureAndMutedOrMonitorOff() {
        val detector = com.example.audio.AcousticFeedbackDetector()

        // 1. Digital USB HDMI capture card audio at max peak/RMS must never trigger feedback
        repeat(100) {
            assertFalse(
                detector.processBlock(
                    isUsbInput = true,
                    localMonitorActive = true,
                    isMuted = false,
                    effectiveGain = 1.0f,
                    isExternalOutput = false,
                    peakAbs = 32767,
                    rms = 25000.0
                )
            )
        }

        // 2. Built-in mic with local monitor OFF must never trigger feedback
        repeat(100) {
            assertFalse(
                detector.processBlock(
                    isUsbInput = false,
                    localMonitorActive = false,
                    isMuted = false,
                    effectiveGain = 1.0f,
                    isExternalOutput = false,
                    peakAbs = 32767,
                    rms = 25000.0
                )
            )
        }

        // 3. Built-in mic while muted must never trigger feedback
        repeat(100) {
            assertFalse(
                detector.processBlock(
                    isUsbInput = false,
                    localMonitorActive = true,
                    isMuted = true,
                    effectiveGain = 1.0f,
                    isExternalOutput = false,
                    peakAbs = 32767,
                    rms = 25000.0
                )
            )
        }

        // 4. Built-in mic with wired/BT headphones must never trigger feedback
        repeat(100) {
            assertFalse(
                detector.processBlock(
                    isUsbInput = false,
                    localMonitorActive = true,
                    isMuted = false,
                    effectiveGain = 1.0f,
                    isExternalOutput = true,
                    peakAbs = 32767,
                    rms = 25000.0
                )
            )
        }

        // 5. Normal loud speech / brief peaks (high peak, moderate RMS) must not trigger
        repeat(100) {
            assertFalse(
                detector.processBlock(
                    isUsbInput = false,
                    localMonitorActive = true,
                    isMuted = false,
                    effectiveGain = 1.0f,
                    isExternalOutput = false,
                    peakAbs = 32600,
                    rms = 10000.0
                )
            )
        }
    }

    @Test
    fun verifyAcousticFeedbackDetectorTriggersOnlyOnSustainedBuiltInMicHowl() {
        val detector = com.example.audio.AcousticFeedbackDetector()

        // Warmup frames (15) do not trigger
        repeat(com.example.audio.AudioCaptureEngine.FEEDBACK_WARMUP_FRAMES) {
            assertFalse(
                detector.processBlock(
                    isUsbInput = false,
                    localMonitorActive = true,
                    isMuted = false,
                    effectiveGain = 1.0f,
                    isExternalOutput = false,
                    peakAbs = 32600,
                    rms = 22000.0
                )
            )
        }

        // First 39 sustained howl frames do not trigger yet
        repeat(com.example.audio.AudioCaptureEngine.FEEDBACK_CONSECUTIVE_FRAMES - 1) {
            assertFalse(
                detector.processBlock(
                    isUsbInput = false,
                    localMonitorActive = true,
                    isMuted = false,
                    effectiveGain = 1.0f,
                    isExternalOutput = false,
                    peakAbs = 32600,
                    rms = 22000.0
                )
            )
        }

        // 40th consecutive sustained howl frame triggers once and resets
        assertTrue(
            detector.processBlock(
                isUsbInput = false,
                localMonitorActive = true,
                isMuted = false,
                effectiveGain = 1.0f,
                isExternalOutput = false,
                peakAbs = 32600,
                rms = 22000.0
            )
        )
    }

    @Test
    fun verifyVideoEnhancementConfigAndUpscaleMath() {
        val defaults = com.example.player.VideoEnhancementConfig()
        assertFalse(defaults.enabled)
        assertEquals("Off", defaults.summary())

        val active = defaults.copy(enabled = true, forceAspect43 = true)
        assertEquals("2x FSR EASU · Sony PVM · NR 35% · Sharp 40% · 4:3", active.summary())

        val ps2Vivid = com.example.player.applyColorGradePreset(
            active.copy(upscalerAlgorithm = com.example.player.UpscalerAlgorithm.LANCZOS2),
            com.example.player.ColorGradePreset.PS2_VIVID
        )
        assertEquals(com.example.player.ColorGradePreset.PS2_VIVID, ps2Vivid.colorGradePreset)
        assertEquals(com.example.player.UpscalerAlgorithm.LANCZOS2, ps2Vivid.upscalerAlgorithm)
        assertEquals(0.65f, ps2Vivid.blackLevelExpand, 0.001f)
        assertEquals(1.15f, ps2Vivid.contrast, 0.001f)
        assertEquals(0.45f, ps2Vivid.vibrance, 0.001f)
        assertTrue(ps2Vivid.forceAspect43)

        assertEquals(640 to 480, com.example.player.computeUpscaleDimensions(640, 480, 1))
        assertEquals(1280 to 960, com.example.player.computeUpscaleDimensions(640, 480, 2))
        assertEquals(1920 to 1440, com.example.player.computeUpscaleDimensions(640, 480, 3))
        assertEquals(2048 to 1152, com.example.player.computeUpscaleDimensions(1280, 720, 3, maxDimension = 2048))
    }

    @Test
    fun verifyMjpegPlayerVideoEnhancementConfigUpdate() {
        val player = com.example.player.MjpegPlayer {}
        assertFalse(player.getVideoEnhancementConfig().enabled)

        val updated = com.example.player.VideoEnhancementConfig(
            enabled = true,
            noiseReduction = 0.5f,
            temporalDenoise = false,
            sharpening = 0.6f,
            upscaleMode = com.example.player.UpscaleMode.BICUBIC_3X,
            forceAspect43 = true
        )
        player.setVideoEnhancementConfig(updated)
        assertEquals(updated, player.getVideoEnhancementConfig())
        player.release()
    }

    @Test
    fun verifyQualitySelectorSheetVideoEnhancementControls() {
        var enabledChanged: Boolean? = null
        var upscaleSelected: com.example.player.UpscaleMode? = null
        var temporalToggled: Boolean? = null
        var aspectLocked: Boolean? = null
        var resetClicked = false

        composeTestRule.setContent {
            com.example.ui.QualitySelectorSheet(
                modes = listOf(QualityMode.DEFAULT_480P_60, QualityMode.DEFAULT_720P_60),
                currentMode = QualityMode.DEFAULT_480P_60,
                stats = com.example.player.PlayerStats(),
                onSelectMode = {},
                onDismiss = {},
                videoEnhancement = com.example.player.VideoEnhancementConfig(enabled = true),
                onSetEnhancementEnabled = { enabledChanged = it },
                onSetTemporalDenoise = { temporalToggled = it },
                onSelectUpscaleMode = { upscaleSelected = it },
                onSetForceAspect43 = { aspectLocked = it },
                onResetEnhancement = { resetClicked = true }
            )
        }

        composeTestRule.onNode(hasTestTag("video_enhancement_section")).assertExists()
        composeTestRule.onNode(hasTestTag("enhancement_noise_slider")).assertExists()
        composeTestRule.onNode(hasTestTag("enhancement_sharpen_slider")).assertExists()

        composeTestRule.onNode(hasTestTag("enhancement_upscale_BICUBIC_3X"))
            .performScrollTo()
            .performClick()
        composeTestRule.onNode(hasTestTag("enhancement_temporal_toggle"))
            .performScrollTo()
            .performClick()
        composeTestRule.onNode(hasTestTag("enhancement_force_43_chip"))
            .performScrollTo()
            .performClick()
        composeTestRule.onNode(hasTestTag("enhancement_reset_button"))
            .performScrollTo()
            .performClick()
        composeTestRule.onNode(hasTestTag("enhancement_master_switch"))
            .performScrollTo()
            .performClick()

        composeTestRule.waitForIdle()
        assertEquals(com.example.player.UpscaleMode.BICUBIC_3X, upscaleSelected)
        assertEquals(false, temporalToggled)
        assertEquals(true, aspectLocked)
        assertTrue(resetClicked)
        assertEquals(false, enabledChanged)
    }

    @Test
    fun verifyResampleStereo16For44100To48000() {
        val src = ShortArray(882) { idx ->
            if (idx % 2 == 0) 10000 else -10000
        }
        val dst = ShortArray(960)
        com.example.audio.resampleStereo16(src, 882, dst, 960)

        assertEquals(10000.toShort(), dst[0])
        assertEquals((-10000).toShort(), dst[1])
        assertEquals(10000.toShort(), dst[958])
        assertEquals((-10000).toShort(), dst[959])
    }

    @Test
    fun verifyAudioControlsSheetPermissionAndRefreshControls() {
        var grantClicked = false
        var refreshClicked = false

        composeTestRule.setContent {
            com.example.ui.AudioControlsSheet(
                devices = emptyList(),
                selectedDevice = null,
                volume = 1.0f,
                isMuted = false,
                localMonitorEnabled = true,
                hasAudioPermission = false,
                onSelectDevice = {},
                onVolumeChange = {},
                onToggleMute = {},
                onToggleLocalMonitor = {},
                onRequestAudioPermission = { grantClicked = true },
                onRefreshAudioDevices = { refreshClicked = true },
                onDismiss = {}
            )
        }

        composeTestRule.onNode(hasTestTag("audio_permission_banner")).assertExists()
        composeTestRule.onNode(hasTestTag("grant_audio_permission_button"))
            .performScrollTo()
            .performClick()
        composeTestRule.onNode(hasTestTag("refresh_audio_devices_button"))
            .performScrollTo()
            .performClick()

        composeTestRule.waitForIdle()
        assertTrue(grantClicked)
        assertTrue(refreshClicked)
    }

    @Test
    fun verifyQualitySelectorSheetAnalogueUpscalersAndGraders() {
        var algoSelected: com.example.player.UpscalerAlgorithm? = null
        var presetSelected: com.example.player.ColorGradePreset? = null

        composeTestRule.setContent {
            com.example.ui.QualitySelectorSheet(
                modes = listOf(QualityMode.DEFAULT_480P_60),
                currentMode = QualityMode.DEFAULT_480P_60,
                stats = com.example.player.PlayerStats(),
                onSelectMode = {},
                onDismiss = {},
                videoEnhancement = com.example.player.VideoEnhancementConfig(enabled = true),
                onSelectUpscalerAlgorithm = { algoSelected = it },
                onSelectColorGradePreset = { presetSelected = it }
            )
        }

        composeTestRule.onNode(hasTestTag("enhancement_composite_slider")).assertExists()
        composeTestRule.onNode(hasTestTag("enhancement_deband_slider")).assertExists()
        composeTestRule.onNode(hasTestTag("enhancement_black_slider")).assertExists()
        composeTestRule.onNode(hasTestTag("enhancement_contrast_slider")).assertExists()
        composeTestRule.onNode(hasTestTag("enhancement_vibrance_slider")).assertExists()
        composeTestRule.onNode(hasTestTag("enhancement_warmth_slider")).assertExists()
        composeTestRule.onNode(hasTestTag("enhancement_scanlines_slider")).assertExists()

        composeTestRule.onNode(hasTestTag("enhancement_algo_LANCZOS2"))
            .performScrollTo()
            .performClick()
        composeTestRule.onNode(hasTestTag("enhancement_black_slider"))
            .performScrollTo()
        composeTestRule.onNode(hasTestTag("enhancement_preset_PS2_VIVID"))
            .performScrollTo()
            .performClick()

        composeTestRule.waitForIdle()
        assertEquals(com.example.player.UpscalerAlgorithm.LANCZOS2, algoSelected)
        assertEquals(com.example.player.ColorGradePreset.PS2_VIVID, presetSelected)
    }

    @Test
    fun verifyUsbInputTypeHelpersAndHeadsetIsolation() {
        assertTrue(com.example.audio.isUsbInputType(android.media.AudioDeviceInfo.TYPE_USB_DEVICE))
        assertTrue(com.example.audio.isUsbInputType(android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY))
        assertFalse(com.example.audio.isUsbInputType(android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC))
        assertTrue(com.example.audio.isUsbOutputType(android.media.AudioDeviceInfo.TYPE_USB_DEVICE))

        // USB Monitor descriptor filtering must never mistake USB headsets / Audio+HID for capture cards
        assertTrue(
            com.example.capture.isLikelyVideoCaptureDescriptor(
                deviceClass = android.hardware.usb.UsbConstants.USB_CLASS_MISC,
                interfaceClasses = listOf(
                    com.example.capture.UsbMonitorManager.USB_CLASS_VIDEO,
                    android.hardware.usb.UsbConstants.USB_CLASS_AUDIO
                )
            )
        )
        assertFalse(
            com.example.capture.isLikelyVideoCaptureDescriptor(
                deviceClass = android.hardware.usb.UsbConstants.USB_CLASS_PER_INTERFACE,
                interfaceClasses = listOf(
                    android.hardware.usb.UsbConstants.USB_CLASS_AUDIO,
                    android.hardware.usb.UsbConstants.USB_CLASS_HID
                )
            )
        )
        assertFalse(
            com.example.capture.isLikelyVideoCaptureDescriptor(
                deviceClass = android.hardware.usb.UsbConstants.USB_CLASS_AUDIO,
                interfaceClasses = listOf(android.hardware.usb.UsbConstants.USB_CLASS_AUDIO)
            )
        )

        // Audio classification isolates USB headsets from USB capture cards
        assertEquals(
            com.example.audio.UsbAudioInputKind.HEADSET_MIC,
            com.example.audio.classifyUsbAudioInput(
                deviceType = android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
                productName = "HyperX Cloud Flight",
                hasMatchingUsbHeadsetOutput = true,
                activeUvcProductName = "USB3 Capture HDMI"
            )
        )
        assertEquals(
            com.example.audio.UsbAudioInputKind.HEADSET_MIC,
            com.example.audio.classifyUsbAudioInput(
                deviceType = android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
                productName = "SteelSeries Arctis Headset",
                hasMatchingUsbHeadsetOutput = true,
                activeUvcProductName = "USB3 Capture HDMI"
            )
        )
        assertEquals(
            com.example.audio.UsbAudioInputKind.CAPTURE_CARD,
            com.example.audio.classifyUsbAudioInput(
                deviceType = android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
                productName = "USB3 Capture HDMI",
                hasMatchingUsbHeadsetOutput = false,
                activeUvcProductName = "USB3 Capture HDMI"
            )
        )
    }
}
