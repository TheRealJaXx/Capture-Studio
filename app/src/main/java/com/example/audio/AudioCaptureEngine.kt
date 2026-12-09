package com.example.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.net.AudioStreamer
import com.example.net.Protocol
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

data class AudioInputDevice(
    val id: Int,
    val name: String,
    val type: Int,
    val isUsb: Boolean,
    val isUsbHeadset: Boolean = false,
    val isBuiltInMic: Boolean,
    val rawDevice: AudioDeviceInfo? = null,
    val isDirectUsb: Boolean = false,
    val usbDeviceName: String? = null
)

/**
 * Ultra-low-latency audio monitor connecting HDMI USB capture audio and device microphone
 * to local AudioTrack and wireless UDP AudioStreamer.
 * Features:
 * - Dual logical channels: "capture" (USB capture card) and "mic" (device mic)
 * - Separate gain and mute controls per channel
 * - Zero-allocation RMS and peak calculation in dBFS (floor -60 dBFS)
 * - Graceful fallback if secondary mic AudioRecord cannot open
 * - Local monitor toggle (mutes Feed-side speaker without affecting stream or meters)
 * - Low-latency pass-through to AudioStreamer UDP socket
 * - Acoustic anti-feedback / howl-round protection
 */
class AudioCaptureEngine(
    private val context: Context,
    private val onDevicesUpdated: (List<AudioInputDevice>, AudioInputDevice?) -> Unit,
    private val onHowlRoundWarning: () -> Unit,
    private val onFeedbackDetected: () -> Unit,
    private val onError: (String) -> Unit
) {
    companion object {
        private const val TAG = "AudioCaptureEngine"
        private const val SAMPLE_RATE = 48000 // Standard HDMI capture card sample rate
        internal const val DIRECT_USB_DEVICE_ID = -1001
        internal const val FEEDBACK_PEAK_THRESHOLD = 32400
        internal const val FEEDBACK_RMS_THRESHOLD = 18000.0
        internal const val FEEDBACK_CONSECUTIVE_FRAMES = 40 // ~400 ms sustained howling
        internal const val FEEDBACK_WARMUP_FRAMES = 15 // ~150 ms startup grace
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager

    private var audioRecord: AudioRecord? = null
    private var micRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var audioThread: Thread? = null

    private val isRunning = AtomicBoolean(false)

    // Master volume & mute (Feed UI)
    private var isMuted = false
    private var currentVolume = 1.0f // 0.0 to 1.0

    // Dual channel controls
    @Volatile
    private var captureGain = 1.0f
    @Volatile
    private var captureMuted = false

    @Volatile
    private var micGain = 1.0f
    @Volatile
    private var micMuted = false

    @Volatile
    private var micAvailable = true

    @Volatile
    private var localMonitorEnabled = true
    @Volatile
    private var autoDisabledMonitorForBuiltInMic = false

    // External listener for 20 Hz meters and UDP audio streamer tap
    var onMetersCalculated: ((mic: Protocol.SourceMeter, capture: Protocol.SourceMeter) -> Unit)? = null
    var audioStreamer: AudioStreamer? = null
    var onProcessedPcmChunk: ((ShortArray, Int, Long) -> Unit)? = null

    // Human-readable live status for the Feed HUD (device, route, level, mute flags)
    var onStatus: ((String) -> Unit)? = null

    // Generation counter: lets a restart retire any older audio thread that is still winding down
    @Volatile private var generation = 0
    @Volatile private var outputRoutingDirty = false
    @Volatile private var activeUvcDeviceName: String? = null
    @Volatile private var activeCaptureUsbDevice: UsbDevice? = null
    @Volatile private var activeCaptureUsbDisplayName: String? = null
    @Volatile private var forceDirectUsbFallback = false

    private var selectedDevice: AudioInputDevice? = null
    private var availableDevices: List<AudioInputDevice> = emptyList()
    private var userPinnedDeviceId: Int? = null
    private var autoMutedForBuiltInMic = false
    private var userExplicitlyMuted = false

    private val feedbackDetector = AcousticFeedbackDetector(
        peakThreshold = FEEDBACK_PEAK_THRESHOLD,
        rmsThreshold = FEEDBACK_RMS_THRESHOLD,
        requiredConsecutiveFrames = FEEDBACK_CONSECUTIVE_FRAMES,
        warmupFrames = FEEDBACK_WARMUP_FRAMES
    )

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            Log.d(TAG, "Audio devices added: ${addedDevices?.size}")
            val usbOutputs = try {
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
            } catch (_: Throwable) {
                emptyList()
            }
            val hasNewCaptureInput = addedDevices?.any { dev ->
                dev.isSource && classifyRawInput(dev, usbOutputs) == UsbAudioInputKind.CAPTURE_CARD
            } == true
            if (hasNewCaptureInput) {
                // Newly plugged USB capture card should take priority unless user manually picks mic afterward
                userPinnedDeviceId = null
            }
            outputRoutingDirty = true
            refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            Log.d(TAG, "Audio devices removed: ${removedDevices?.size}")
            if (removedDevices != null && userPinnedDeviceId != null &&
                removedDevices.any { it.id == userPinnedDeviceId }
            ) {
                userPinnedDeviceId = null
            }
            outputRoutingDirty = true
            refreshDevices()
        }
    }

    fun setActiveUvcDeviceName(name: String?) {
        val normalized = name?.trim()?.takeIf { it.isNotEmpty() }
        if (activeUvcDeviceName != normalized) {
            activeUvcDeviceName = normalized
            outputRoutingDirty = true
            refreshDevices()
        }
    }

    fun setActiveCaptureUsbDevice(device: UsbDevice?, displayName: String?) {
        val prevId = activeCaptureUsbDevice?.deviceId
        val nextId = device?.deviceId
        val normalizedName = displayName?.trim()?.takeIf { it.isNotEmpty() }
        val changed = prevId != nextId || activeCaptureUsbDisplayName != normalizedName
        activeCaptureUsbDevice = device
        activeCaptureUsbDisplayName = normalizedName
        if (normalizedName != null) {
            activeUvcDeviceName = normalizedName
        } else if (device == null) {
            activeUvcDeviceName = null
            forceDirectUsbFallback = false
        }
        if (changed) {
            outputRoutingDirty = true
            refreshDevices()
        }
    }

    fun start() {
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
        refreshDevices()
        ensureRunning()
    }

    private fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Starts the pipeline if it is not running. Needed because the pipeline is otherwise only
     * (re)started when the selected device CHANGES, so a start attempt made before the
     * microphone permission was granted, or after leaving and re-entering Feed mode, was never retried.
     */
    fun ensureRunning() {
        if (selectedDevice == null || !selectedDevice!!.isUsb) {
            refreshDevices()
        }
        val current = selectedDevice
        if (current == null) {
            onStatus?.invoke("AUDIO: no audio input device found")
            return
        }
        if (!current.isDirectUsb && !hasRecordPermission()) {
            onStatus?.invoke("AUDIO: waiting for microphone permission")
            return
        }
        val t = audioThread
        if (t == null || !t.isAlive) restartAudioPipeline()
    }

    fun stop() {
        try {
            audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Throwable) {
        }
        stopAudioPipeline()
    }

    private fun classifyRawInput(
        dev: AudioDeviceInfo,
        outputs: List<AudioDeviceInfo>
    ): UsbAudioInputKind {
        val prod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dev.productName?.toString()?.trim()
        } else null
        val hasMatchingHeadsetOut = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            outputs.any { out ->
                out.type == AudioDeviceInfo.TYPE_USB_HEADSET && isSameUsbAudioHardware(out, dev)
            }
        return classifyUsbAudioInput(
            deviceType = dev.type,
            productName = prod,
            hasMatchingUsbHeadsetOutput = hasMatchingHeadsetOut,
            activeUvcProductName = activeUvcDeviceName
        )
    }

    private fun buildDirectUsbCaptureDeviceIfAvailable(): AudioInputDevice? {
        if (!UacNativeBridge.isLoaded) return null
        val dev = activeCaptureUsbDevice ?: return null
        val mgr = usbManager ?: return null
        val hasPerm = try {
            mgr.hasPermission(dev)
        } catch (_: Throwable) {
            false
        }
        if (!hasPerm) return null
        if (!UsbUacDescriptorParser.hasAudioStreamingInputInterface(dev)) return null
        val label = activeCaptureUsbDisplayName ?: activeUvcDeviceName ?: "HDMI Audio"
        return AudioInputDevice(
            id = DIRECT_USB_DEVICE_ID,
            name = "USB Capture: $label (Direct USB)",
            type = AudioDeviceInfo.TYPE_USB_DEVICE,
            isUsb = true,
            isUsbHeadset = false,
            isBuiltInMic = false,
            rawDevice = null,
            isDirectUsb = true,
            usbDeviceName = dev.deviceName
        )
    }

    fun refreshDevices() {
        val rawInputs = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val rawOutputs = try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        } catch (_: Throwable) {
            emptyList()
        }
        val androidDevices = rawInputs.map { dev ->
            val usbKind = classifyRawInput(dev, rawOutputs)
            val isUsbCapture = usbKind == UsbAudioInputKind.CAPTURE_CARD
            val isUsbHeadset = usbKind == UsbAudioInputKind.HEADSET_MIC
            val isBuiltIn = dev.type == AudioDeviceInfo.TYPE_BUILTIN_MIC

            val prod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dev.productName?.toString()?.trim()
            } else null

            val name = when {
                isUsbCapture -> {
                    if (!prod.isNullOrEmpty()) "USB Capture: $prod" else "USB Capture Audio"
                }
                isUsbHeadset -> {
                    if (!prod.isNullOrEmpty()) "USB Headset: $prod" else "USB Headset Mic"
                }
                isBuiltIn -> "Phone Microphone (Built-in)"
                dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headset Microphone"
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Audio"
                else -> prod ?: "Audio Input (${dev.id})"
            }

            AudioInputDevice(
                id = dev.id,
                name = name,
                type = dev.type,
                isUsb = isUsbCapture,
                isUsbHeadset = isUsbHeadset,
                isBuiltInMic = isBuiltIn,
                rawDevice = dev,
                isDirectUsb = false
            )
        }

        val directUsbDevice = buildDirectUsbCaptureDeviceIfAvailable()
        val devices = mergeAudioInputDevices(
            androidDevices = androidDevices,
            directUsbDevice = directUsbDevice,
            forceDirectUsb = forceDirectUsbFallback
        )

        availableDevices = devices

        val newSelection = selectPreferredAudioDevice(
            devices = devices,
            currentDeviceId = selectedDevice?.id,
            userPinnedDeviceId = userPinnedDeviceId
        )

        val selectionChanged = selectedDevice?.id != newSelection?.id
        selectedDevice = newSelection

        if (selectionChanged && newSelection != null) {
            selectDevice(newSelection, isAutoSwitch = true)
        } else {
            onDevicesUpdated(availableDevices, selectedDevice)
        }
    }

    private fun isLikelyCaptureCardOutput(out: AudioDeviceInfo, captureInput: AudioInputDevice): Boolean {
        if (isSameUsbAudioHardware(out, captureInput.rawDevice)) return true
        val prod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) out.productName?.toString() else null
        return isCaptureCardProductName(prod, activeUvcDeviceName)
    }

    private fun hasExternalAudioOutputConnected(): Boolean {
        return try {
            val captureInputs = availableDevices.filter { it.isUsb }
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { out ->
                isHeadphoneOrExternalOutputType(out.type) &&
                    captureInputs.none { cap -> isLikelyCaptureCardOutput(out, cap) }
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun selectDevice(device: AudioInputDevice, isAutoSwitch: Boolean = false) {
        if (!isAutoSwitch) {
            userPinnedDeviceId = device.id
        }
        selectedDevice = device

        if (device.isBuiltInMic) {
            // Howl-round protection: built-in mic near loudspeaker can create acoustic feedback.
            // Keep local speaker monitor off when no headphones/external output are connected,
            // so unmuting the mic for streaming won't cause an immediate speaker loop.
            if (!hasExternalAudioOutputConnected() && localMonitorEnabled) {
                localMonitorEnabled = false
                autoDisabledMonitorForBuiltInMic = true
            }
            autoMutedForBuiltInMic = true
            isMuted = true
            onHowlRoundWarning()
        } else if (device.isUsb || device.isUsbHeadset) {
            if (autoDisabledMonitorForBuiltInMic) {
                // Restore monitor when switching to digital USB HDMI capture or USB headset
                localMonitorEnabled = true
                autoDisabledMonitorForBuiltInMic = false
            }
            if (autoMutedForBuiltInMic && !userExplicitlyMuted) {
                // Clear automatic built-in-mic mute when returning to USB device
                isMuted = false
                autoMutedForBuiltInMic = false
            }
            feedbackDetector.reset()
        }

        onDevicesUpdated(availableDevices, selectedDevice)
        restartAudioPipeline()
    }

    // Master controls
    fun setMute(muted: Boolean) {
        userExplicitlyMuted = muted
        autoMutedForBuiltInMic = false
        isMuted = muted
    }

    fun isMuted(): Boolean = isMuted

    fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
    }

    fun getVolume(): Float = currentVolume

    // Dual channel gain & mute controls
    fun setCaptureGain(gain: Float) {
        captureGain = gain.coerceIn(0f, 1f)
    }

    fun getCaptureGain(): Float = captureGain

    fun setCaptureMuted(muted: Boolean) {
        captureMuted = muted
    }

    fun isCaptureMuted(): Boolean = captureMuted

    fun setMicGain(gain: Float) {
        micGain = gain.coerceIn(0f, 1f)
    }

    fun getMicGain(): Float = micGain

    fun setMicMuted(muted: Boolean) {
        micMuted = muted
    }

    fun isMicMuted(): Boolean = micMuted

    fun isMicAvailable(): Boolean = micAvailable

    fun setLocalMonitorEnabled(enabled: Boolean) {
        localMonitorEnabled = enabled
        autoDisabledMonitorForBuiltInMic = false
        feedbackDetector.reset()
        Log.i(TAG, "Local monitor enabled set to: $enabled")
    }

    fun isLocalMonitorEnabled(): Boolean = localMonitorEnabled

    @Synchronized
    private fun restartAudioPipeline() {
        stopAudioPipeline()

        val dev = selectedDevice ?: return
        if (!dev.isDirectUsb && !hasRecordPermission()) {
            onStatus?.invoke("AUDIO: waiting for microphone permission")
            return
        }
        isRunning.set(true)
        val gen = ++generation

        audioThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            runAudioLoop(dev, gen)
        }, "AudioMonitorThread").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    private fun alive(gen: Int) = isRunning.get() && gen == generation

    private fun routeName(info: AudioDeviceInfo?): String = when (info?.type) {
        null -> "unknown"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "built-in mic"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "headphones"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
        else -> "type ${info.type}"
    }

    private data class CaptureConfig(
        val source: Int,
        val channelIn: Int,
        val sampleRate: Int
    )

    private fun buildCaptureConfigs(inputDev: AudioInputDevice): List<CaptureConfig> {
        val reportedRates = try {
            inputDev.rawDevice?.sampleRates?.filter { it > 0 }?.distinct() ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        val preferredRateOrder = listOf(48000, 44100, 96000, 32000, 16000)
        val candidateRates = if (reportedRates.isNotEmpty()) {
            val ordered = preferredRateOrder.filter { it in reportedRates } +
                reportedRates.filter { it !in preferredRateOrder }
            ordered.ifEmpty { listOf(SAMPLE_RATE, 44100) }
        } else {
            listOf(SAMPLE_RATE, 44100)
        }

        val reportedChannels = try {
            inputDev.rawDevice?.channelCounts?.toList() ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        val candidateChannels = when {
            reportedChannels.isNotEmpty() && !reportedChannels.contains(2) && reportedChannels.contains(1) ->
                listOf(AudioFormat.CHANNEL_IN_MONO)
            reportedChannels.isNotEmpty() && !reportedChannels.contains(1) && reportedChannels.contains(2) ->
                listOf(AudioFormat.CHANNEL_IN_STEREO)
            else -> listOf(AudioFormat.CHANNEL_IN_STEREO, AudioFormat.CHANNEL_IN_MONO)
        }

        val candidateSources = listOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.CAMCORDER,
            MediaRecorder.AudioSource.DEFAULT
        )

        val list = mutableListOf<CaptureConfig>()
        // Try primary rate across all sources/channels before stepping to secondary sample rates
        for (rate in candidateRates) {
            for (source in candidateSources) {
                for (ch in candidateChannels) {
                    list.add(CaptureConfig(source = source, channelIn = ch, sampleRate = rate))
                }
            }
        }
        return list
    }

    private fun resolvePreferredMonitorOutput(inputDev: AudioInputDevice): AudioDeviceInfo? {
        if (!inputDev.isUsb && !inputDev.isUsbHeadset) return null
        val outputs = try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (_: Throwable) {
            return null
        }

        // If user is explicitly using a USB headset as input, prefer its own USB headset output first
        if (inputDev.isUsbHeadset) {
            val matchingHeadsetOut = outputs.firstOrNull {
                isUsbOutputType(it.type) && isSameUsbAudioHardware(it, inputDev.rawDevice)
            }
            if (matchingHeadsetOut != null) {
                return matchingHeadsetOut
            }
        }

        // 1. Real USB headsets (not the capture card's dummy endpoint), wired headphones, or Bluetooth
        val preferredUsbHeadset = outputs.firstOrNull { out ->
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                out.type == AudioDeviceInfo.TYPE_USB_HEADSET &&
                !(inputDev.isUsb && isLikelyCaptureCardOutput(out, inputDev))
        }
        if (preferredUsbHeadset != null) {
            return preferredUsbHeadset
        }

        val headphonesOrBt = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                ))
        }
        if (headphonesOrBt != null) {
            return headphonesOrBt
        }

        // 2. Avoid Android routing playback back into the USB capture dongle's dummy/monitor output
        val usbOutputs = outputs.filter { isUsbOutputType(it.type) }
        if (usbOutputs.isEmpty()) return null

        val otherUsbAudioOut = usbOutputs.firstOrNull { out ->
            !isLikelyCaptureCardOutput(out, inputDev)
        }
        if (otherUsbAudioOut != null) {
            return otherUsbAudioOut
        }

        val hasCaptureDummyOut = usbOutputs.any { out ->
            isLikelyCaptureCardOutput(out, inputDev) || out.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        return if (hasCaptureDummyOut) {
            outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        } else {
            null
        }
    }

    private fun createMonitorAudioTrack(
        sampleRate: Int,
        trackBufferSize: Int,
        inputDev: AudioInputDevice
    ): AudioTrack? {
        return try {
            val attr = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_UNKNOWN)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build()
            val trackBuilder = AudioTrack.Builder()
                .setAudioAttributes(attr)
                .setAudioFormat(format)
                .setBufferSizeInBytes(trackBufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                trackBuilder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            val track = trackBuilder.build()
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return null
            }
            track.setVolume(1.0f)
            val preferredOut = resolvePreferredMonitorOutput(inputDev)
            if (preferredOut != null) {
                val ok = track.setPreferredDevice(preferredOut)
                Log.i(TAG, "AudioTrack.setPreferredDevice(${routeName(preferredOut)}) -> $ok")
            }
            track
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to create AudioTrack (${sampleRate}Hz): ${e.message}")
            null
        }
    }

    /**
     * Tries several capture configurations for the selected device until one actually delivers data,
     * and falls back to Direct USB UAC isochronous capture when Android HAL evicts or misroutes
     * the USB capture card while a USB headset is connected.
     */
    private fun runAudioLoop(inputDev: AudioInputDevice, gen: Int) {
        if (inputDev.isDirectUsb) {
            val ok = runDirectUsbAudioLoop(inputDev, gen)
            if (!ok && alive(gen)) {
                val msg = "Audio: Direct USB capture failed for ${inputDev.name}"
                onStatus?.invoke("AUDIO FAILED: ${inputDev.name}")
                onError(msg)
            }
            return
        }

        val hasDirectFallback = buildDirectUsbCaptureDeviceIfAvailable() != null
        val configs = buildCaptureConfigs(inputDev)
        for ((index, cfg) in configs.withIndex()) {
            if (!alive(gen)) return
            val allowRouteMismatchFallback =
                (index < configs.size - 1) || (inputDev.isUsb && hasDirectFallback)
            val finishedNormally = runWithConfig(
                inputDev = inputDev,
                gen = gen,
                source = cfg.source,
                channelIn = cfg.channelIn,
                sampleRate = cfg.sampleRate,
                attempt = index + 1,
                totalAttempts = configs.size,
                enforceUsbRoute = allowRouteMismatchFallback
            )
            if (finishedNormally) return
        }

        if (alive(gen) && inputDev.isUsb) {
            val directDev = buildDirectUsbCaptureDeviceIfAvailable()
            if (directDev != null) {
                Log.w(TAG, "AudioRecord failed or misrouted for ${inputDev.name}; switching to Direct USB UAC capture")
                forceDirectUsbFallback = true
                if (runDirectUsbAudioLoop(directDev, gen)) {
                    return
                }
            }
        }

        if (alive(gen)) {
            val msg = "Audio: no working input mode for ${inputDev.name}"
            onStatus?.invoke("AUDIO FAILED: ${inputDev.name} (tried ${configs.size} modes)")
            onError(msg)
        }
    }

    private fun runDirectUsbAudioLoop(inputDev: AudioInputDevice, gen: Int): Boolean {
        if (!UacNativeBridge.isLoaded) return false
        val usbDev = activeCaptureUsbDevice ?: return false
        val mgr = usbManager ?: return false

        val connection = try {
            mgr.openDevice(usbDev)
        } catch (t: Throwable) {
            Log.e(TAG, "Direct USB openDevice failed: ${t.message}")
            null
        } ?: return false

        var handle = 0L
        var track: AudioTrack? = null
        try {
            val config = UsbUacDescriptorParser.parseBestConfig(connection.rawDescriptors)
                ?: UsbUacDescriptorParser.fallbackFromUsbDevice(usbDev)
            if (config == null) {
                Log.e(TAG, "No 16-bit PCM UAC audio streaming endpoint found on ${usbDev.deviceName}")
                return false
            }

            handle = UacNativeBridge.nativeOpenStream(
                fd = connection.fileDescriptor,
                interfaceNum = config.interfaceNum,
                altSetting = config.altSetting,
                endpointAddr = config.endpointAddress,
                maxPacketSize = config.maxPacketSize
            )
            if (handle == 0L) {
                Log.e(TAG, "nativeOpenStream failed for if=${config.interfaceNum} alt=${config.altSetting}")
                return false
            }

            UsbUacDescriptorParser.trySetSampleRate(connection, config)

            val sampleRate = config.sampleRate
            val inputMono = config.channels == 1
            val stereoBlockFrames = (sampleRate / 100).coerceAtLeast(160) // 10 ms
            val frameShorts = stereoBlockFrames * 2
            val neededInputBytes = stereoBlockFrames * config.channels * 2

            val minTrackBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minTrackBuf <= 0) {
                Log.e(TAG, "Invalid AudioTrack minBufferSize for Direct USB (${sampleRate}Hz)")
                return false
            }
            val trackBufferSize = (minTrackBuf * 2).coerceAtLeast(frameShorts * 8)

            track = createMonitorAudioTrack(sampleRate, trackBufferSize, inputDev)
            audioRecord = null
            micRecord = null
            audioTrack = track
            micAvailable = false
            outputRoutingDirty = false

            try {
                track?.play()
            } catch (t: Throwable) {
                Log.w(TAG, "Monitor AudioTrack.play failed on Direct USB: ${t.message}")
                track?.release()
                track = null
                audioTrack = null
            }

            val modeLabel = "${sampleRate}Hz ${if (inputMono) "mono" else "stereo"} Direct USB"
            Log.i(TAG, "Direct USB UAC capture running: ${inputDev.name}, $modeLabel, if=${config.interfaceNum} alt=${config.altSetting} ep=0x${config.endpointAddress.toString(16)}")

            val readChunk = ByteArray(neededInputBytes)
            val byteAccum = ByteArray(neededInputBytes * 2)
            var accumLen = 0

            val pcmBuffer = ShortArray(frameShorts)
            val playbackBuffer = ShortArray(frameShorts)
            val streamResampleBuffer = if (sampleRate != SAMPLE_RATE) ShortArray(960) else null

            var meterBlockCount = 0
            var statusBlockCount = 0
            var silentBlocks = 0

            while (alive(gen)) {
                if (outputRoutingDirty) {
                    outputRoutingDirty = false
                    val preferredOut = resolvePreferredMonitorOutput(inputDev)
                    try {
                        track?.setPreferredDevice(preferredOut)
                    } catch (_: Throwable) {
                    }
                }

                val bytesToRead = (neededInputBytes - accumLen).coerceIn(1, readChunk.size)
                val n = UacNativeBridge.nativeReadPcm(handle, readChunk, bytesToRead)
                if (n < 0) {
                    Log.w(TAG, "nativeReadPcm ended with status $n")
                    break
                }
                if (n == 0) {
                    continue
                }
                System.arraycopy(readChunk, 0, byteAccum, accumLen, n)
                accumLen += n
                if (accumLen < neededInputBytes) {
                    continue
                }

                // Decode 16-bit LE PCM frames from byteAccum into stereo pcmBuffer
                if (inputMono) {
                    for (i in 0 until stereoBlockFrames) {
                        val b0 = byteAccum[2 * i].toInt() and 0xFF
                        val b1 = byteAccum[2 * i + 1].toInt()
                        val s = ((b1 shl 8) or b0).toShort()
                        pcmBuffer[2 * i] = s
                        pcmBuffer[2 * i + 1] = s
                    }
                } else {
                    for (i in 0 until frameShorts) {
                        val b0 = byteAccum[2 * i].toInt() and 0xFF
                        val b1 = byteAccum[2 * i + 1].toInt()
                        pcmBuffer[i] = ((b1 shl 8) or b0).toShort()
                    }
                }

                val remaining = accumLen - neededInputBytes
                if (remaining > 0) {
                    System.arraycopy(byteAccum, neededInputBytes, byteAccum, 0, remaining)
                }
                accumLen = remaining

                val now = System.currentTimeMillis()
                var capPeakShort = 0
                var capSumSquares = 0.0
                for (i in 0 until frameShorts) {
                    val sample = pcmBuffer[i].toInt()
                    val absS = abs(sample)
                    if (absS > capPeakShort) capPeakShort = absS
                    capSumSquares += sample.toDouble() * sample.toDouble()
                }
                if (capPeakShort == 0) silentBlocks++ else silentBlocks = 0

                val capPeakDb = if (capPeakShort > 0) {
                    (20.0 * log10(capPeakShort / 32768.0)).toFloat().coerceIn(-60f, 0f)
                } else -60f
                val capRms = sqrt(capSumSquares / frameShorts)
                val capRmsDb = if (capRms > 0) {
                    (20.0 * log10(capRms / 32768.0)).toFloat().coerceIn(-60f, 0f)
                } else -60f

                meterBlockCount++
                if (meterBlockCount >= 5) {
                    meterBlockCount = 0
                    onMetersCalculated?.invoke(
                        Protocol.SourceMeter(-60f, -60f),
                        Protocol.SourceMeter(capRmsDb, capPeakDb)
                    )
                }

                statusBlockCount++
                if (statusBlockCount >= 50) {
                    statusBlockCount = 0
                    val flags = StringBuilder()
                    if (silentBlocks >= 300) flags.append(" | NO SIGNAL (digital silence)")
                    if (isMuted) flags.append(" | MUTED(master)")
                    if (captureMuted) flags.append(" | MUTED(capture)")
                    if (!localMonitorEnabled) flags.append(" | local monitor off")
                    val outRoute = try { track?.routedDevice } catch (_: Throwable) { null }
                    onStatus?.invoke(
                        "AUDIO ${inputDev.name} | $modeLabel | in:DirectUSB out:${routeName(outRoute)} | " +
                            String.format("%.0f dB", capPeakDb) + flags
                    )
                }

                val effectiveCaptureGain = if (isMuted || captureMuted) 0f else (captureGain * currentVolume)
                for (i in 0 until frameShorts) {
                    if (effectiveCaptureGain <= 0.001f) {
                        pcmBuffer[i] = 0
                    } else if (effectiveCaptureGain < 0.99f || effectiveCaptureGain > 1.01f) {
                        pcmBuffer[i] = (pcmBuffer[i] * effectiveCaptureGain).toInt().coerceIn(-32768, 32767).toShort()
                    }
                }

                if (streamResampleBuffer == null && frameShorts == 960) {
                    audioStreamer?.sendPcmChunk(pcmBuffer, frameShorts, now)
                    onProcessedPcmChunk?.invoke(pcmBuffer, frameShorts, now)
                } else if (streamResampleBuffer != null && frameShorts >= 4) {
                    resampleStereo16(pcmBuffer, frameShorts, streamResampleBuffer, 960)
                    audioStreamer?.sendPcmChunk(streamResampleBuffer, 960, now)
                    onProcessedPcmChunk?.invoke(streamResampleBuffer, 960, now)
                } else {
                    onProcessedPcmChunk?.invoke(pcmBuffer, frameShorts, now)
                }

                val currentTrack = track
                if (currentTrack != null && localMonitorEnabled && !isMuted && !captureMuted && currentVolume > 0.001f) {
                    System.arraycopy(pcmBuffer, 0, playbackBuffer, 0, frameShorts)
                    val written = currentTrack.write(playbackBuffer, 0, frameShorts, AudioTrack.WRITE_NON_BLOCKING)
                    if (written < 0) {
                        Log.w(TAG, "Direct USB AudioTrack.write failed ($written), recreating monitor track")
                        try {
                            currentTrack.stop()
                            currentTrack.release()
                        } catch (_: Throwable) {
                        }
                        val replacement = createMonitorAudioTrack(sampleRate, trackBufferSize, inputDev)
                        if (replacement != null) {
                            try {
                                replacement.play()
                                track = replacement
                                audioTrack = replacement
                            } catch (_: Throwable) {
                                replacement.release()
                                track = null
                                audioTrack = null
                            }
                        } else {
                            track = null
                            audioTrack = null
                        }
                    }
                }
            }
            return true
        } catch (t: Throwable) {
            Log.e(TAG, "Direct USB audio loop exception: ${t.message}")
            return false
        } finally {
            if (handle != 0L) {
                try {
                    UacNativeBridge.nativeCloseStream(handle)
                } catch (_: Throwable) {
                }
            }
            try {
                connection.close()
            } catch (_: Throwable) {
            }
            try {
                track?.stop()
                track?.release()
            } catch (_: Throwable) {
            }
            audioTrack = null
        }
    }

    /**
     * @return true if the loop ended because it was stopped, false if this configuration failed.
     */
    @SuppressLint("MissingPermission")
    private fun runWithConfig(
        inputDev: AudioInputDevice,
        gen: Int,
        source: Int,
        channelIn: Int,
        sampleRate: Int,
        attempt: Int,
        totalAttempts: Int,
        enforceUsbRoute: Boolean
    ): Boolean {
        val inputMono = channelIn == AudioFormat.CHANNEL_IN_MONO
        val channelOut = AudioFormat.CHANNEL_OUT_STEREO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val modeLabel = "${sampleRate}Hz ${if (inputMono) "mono" else "stereo"}"

        val minRecBuf = AudioRecord.getMinBufferSize(sampleRate, channelIn, encoding)
        val minTrackBuf = AudioTrack.getMinBufferSize(sampleRate, channelOut, encoding)
        if (minRecBuf <= 0 || minTrackBuf <= 0) {
            Log.e(TAG, "Invalid buffer sizes for audio: rec=$minRecBuf, track=$minTrackBuf ($modeLabel)")
            return false
        }
        val stereoBlockFrames = (sampleRate / 100).coerceAtLeast(160) // 10 ms
        val frameShorts = stereoBlockFrames * 2
        val recBufferSize = (minRecBuf * 2).coerceAtLeast(frameShorts * 4)
        val trackBufferSize = (minTrackBuf * 2).coerceAtLeast(frameShorts * 8)

        // 1. Primary capture AudioRecord, routed to the selected device
        val record: AudioRecord = try {
            val rec = AudioRecord.Builder()
                .setAudioSource(source)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(encoding)
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelIn)
                        .build()
                )
                .setBufferSizeInBytes(recBufferSize)
                .build()
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                Log.w(TAG, "AudioRecord not initialised ($modeLabel, source $source)")
                return false
            }
            val prefOk = rec.setPreferredDevice(inputDev.rawDevice)
            Log.i(TAG, "setPreferredDevice(${inputDev.name}) -> $prefOk ($modeLabel, source $source)")
            rec
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to create primary AudioRecord ($modeLabel): ${e.message}")
            return false
        }

        // 2. Secondary mic AudioRecord disabled (VOICE_COMMUNICATION put the audio HAL in call mode)
        val secondaryMicRecord: AudioRecord? = null
        micAvailable = !inputDev.isUsb

        // 3. AudioTrack for local monitoring on the Feed
        var track: AudioTrack = createMonitorAudioTrack(sampleRate, trackBufferSize, inputDev) ?: run {
            record.release()
            onError("Audio monitor init failed ($modeLabel)")
            return false
        }

        audioRecord = record
        micRecord = secondaryMicRecord
        audioTrack = track
        outputRoutingDirty = false

        try {
            record.startRecording()
            track.play()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to start AudioRecord or AudioTrack ($modeLabel): ${e.message}")
            record.release()
            track.release()
            return false
        }

        val initialRoute = try { record.routedDevice } catch (_: Throwable) { null }
        Log.i(TAG, "Audio running: ${inputDev.name}, $modeLabel, source=$source, routed to ${routeName(initialRoute)} (attempt $attempt/$totalAttempts)")

        val pcmBuffer = ShortArray(frameShorts)
        val monoBuffer = ShortArray(stereoBlockFrames)
        val playbackBuffer = ShortArray(frameShorts)
        val streamResampleBuffer = if (sampleRate != SAMPLE_RATE) ShortArray(960) else null

        var meterBlockCount = 0
        var lastMicPeakDb = -60f
        var lastMicRmsDb = -60f
        var statusBlockCount = 0
        var errorStreak = 0
        var silentBlocks = 0
        var routeCheckCount = 0
        var failed = false

        while (alive(gen)) {
            if (outputRoutingDirty) {
                outputRoutingDirty = false
                val preferredOut = resolvePreferredMonitorOutput(inputDev)
                try {
                    track.setPreferredDevice(preferredOut)
                } catch (_: Throwable) {
                }
            }

            // Blocking read of one 10 ms block
            val shortsRead: Int
            if (inputMono) {
                val n = record.read(monoBuffer, 0, monoBuffer.size, AudioRecord.READ_BLOCKING)
                if (n > 0) {
                    for (i in 0 until n) {
                        pcmBuffer[2 * i] = monoBuffer[i]
                        pcmBuffer[2 * i + 1] = monoBuffer[i]
                    }
                }
                shortsRead = if (n > 0) n * 2 else n
            } else {
                shortsRead = record.read(pcmBuffer, 0, pcmBuffer.size, AudioRecord.READ_BLOCKING)
            }

            if (shortsRead <= 0) {
                errorStreak++
                if (errorStreak == 1) Log.w(TAG, "AudioRecord.read returned $shortsRead ($modeLabel)")
                if (errorStreak >= 50) {
                    Log.e(TAG, "AudioRecord keeps failing (last code $shortsRead), giving up on this mode")
                    failed = true
                    break
                }
                try { Thread.sleep(5) } catch (_: InterruptedException) { }
                continue
            }
            errorStreak = 0

            // After first few buffers, confirm Android didn't silently ignore setPreferredDevice on USB
            if (enforceUsbRoute && (inputDev.isUsb || inputDev.isUsbHeadset) && routeCheckCount < 5) {
                routeCheckCount++
                val actualRoute = try { record.routedDevice } catch (_: Throwable) { null }
                val misrouted = if (actualRoute == null) {
                    false
                } else if (inputDev.isUsb) {
                    // A USB capture card must never silently accept routing to a USB headset mic or built-in mic
                    actualRoute.id != inputDev.id && !isSameUsbAudioHardware(actualRoute, inputDev.rawDevice)
                } else {
                    actualRoute.id != inputDev.id && !isUsbInputType(actualRoute.type)
                }
                if (misrouted) {
                    Log.w(TAG, "AudioRecord routed to ${routeName(actualRoute)} instead of ${inputDev.name} ($modeLabel, source=$source); trying fallback mode")
                    failed = true
                    break
                }
            }

            val now = System.currentTimeMillis()

            // Capture peak & RMS (pre-gain) for the meters
            var capPeakShort = 0
            var capSumSquares = 0.0
            for (i in 0 until shortsRead) {
                val sample = pcmBuffer[i].toInt()
                val absS = abs(sample)
                if (absS > capPeakShort) capPeakShort = absS
                capSumSquares += sample.toDouble() * sample.toDouble()
            }
            if (capPeakShort == 0) silentBlocks++ else silentBlocks = 0

            val capPeakDb = if (capPeakShort > 0) {
                (20.0 * log10(capPeakShort / 32768.0)).toFloat().coerceIn(-60f, 0f)
            } else -60f
            val capRms = sqrt(capSumSquares / shortsRead)
            val capRmsDb = if (capRms > 0) {
                (20.0 * log10(capRms / 32768.0)).toFloat().coerceIn(-60f, 0f)
            } else -60f

            // Anti-feedback guard: only runs when speaker monitoring is genuinely active on a non-USB mic
            // and the output is NOT routed to headphones/external audio.
            val effectiveOutGain = captureGain * currentVolume
            val routedOut = try {
                track.routedDevice
            } catch (_: Throwable) {
                null
            }
            val externalOutput = isHeadphoneOrExternalOutputType(routedOut?.type) &&
                !(routedOut != null && inputDev.isUsb && isSameUsbAudioHardware(routedOut, inputDev.rawDevice))
            if (feedbackDetector.processBlock(
                    isUsbInput = inputDev.isUsb || inputDev.isUsbHeadset,
                    localMonitorActive = localMonitorEnabled,
                    isMuted = isMuted || captureMuted,
                    effectiveGain = effectiveOutGain,
                    isExternalOutput = externalOutput,
                    peakAbs = capPeakShort,
                    rms = capRms
                )
            ) {
                Log.w(TAG, "Acoustic feedback howl-round detected! Auto-muting speaker monitor and audio.")
                isMuted = true
                localMonitorEnabled = false
                autoDisabledMonitorForBuiltInMic = false
                onFeedbackDetected()
            }

            var micPeakDb = lastMicPeakDb
            var micRmsDb = lastMicRmsDb
            if (!inputDev.isUsb) {
                micPeakDb = capPeakDb
                micRmsDb = capRmsDb
            }

            lastMicPeakDb = micPeakDb
            lastMicRmsDb = micRmsDb

            // Meters at ~20 Hz
            meterBlockCount++
            if (meterBlockCount >= 5) {
                meterBlockCount = 0
                onMetersCalculated?.invoke(
                    Protocol.SourceMeter(micRmsDb, micPeakDb),
                    Protocol.SourceMeter(capRmsDb, capPeakDb)
                )
            }

            // HUD status ~2 Hz
            statusBlockCount++
            if (statusBlockCount >= 50) {
                statusBlockCount = 0
                val flags = StringBuilder()
                if (silentBlocks >= 300) flags.append(" | NO SIGNAL (digital silence)")
                if (isMuted) flags.append(" | MUTED(master)")
                if (captureMuted) flags.append(" | MUTED(capture)")
                if (!localMonitorEnabled) flags.append(" | local monitor off")
                val inRoute = try { record.routedDevice } catch (_: Throwable) { null }
                val outRoute = try { track.routedDevice } catch (_: Throwable) { null }
                onStatus?.invoke(
                    "AUDIO ${inputDev.name} | $modeLabel | in:${routeName(inRoute)} out:${routeName(outRoute)} | " +
                        String.format("%.0f dB", capPeakDb) + flags
                )
            }

            // Capture gain & mute for stream and local playback
            val effectiveCaptureGain = if (isMuted || captureMuted) 0f else (captureGain * currentVolume)
            for (i in 0 until shortsRead) {
                if (effectiveCaptureGain <= 0.001f) {
                    pcmBuffer[i] = 0
                } else if (effectiveCaptureGain < 0.99f || effectiveCaptureGain > 1.01f) {
                    pcmBuffer[i] = (pcmBuffer[i] * effectiveCaptureGain).toInt().coerceIn(-32768, 32767).toShort()
                }
            }

            // UDP stream to the Remote + Recording/RTMP AAC tap (48kHz stereo 960 shorts)
            if (streamResampleBuffer == null && shortsRead == 960) {
                audioStreamer?.sendPcmChunk(pcmBuffer, shortsRead, now)
                onProcessedPcmChunk?.invoke(pcmBuffer, shortsRead, now)
            } else if (streamResampleBuffer != null && shortsRead >= 4) {
                resampleStereo16(pcmBuffer, shortsRead, streamResampleBuffer, 960)
                audioStreamer?.sendPcmChunk(streamResampleBuffer, 960, now)
                onProcessedPcmChunk?.invoke(streamResampleBuffer, 960, now)
            } else if (shortsRead > 0) {
                onProcessedPcmChunk?.invoke(pcmBuffer, shortsRead, now)
            }

            // Local monitor on the Feed. Non-blocking, and skipped entirely when off, so the tablet's
            // own audio clock never paces (and so never disturbs) the stream sent to the Remote.
            if (localMonitorEnabled && !isMuted && !captureMuted && currentVolume > 0.001f) {
                System.arraycopy(pcmBuffer, 0, playbackBuffer, 0, shortsRead)
                val written = track.write(playbackBuffer, 0, shortsRead, AudioTrack.WRITE_NON_BLOCKING)
                if (written < 0) {
                    Log.w(TAG, "AudioTrack.write failed ($written), recreating monitor track")
                    try {
                        track.stop()
                        track.release()
                    } catch (_: Throwable) {
                    }
                    val replacement = createMonitorAudioTrack(sampleRate, trackBufferSize, inputDev)
                    if (replacement != null) {
                        try {
                            replacement.play()
                            track = replacement
                            audioTrack = replacement
                        } catch (e: Throwable) {
                            Log.w(TAG, "Replacement AudioTrack.play failed: ${e.message}")
                            replacement.release()
                        }
                    }
                }
            }
        }

        try {
            record.stop()
            record.release()
            track.stop()
            track.release()
        } catch (e: Throwable) {
            Log.w(TAG, "Error cleaning up audio: ${e.message}")
        }

        return !failed
    }

    private fun stopAudioPipeline() {
        isRunning.set(false)
        generation++
        try {
            audioThread?.join(300)
        } catch (_: InterruptedException) {
        }
        audioThread = null
    }

    fun release() {
        stop()
    }
}

