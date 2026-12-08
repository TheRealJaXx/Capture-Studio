package com.example.studio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import com.example.player.MjpegPlayer
import com.example.ui.CameraLayout
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

data class StudioOutputStatus(
    val isRecording: Boolean = false,
    val recordingDurationSec: Long = 0L,
    val lastRecordingName: String? = null,
    val isStreaming: Boolean = false,
    val streamStatusText: String = "Offline"
)

/**
 * Hardware-backed Studio Recording (MP4 via MediaMuxer + MediaStore) and RTMP Streaming Engine.
 * Renders active scene layers (Backdrop, HDMI capture frame, PNG/Logo overlays, Text lower-third)
 * onto a MediaCodec H.264 Surface alongside encoded 48kHz stereo AAC audio without blocking
 * live capture or audio threads.
 */
class StudioOutputEngine(
    private val context: Context,
    private val mjpegPlayer: MjpegPlayer,
    private val sceneProvider: () -> SceneConfig,
    private val hasUsbCaptureProvider: () -> Boolean,
    private val onStatusChanged: (StudioOutputStatus) -> Unit
) {
    companion object {
        private const val TAG = "StudioOutputEngine"
        private const val VIDEO_WIDTH = 1280
        private const val VIDEO_HEIGHT = 720
        private const val SAMPLE_RATE = 48000
        private const val CHANNEL_COUNT = 2
        private const val AUDIO_BITRATE = 128_000
    }

    private data class PcmBlock(val data: ByteArray, val ptsUs: Long)

    private val encoderActive = AtomicBoolean(false)
    private val recordingWanted = AtomicBoolean(false)
    private val streamingWanted = AtomicBoolean(false)

    private val pcmQueue = ArrayBlockingQueue<PcmBlock>(64)

    @Volatile private var currentStatus = StudioOutputStatus()
    @Volatile private var currentVideoBitrateKbps = 3500
    @Volatile private var currentFps = 30
    @Volatile private var currentIngestUrl = ""

    private var encoderThread: Thread? = null
    private var rtmpPublisher: RtmpPublisher? = null

    // MediaMuxer recording state (owned by encoderThread)
    private var mediaMuxer: MediaMuxer? = null
    private var muxerStarted = false
    private var muxerVideoTrack = -1
    private var muxerAudioTrack = -1
    private var activeRecordingUri: Uri? = null
    private var activeRecordingPfd: ParcelFileDescriptor? = null
    private var activeRecordingFileName: String? = null
    private var recordingStartMs = 0L

    // Cached overlay bitmaps to avoid decoding URIs per frame
    private var cachedPngUri: String? = null
    private var cachedPngBitmap: Bitmap? = null
    private var cachedLogoUri: String? = null
    private var cachedLogoBitmap: Bitmap? = null

    fun getStatus(): StudioOutputStatus = currentStatus

    fun isActive(): Boolean = encoderActive.get()

    fun offerAudioPcm(samples: ShortArray, shortsCount: Int) {
        if (!encoderActive.get() || shortsCount <= 0) return
        val bytes = ByteArray(shortsCount * 2)
        for (i in 0 until shortsCount) {
            val s = samples[i].toInt()
            bytes[i * 2] = (s and 0xFF).toByte()
            bytes[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
        }
        val block = PcmBlock(bytes, System.nanoTime() / 1000L)
        if (!pcmQueue.offer(block)) {
            pcmQueue.poll()
            pcmQueue.offer(block)
        }
    }

    @Synchronized
    fun startRecording(): Pair<Boolean, String> {
        if (recordingWanted.get()) {
            return Pair(true, "Already recording")
        }
        recordingWanted.set(true)
        recordingStartMs = System.currentTimeMillis()
        updateStatus {
            it.copy(isRecording = true, recordingDurationSec = 0L)
        }
        ensureEncoderLoopRunning()
        return Pair(true, "Recording started")
    }

    @Synchronized
    fun stopRecording(): Pair<Boolean, String> {
        if (!recordingWanted.get()) {
            return Pair(true, "Recording already stopped")
        }
        recordingWanted.set(false)
        val savedName = activeRecordingFileName
        updateStatus {
            it.copy(
                isRecording = false,
                recordingDurationSec = 0L,
                lastRecordingName = savedName ?: it.lastRecordingName
            )
        }
        if (!streamingWanted.get()) {
            stopEncoderLoop()
        }
        return Pair(true, if (savedName != null) "Saved $savedName" else "Recording stopped")
    }

    @Synchronized
    fun startStreaming(streamConfig: StreamConfig): Pair<Boolean, String> {
        val ingest = streamConfig.effectiveIngestUrl()
        if (RtmpPublisher.parseRtmpUrl(ingest) == null) {
            return Pair(false, "Configure platform URL & stream key in Stream Settings first")
        }
        if (streamingWanted.get()) {
            return Pair(true, "Stream already active")
        }
        currentIngestUrl = ingest
        currentVideoBitrateKbps = streamConfig.videoBitrateKbps.coerceIn(1000, 12000)
        currentFps = streamConfig.fps.coerceIn(24, 60)
        streamingWanted.set(true)

        val publisher = RtmpPublisher { _, text ->
            updateStatus { s -> s.copy(isStreaming = streamingWanted.get(), streamStatusText = text) }
        }
        rtmpPublisher = publisher
        publisher.start(
            ingestUrl = ingest,
            width = VIDEO_WIDTH,
            height = VIDEO_HEIGHT,
            fps = currentFps,
            videoBitrateKbps = currentVideoBitrateKbps
        )
        updateStatus { it.copy(isStreaming = true, streamStatusText = "Connecting...") }
        ensureEncoderLoopRunning()
        return Pair(true, "Live stream started (${streamConfig.platform.label})")
    }

    @Synchronized
    fun stopStreaming(): Pair<Boolean, String> {
        if (!streamingWanted.get()) {
            return Pair(true, "Stream already offline")
        }
        streamingWanted.set(false)
        rtmpPublisher?.stop()
        rtmpPublisher = null
        updateStatus { it.copy(isStreaming = false, streamStatusText = "Offline") }
        if (!recordingWanted.get()) {
            stopEncoderLoop()
        }
        return Pair(true, "Stream stopped")
    }

    fun release() {
        recordingWanted.set(false)
        streamingWanted.set(false)
        rtmpPublisher?.stop()
        rtmpPublisher = null
        stopEncoderLoop()
        recycleOverlayBitmaps()
    }

    private fun updateStatus(transform: (StudioOutputStatus) -> StudioOutputStatus) {
        val next = transform(currentStatus)
        currentStatus = next
        onStatusChanged(next)
    }

    private fun ensureEncoderLoopRunning() {
        if (encoderActive.getAndSet(true)) return
        mjpegPlayer.setFrameSnapshotEnabled(true)
        pcmQueue.clear()
        encoderThread = Thread({
            runEncoderLoop()
        }, "StudioOutputEncoderThread").apply { start() }
    }

    private fun stopEncoderLoop() {
        encoderActive.set(false)
        mjpegPlayer.setFrameSnapshotEnabled(false)
        try {
            encoderThread?.interrupt()
            encoderThread?.join(1500)
        } catch (_: Throwable) {
        }
        encoderThread = null
        pcmQueue.clear()
    }

    private fun runEncoderLoop() {
        var videoCodec: MediaCodec? = null
        var audioCodec: MediaCodec? = null
        var inputSurface: Surface? = null

        try {
            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, VIDEO_WIDTH, VIDEO_HEIGHT).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, currentVideoBitrateKbps * 1000)
                setInteger(MediaFormat.KEY_FRAME_RATE, currentFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            inputSurface = videoCodec.createInputSurface()
            videoCodec.start()

            val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, CHANNEL_COUNT).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            val vInfo = MediaCodec.BufferInfo()
            val aInfo = MediaCodec.BufferInfo()
            val frameIntervalMs = (1000L / currentFps).coerceAtLeast(16L)
            val startUs = System.nanoTime() / 1000L
            var lastDurationPushSec = -1L

            var sentRtmpVideoConfig = false
            var sentRtmpAudioConfig = false
            var rtmpSps: ByteArray? = null
            var rtmpPps: ByteArray? = null
            var rtmpAsc: ByteArray? = null
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            val dstRect = Rect(0, 0, VIDEO_WIDTH, VIDEO_HEIGHT)

            while (encoderActive.get() && (recordingWanted.get() || streamingWanted.get())) {
                val tickStart = System.currentTimeMillis()

                // Open or close MP4 MediaMuxer dynamically when recordingWanted toggles while streaming stays live
                if (recordingWanted.get() && mediaMuxer == null) {
                    openMuxerForRecording()
                } else if (!recordingWanted.get() && mediaMuxer != null) {
                    closeMuxerSafely()
                }

                // 1. Render active composited scene onto encoder Surface
                try {
                    val canvas = inputSurface.lockCanvas(null)
                    try {
                        drawCompositedScene(canvas, dstRect, paint)
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "Surface frame draw error: ${e.message}")
                }

                // 2. Feed queued audio PCM chunks to AAC encoder
                while (true) {
                    val pcm = pcmQueue.poll() ?: break
                    val inIdx = try {
                        audioCodec.dequeueInputBuffer(0)
                    } catch (_: Throwable) {
                        -1
                    }
                    if (inIdx < 0) break
                    val inBuf = audioCodec.getInputBuffer(inIdx)
                    if (inBuf != null) {
                        inBuf.clear()
                        val copyLen = pcm.data.size.coerceAtMost(inBuf.capacity())
                        inBuf.put(pcm.data, 0, copyLen)
                        val ptsUs = (pcm.ptsUs - startUs).coerceAtLeast(0L)
                        audioCodec.queueInputBuffer(inIdx, 0, copyLen, ptsUs, 0)
                    }
                }

                // 3. Drain Video Encoder output
                while (true) {
                    val outIdx = videoCodec.dequeueOutputBuffer(vInfo, 0)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val fmt = videoCodec.outputFormat
                        handleVideoFormatReady(fmt)
                        val csd0 = fmt.getByteBuffer("csd-0")?.toByteArrayCopy()
                        val csd1 = fmt.getByteBuffer("csd-1")?.toByteArrayCopy()
                        if (csd0 != null) {
                            val (sps, pps) = RtmpPublisher.extractSpsPpsFromCsd(csd0, csd1)
                            rtmpSps = sps
                            rtmpPps = pps
                        }
                    } else if (outIdx >= 0) {
                        val outBuf = videoCodec.getOutputBuffer(outIdx)
                        if (outBuf != null && vInfo.size > 0) {
                            if ((vInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                val cfgBytes = ByteArray(vInfo.size)
                                outBuf.position(vInfo.offset)
                                outBuf.get(cfgBytes)
                                val (sps, pps) = RtmpPublisher.extractSpsPpsFromCsd(cfgBytes, null)
                                if (sps != null) rtmpSps = sps
                                if (pps != null) rtmpPps = pps
                            } else {
                                if (recordingWanted.get() && muxerStarted && muxerVideoTrack >= 0) {
                                    outBuf.position(vInfo.offset)
                                    outBuf.limit(vInfo.offset + vInfo.size)
                                    mediaMuxer?.writeSampleData(muxerVideoTrack, outBuf, vInfo)
                                }
                                val pub = rtmpPublisher
                                if (streamingWanted.get() && pub != null && pub.isConnected()) {
                                    if (!sentRtmpVideoConfig && rtmpSps != null && rtmpPps != null) {
                                        pub.sendVideoConfig(rtmpSps!!, rtmpPps!!)
                                        sentRtmpVideoConfig = true
                                    }
                                    val bytes = ByteArray(vInfo.size)
                                    outBuf.position(vInfo.offset)
                                    outBuf.get(bytes)
                                    val isKey = (vInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                                    val ptsMs = ((vInfo.presentationTimeUs - startUs) / 1000L).toInt()
                                    pub.sendVideoFrame(bytes, bytes.size, isKey, ptsMs)
                                }
                            }
                        }
                        videoCodec.releaseOutputBuffer(outIdx, false)
                    } else {
                        break
                    }
                }

                // 4. Drain Audio Encoder output
                while (true) {
                    val outIdx = audioCodec.dequeueOutputBuffer(aInfo, 0)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val fmt = audioCodec.outputFormat
                        handleAudioFormatReady(fmt)
                        rtmpAsc = fmt.getByteBuffer("csd-0")?.toByteArrayCopy()
                    } else if (outIdx >= 0) {
                        val outBuf = audioCodec.getOutputBuffer(outIdx)
                        if (outBuf != null && aInfo.size > 0) {
                            if ((aInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                val cfg = ByteArray(aInfo.size)
                                outBuf.position(aInfo.offset)
                                outBuf.get(cfg)
                                rtmpAsc = cfg
                            } else {
                                if (recordingWanted.get() && muxerStarted && muxerAudioTrack >= 0) {
                                    outBuf.position(aInfo.offset)
                                    outBuf.limit(aInfo.offset + aInfo.size)
                                    mediaMuxer?.writeSampleData(muxerAudioTrack, outBuf, aInfo)
                                }
                                val pub = rtmpPublisher
                                if (streamingWanted.get() && pub != null && pub.isConnected()) {
                                    if (!sentRtmpAudioConfig && rtmpAsc != null) {
                                        pub.sendAudioConfig(rtmpAsc!!)
                                        sentRtmpAudioConfig = true
                                    }
                                    val bytes = ByteArray(aInfo.size)
                                    outBuf.position(aInfo.offset)
                                    outBuf.get(bytes)
                                    val ptsMs = ((aInfo.presentationTimeUs - startUs) / 1000L).toInt()
                                    pub.sendAudioFrame(bytes, bytes.size, ptsMs)
                                }
                            }
                        }
                        audioCodec.releaseOutputBuffer(outIdx, false)
                    } else {
                        break
                    }
                }

                // Update recording timer ~1 Hz
                if (recordingWanted.get()) {
                    val elapsedSec = ((System.currentTimeMillis() - recordingStartMs) / 1000L).coerceAtLeast(0L)
                    if (elapsedSec != lastDurationPushSec) {
                        lastDurationPushSec = elapsedSec
                        updateStatus { it.copy(isRecording = true, recordingDurationSec = elapsedSec) }
                    }
                }

                val spent = System.currentTimeMillis() - tickStart
                val sleepMs = frameIntervalMs - spent
                if (sleepMs > 2L) {
                    try {
                        Thread.sleep(sleepMs)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Encoder loop failed: ${e.message}", e)
            recordingWanted.set(false)
            streamingWanted.set(false)
            updateStatus {
                it.copy(
                    isRecording = false,
                    recordingDurationSec = 0L,
                    isStreaming = false,
                    streamStatusText = "Encoder error: ${e.message}"
                )
            }
        } finally {
            closeMuxerSafely()
            try {
                videoCodec?.stop()
                videoCodec?.release()
            } catch (_: Throwable) {
            }
            try {
                audioCodec?.stop()
                audioCodec?.release()
            } catch (_: Throwable) {
            }
            try {
                inputSurface?.release()
            } catch (_: Throwable) {
            }
            encoderActive.set(false)
            mjpegPlayer.setFrameSnapshotEnabled(false)
        }
    }

    private fun drawCompositedScene(canvas: Canvas, dstRect: Rect, paint: Paint) {
        val scene = sceneProvider()
        canvas.drawColor(Color.BLACK)

        // 1. Scene Backdrop
        if (scene.backdrop.enabled || !scene.hdmiEnabled) {
            val style = scene.backdrop.style
            paint.shader = LinearGradient(
                0f, 0f, VIDEO_WIDTH.toFloat(), VIDEO_HEIGHT.toFloat(),
                style.startColorArgb.toInt(),
                style.endColorArgb.toInt(),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, VIDEO_WIDTH.toFloat(), VIDEO_HEIGHT.toFloat(), paint)
            paint.shader = null

            if (scene.backdrop.enabled) {
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textSize = 56f
                }
                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(0xCC, 0xD5, 0xE1)
                    textAlign = Paint.Align.CENTER
                    textSize = 28f
                }
                canvas.drawText(scene.backdrop.title, VIDEO_WIDTH / 2f, VIDEO_HEIGHT / 2f - 10f, titlePaint)
                if (scene.backdrop.subtitle.isNotBlank()) {
                    canvas.drawText(scene.backdrop.subtitle, VIDEO_WIDTH / 2f, VIDEO_HEIGHT / 2f + 42f, subPaint)
                }
            }
        }

        // 2. HDMI Capture frame
        if (scene.hdmiEnabled && hasUsbCaptureProvider()) {
            mjpegPlayer.copyLatestFrameTo(canvas, dstRect, paint)
        }

        // 3. Camera badge indicator when active without UVC or in PiP
        if (scene.cameraLayout != CameraLayout.OFF && !scene.hdmiEnabled) {
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(180, 22, 27, 44)
            }
            canvas.drawRoundRect(RectF(32f, 32f, 310f, 84f), 16f, 16f, badgePaint)
            val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 24f
                typeface = Typeface.DEFAULT_BOLD
            }
            canvas.drawText("CAMERA ACTIVE", 54f, 66f, txt)
        }

        // 4. Primary PNG Overlay
        if (scene.pngOverlayEnabled && !scene.pngOverlayUri.isNullOrBlank()) {
            val bmp = getOrLoadBitmap(scene.pngOverlayUri, isLogo = false)
            if (bmp != null && !bmp.isRecycled) {
                drawNormalizedBitmap(canvas, bmp, scene.pngOverlayCx, scene.pngOverlayCy, scene.pngOverlayWidth, paint)
            }
        }

        // 5. Logo Badge Overlay
        if (scene.logoOverlay.enabled && !scene.logoOverlay.uri.isNullOrBlank()) {
            val bmp = getOrLoadBitmap(scene.logoOverlay.uri, isLogo = true)
            if (bmp != null && !bmp.isRecycled) {
                drawNormalizedBitmap(
                    canvas, bmp,
                    scene.logoOverlay.cx, scene.logoOverlay.cy, scene.logoOverlay.widthFraction, paint
                )
            }
        }

        // 6. Text / Lower-Third Overlay
        if (scene.textOverlay.enabled && scene.textOverlay.headline.isNotBlank()) {
            drawLowerThird(canvas, scene.textOverlay)
        }
    }

    private fun drawNormalizedBitmap(
        canvas: Canvas,
        bmp: Bitmap,
        cxNorm: Float,
        cyNorm: Float,
        widthFrac: Float,
        paint: Paint
    ) {
        val targetW = (VIDEO_WIDTH * widthFrac).coerceIn(48f, VIDEO_WIDTH.toFloat())
        val aspect = bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat()
        val targetH = targetW * aspect
        val cx = VIDEO_WIDTH * cxNorm
        val cy = VIDEO_HEIGHT * cyNorm
        val rect = RectF(cx - targetW / 2f, cy - targetH / 2f, cx + targetW / 2f, cy + targetH / 2f)
        canvas.drawBitmap(bmp, null, rect, paint)
    }

    private fun drawLowerThird(canvas: Canvas, overlay: TextOverlayConfig) {
        val boxW = 540f * overlay.textScale.coerceIn(0.7f, 1.4f)
        val boxH = 96f * overlay.textScale.coerceIn(0.7f, 1.4f)
        val margin = 44f
        val left = when (overlay.position) {
            TextPosition.BOTTOM_LEFT, TextPosition.TOP_LEFT -> margin
            TextPosition.BOTTOM_CENTER, TextPosition.CENTER -> (VIDEO_WIDTH - boxW) / 2f
        }
        val top = when (overlay.position) {
            TextPosition.BOTTOM_LEFT, TextPosition.BOTTOM_CENTER -> VIDEO_HEIGHT - boxH - margin
            TextPosition.TOP_LEFT -> margin
            TextPosition.CENTER -> (VIDEO_HEIGHT - boxH) / 2f
        }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 15, 23, 42)
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = overlay.accentColorArgb.toInt()
        }
        canvas.drawRoundRect(RectF(left, top, left + boxW, top + boxH), 16f, 16f, cardPaint)
        canvas.drawRoundRect(RectF(left, top + 12f, left + 8f, top + boxH - 12f), 4f, 4f, accentPaint)

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f * overlay.textScale.coerceIn(0.7f, 1.4f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(186, 200, 224)
            textSize = 20f * overlay.textScale.coerceIn(0.7f, 1.4f)
        }
        canvas.drawText(overlay.headline, left + 24f, top + boxH * 0.44f, headPaint)
        if (overlay.subheadline.isNotBlank()) {
            canvas.drawText(overlay.subheadline, left + 24f, top + boxH * 0.78f, subPaint)
        }
    }

    private fun getOrLoadBitmap(uriStr: String, isLogo: Boolean): Bitmap? {
        if (isLogo && uriStr == cachedLogoUri && cachedLogoBitmap != null) return cachedLogoBitmap
        if (!isLogo && uriStr == cachedPngUri && cachedPngBitmap != null) return cachedPngBitmap
        val loaded = try {
            context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (_: Throwable) {
            null
        }
        if (isLogo) {
            cachedLogoBitmap?.recycle()
            cachedLogoUri = uriStr
            cachedLogoBitmap = loaded
        } else {
            cachedPngBitmap?.recycle()
            cachedPngUri = uriStr
            cachedPngBitmap = loaded
        }
        return loaded
    }

    private fun recycleOverlayBitmaps() {
        cachedPngBitmap?.recycle()
        cachedPngBitmap = null
        cachedPngUri = null
        cachedLogoBitmap?.recycle()
        cachedLogoBitmap = null
        cachedLogoUri = null
    }

    private var pendingVideoFormat: MediaFormat? = null
    private var pendingAudioFormat: MediaFormat? = null

    private fun handleVideoFormatReady(format: MediaFormat) {
        pendingVideoFormat = format
        tryStartMuxer()
    }

    private fun handleAudioFormatReady(format: MediaFormat) {
        pendingAudioFormat = format
        tryStartMuxer()
    }

    private fun tryStartMuxer() {
        val muxer = mediaMuxer ?: return
        if (muxerStarted) return
        val vFmt = pendingVideoFormat ?: return
        muxerVideoTrack = muxer.addTrack(vFmt)
        pendingAudioFormat?.let { aFmt ->
            muxerAudioTrack = muxer.addTrack(aFmt)
        }
        muxer.start()
        muxerStarted = true
    }

    private fun openMuxerForRecording() {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "CaptureStudio_$stamp.mp4"
        activeRecordingFileName = fileName
        muxerStarted = false
        muxerVideoTrack = -1
        muxerAudioTrack = -1

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/CaptureStudio")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    val pfd = context.contentResolver.openFileDescriptor(uri, "w")
                    if (pfd != null) {
                        activeRecordingUri = uri
                        activeRecordingPfd = pfd
                        mediaMuxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                        tryStartMuxer()
                        return
                    }
                }
            }
            val moviesDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
            moviesDir.mkdirs()
            val outFile = File(moviesDir, fileName)
            mediaMuxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            tryStartMuxer()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to open MediaMuxer: ${e.message}", e)
            closeMuxerSafely()
        }
    }

    private fun closeMuxerSafely() {
        try {
            if (muxerStarted) {
                mediaMuxer?.stop()
            }
            mediaMuxer?.release()
        } catch (e: Throwable) {
            Log.w(TAG, "MediaMuxer stop/release warning: ${e.message}")
        } finally {
            mediaMuxer = null
            muxerStarted = false
            muxerVideoTrack = -1
            muxerAudioTrack = -1
        }
        try {
            activeRecordingPfd?.close()
        } catch (_: Throwable) {
        }
        activeRecordingPfd = null

        val uri = activeRecordingUri
        activeRecordingUri = null
        if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val done = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                context.contentResolver.update(uri, done, null, null)
            } catch (_: Throwable) {
            }
        }
    }

    private fun ByteBuffer.toByteArrayCopy(): ByteArray {
        val dup = duplicate()
        dup.rewind()
        val arr = ByteArray(dup.remaining())
        dup.get(arr)
        return arr
    }
}
