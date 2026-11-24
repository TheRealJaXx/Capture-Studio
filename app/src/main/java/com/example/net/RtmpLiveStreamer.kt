package com.example.net

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import com.example.ui.SceneSlateMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

enum class LiveStreamStatus {
    IDLE,
    CONNECTING,
    LIVE,
    ERROR
}

/**
 * Hardware-accelerated H.264 + AAC RTMP/RTMPS live stream publisher.
 * Captures frames from either the HDMI USB UVC feed or CameraX, encodes H.264 video
 * and 44.1 kHz stereo AAC audio via Android MediaCodec, and pushes FLV chunks over
 * RtmpClient to YouTube Live, Twitch, Kick, Facebook Live, or any RTMP server.
 */
class RtmpLiveStreamer {

    companion object {
        private const val TAG = "RtmpLiveStreamer"
        private const val STREAM_AUDIO_RATE = 44_100
        private const val SOURCE_AUDIO_RATE = 48_000
    }

    private val _status = MutableStateFlow(LiveStreamStatus.IDLE)
    val status: StateFlow<LiveStreamStatus> = _status.asStateFlow()

    private val _bitrateKbps = MutableStateFlow(0)
    val bitrateKbps: StateFlow<Int> = _bitrateKbps.asStateFlow()

    private val _elapsedSec = MutableStateFlow(0)
    val elapsedSec: StateFlow<Int> = _elapsedSec.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val running = AtomicBoolean(false)
    private var rtmpClient: RtmpClient? = null
    private var sessionThread: Thread? = null

    private var videoEncoder: MediaCodec? = null
    private var encoderInputSurface: Surface? = null
    private var audioEncoder: MediaCodec? = null

    private var activePreset: StreamPreset = StreamPreset.P720_4500

    private val frameLock = Any()
    private var latestBitmap: Bitmap? = null

    private val pcmQueue = ArrayBlockingQueue<ShortArray>(48)

    @Volatile
    private var activeScene: SceneSlateMode = SceneSlateMode.LIVE

    @Volatile
    private var countdownRemainingSec: Int = 300

    @Volatile
    private var streamTitle: String = "Capture Studio Live"

    fun updateBroadcastMeta(
        scene: SceneSlateMode,
        countdownSec: Int,
        title: String
    ) {
        activeScene = scene
        countdownRemainingSec = countdownSec
        streamTitle = title.ifBlank { "Capture Studio Live" }
    }

    fun clearError() {
        if (_status.value == LiveStreamStatus.ERROR) {
            _status.value = LiveStreamStatus.IDLE
        }
        _errorMessage.value = null
    }

    fun start(
        platform: StreamingPlatform,
        serverUrl: String,
        streamKey: String,
        preset: StreamPreset
    ) {
        if (running.getAndSet(true)) return

        val parsedResult = RtmpUrlParser.parse(serverUrl, streamKey)
        if (parsedResult.isFailure) {
            running.set(false)
            _errorMessage.value = parsedResult.exceptionOrNull()?.message ?: "Invalid RTMP address or stream key"
            _status.value = LiveStreamStatus.ERROR
            return
        }
        val parsed = parsedResult.getOrThrow()

        activePreset = preset
        _status.value = LiveStreamStatus.CONNECTING
        _errorMessage.value = null
        _bitrateKbps.value = 0
        _elapsedSec.value = 0
        pcmQueue.clear()

        sessionThread = Thread({
            runStreamingSession(platform, parsed, preset)
        }, "RtmpStreamSession").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        try {
            rtmpClient?.disconnect()
        } catch (_: Throwable) {
        }
        try {
            sessionThread?.join(1200)
        } catch (_: InterruptedException) {
        }
        sessionThread = null
        rtmpClient = null

        synchronized(frameLock) {
            latestBitmap?.recycle()
            latestBitmap = null
        }
        pcmQueue.clear()

        _bitrateKbps.value = 0
        _elapsedSec.value = 0
        if (_status.value != LiveStreamStatus.ERROR) {
            _status.value = LiveStreamStatus.IDLE
        }
    }

    fun pushBitmap(bitmap: Bitmap) {
        if (!running.get() || activeScene != SceneSlateMode.LIVE) return
        if (bitmap.isRecycled) return
        val copy = try {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } catch (_: Throwable) {
            return
        }
        synchronized(frameLock) {
            latestBitmap?.recycle()
            latestBitmap = copy
        }
    }

