package com.example.audio

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.util.Log

internal data class UacStreamConfig(
    val interfaceNum: Int,
    val altSetting: Int,
    val endpointAddress: Int,
    val maxPacketSize: Int,
    val channels: Int,
    val sampleRate: Int,
    val bitResolution: Int,
    val supportsSetSampleRate: Boolean
)

/**
 * Parses USB Audio Class (UAC1 / UAC2) descriptors from a USB capture card's raw USB descriptors
 * to locate the best 16-bit PCM isochronous IN audio streaming endpoint.
 */
internal object UsbUacDescriptorParser {
    private const val TAG = "UsbUacDescriptorParser"

    private const val USB_DT_INTERFACE = 0x04
    private const val USB_DT_ENDPOINT = 0x05
    private const val USB_DT_CS_INTERFACE = 0x24

    private const val USB_CLASS_AUDIO = 0x01
    private const val USB_SUBCLASS_AUDIOSTREAMING = 0x02

    private const val UAC_PROTOCOL_20 = 0x20

    private const val UAC_AS_GENERAL = 0x01
    private const val UAC_FORMAT_TYPE = 0x02
    private const val UAC_FORMAT_TYPE_I = 0x01
    private const val UAC1_FORMAT_PCM = 0x0001

    private const val UAC_SET_CUR = 0x01
    private const val UAC_SAMPLING_FREQ_CONTROL = 0x0100

    private val PREFERRED_RATES = listOf(48000, 44100, 96000, 32000, 16000)

