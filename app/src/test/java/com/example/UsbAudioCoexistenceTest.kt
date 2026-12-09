package com.example

import android.media.AudioDeviceInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.audio.AudioCaptureEngine
import com.example.audio.AudioInputDevice
import com.example.audio.UsbUacDescriptorParser
import com.example.audio.isSameUsbCardOrProduct
import com.example.audio.mergeAudioInputDevices
import com.example.audio.selectPreferredAudioDevice
import com.example.ui.AudioControlsSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UsbAudioCoexistenceTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun uacDescriptorParserExtractsStereo48kIsoEndpoint() {
        // Realistic UAC1 descriptor blob: AudioControl + AudioStreaming Alt0 + Alt1 (stereo 16-bit PCM, 44.1k & 48k, ep 0x83 maxPkt 200)
        val descriptors = byteArrayOf(
            // Interface 2 Alt 0: Audio Control (should be ignored)
            0x09, 0x04, 0x02, 0x00, 0x00, 0x01, 0x01, 0x00, 0x00,
            // Interface 3 Alt 0: Audio Streaming zero-bandwidth
            0x09, 0x04, 0x03, 0x00, 0x00, 0x01, 0x02, 0x00, 0x00,
            // Interface 3 Alt 1: Audio Streaming 1 endpoint, UAC1
            0x09, 0x04, 0x03, 0x01, 0x01, 0x01, 0x02, 0x00, 0x00,
            // CS_INTERFACE AS_GENERAL (wFormatTag = 0x0001 PCM)
            0x07, 0x24, 0x01, 0x01, 0x01, 0x01, 0x00,
            // CS_INTERFACE FORMAT_TYPE_I (2ch, 2 bytes/subframe, 16-bit, 2 rates: 44100 & 48000)
            0x0E, 0x24, 0x02, 0x01, 0x02, 0x02, 0x10, 0x02,
            0x44, 0xAC.toByte(), 0x00, // 44100 Hz
            0x80.toByte(), 0xBB.toByte(), 0x00, // 48000 Hz
            // ENDPOINT 0x83 IN Isochronous, wMaxPacketSize = 200 (0x00C8)
            0x07, 0x05, 0x83.toByte(), 0x05, 0xC8.toByte(), 0x00, 0x01
        )

        val config = UsbUacDescriptorParser.parseBestConfig(descriptors)
        assertNotNull(config)
        config!!
        assertEquals(3, config.interfaceNum)
        assertEquals(1, config.altSetting)
        assertEquals(0x83, config.endpointAddress)
        assertEquals(200, config.maxPacketSize)
        assertEquals(2, config.channels)
        assertEquals(48000, config.sampleRate)
        assertEquals(16, config.bitResolution)
        assertTrue(config.supportsSetSampleRate)
    }

    @Test
    fun uacDescriptorParserHandlesContinuousRateRange() {
        val descriptors = byteArrayOf(
            // Interface 2 Alt 1: Audio Streaming UAC1 mono 16-bit, continuous range 8000..96000
            0x09, 0x04, 0x02, 0x01, 0x01, 0x01, 0x02, 0x00, 0x00,
            0x07, 0x24, 0x01, 0x01, 0x01, 0x01, 0x00,
            0x0E, 0x24, 0x02, 0x01, 0x01, 0x02, 0x10, 0x00,
            0x40, 0x1F, 0x00, // min = 8000
            0x00, 0x77, 0x01, // max = 96000
            0x07, 0x05, 0x82.toByte(), 0x01, 0x64, 0x00, 0x01 // ep 0x82 IN isoc maxPkt = 100
        )

        val config = UsbUacDescriptorParser.parseBestConfig(descriptors)
        assertNotNull(config)
        config!!
        assertEquals(2, config.interfaceNum)
        assertEquals(1, config.altSetting)
        assertEquals(0x82, config.endpointAddress)
        assertEquals(100, config.maxPacketSize)
        assertEquals(1, config.channels)
        assertEquals(48000, config.sampleRate)
    }

    @Test
    fun usbHardwareComparisonRejectsDistinctAlsaCardsEvenWithSameProductName() {
        assertFalse(
            isSameUsbCardOrProduct(
                outAddr = "card=2;device=0",
                inAddr = "card=1;device=0",
                outProd = "USB Audio",
                inProd = "USB Audio"
            )
        )
        assertTrue(
            isSameUsbCardOrProduct(
                outAddr = "card=1;device=0",
                inAddr = "card=1;device=1",
                outProd = "HyperX",
                inProd = "HyperX"
            )
        )
    }

    @Test
    fun mergeAudioInputDevicesSynthesizesDirectUsbWhenAndroidEvictsCaptureCard() {
        val headset = AudioInputDevice(
            id = 55,
            name = "USB Headset: HyperX Cloud",
            type = AudioDeviceInfo.TYPE_USB_HEADSET,
            isUsb = false,
            isUsbHeadset = true,
            isBuiltInMic = false
        )
        val builtInMic = AudioInputDevice(
            id = 1,
            name = "Phone Microphone (Built-in)",
            type = AudioDeviceInfo.TYPE_BUILTIN_MIC,
            isUsb = false,
            isUsbHeadset = false,
            isBuiltInMic = true
        )
        val directCapture = AudioInputDevice(
            id = AudioCaptureEngine.DIRECT_USB_DEVICE_ID,
            name = "USB Capture: MS2130 HDMI (Direct USB)",
            type = AudioDeviceInfo.TYPE_USB_DEVICE,
            isUsb = true,
            isUsbHeadset = false,
            isBuiltInMic = false,
            isDirectUsb = true,
            usbDeviceName = "/dev/bus/usb/001/003"
        )

        // Android HAL evicted the capture card when USB headset plugged in -> synthesize Direct USB
        val merged = mergeAudioInputDevices(
            androidDevices = listOf(headset, builtInMic),
            directUsbDevice = directCapture,
            forceDirectUsb = false
        )
        assertEquals(3, merged.size)
        assertEquals(AudioCaptureEngine.DIRECT_USB_DEVICE_ID, merged[0].id)
        assertEquals(55, merged[1].id)

        // Capture card takes strict priority over headset mic & built-in mic even when current was headset
        val selected = selectPreferredAudioDevice(
            devices = merged,
            currentDeviceId = 55,
            userPinnedDeviceId = null
        )
        assertNotNull(selected)
        assertEquals(AudioCaptureEngine.DIRECT_USB_DEVICE_ID, selected!!.id)
        assertTrue(selected.isDirectUsb)

        // When Android still exposes the capture card normally and forceDirectUsb=false, do not duplicate
        val androidCapture = AudioInputDevice(
            id = 42,
            name = "USB Capture: MS2130 HDMI",
            type = AudioDeviceInfo.TYPE_USB_DEVICE,
            isUsb = true,
            isUsbHeadset = false,
            isBuiltInMic = false
        )
        val mergedNormal = mergeAudioInputDevices(
            androidDevices = listOf(androidCapture, headset, builtInMic),
            directUsbDevice = directCapture,
            forceDirectUsb = false
        )
        assertEquals(listOf(42, 55, 1), mergedNormal.map { it.id })
    }

    @Test
    fun audioControlsSheetDisplaysBothDirectUsbCaptureAndUsbHeadset() {
        val directCapture = AudioInputDevice(
            id = AudioCaptureEngine.DIRECT_USB_DEVICE_ID,
            name = "USB Capture: MS2130 HDMI (Direct USB)",
            type = AudioDeviceInfo.TYPE_USB_DEVICE,
            isUsb = true,
            isUsbHeadset = false,
            isBuiltInMic = false,
            isDirectUsb = true
        )
        val headset = AudioInputDevice(
            id = 55,
            name = "USB Headset: HyperX Cloud",
            type = AudioDeviceInfo.TYPE_USB_HEADSET,
            isUsb = false,
            isUsbHeadset = true,
            isBuiltInMic = false
        )
        var pickedDevice: AudioInputDevice? = null

        composeRule.setContent {
            AudioControlsSheet(
                devices = listOf(directCapture, headset),
                selectedDevice = headset,
                volume = 0.8f,
                isMuted = false,
                localMonitorEnabled = true,
                hasAudioPermission = true,
                onSelectDevice = { pickedDevice = it },
                onVolumeChange = {},
                onToggleMute = {},
                onDismiss = {}
            )
        }

        composeRule.onNodeWithText("USB Capture: MS2130 HDMI (Direct USB)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Direct USB Capture Audio (Active alongside USB headset)")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("USB Headset: HyperX Cloud")
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("audio_device_${AudioCaptureEngine.DIRECT_USB_DEVICE_ID}")
            .performScrollTo()
            .performClick()
        assertEquals(AudioCaptureEngine.DIRECT_USB_DEVICE_ID, pickedDevice?.id)
    }
}