    /**
     * Accepts 48 kHz interleaved stereo PCM samples from AudioCaptureEngine,
     * resamples to 44.1 kHz stereo, and queues for AAC encoding.
     */
    fun pushPcm48kStereo(samples: ShortArray, shortsCount: Int) {
        if (!running.get() || _status.value != LiveStreamStatus.LIVE) return
        if (shortsCount < 2) return
        val outFrames = ((shortsCount / 2) * STREAM_AUDIO_RATE) / SOURCE_AUDIO_RATE
        if (outFrames <= 0) return

        val resampled = ShortArray(outFrames * 2)
        val srcFrames = shortsCount / 2
        val ratio = (srcFrames - 1).toFloat() / outFrames.coerceAtLeast(1).toFloat()
        for (i in 0 until outFrames) {
            val srcIdx = (i * ratio).toInt().coerceIn(0, srcFrames - 1)
            resampled[i * 2] = samples[srcIdx * 2]
            resampled[i * 2 + 1] = samples[srcIdx * 2 + 1]
        }
        if (!pcmQueue.offer(resampled)) {
            pcmQueue.poll()
            pcmQueue.offer(resampled)
        }
    }

    private fun runStreamingSession(
        platform: StreamingPlatform,
        parsed: RtmpUrlParser.ParsedRtmpUrl,
        preset: StreamPreset
    ) {
        val client = RtmpClient()
        rtmpClient = client

        client.onDisconnected = { reason ->
            if (running.getAndSet(false)) {
                _errorMessage.value = reason ?: "Disconnected from ${platform.displayName}"
                _status.value = LiveStreamStatus.ERROR
            }
        }

        val connectResult = client.connectAndPublish(parsed)
        if (connectResult.isFailure || !running.get()) {
            val msg = connectResult.exceptionOrNull()?.message ?: "Could not connect to ${platform.displayName}"
            running.set(false)
            _errorMessage.value = msg
            _status.value = LiveStreamStatus.ERROR
            client.disconnect()
            return
        }

        try {
            setupEncoders(preset)
        } catch (t: Throwable) {
            Log.e(TAG, "Hardware encoder init failed: ${t.message}", t)
            running.set(false)
            _errorMessage.value = "Encoder setup failed: ${t.message}"
            _status.value = LiveStreamStatus.ERROR
            releaseEncoders()
            client.disconnect()
            return
        }

        // Send FLV script metadata for YouTube/Twitch ingest telemetry
        val metaPayload = FlvMuxer.buildMetaDataPayload(
            width = preset.width,
            height = preset.height,
            fps = preset.fps,
            videoBitrateKbps = preset.videoBitrateBps / 1000,
            audioBitrateKbps = preset.audioBitrateBps / 1000,
            audioSampleRateHz = STREAM_AUDIO_RATE
        )
        client.sendMetaData(metaPayload)

        _status.value = LiveStreamStatus.LIVE
        val streamStartMs = System.currentTimeMillis()
        var lastStatsSampleMs = streamStartMs

        val frameIntervalNs = 1_000_000_000L / preset.fps.coerceAtLeast(15)
        var nextRenderNs = System.nanoTime()

        val audioThread = Thread({
            runAudioEncodeLoop(client, streamStartMs, preset.audioBitrateBps)
        }, "RtmpAudioEncode").apply {
            isDaemon = true
            start()
        }

        val vInfo = MediaCodec.BufferInfo()
        val srcRect = Rect()
        val dstRect = Rect(0, 0, preset.width, preset.height)
        val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

        var avcHeaderSent = false
        var cachedSps: ByteArray? = null
        var cachedPps: ByteArray? = null

        try {
            while (running.get()) {
                val nowNs = System.nanoTime()
                if (nowNs >= nextRenderNs) {
                    nextRenderNs += frameIntervalNs
                    if (nowNs - nextRenderNs > frameIntervalNs * 3) {
                        nextRenderNs = nowNs + frameIntervalNs
                    }
                    renderFrameToEncoderSurface(preset, srcRect, dstRect, bitmapPaint)
                }

                // Drain H.264 encoded frames from videoEncoder
                val codec = videoEncoder ?: break
                var outIdx = codec.dequeueOutputBuffer(vInfo, 5_000)
                while (outIdx >= 0 && running.get()) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && vInfo.size > 0) {
                        outBuf.position(vInfo.offset)
                        outBuf.limit(vInfo.offset + vInfo.size)
                        val bytes = ByteArray(vInfo.size)
                        outBuf.get(bytes)

                        val nalus = FlvMuxer.splitAnnexBNalUnits(bytes)
                        val isConfig = (vInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (isConfig) {
                            for (nalu in nalus) {
                                val nalType = (nalu.firstOrNull()?.toInt() ?: 0) and 0x1F
                                if (nalType == 7) cachedSps = nalu
                                else if (nalType == 8) cachedPps = nalu
                            }
                            val sps = cachedSps
                            val pps = cachedPps
                            if (sps != null && pps != null) {
                                client.sendVideoPacket(FlvMuxer.buildAvcSequenceHeader(sps, pps), 0)
                                avcHeaderSent = true
                            }
                        } else if (avcHeaderSent && nalus.isNotEmpty()) {
                            val isKey = (vInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                            val tsMs = (System.currentTimeMillis() - streamStartMs).toInt().coerceAtLeast(0)
                            val body = FlvMuxer.buildAvcNaluPacket(nalus, isKey)
                            client.sendVideoPacket(body, tsMs)
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    outIdx = codec.dequeueOutputBuffer(vInfo, 0)
                }

                // Update bitrate + elapsed timer once per second
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastStatsSampleMs >= 1000L) {
                    val elapsedMs = (nowMs - lastStatsSampleMs).coerceAtLeast(1L)
                    val sentBytes = client.drainBytesSent()
                    _bitrateKbps.value = ((sentBytes * 8L) / elapsedMs).toInt()
                    _elapsedSec.value = ((nowMs - streamStartMs) / 1000L).toInt().coerceAtLeast(0)
                    lastStatsSampleMs = nowMs
                }

                Thread.sleep(4)
            }
        } catch (t: Throwable) {
            if (running.get()) {
                Log.e(TAG, "Video stream loop error: ${t.message}", t)
                _errorMessage.value = "Broadcast error: ${t.message}"
                _status.value = LiveStreamStatus.ERROR
            }
        } finally {
            running.set(false)
            try {
                audioThread.join(600)
            } catch (_: InterruptedException) {
            }
            releaseEncoders()
            client.disconnect()
        }
    }

    private fun setupEncoders(preset: StreamPreset) {
        val vFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, preset.width, preset.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, preset.videoBitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, preset.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2) // 2s keyframe interval required by YouTube Live
        }
        val vCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        vCodec.configure(vFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = vCodec.createInputSurface()
        vCodec.start()
        videoEncoder = vCodec
        encoderInputSurface = surface

        val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, STREAM_AUDIO_RATE, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, preset.audioBitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        aCodec.configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        aCodec.start()
        audioEncoder = aCodec
    }