internal enum class UsbAudioInputKind {
    CAPTURE_CARD,
    HEADSET_MIC,
    NON_USB
}

private val CAPTURE_PRODUCT_HINTS = listOf(
    "capture", "hdmi", "uvc", "ms2109", "ms2130", "macrosilicon",
    "cam link", "camlink", "elgato", "avermedia", "ezcap", "mirabox",
    "hagibis", "live gamer", "usb video", "usb3 capture"
)

private val HEADSET_PRODUCT_HINTS = listOf(
    "headset", "headphone", "earphone", "earbud", "mic", "microphone",
    "dac", "yeti", "hyperx", "steelseries", "razer", "corsair",
    "jabra", "plantronics", "sennheiser", "bose", "jbl", "airpods",
    "type-c audio", "usb-c audio"
)

internal fun isCaptureCardProductName(productName: String?, activeUvcProductName: String?): Boolean {
    val prod = productName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
    val uvc = activeUvcProductName?.trim()?.lowercase()?.takeIf { it.length >= 3 }
    if (uvc != null && (prod == uvc || prod.contains(uvc) || uvc.contains(prod))) {
        return true
    }
    return CAPTURE_PRODUCT_HINTS.any { prod.contains(it) }
}

internal fun classifyUsbAudioInput(
    deviceType: Int,
    productName: String?,
    hasMatchingUsbHeadsetOutput: Boolean,
    activeUvcProductName: String?
): UsbAudioInputKind {
    if (!isUsbInputType(deviceType)) return UsbAudioInputKind.NON_USB

    val prod = productName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    if (isCaptureCardProductName(prod, activeUvcProductName)) {
        return UsbAudioInputKind.CAPTURE_CARD
    }

    if (prod != null && HEADSET_PRODUCT_HINTS.any { prod.contains(it) }) {
        return UsbAudioInputKind.HEADSET_MIC
    }

    val isUsbHeadsetType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        deviceType == AudioDeviceInfo.TYPE_USB_HEADSET
    if (isUsbHeadsetType || hasMatchingUsbHeadsetOutput) {
        return UsbAudioInputKind.HEADSET_MIC
    }

    return UsbAudioInputKind.CAPTURE_CARD
}

