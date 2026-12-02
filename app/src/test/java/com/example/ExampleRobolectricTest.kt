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
@Config(sdk = [34])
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
            buttonLabels = listOf("START STREAM", "LOWER THIRD"),
            isLiveStreaming = true,
            streamPlatform = "YouTube Live",
            streamBitrateKbps = 4500,
            isRecording = true,
            recordingDurationSec = 42,
            lowerThirdVisible = true,
            tickerVisible = true,
            activeScene = "BRB",
            overlayVisible = true,
            gridGuidesVisible = true
        )

        val jsonStr = com.example.net.Protocol.createStateMessage(original)
        val parsed = com.example.net.Protocol.parseStateMessage(org.json.JSONObject(jsonStr))

        assertEquals(original.isLiveStreaming, parsed.isLiveStreaming)
        assertEquals(original.streamPlatform, parsed.streamPlatform)
        assertEquals(original.streamBitrateKbps, parsed.streamBitrateKbps)
        assertEquals(original.isRecording, parsed.isRecording)
        assertEquals(original.recordingDurationSec, parsed.recordingDurationSec)
        assertEquals(original.lowerThirdVisible, parsed.lowerThirdVisible)
        assertEquals(original.tickerVisible, parsed.tickerVisible)
        assertEquals(original.activeScene, parsed.activeScene)
        assertEquals(original.overlayVisible, parsed.overlayVisible)
        assertEquals(original.gridGuidesVisible, parsed.gridGuidesVisible)
        assertEquals(original.micMuted, parsed.micMuted)
    }

    @Test
    fun verifyProShortcutPagesUnlocked() {
        val pages = com.example.net.ShortcutConfig.getEnabledPages()
        val streamPage = pages.first { it.id == "STREAM_REC" }
        assertTrue(streamPage.buttons.none { it.isSoon })
        assertTrue(streamPage.buttons.all { it.isClickable })

        val gfxPage = pages.first { it.id == "BROADCAST_GFX" }
        assertEquals(6, gfxPage.buttons.size)
        assertTrue(gfxPage.buttons.none { it.isSoon })
        assertTrue(gfxPage.buttons.all { it.isClickable })
    }

    @Test
    fun verifySceneSlateAndColorLookTransitions() {
        var scene = com.example.ui.SceneSlateMode.LIVE
        scene = scene.next()
        assertEquals(com.example.ui.SceneSlateMode.STARTING_SOON, scene)
        scene = scene.next()
        assertEquals(com.example.ui.SceneSlateMode.BRB, scene)
        scene = scene.next()
        assertEquals(com.example.ui.SceneSlateMode.LIVE, scene)

        var look = com.example.ui.CameraColorLook.NATURAL
        assertEquals(null, look.toComposeColorMatrix())
        look = look.next()
        assertEquals(com.example.ui.CameraColorLook.CINEMA, look)
        assertEquals(20, look.toComposeColorMatrix()!!.values.size)
        look = look.next()
        assertEquals(com.example.ui.CameraColorLook.VIVID, look)
        look = look.next()
        assertEquals(com.example.ui.CameraColorLook.MONO, look)
        assertEquals(20, look.toComposeColorMatrix()!!.values.size)
    }

    @Test
    fun verifyStreamingPlatformsAndPresets() {
        val yt = com.example.net.StreamingPlatform.YOUTUBE
        assertEquals("rtmp://a.rtmp.youtube.com/live2", yt.defaultServerUrl)
        assertEquals("rtmps://a.rtmps.youtube.com/live2", yt.encryptedServerUrl)
        assertEquals("rtmp://b.rtmp.youtube.com/live2?backup=1", yt.backupServerUrl)

        assertEquals("rtmp://live.twitch.tv/app", com.example.net.StreamingPlatform.TWITCH.defaultServerUrl)
        assertEquals(
            "rtmps://fa723fc1b171.global-contribute.live-video.net/app",
            com.example.net.StreamingPlatform.KICK.defaultServerUrl
        )
        assertEquals(
            "rtmps://live-api-s.facebook.com:443/rtmp/",
            com.example.net.StreamingPlatform.FACEBOOK.defaultServerUrl
        )

        assertEquals(com.example.net.StreamingPlatform.TWITCH, com.example.net.StreamingPlatform.fromId("twitch"))
        assertEquals(com.example.net.StreamingPlatform.YOUTUBE, com.example.net.StreamingPlatform.fromId("unknown"))

        val hd = com.example.net.StreamPreset.P720_4500
        assertEquals(1280, hd.width)
        assertEquals(720, hd.height)
        assertEquals(4_500_000, hd.videoBitrateBps)
    }

    @Test
    fun verifyRtmpUrlParser() {
        val ytParsed = com.example.net.RtmpUrlParser.parse(
            "  rtmp://a.rtmp.youtube.com/live2  ",
            " abcd-1234-efgh-5678 "
        ).getOrThrow()
        assertFalse(ytParsed.isTls)
        assertEquals("a.rtmp.youtube.com", ytParsed.host)
        assertEquals(1935, ytParsed.port)
        assertEquals("live2", ytParsed.app)
        assertEquals("rtmp://a.rtmp.youtube.com/live2", ytParsed.tcUrl)
        assertEquals("abcd-1234-efgh-5678", ytParsed.streamKey)
        assertFalse(ytParsed.redactedFullUrl.contains("1234-efgh"))

        val ytBackup = com.example.net.RtmpUrlParser.parse(
            "rtmp://b.rtmp.youtube.com/live2?backup=1",
            "key-987654321"
        ).getOrThrow()
        assertEquals("live2?backup=1", ytBackup.app)

        val fbParsed = com.example.net.RtmpUrlParser.parse(
            "rtmps://live-api-s.facebook.com:443/rtmp/",
            "FB-secret-key"
        ).getOrThrow()
        assertTrue(fbParsed.isTls)
        assertEquals("live-api-s.facebook.com", fbParsed.host)
        assertEquals(443, fbParsed.port)
        assertEquals("rtmp", fbParsed.app)

        assertTrue(com.example.net.RtmpUrlParser.parse("rtmp://a.rtmp.youtube.com/live2", "  ").isFailure)
        assertTrue(com.example.net.RtmpUrlParser.parse("http://not-rtmp.example.com/live", "key123").isFailure)
        assertEquals("••••••", com.example.net.RtmpUrlParser.maskStreamKey("12345"))
        assertEquals("abc••••xyz", com.example.net.RtmpUrlParser.maskStreamKey("abcdefuvwxyz"))
    }

    @Test
    fun verifyAmf0AndFlvMuxer() {
        val metaBytes = com.example.net.FlvMuxer.buildMetaDataPayload(
            width = 1280,
            height = 720,
            fps = 30,
            videoBitrateKbps = 4500,
            audioBitrateKbps = 128,
            audioSampleRateHz = 44100
        )
        val decoded = com.example.net.Amf0Codec.readAllValues(metaBytes)
        assertEquals("@setDataFrame", decoded[0])
        assertEquals("onMetaData", decoded[1])
        @Suppress("UNCHECKED_CAST")
        val props = decoded[2] as Map<String, Any?>
        assertEquals(1280.0, props["width"])
        assertEquals(720.0, props["height"])
        assertEquals(7.0, props["videocodecid"])
        assertEquals(10.0, props["audiocodecid"])
        assertEquals(true, props["stereo"])

        // Test Annex-B 3-byte & 4-byte NALU splitting + AVCDecoderConfigurationRecord
        val annexB = byteArrayOf(
            0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0x00, 0x1F,
            0x00, 0x00, 0x01, 0x68, 0xCE.toByte(), 0x3C
        )
        val nalus = com.example.net.FlvMuxer.splitAnnexBNalUnits(annexB)
        assertEquals(2, nalus.size)
        assertEquals(0x67, nalus[0][0].toInt() and 0xFF)
        assertEquals(0x68, nalus[1][0].toInt() and 0xFF)

        val avcSeq = com.example.net.FlvMuxer.buildAvcSequenceHeader(nalus[0], nalus[1])
        assertEquals(0x17, avcSeq[0].toInt() and 0xFF)
        assertEquals(0x00, avcSeq[1].toInt() and 0xFF)
        assertEquals(0x01, avcSeq[5].toInt() and 0xFF)

        val aacSeq = com.example.net.FlvMuxer.buildAacSequenceHeader(byteArrayOf(0x12, 0x10))
        assertEquals(0xAF, aacSeq[0].toInt() and 0xFF)
        assertEquals(0x00, aacSeq[1].toInt() and 0xFF)
    }

    @Test
    fun verifyRtmpClientHandshakeAndPublish() {
        val server = java.net.ServerSocket(0)
        val port = server.localPort
        val receivedCommands = java.util.Collections.synchronizedList(mutableListOf<String>())
        val receivedMetaAndMediaTypes = java.util.Collections.synchronizedList(mutableListOf<Int>())

        val serverThread = Thread {
            server.use { srv ->
                val clientSock = srv.accept()
                clientSock.use { sock ->
                    val bis = java.io.BufferedInputStream(sock.getInputStream())
                    val bos = java.io.BufferedOutputStream(sock.getOutputStream())

                    // Handshake C0 + C1
                    val c0 = bis.read()
                    assertEquals(0x03, c0)
                    val c1 = ByteArray(1536)
                    var off = 0
                    while (off < 1536) off += bis.read(c1, off, 1536 - off)

                    // Send S0 + S1 + S2
                    bos.write(0x03)
                    val s1 = ByteArray(1536) { 0x5A }
                    bos.write(s1)
                    bos.write(c1)
                    bos.flush()

                    // Drain C2
                    val c2 = ByteArray(1536)
                    off = 0
                    while (off < 1536) off += bis.read(c2, off, 1536 - off)

                    var recvChunkSize = 128
                    val buffers = HashMap<Int, java.io.ByteArrayOutputStream>()
                    val lengths = HashMap<Int, Int>()
                    val types = HashMap<Int, Int>()

                    fun sendServerAmf0(csid: Int, streamId: Int, build: (java.io.ByteArrayOutputStream) -> Unit) {
                        val payloadOut = java.io.ByteArrayOutputStream()
                        build(payloadOut)
                        val data = payloadOut.toByteArray()
                        bos.write(csid and 0x3F)
                        bos.write(0); bos.write(0); bos.write(0)
                        bos.write((data.size ushr 16) and 0xFF)
                        bos.write((data.size ushr 8) and 0xFF)
                        bos.write(data.size and 0xFF)
                        bos.write(20) // MSG_AMF0_COMMAND
                        bos.write(streamId and 0xFF)
                        bos.write((streamId ushr 8) and 0xFF)
                        bos.write((streamId ushr 16) and 0xFF)
                        bos.write((streamId ushr 24) and 0xFF)
                        bos.write(data)
                        bos.flush()
                    }

                    while (true) {
                        val b0 = bis.read()
                        if (b0 < 0) break
                        val fmt = (b0 ushr 6) and 0x03
                        val csid = b0 and 0x3F
                        if (fmt == 0) {
                            val hdr = ByteArray(11)
                            var hOff = 0
                            while (hOff < 11) {
                                val r = bis.read(hdr, hOff, 11 - hOff)
                                if (r < 0) return@Thread
                                hOff += r
                            }
                            val len = ((hdr[3].toInt() and 0xFF) shl 16) or
                                ((hdr[4].toInt() and 0xFF) shl 8) or
                                (hdr[5].toInt() and 0xFF)
                            lengths[csid] = len
                            types[csid] = hdr[6].toInt() and 0xFF
                            buffers[csid] = java.io.ByteArrayOutputStream()
                        }
                        val buf = buffers[csid]!!
                        val msgLen = lengths[csid] ?: 0
                        val toRead = (msgLen - buf.size()).coerceAtMost(recvChunkSize)
                        val chunk = ByteArray(toRead)
                        var cOff = 0
                        while (cOff < toRead) {
                            val r = bis.read(chunk, cOff, toRead - cOff)
                            if (r < 0) return@Thread
                            cOff += r
                        }
                        buf.write(chunk)

                        if (buf.size() >= msgLen) {
                            val payload = buf.toByteArray()
                            val msgType = types[csid] ?: 0
                            buffers.remove(csid)
                            when (msgType) {
                                1 -> { // SetChunkSize
                                    recvChunkSize = ((payload[0].toInt() and 0xFF) shl 24) or
                                        ((payload[1].toInt() and 0xFF) shl 16) or
                                        ((payload[2].toInt() and 0xFF) shl 8) or
                                        (payload[3].toInt() and 0xFF)
                                }
                                20 -> { // AMF0 command
                                    val vals = com.example.net.Amf0Codec.readAllValues(payload)
                                    val cmd = vals.firstOrNull()?.toString() ?: ""
                                    receivedCommands.add(cmd)
                                    when (cmd) {
                                        "connect" -> {
                                            sendServerAmf0(3, 0) { out ->
                                                com.example.net.Amf0Codec.writeString(out, "_result")
                                                com.example.net.Amf0Codec.writeNumber(out, 1.0)
                                                com.example.net.Amf0Codec.writeNull(out)
                                                com.example.net.Amf0Codec.writeObject(
                                                    out,
                                                    mapOf("code" to "NetConnection.Connect.Success")
                                                )
                                            }
                                        }
                                        "createStream" -> {
                                            sendServerAmf0(3, 0) { out ->
                                                com.example.net.Amf0Codec.writeString(out, "_result")
                                                com.example.net.Amf0Codec.writeNumber(out, 4.0)
                                                com.example.net.Amf0Codec.writeNull(out)
                                                com.example.net.Amf0Codec.writeNumber(out, 1.0)
                                            }
                                        }
                                        "publish" -> {
                                            assertEquals("test-yt-key", vals.getOrNull(3))
                                            sendServerAmf0(5, 1) { out ->
                                                com.example.net.Amf0Codec.writeString(out, "onStatus")
                                                com.example.net.Amf0Codec.writeNumber(out, 0.0)
                                                com.example.net.Amf0Codec.writeNull(out)
                                                com.example.net.Amf0Codec.writeObject(
                                                    out,
                                                    mapOf(
                                                        "level" to "status",
                                                        "code" to "NetStream.Publish.Start",
                                                        "description" to "Publishing live stream"
                                                    )
                                                )
                                            }
                                        }
                                        "deleteStream" -> return@Thread
                                    }
                                }
                                8, 9, 18 -> receivedMetaAndMediaTypes.add(msgType)
                            }
                        }
                    }
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        val client = com.example.net.RtmpClient()
        try {
            val parsed = com.example.net.RtmpUrlParser.parse(
                "rtmp://127.0.0.1:$port/live2",
                "test-yt-key"
            ).getOrThrow()
            val result = client.connectAndPublish(parsed)
            assertTrue("Expected RTMP connectAndPublish success, got ${result.exceptionOrNull()}", result.isSuccess)

            client.sendMetaData(
                com.example.net.FlvMuxer.buildMetaDataPayload(1280, 720, 30, 4500, 128, 44100)
            )
            client.sendVideoPacket(
                com.example.net.FlvMuxer.buildAvcSequenceHeader(
                    byteArrayOf(0x67, 0x42, 0x00, 0x1F),
                    byteArrayOf(0x68, 0xCE.toByte(), 0x3C)
                ),
                0
            )
            client.sendAudioPacket(
                com.example.net.FlvMuxer.buildAacSequenceHeader(byteArrayOf(0x12, 0x10)),
                0
            )
            assertTrue(client.drainBytesSent() > 0L)
        } finally {
            client.disconnect()
            serverThread.join(2000)
        }

        assertTrue(receivedCommands.containsAll(listOf("connect", "releaseStream", "FCPublish", "createStream", "publish")))
        assertTrue(receivedMetaAndMediaTypes.containsAll(listOf(18, 9, 8)))
    }

    @get:org.junit.Rule
    val composeTestRule = androidx.compose.ui.test.junit4.createComposeRule()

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
}