    private fun renderFrameToEncoderSurface(
        preset: StreamPreset,
        srcRect: Rect,
        dstRect: Rect,
        paint: Paint
    ) {
        val surface = encoderInputSurface ?: return
        var canvas: Canvas? = null
        try {
            canvas = surface.lockCanvas(null)
            if (canvas == null) return

            if (activeScene != SceneSlateMode.LIVE) {
                drawSceneSlate(canvas, preset.width, preset.height)
                return
            }

            canvas.drawColor(Color.BLACK)
            val bmpCopy: Bitmap? = synchronized(frameLock) {
                val b = latestBitmap
                if (b != null && !b.isRecycled) b else null
            }
            if (bmpCopy != null) {
                srcRect.set(0, 0, bmpCopy.width, bmpCopy.height)
                val srcAspect = bmpCopy.width.toFloat() / bmpCopy.height.toFloat().coerceAtLeast(1f)
                val dstAspect = preset.width.toFloat() / preset.height.toFloat()
                if (srcAspect > dstAspect) {
                    val h = (preset.width / srcAspect).toInt()
                    val top = (preset.height - h) / 2
                    dstRect.set(0, top, preset.width, top + h)
                } else {
                    val w = (preset.height * srcAspect).toInt()
                    val left = (preset.width - w) / 2
                    dstRect.set(left, 0, left + w, preset.height)
                }
                canvas.drawBitmap(bmpCopy, srcRect, dstRect, paint)
            } else {
                drawWaitingBanner(canvas, preset.width, preset.height)
            }
        } catch (_: Throwable) {
        } finally {
            if (canvas != null) {
                try {
                    surface.unlockCanvasAndPost(canvas)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun drawSceneSlate(canvas: Canvas, w: Int, h: Int) {
        val bg = Paint().apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.parseColor("#0A0F1F"), Color.parseColor("#131C3A"), Color.parseColor("#090C14")),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = w * 0.048f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = w * 0.025f
            textAlign = Paint.Align.CENTER
        }
        val timerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#60A5FA")
            textSize = w * 0.075f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        canvas.drawText(activeScene.headline, w / 2f, h * 0.42f, headPaint)
        if (activeScene == SceneSlateMode.STARTING_SOON && countdownRemainingSec > 0) {
            val mins = countdownRemainingSec / 60
            val secs = countdownRemainingSec % 60
            canvas.drawText(String.format("%02d:%02d", mins, secs), w / 2f, h * 0.57f, timerPaint)
            canvas.drawText(activeScene.subline, w / 2f, h * 0.67f, subPaint)
        } else {
            canvas.drawText(activeScene.subline, w / 2f, h * 0.53f, subPaint)
        }
    }

    private fun drawWaitingBanner(canvas: Canvas, w: Int, h: Int) {
        canvas.drawColor(Color.parseColor("#090D18"))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = w * 0.03f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(streamTitle, w / 2f, h * 0.48f, p)
    }

    private fun runAudioEncodeLoop(client: RtmpClient, streamStartMs: Long, audioBitrateBps: Int) {
        val aInfo = MediaCodec.BufferInfo()
        val silenceChunk = ShortArray(882 * 2) // 20 ms @ 44.1kHz stereo
        var aacHeaderSent = false
        var ptsUs = 0L

        while (running.get()) {
            val codec = audioEncoder ?: break
            val samples = pcmQueue.poll() ?: silenceChunk

            val inIdx = codec.dequeueInputBuffer(10_000)
            if (inIdx >= 0) {
                val inBuf: ByteBuffer? = codec.getInputBuffer(inIdx)
                if (inBuf != null) {
                    inBuf.clear()
                    val maxShorts = (inBuf.remaining() / 2).coerceAtMost(samples.size)
                    for (i in 0 until maxShorts) {
                        val s = samples[i].toInt()
                        inBuf.put((s and 0xFF).toByte())
                        inBuf.put(((s ushr 8) and 0xFF).toByte())
                    }
                    val frameCount = maxShorts / 2
                    codec.queueInputBuffer(inIdx, 0, maxShorts * 2, ptsUs, 0)
                    ptsUs += (frameCount * 1_000_000L) / STREAM_AUDIO_RATE
                }
            }

            var outIdx = codec.dequeueOutputBuffer(aInfo, 0)
            while (outIdx >= 0 && running.get()) {
                val outBuf = codec.getOutputBuffer(outIdx)
                if (outBuf != null && aInfo.size > 0) {
                    outBuf.position(aInfo.offset)
                    outBuf.limit(aInfo.offset + aInfo.size)
                    val data = ByteArray(aInfo.size)
                    outBuf.get(data)

                    val isConfig = (aInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (isConfig) {
                        client.sendAudioPacket(FlvMuxer.buildAacSequenceHeader(data), 0)
                        aacHeaderSent = true
                    } else if (aacHeaderSent) {
                        val tsMs = (System.currentTimeMillis() - streamStartMs).toInt().coerceAtLeast(0)
                        client.sendAudioPacket(FlvMuxer.buildAacRawPacket(data), tsMs)
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                outIdx = codec.dequeueOutputBuffer(aInfo, 0)
            }

            if (samples === silenceChunk) {
                try {
                    Thread.sleep(18)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun releaseEncoders() {
        try {
            videoEncoder?.stop()
            videoEncoder?.release()
        } catch (_: Throwable) {
        }
        videoEncoder = null

        try {
            encoderInputSurface?.release()
        } catch (_: Throwable) {
        }
        encoderInputSurface = null

        try {
            audioEncoder?.stop()
            audioEncoder?.release()
        } catch (_: Throwable) {
        }
        audioEncoder = null
    }
}