internal fun selectPreferredAudioDevice(
    devices: List<AudioInputDevice>,
    currentDeviceId: Int?,
    userPinnedDeviceId: Int?
): AudioInputDevice? {
    if (devices.isEmpty()) return null
    if (userPinnedDeviceId != null) {
        devices.firstOrNull { it.id == userPinnedDeviceId }?.let { return it }
    }
    // Strict priority: USB Capture Card > USB Headset Mic > current > built-in mic
    devices.firstOrNull { it.isUsb }?.let { return it }
    devices.firstOrNull { it.isUsbHeadset }?.let { return it }
    if (currentDeviceId != null) {
        devices.firstOrNull { it.id == currentDeviceId }?.let { return it }
    }
    return devices.firstOrNull { it.isBuiltInMic } ?: devices.firstOrNull()
}

internal fun isUsbInputType(deviceType: Int): Boolean {
    return deviceType == AudioDeviceInfo.TYPE_USB_DEVICE ||
        deviceType == AudioDeviceInfo.TYPE_USB_ACCESSORY ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && deviceType == AudioDeviceInfo.TYPE_USB_HEADSET)
}

internal fun isUsbOutputType(deviceType: Int): Boolean {
    return deviceType == AudioDeviceInfo.TYPE_USB_DEVICE ||
        deviceType == AudioDeviceInfo.TYPE_USB_ACCESSORY ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && deviceType == AudioDeviceInfo.TYPE_USB_HEADSET)
}

