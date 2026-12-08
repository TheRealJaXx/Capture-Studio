package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.example.studio.BackdropConfig
import com.example.studio.BackdropStyle
import com.example.studio.RtmpPublisher
import com.example.studio.SceneConfig
import com.example.studio.SceneRepository
import com.example.studio.StreamConfig
import com.example.studio.StreamPlatformPreset
import com.example.studio.TextOverlayConfig
import com.example.studio.TextPosition
import com.example.ui.CameraLayout
import com.example.ui.SceneBackdropLayer
import com.example.ui.ScenesManagerSheet
import com.example.ui.SourcesManagerSheet
import com.example.ui.StreamSettingsSheet
import com.example.ui.TextLowerThirdOverlay
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioStage2Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun rtmpUrlParserHandlesAllPlatformsAndRejectsInvalidUrls() {
        val yt = RtmpPublisher.parseRtmpUrl("rtmp://a.rtmp.youtube.com/live2/my-yt-key")
        assertNotNull(yt)
        assertEquals(false, yt!!.useTls)
        assertEquals("a.rtmp.youtube.com", yt.host)
        assertEquals(1935, yt.port)
        assertEquals("live2", yt.app)
        assertEquals("my-yt-key", yt.streamKey)
        assertEquals("rtmp://a.rtmp.youtube.com/live2", yt.tcUrl)

        val twitch = RtmpPublisher.parseRtmpUrl("rtmp://live.twitch.tv/app/live_12345")
        assertNotNull(twitch)
        assertEquals("live.twitch.tv", twitch!!.host)
        assertEquals("app", twitch.app)
        assertEquals("live_12345", twitch.streamKey)

        val kick = RtmpPublisher.parseRtmpUrl("rtmps://fa723fc1b171.global-contribute.live-video.net/app/sk_us-west-2_abc")
        assertNotNull(kick)
        assertEquals(true, kick!!.useTls)
        assertEquals(443, kick.port)
        assertEquals("app", kick.app)
        assertEquals("sk_us-west-2_abc", kick.streamKey)

        val fb = RtmpPublisher.parseRtmpUrl("rtmps://live-api-s.facebook.com:443/rtmp/FB-key-999")
        assertNotNull(fb)
        assertEquals(true, fb!!.useTls)
        assertEquals(443, fb.port)
        assertEquals("rtmp", fb.app)
        assertEquals("FB-key-999", fb.streamKey)

        val customPort = RtmpPublisher.parseRtmpUrl("rtmp://192.168.1.50:1936/live/obs-key")
        assertNotNull(customPort)
        assertEquals(1936, customPort!!.port)
        assertEquals("rtmp://192.168.1.50:1936/live", customPort.tcUrl)

        assertNull(RtmpPublisher.parseRtmpUrl("http://example.com/live/key"))
        assertNull(RtmpPublisher.parseRtmpUrl("rtmp://onlyhost"))
        assertNull(RtmpPublisher.parseRtmpUrl("rtmp://a.rtmp.youtube.com/live2"))
        assertNull(RtmpPublisher.parseRtmpUrl(""))
    }

    @Test
    fun rtmpAnnexBToAvccAndSpsPpsExtraction() {
        // Annex-B packet with 4-byte start code (SPS) + 3-byte start code (IDR slice)
        val annexB = byteArrayOf(
            0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1E,
            0x00, 0x00, 0x01, 0x65, 0x88.toByte(), 0x84.toByte()
        )
        val avcc = RtmpPublisher.annexBToAvcc(annexB, annexB.size)
        // First NALU len=4 -> 00 00 00 04 + 4 bytes, Second NALU len=3 -> 00 00 00 03 + 3 bytes
        assertEquals(15, avcc.size)
        assertEquals(0, avcc[0].toInt())
        assertEquals(4, avcc[3].toInt())
        assertEquals(0x67, avcc[4].toInt())
        assertEquals(3, avcc[11].toInt())
        assertEquals(0x65, avcc[12].toInt())

        val csd0 = byteArrayOf(
            0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1F,
            0x00, 0x00, 0x00, 0x01, 0x68, 0xCE.toByte(), 0x3C.toByte(), 0x80.toByte()
        )
        val (sps, pps) = RtmpPublisher.extractSpsPpsFromCsd(csd0, null)
        assertNotNull(sps)
        assertNotNull(pps)
        assertArrayEquals(byteArrayOf(0x67, 0x42, 0x00, 0x1F), sps)
        assertArrayEquals(byteArrayOf(0x68, 0xCE.toByte(), 0x3C.toByte(), 0x80.toByte()), pps)

        val avcConfig = RtmpPublisher.buildAvcDecoderConfig(sps!!, pps!!)
        assertEquals(0x01, avcConfig[0].toInt() and 0xFF)
        assertEquals(0x42, avcConfig[1].toInt() and 0xFF)
        assertEquals(0xE1, avcConfig[5].toInt() and 0xFF)
    }

    @Test
    fun scenesManagerSheetDisplaysCrudAndProtectsSingleScene() {
        val defaultStore = SceneRepository.defaultStore()
        var selectedId = ""
        var createdName = ""
        var duplicatedId = ""

        composeTestRule.setContent {
            ScenesManagerSheet(
                scenes = defaultStore.scenes,
                activeSceneId = defaultStore.activeSceneId,
                onSelectScene = { selectedId = it },
                onCreateScene = { createdName = it },
                onRenameScene = { _, _ -> },
                onDuplicateScene = { duplicatedId = it },
                onDeleteScene = {},
                onDismiss = {}
            )
        }

        composeTestRule.onNodeWithText("Gameplay").assertIsDisplayed()
        composeTestRule.onNodeWithText("Starting Soon").assertIsDisplayed()
        composeTestRule.onNodeWithTag("scene_row_scene_brb").performScrollTo().performClick()
        assertEquals("scene_brb", selectedId)

        composeTestRule.onNodeWithTag("duplicate_scene_scene_gameplay").performScrollTo().performClick()
        assertEquals("scene_gameplay", duplicatedId)

        composeTestRule.onNodeWithTag("create_scene_button").performClick()
        composeTestRule.onNodeWithTag("new_scene_name_input").performTextInput("Boss Rush")
        composeTestRule.onNodeWithTag("confirm_create_scene_button").performClick()
        assertEquals("Boss Rush", createdName)
    }

    @Test
    fun scenesManagerDisablesDeleteOnSingleRemainingScene() {
        val singleScene = SceneConfig(id = "only_one", name = "Only Scene")
        composeTestRule.setContent {
            ScenesManagerSheet(
                scenes = listOf(singleScene),
                activeSceneId = "only_one",
                onSelectScene = {},
                onCreateScene = {},
                onRenameScene = { _, _ -> },
                onDuplicateScene = {},
                onDeleteScene = {},
                onDismiss = {}
            )
        }
        composeTestRule.onNodeWithTag("delete_scene_only_one").assertIsNotEnabled()
    }

    @Test
    fun sourcesManagerSheetTogglesAllRealSources() {
        var hdmiToggled: Boolean? = null
        var cameraToggled = false
        var textHeadline = ""
        var backdropEnabled = false

        val scene = SceneConfig(
            id = "scene_gameplay",
            name = "Gameplay",
            hdmiEnabled = true,
            cameraLayout = CameraLayout.PIP_BOTTOM_RIGHT,
            textOverlay = TextOverlayConfig(enabled = true, headline = "PS2 RETRO"),
            backdrop = BackdropConfig(enabled = false, title = "STANDBY", style = BackdropStyle.GRADIENT_BLUE)
        )

        composeTestRule.setContent {
            SourcesManagerSheet(
                scene = scene,
                hasUsbAttached = true,
                onToggleHdmi = { hdmiToggled = it },
                onToggleCamera = { cameraToggled = true },
                onOpenCameraSheet = {},
                onTogglePngOverlay = {},
                onPickPngOverlay = {},
                onToggleLogoOverlay = {},
                onPickLogoOverlay = {},
                onClearLogoOverlay = {},
                onUpdateTextOverlay = { textHeadline = it.headline },
                onUpdateBackdrop = { backdropEnabled = it.enabled },
                onDismiss = {}
            )
        }

        composeTestRule.onNodeWithTag("source_toggle_hdmi").performScrollTo().performClick()
        assertEquals(false, hdmiToggled)

        composeTestRule.onNodeWithTag("source_toggle_camera").performScrollTo().performClick()
        assertTrue(cameraToggled)

        composeTestRule.onNodeWithTag("text_overlay_headline_input")
            .performScrollTo()
            .performTextReplacement("LIVE SPEEDRUN")
        assertEquals("LIVE SPEEDRUN", textHeadline)

        composeTestRule.onNodeWithTag("source_toggle_backdrop").performScrollTo().performClick()
        assertTrue(backdropEnabled)
    }

    @Test
    fun streamSettingsSheetSupportsPlatformPresetsAndGoLive() {
        var chosenPlatform: StreamPlatformPreset? = null
        var enteredKey = ""
        var started = false

        composeTestRule.setContent {
            StreamSettingsSheet(
                streamConfig = StreamConfig(
                    platform = StreamPlatformPreset.YOUTUBE,
                    serverUrl = StreamPlatformPreset.YOUTUBE.defaultIngestUrl,
                    streamKey = "abc-123"
                ),
                isStreaming = false,
                streamStatusText = "Offline",
                onSelectPlatform = { chosenPlatform = it },
                onUpdateServerUrl = {},
                onUpdateStreamKey = { enteredKey = it },
                onUpdateBitrate = {},
                onUpdateFps = {},
                onStartStreaming = { started = true },
                onStopStreaming = {},
                onDismiss = {}
            )
        }

        composeTestRule.onNodeWithTag("stream_platform_TWITCH").performScrollTo().performClick()
        assertEquals(StreamPlatformPreset.TWITCH, chosenPlatform)

        composeTestRule.onNodeWithTag("stream_key_input").performScrollTo().performTextReplacement("live_new_key")
        assertEquals("live_new_key", enteredKey)

        composeTestRule.onNodeWithTag("stream_go_live_button").performScrollTo().performClick()
        assertTrue(started)
    }

    @Test
    fun sceneBackdropAndLowerThirdOverlayRenderCorrectly() {
        composeTestRule.setContent {
            SceneBackdropLayer(
                backdrop = BackdropConfig(
                    enabled = true,
                    title = "STARTING SOON",
                    subtitle = "Preparing HDMI feed",
                    style = BackdropStyle.GRADIENT_CRIMSON,
                    showLiveBadge = true
                ),
                isLiveStreaming = true,
                isRecording = false
            )
            TextLowerThirdOverlay(
                overlay = TextOverlayConfig(
                    enabled = true,
                    headline = "PS2 COMPONENT",
                    subheadline = "480i SD+ Upscale",
                    position = TextPosition.BOTTOM_LEFT
                )
            )
        }

        composeTestRule.onNodeWithTag("scene_backdrop_layer").assertIsDisplayed()
        composeTestRule.onNodeWithText("ON AIR").assertIsDisplayed()
        composeTestRule.onNodeWithText("STARTING SOON").assertIsDisplayed()
        composeTestRule.onNodeWithTag("text_lower_third_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithText("PS2 COMPONENT").assertIsDisplayed()
    }
}
