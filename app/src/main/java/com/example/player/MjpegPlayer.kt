package com.example.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.os.Build
import android.os.Process
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class PlayerStats(
    val captureFps: Float = 0f,
    val negotiatedFps: Int = 60,
    val requestedFps: Int = 60,
    val decodeTimeMs: Long = 0,
    val frameAgeMs: Long = 0,
    val droppedFrames: Long = 0,
    val audioStatus: String = "",
    val enhancementSummary: String = ""
)

enum class ScaleMode {
    FIT,
    FILL
}

/**
 * Ultra-low latency MJPEG player decoding directly to a SurfaceView's Surface.
 * Adheres to latency rules:
 * - Dedicated high-priority decoding thread
 * - Zero per-frame heap allocations in the capture/decode/render path
 * - Latest-frame-wins with single-slot handoff (no queue buffering)
 * - On API 30+, calls surface.setFrameRate with FIXED_SOURCE
 */
class MjpegPlayer(
    private val onStatsUpdated: (PlayerStats) -> Unit
) {
    companion object {
        private const val TAG = "MjpegPlayer"
    }

    private class FrameBuffer(val capacity: Int) {
        val data = ByteArray(capacity)
        val byteBuffer: ByteBuffer = ByteBuffer.wrap(data)
        var length = 0
        var timestampMs = 0L
    }

    // Frames from UVCAndroid arrive as decoded RGBX (w*h*4 bytes). Buffers are sized per mode
    // in allocateBuffers() (never in the per-frame path).
    @Volatile private var bufferA = FrameBuffer(1280 * 720 * 4)
    @Volatile private var bufferB = FrameBuffer(1280 * 720 * 4)
    @Volatile private var writeBuffer = bufferA

    // Single-slot handoff for latest-frame-wins
    private val latestFrame = AtomicReference<FrameBuffer?>(null)
    private val droppedFramesCounter = AtomicLong(0)

    // Thread synchronization
    private val lock = ReentrantLock()
    private val frameCondition = lock.newCondition()
    private val surfaceCleanupCondition = lock.newCondition()
    private val isRunning = AtomicBoolean(false)
    private var decodeThread: Thread? = null
    @Volatile private var pendingSurfaceCleanup = false

    // Surface reference
    private var activeSurfaceHolder: SurfaceHolder? = null
    @Volatile private var activeSurface: Surface? = null
    @Volatile private var surfaceWidth = 0
    @Volatile private var surfaceHeight = 0

    // Render parameters & reuse
    @Volatile private var frameWidth = 1280
    @Volatile private var frameHeight = 720
    private var targetFps = 60
    private var requestedFps = 60
    private var negotiatedFps = 60
    @Volatile private var scaleMode = ScaleMode.FIT
    @Volatile private var enhancementConfig = VideoEnhancementConfig()

    // Optional GPU OpenGL ES 2.0 enhancer (owned exclusively by MjpegDecodeThread)
    private var glEnhancer: GlVideoEnhancer? = null
    @Volatile private var glFallbackFailed = false

    private var reusableBitmap: Bitmap? = null
    private var snapshotBitmap: Bitmap? = null
    private val snapshotLock = Any()
    private val frameSnapshotEnabled = AtomicBoolean(false)
    private val bitmapOptions = BitmapFactory.Options().apply {
        inMutable = true
        inSampleSize = 1
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }

    private val srcRect = Rect()
    private val dstRect = Rect()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    // Performance metrics
    private var frameCountInSecond = 0
    private var lastFpsTimestamp = 0L
    private var measuredCaptureFps = 0f
    private var lastDecodeDuration = 0L
    private var lastFrameAge = 0L
    private var lastStatsPushTimestamp = 0L

    init {
        updateReusableBitmap(frameWidth, frameHeight)
    }

    fun setScaleMode(mode: ScaleMode) {
        scaleMode = mode
        updateDestRect()
    }

    fun getScaleMode(): ScaleMode = scaleMode

    fun setVideoEnhancementConfig(config: VideoEnhancementConfig) {
        val wasEnabled = enhancementConfig.enabled
        enhancementConfig = config
        if (config.enabled && !wasEnabled) {
            glFallbackFailed = false
        }
        updateDestRect()
    }

    fun getVideoEnhancementConfig(): VideoEnhancementConfig = enhancementConfig

    fun setFrameSnapshotEnabled(enabled: Boolean) {
        frameSnapshotEnabled.set(enabled)
        if (!enabled) {
            synchronized(snapshotLock) {
                snapshotBitmap?.recycle()
                snapshotBitmap = null
            }
        }
    }

    /**
     * Copies the latest decoded capture frame into [outBitmap] via Canvas/Rect if available.
     * Used exclusively by background recording/streaming when active; never blocks live display.
     */
    fun copyLatestFrameTo(outCanvas: android.graphics.Canvas, dst: Rect, paint: Paint): Boolean {
        synchronized(snapshotLock) {
            val snap = snapshotBitmap ?: return false
            if (snap.isRecycled) return false
            srcRect.set(0, 0, snap.width, snap.height)
            outCanvas.drawBitmap(snap, srcRect, dst, paint)
            return true
        }
    }

    fun updateStreamConfig(reqFps: Int, negFps: Int, width: Int, height: Int) {
        requestedFps = reqFps
        negotiatedFps = negFps
        targetFps = if (negFps > 0) negFps else reqFps

        if (frameWidth != width || frameHeight != height || reusableBitmap == null ||
            bufferA.capacity != width * height * 4
        ) {
            frameWidth = width
            frameHeight = height
            allocateBuffers(width, height)
            updateReusableBitmap(width, height)
        }

        applyFrameRateToSurface()
    }

    private fun allocateBuffers(width: Int, height: Int) {
        val size = width * height * 4
        latestFrame.set(null)
        val a = FrameBuffer(size)
        val b = FrameBuffer(size)
        bufferA = a
        bufferB = b
        writeBuffer = a
    }

    private fun updateReusableBitmap(width: Int, height: Int) {
        try {
            reusableBitmap?.recycle()
            reusableBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { it.setHasAlpha(false) }
            bitmapOptions.inBitmap = reusableBitmap
            srcRect.set(0, 0, width, height)
            updateDestRect()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to create reusable bitmap: ${e.message}")
        }
    }

    fun onSurfaceCreated(holder: SurfaceHolder) {
        activeSurfaceHolder = holder
        activeSurface = holder.surface
        applyFrameRateToSurface()
    }

    fun onSurfaceChanged(holder: SurfaceHolder, width: Int, height: Int) {
        activeSurfaceHolder = holder
        activeSurface = holder.surface
        surfaceWidth = width
        surfaceHeight = height
        updateDestRect()
        applyFrameRateToSurface()
    }

    fun onSurfaceDestroyed() {
        activeSurfaceHolder = null
        activeSurface = null
        if (isRunning.get() && glEnhancer != null) {
            lock.withLock {
                pendingSurfaceCleanup = true
                frameCondition.signalAll()
                val deadline = System.nanoTime() + 150_000_000L
                while (pendingSurfaceCleanup && isRunning.get()) {
                    val remaining = deadline - System.nanoTime()
                    if (remaining <= 0L) break
                    try {
                        surfaceCleanupCondition.awaitNanos(remaining)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
                pendingSurfaceCleanup = false
            }
        }
    }

    private fun applyFrameRateToSurface() {
        val surface = activeSurface ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && surface.isValid) {
            try {
                surface.setFrameRate(
                    targetFps.toFloat(),
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
                )
                Log.d(TAG, "Set surface frame rate to $targetFps fps")
            } catch (e: Throwable) {
                Log.w(TAG, "surface.setFrameRate failed: ${e.message}")
            }
        }
    }

    private fun updateDestRect() {
        val sw = surfaceWidth
        val sh = surfaceHeight
        val fw = frameWidth
        val fh = frameHeight
        if (sw <= 0 || sh <= 0 || fw <= 0 || fh <= 0) return

        val viewAspect = sw.toFloat() / sh.toFloat()
        val cfg = enhancementConfig
        val frameAspect = if (cfg.enabled && cfg.forceAspect43) {
            4f / 3f
        } else {
            fw.toFloat() / fh.toFloat()
        }

        when (scaleMode) {
            ScaleMode.FIT -> {
                if (viewAspect > frameAspect) {
                    // Pillarbox (black bars left and right)
                    val targetW = (sh * frameAspect).toInt()
                    val left = (sw - targetW) / 2
                    dstRect.set(left, 0, left + targetW, sh)
                } else {
                    // Letterbox (black bars top and bottom)
                    val targetH = (sw / frameAspect).toInt()
                    val top = (sh - targetH) / 2
                    dstRect.set(0, top, sw, top + targetH)
                }
            }
            ScaleMode.FILL -> {
                if (viewAspect > frameAspect) {
                    // Crop top and bottom to fill width
                    val targetH = (sw / frameAspect).toInt()
                    val top = (sh - targetH) / 2
                    dstRect.set(0, top, sw, top + targetH)
                } else {
                    // Crop left and right to fill height
                    val targetW = (sh * frameAspect).toInt()
                    val left = (sw - targetW) / 2
                    dstRect.set(left, 0, left + targetW, sh)
                }
            }
        }
    }

    fun start() {
        if (isRunning.getAndSet(true)) return

        decodeThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
            decodeLoop()
        }, "MjpegDecodeThread").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun stop() {
        isRunning.set(false)
        lock.withLock {
            frameCondition.signalAll()
        }
        try {
            decodeThread?.join(500)
        } catch (_: InterruptedException) {
        }
        decodeThread = null
    }

    /**
     * Called directly from UVC onFrame callback with incoming MJPEG frame.
     * ZERO per-frame heap allocations.
     */
    private var lastBadFrameLog = 0L

    fun onNewFrame(byteBuffer: ByteBuffer) {
        val length = byteBuffer.remaining()
        val targetBuf = writeBuffer
        if (length <= 0 || length != frameWidth * frameHeight * 4 || length > targetBuf.capacity) {
            droppedFramesCounter.incrementAndGet()
            val now = System.currentTimeMillis()
            if (now - lastBadFrameLog > 1000) {
                lastBadFrameLog = now
                Log.w(TAG, "Dropped frame: got $length bytes, expected ${frameWidth * frameHeight * 4}")
            }
            return
        }

        byteBuffer.get(targetBuf.data, 0, length)
        targetBuf.length = length
        targetBuf.timestampMs = System.currentTimeMillis()

        // Flip write buffer to other pre-allocated buffer
        writeBuffer = if (writeBuffer === bufferA) bufferB else bufferA

        // Latest frame handoff - drop any frame that was still waiting in queue
        val prev = latestFrame.getAndSet(targetBuf)
        if (prev != null) {
            droppedFramesCounter.incrementAndGet()
        }

        // Wake up decode thread immediately
        lock.withLock {
            frameCondition.signal()
        }
    }

    private fun decodeLoop() {
        lastFpsTimestamp = System.currentTimeMillis()
        try {
            while (isRunning.get()) {
                var frame: FrameBuffer? = null

                if (pendingSurfaceCleanup) {
                    glEnhancer?.releaseSurface()
                    lock.withLock {
                        pendingSurfaceCleanup = false
                        surfaceCleanupCondition.signalAll()
                    }
                }

                lock.withLock {
                    frame = latestFrame.getAndSet(null)
                    if (frame == null && isRunning.get() && !pendingSurfaceCleanup) {
                        try {
                            frameCondition.await()
                        } catch (_: InterruptedException) {
                            return
                        }
                        frame = latestFrame.getAndSet(null)
                    }
                }

                if (pendingSurfaceCleanup) {
                    glEnhancer?.releaseSurface()
                    lock.withLock {
                        pendingSurfaceCleanup = false
                        surfaceCleanupCondition.signalAll()
                    }
                }

                if (frame != null && isRunning.get()) {
                    processAndRenderFrame(frame!!)
                }
            }
        } finally {
            glEnhancer?.releaseAll()
            glEnhancer = null
            lock.withLock {
                pendingSurfaceCleanup = false
                surfaceCleanupCondition.signalAll()
            }
        }
    }

    private fun processAndRenderFrame(frame: FrameBuffer) {
        val now = System.currentTimeMillis()
        val frameTimestamp = frame.timestampMs
        val rawLen = frame.length

        // FPS tracking
        frameCountInSecond++
        if (now - lastFpsTimestamp >= 1000) {
            val elapsed = (now - lastFpsTimestamp) / 1000f
            measuredCaptureFps = frameCountInSecond / elapsed
            frameCountInSecond = 0
            lastFpsTimestamp = now
        }

        val cfg = enhancementConfig
        val surface = activeSurface
        val sw = surfaceWidth
        val sh = surfaceHeight
        updateDestRect()

        var renderedViaGl = false
        val renderStart = System.currentTimeMillis()

        if (cfg.enabled && !glFallbackFailed && surface != null && surface.isValid && sw > 0 && sh > 0 &&
            rawLen == frameWidth * frameHeight * 4 && frame.capacity >= rawLen
        ) {
            val enhancer = glEnhancer ?: GlVideoEnhancer().also { glEnhancer = it }
            renderedViaGl = enhancer.renderFrame(
                rgbxBuffer = frame.byteBuffer,
                width = frameWidth,
                height = frameHeight,
                surface = surface,
                surfaceWidth = sw,
                surfaceHeight = sh,
                dstRect = dstRect,
                config = cfg
            )
            if (!renderedViaGl) {
                glFallbackFailed = true
                glEnhancer?.releaseAll()
                glEnhancer = null
            }
        } else if (!cfg.enabled && glEnhancer != null) {
            // Free GPU resources promptly when enhancement is disabled
            glEnhancer?.releaseAll()
            glEnhancer = null
        }

        if (!renderedViaGl || frameSnapshotEnabled.get()) {
            // Original CPU-Bitmap + Hardware-Canvas output path (or non-blocking encoder snapshot copy)
            var decoded: Bitmap? = null
            val bmp = reusableBitmap
            if (bmp != null && !bmp.isRecycled && bmp.width == frameWidth && bmp.height == frameHeight &&
                rawLen == frameWidth * frameHeight * 4 && frame.capacity >= rawLen
            ) {
                try {
                    frame.byteBuffer.rewind()
                    bmp.copyPixelsFromBuffer(frame.byteBuffer)
                    decoded = bmp
                } catch (e: Throwable) {
                    Log.w(TAG, "copyPixelsFromBuffer failed: ${e.message}")
                }
            }
            if (decoded != null && frameSnapshotEnabled.get()) {
                synchronized(snapshotLock) {
                    var snap = snapshotBitmap
                    if (snap == null || snap.isRecycled || snap.width != frameWidth || snap.height != frameHeight) {
                        snap?.recycle()
                        snap = Bitmap.createBitmap(frameWidth, frameHeight, Bitmap.Config.ARGB_8888)
                        snapshotBitmap = snap
                    }
                    try {
                        frame.byteBuffer.rewind()
                        snap.copyPixelsFromBuffer(frame.byteBuffer)
                    } catch (_: Throwable) {
                    }
                }
            }
            if (!renderedViaGl && decoded != null && surface != null && surface.isValid) {
                renderToSurface(decoded, surface)
            }
        }

        val renderEnd = System.currentTimeMillis()
        lastDecodeDuration = renderEnd - renderStart
        lastFrameAge = renderEnd - frameTimestamp

        // Push stats update periodically (every 250ms)
        if (now - lastStatsPushTimestamp >= 250) {
            lastStatsPushTimestamp = now
            onStatsUpdated(
                PlayerStats(
                    captureFps = measuredCaptureFps,
                    negotiatedFps = negotiatedFps,
                    requestedFps = requestedFps,
                    decodeTimeMs = lastDecodeDuration,
                    frameAgeMs = lastFrameAge,
                    droppedFrames = droppedFramesCounter.get(),
                    enhancementSummary = if (cfg.enabled && !glFallbackFailed) cfg.summary() else ""
                )
            )
        }
    }

    private fun renderToSurface(bitmap: Bitmap, surface: Surface) {
        if (!surface.isValid) return

        var canvas: android.graphics.Canvas? = null
        try {
            canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    surface.lockHardwareCanvas()
                } catch (_: Throwable) {
                    try {
                        surface.lockCanvas(null)
                    } catch (_: Throwable) {
                        null
                    }
                }
            } else {
                try {
                    surface.lockCanvas(null)
                } catch (_: Throwable) {
                    null
                }
            }

            if (canvas != null) {
                // Clear letterbox / background
                canvas.drawColor(Color.BLACK, PorterDuff.Mode.SRC)
                canvas.drawBitmap(bitmap, srcRect, dstRect, paint)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Canvas rendering failed: ${e.message}")
        } finally {
            if (canvas != null) {
                try {
                    surface.unlockCanvasAndPost(canvas)
                } catch (e: Throwable) {
                    Log.w(TAG, "unlockCanvasAndPost failed: ${e.message}")
                }
            }
        }
    }

    fun release() {
        stop()
        synchronized(snapshotLock) {
            snapshotBitmap?.recycle()
            snapshotBitmap = null
        }
        reusableBitmap?.recycle()
        reusableBitmap = null
    }
}