internal fun mergeAudioInputDevices(
    androidDevices: List<AudioInputDevice>,
    directUsbDevice: AudioInputDevice?,
    forceDirectUsb: Boolean = false
): List<AudioInputDevice> {
    if (directUsbDevice == null) return androidDevices
    val hasAndroidCapture = androidDevices.any { it.isUsb }
    if (!hasAndroidCapture) {
        return listOf(directUsbDevice) + androidDevices
    }
    if (forceDirectUsb) {
        return listOf(directUsbDevice) + androidDevices.filterNot { it.isUsb }
    }
    return androidDevices
}

internal fun isSameUsbCardOrProduct(
    outAddr: String?,
    inAddr: String?,
    outProd: String?,
    inProd: String?
): Boolean {
    val normOutAddr = outAddr?.trim().orEmpty()
    val normInAddr = inAddr?.trim().orEmpty()
    if (normOutAddr.isNotEmpty() && normInAddr.isNotEmpty()) {
        val outCard = normOutAddr.substringBefore(';')
        val inCard = normInAddr.substringBefore(';')
        if (outCard.startsWith("card=") && inCard.startsWith("card=")) {
            return outCard == inCard
        }
    }
    val normOutProd = outProd?.trim()?.lowercase()
    val normInProd = inProd?.trim()?.lowercase()
    return !normOutProd.isNullOrEmpty() && !normInProd.isNullOrEmpty() && normOutProd == normInProd
}