    /**
     * Quick check using Android's UsbDevice metadata (does not require opening a UsbDeviceConnection)
     * to determine whether the USB capture device exposes an AudioStreaming isochronous IN endpoint.
     */
    fun hasAudioStreamingInputInterface(device: UsbDevice): Boolean {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                iface.interfaceSubclass == USB_SUBCLASS_AUDIOSTREAMING
            ) {
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        ep.direction == UsbConstants.USB_DIR_IN
                    ) {
                        return true
                    }
                }
            }
        }
        return false
    }

    /**
     * Parses [rawDescriptors] (from [UsbDeviceConnection.getRawDescriptors]) and returns the
     * highest-priority 16-bit PCM isochronous IN stream configuration, or null if none is found.
     */
    fun parseBestConfig(rawDescriptors: ByteArray?): UacStreamConfig? {
        if (rawDescriptors == null || rawDescriptors.size < 9) return null

        val candidates = mutableListOf<UacStreamConfig>()

        var currentInterface = -1
        var currentAlt = 0
        var currentClass = -1
        var currentSubclass = -1
        var currentProtocol = 0

        var isPcmFormat = false
        var channels = 0
        var bitResolution = 0
        var subframeSize = 0
        var parsedRates = emptyList<Int>()
        var endpointAddr = -1
        var endpointMaxPacket = 0

        fun flushCurrentAltSetting() {
            if (currentClass == USB_CLASS_AUDIO &&
                currentSubclass == USB_SUBCLASS_AUDIOSTREAMING &&
                currentInterface >= 0 &&
                endpointAddr != -1 &&
                endpointMaxPacket in 1..4096 &&
                isPcmFormat &&
                bitResolution == 16 &&
                (subframeSize == 0 || subframeSize == 2) &&
                channels in 1..2
            ) {
                val chosenRate = pickBestSampleRate(parsedRates)
                candidates.add(
                    UacStreamConfig(
                        interfaceNum = currentInterface,
                        altSetting = currentAlt,
                        endpointAddress = endpointAddr,
                        maxPacketSize = endpointMaxPacket,
                        channels = channels,
                        sampleRate = chosenRate,
                        bitResolution = 16,
                        supportsSetSampleRate = parsedRates.size > 1
                    )
                )
            }
        }

        var offset = 0
        while (offset + 2 <= rawDescriptors.size) {
            val length = rawDescriptors[offset].toInt() and 0xFF
            if (length < 2 || offset + length > rawDescriptors.size) break
            val type = rawDescriptors[offset + 1].toInt() and 0xFF

            when (type) {
                USB_DT_INTERFACE -> {
                    flushCurrentAltSetting()
                    if (length >= 9) {
                        currentInterface = rawDescriptors[offset + 2].toInt() and 0xFF
                        currentAlt = rawDescriptors[offset + 3].toInt() and 0xFF
                        currentClass = rawDescriptors[offset + 5].toInt() and 0xFF
                        currentSubclass = rawDescriptors[offset + 6].toInt() and 0xFF
                        currentProtocol = rawDescriptors[offset + 7].toInt() and 0xFF
                    } else {
                        currentInterface = -1
                        currentClass = -1
                    }
                    isPcmFormat = false
                    channels = 0
                    bitResolution = 0
                    subframeSize = 0
                    parsedRates = emptyList()
                    endpointAddr = -1
                    endpointMaxPacket = 0
                }

                USB_DT_CS_INTERFACE -> {
                    if (currentClass == USB_CLASS_AUDIO &&
                        currentSubclass == USB_SUBCLASS_AUDIOSTREAMING &&
                        length >= 3
                    ) {
                        val subtype = rawDescriptors[offset + 2].toInt() and 0xFF
                        if (currentProtocol == UAC_PROTOCOL_20) {
                            if (subtype == UAC_AS_GENERAL && length >= 16) {
                                val formatType = rawDescriptors[offset + 4].toInt() and 0xFF
                                val bmFormats = (rawDescriptors[offset + 6].toInt() and 0xFF) or
                                    ((rawDescriptors[offset + 7].toInt() and 0xFF) shl 8) or
                                    ((rawDescriptors[offset + 8].toInt() and 0xFF) shl 16) or
                                    ((rawDescriptors[offset + 9].toInt() and 0xFF) shl 24)
                                isPcmFormat = (formatType == UAC_FORMAT_TYPE_I) && ((bmFormats and 0x01) != 0)
                                channels = rawDescriptors[offset + 10].toInt() and 0xFF
                            } else if (subtype == UAC_FORMAT_TYPE && length >= 6) {
                                val fmtType = rawDescriptors[offset + 3].toInt() and 0xFF
                                if (fmtType == UAC_FORMAT_TYPE_I) {
                                    subframeSize = rawDescriptors[offset + 4].toInt() and 0xFF
                                    bitResolution = rawDescriptors[offset + 5].toInt() and 0xFF
                                    parsedRates = listOf(48000)
                                }
                            }
                        } else {
                            // Standard USB Audio Class 1.0
                            if (subtype == UAC_AS_GENERAL && length >= 7) {
                                val formatTag = (rawDescriptors[offset + 5].toInt() and 0xFF) or
                                    ((rawDescriptors[offset + 6].toInt() and 0xFF) shl 8)
                                isPcmFormat = (formatTag == UAC1_FORMAT_PCM)
                            } else if (subtype == UAC_FORMAT_TYPE && length >= 8) {
                                val fmtType = rawDescriptors[offset + 3].toInt() and 0xFF
                                if (fmtType == UAC_FORMAT_TYPE_I) {
                                    channels = rawDescriptors[offset + 4].toInt() and 0xFF
                                    subframeSize = rawDescriptors[offset + 5].toInt() and 0xFF
                                    bitResolution = rawDescriptors[offset + 6].toInt() and 0xFF
                                    val samFreqType = rawDescriptors[offset + 7].toInt() and 0xFF
                                    parsedRates = parseUac1Rates(rawDescriptors, offset, length, samFreqType)
                                }
                            }
                        }
                    }
                }

                USB_DT_ENDPOINT -> {
                    if (currentClass == USB_CLASS_AUDIO &&
                        currentSubclass == USB_SUBCLASS_AUDIOSTREAMING &&
                        length >= 7
                    ) {
                        val epAddr = rawDescriptors[offset + 2].toInt() and 0xFF
                        val bmAttributes = rawDescriptors[offset + 3].toInt() and 0xFF
                        val xferType = bmAttributes and 0x03
                        val isIn = (epAddr and UsbConstants.USB_ENDPOINT_DIR_MASK) == UsbConstants.USB_DIR_IN
                        if (isIn && xferType == UsbConstants.USB_ENDPOINT_XFER_ISOC) {
                            val rawMax = (rawDescriptors[offset + 4].toInt() and 0xFF) or
                                ((rawDescriptors[offset + 5].toInt() and 0xFF) shl 8)
                            val baseSize = rawMax and 0x07FF
                            val mult = ((rawMax shr 11) and 0x03) + 1
                            endpointAddr = epAddr
                            endpointMaxPacket = baseSize * mult
                        }
                    }
                }
            }

            offset += length
        }
        flushCurrentAltSetting()

        if (candidates.isEmpty()) return null

        // Prefer stereo over mono, 48000 Hz over 44100 Hz, then larger maxPacketSize
        return candidates.sortedWith(
            compareByDescending<UacStreamConfig> { it.channels == 2 }
                .thenByDescending { it.sampleRate == 48000 }
                .thenByDescending { it.sampleRate == 44100 }
                .thenByDescending { it.maxPacketSize }
        ).first()
    }

    /**
     * Fallback config derivation directly from Android's [UsbDevice] interface table when raw
     * descriptors cannot be parsed (e.g. non-standard CS descriptors on budget capture cards).
     */
    fun fallbackFromUsbDevice(device: UsbDevice): UacStreamConfig? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                iface.interfaceSubclass == USB_SUBCLASS_AUDIOSTREAMING &&
                iface.alternateSetting > 0
            ) {
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        ep.direction == UsbConstants.USB_DIR_IN &&
                        ep.maxPacketSize in 1..4096
                    ) {
                        return UacStreamConfig(
                            interfaceNum = iface.id,
                            altSetting = iface.alternateSetting,
                            endpointAddress = ep.address,
                            maxPacketSize = ep.maxPacketSize,
                            channels = 2,
                            sampleRate = 48000,
                            bitResolution = 16,
                            supportsSetSampleRate = false
                        )
                    }
                }
            }
        }
        return null
    }

    /**
     * Issues a UAC1 SET_CUR sampling frequency control transfer on the streaming endpoint.
     * Fixed-rate capture cards (such as MS2109) may ignore/STALL this transfer cleanly.
     */
    fun trySetSampleRate(connection: UsbDeviceConnection, config: UacStreamConfig) {
        if (!config.supportsSetSampleRate) return
        val rate = config.sampleRate
        val payload = byteArrayOf(
            (rate and 0xFF).toByte(),
            ((rate shr 8) and 0xFF).toByte(),
            ((rate shr 16) and 0xFF).toByte()
        )
        val rc = try {
            connection.controlTransfer(
                0x22, // Host-to-device, Class, Endpoint
                UAC_SET_CUR,
                UAC_SAMPLING_FREQ_CONTROL,
                config.endpointAddress and 0xFF,
                payload,
                payload.size,
                250
            )
        } catch (t: Throwable) {
            Log.d(TAG, "SET_CUR rate=$rate threw: ${t.message}")
            -1
        }
        Log.d(TAG, "UAC SET_CUR rate=$rate ep=0x${config.endpointAddress.toString(16)} -> $rc")
    }

    private fun parseUac1Rates(
        desc: ByteArray,
        offset: Int,
        length: Int,
        samFreqType: Int
    ): List<Int> {
        val rates = mutableListOf<Int>()
        if (samFreqType == 0) {
            if (length >= 14) {
                val minRate = readUint24LE(desc, offset + 8)
                val maxRate = readUint24LE(desc, offset + 11)
                for (r in PREFERRED_RATES) {
                    if (r in minRate..maxRate) rates.add(r)
                }
                if (rates.isEmpty() && minRate > 0) rates.add(minRate)
            }
        } else {
            var pos = offset + 8
            for (i in 0 until samFreqType) {
                if (pos + 3 > offset + length) break
                val r = readUint24LE(desc, pos)
                if (r > 0) rates.add(r)
                pos += 3
            }
        }
        return rates.distinct()
    }

    private fun readUint24LE(data: ByteArray, idx: Int): Int {
        return (data[idx].toInt() and 0xFF) or
            ((data[idx + 1].toInt() and 0xFF) shl 8) or
            ((data[idx + 2].toInt() and 0xFF) shl 16)
    }

    private fun pickBestSampleRate(rates: List<Int>): Int {
        if (rates.isEmpty()) return 48000
        for (preferred in PREFERRED_RATES) {
            if (preferred in rates) return preferred
        }
        return rates.first()
    }
}