internal fun isSameUsbAudioHardware(otherDevice: AudioDeviceInfo, captureInput: AudioDeviceInfo?): Boolean {
    if (captureInput == null) return false
    if (!isUsbOutputType(otherDevice.type) && !isUsbInputType(otherDevice.type)) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return isSameUsbCardOrProduct(
            outAddr = otherDevice.address,
            inAddr = captureInput.address,
            outProd = otherDevice.productName?.toString(),
            inProd = captureInput.productName?.toString()
        )
    }
    return false
}

internal fun resampleStereo16(
    src: ShortArray,
    srcShorts: Int,
    dst: ShortArray,
    dstShorts: Int
) {
    val srcFrames = srcShorts / 2
    val dstFrames = dstShorts / 2
    if (srcFrames <= 0 || dstFrames <= 0) return
    if (srcFrames == 1) {
        for (i in 0 until dstFrames) {
            dst[2 * i] = src[0]
            dst[2 * i + 1] = src[1]
        }
        return
    }
    val step = (srcFrames - 1).toFloat() / (dstFrames - 1).coerceAtLeast(1).toFloat()
    for (i in 0 until dstFrames) {
        val pos = i * step
        val idx0 = pos.toInt().coerceIn(0, srcFrames - 1)
        val idx1 = (idx0 + 1).coerceIn(0, srcFrames - 1)
        val frac = pos - idx0
        val l = src[2 * idx0] + ((src[2 * idx1] - src[2 * idx0]) * frac)
        val r = src[2 * idx0 + 1] + ((src[2 * idx1 + 1] - src[2 * idx0 + 1]) * frac)
        dst[2 * i] = l.toInt().coerceIn(-32768, 32767).toShort()
        dst[2 * i + 1] = r.toInt().coerceIn(-32768, 32767).toShort()
    }
}

internal fun isHeadphoneOrExternalOutputType(deviceType: Int?): Boolean {
    if (deviceType == null) return false
    return deviceType == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
        deviceType == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
        deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
        deviceType == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
        deviceType == AudioDeviceInfo.TYPE_USB_DEVICE ||
        deviceType == AudioDeviceInfo.TYPE_USB_ACCESSORY ||
        deviceType == AudioDeviceInfo.TYPE_HDMI ||
        deviceType == AudioDeviceInfo.TYPE_HDMI_ARC ||
        deviceType == AudioDeviceInfo.TYPE_LINE_ANALOG ||
        deviceType == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && deviceType == AudioDeviceInfo.TYPE_USB_HEADSET) ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
            deviceType == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            deviceType == AudioDeviceInfo.TYPE_HDMI_EARC
        ))
}

internal class AcousticFeedbackDetector(
    private val peakThreshold: Int = AudioCaptureEngine.FEEDBACK_PEAK_THRESHOLD,
    private val rmsThreshold: Double = AudioCaptureEngine.FEEDBACK_RMS_THRESHOLD,
    private val requiredConsecutiveFrames: Int = AudioCaptureEngine.FEEDBACK_CONSECUTIVE_FRAMES,
    private val warmupFrames: Int = AudioCaptureEngine.FEEDBACK_WARMUP_FRAMES
) {
    private var activePlaybackFrames = 0
    private var consecutiveHotFrames = 0

    fun reset() {
        activePlaybackFrames = 0
        consecutiveHotFrames = 0
    }

    fun processBlock(
        isUsbInput: Boolean,
        localMonitorActive: Boolean,
        isMuted: Boolean,
        effectiveGain: Float,
        isExternalOutput: Boolean,
        peakAbs: Int,
        rms: Double
    ): Boolean {
        if (isUsbInput || !localMonitorActive || isMuted || effectiveGain <= 0.05f || isExternalOutput) {
            reset()
            return false
        }

        if (activePlaybackFrames < warmupFrames) {
            activePlaybackFrames++
            consecutiveHotFrames = 0
            return false
        }

        if (peakAbs >= peakThreshold && rms >= rmsThreshold) {
            consecutiveHotFrames++
            if (consecutiveHotFrames >= requiredConsecutiveFrames) {
                reset()
                return true
            }
        } else {
            consecutiveHotFrames = 0
        }
        return false
    }
}
