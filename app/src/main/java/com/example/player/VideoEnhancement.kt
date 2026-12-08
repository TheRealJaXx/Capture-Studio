package com.example.player

import android.graphics.Rect
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

enum class UpscaleMode(
    val label: String,
    val scaleFactor: Int,
    val subtitle: String
) {
    NATIVE("Native", 1, "1x Original"),
    BICUBIC_2X("2x", 2, "2x Bicubic"),
    BICUBIC_3X("3x", 3, "3x Bicubic")
}

data class VideoEnhancementConfig(
    val enabled: Boolean = false,
    val noiseReduction: Float = 0.35f,
    val temporalDenoise: Boolean = true,
    val sharpening: Float = 0.40f,
    val upscaleMode: UpscaleMode = UpscaleMode.BICUBIC_2X,
    val forceAspect43: Boolean = false
) {
    fun summary(): String {
        if (!enabled) return "Off"
        val parts = mutableListOf<String>()
        parts += upscaleMode.label
        if (noiseReduction > 0.005f) parts += "NR ${(noiseReduction * 100).toInt()}%"
        if (sharpening > 0.005f) parts += "Sharp ${(sharpening * 100).toInt()}%"
        if (forceAspect43) parts += "4:3"
        return parts.joinToString(" · ")
    }
}

/**
 * Pure helper to compute capped GPU intermediate upscale dimensions while preserving aspect ratio
 * and avoiding excessive VRAM/ALU usage on budget Android GPUs (e.g. Mali-G52 MC2).
 */
internal fun computeUpscaleDimensions(
    srcWidth: Int,
    srcHeight: Int,
    scaleFactor: Int,
    maxDimension: Int = 2048
): Pair<Int, Int> {
    if (srcWidth <= 0 || srcHeight <= 0 || scaleFactor <= 1) return srcWidth to srcHeight
    val rawW = srcWidth * scaleFactor
    val rawH = srcHeight * scaleFactor
    val maxRaw = maxOf(rawW, rawH)
    return if (maxRaw <= maxDimension) {
        rawW to rawH
    } else {
        val ratio = maxDimension.toFloat() / maxRaw.toFloat()
        (rawW * ratio).toInt().coerceAtLeast(srcWidth) to
            (rawH * ratio).toInt().coerceAtLeast(srcHeight)
    }
}

/**
 * Lightweight OpenGL ES 2.0 real-time SD video enhancement renderer.
 * Runs exclusively on MjpegPlayer's decode thread and renders directly onto the SurfaceView's Surface.
 *
 * Pipeline (zero per-frame heap allocations):
 * 1) Upload incoming RGBX ByteBuffer directly to ping-pong GL_RGBA texture (no CPU Bitmap copy).
 * 2) Optional Pass 1 (at native SD resolution): edge-preserving Rec.601 spatial + motion-adaptive
 *    temporal denoising, followed by halo-free CAS-clamped adaptive sharpening. Skipped if both sliders are 0.
 * 3) Optional Pass 2 (for 2x / 3x Upscale): Fast 4-fetch hardware-bilinear Bicubic GPU scaling into
 *    a reusable capped FBO texture. Skipped if UpscaleMode.NATIVE is selected.
 * 4) Screen Present Pass: Blits to exact aspect-preserving dstRect (preserving 4:3 content & FIT/FILL).
 */
class GlVideoEnhancer {

    companion object {
        private const val TAG = "GlVideoEnhancer"
        private const val MAX_UPSCALE_DIMENSION = 2048

        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying highp vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = aTexCoord;
            }
        """

        // Pass 1: Rec.601 edge-aware spatial + motion-adaptive temporal denoise + halo-free clamped sharpen
        private const val ENHANCE_FRAGMENT_SHADER = """
            precision mediump float;
            varying highp vec2 vTexCoord;
            uniform sampler2D uCurrentTex;
            uniform sampler2D uPrevTex;
            uniform highp vec2 uTexelSize;
            uniform float uNoiseStrength;
            uniform float uSharpStrength;
            uniform float uUseTemporal;

            float luma601(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            void main() {
                vec3 center = texture2D(uCurrentTex, vTexCoord).rgb;
                vec3 denoised = center;

                if (uNoiseStrength > 0.005) {
                    vec3 n = texture2D(uCurrentTex, vTexCoord + vec2(0.0, -uTexelSize.y)).rgb;
                    vec3 s = texture2D(uCurrentTex, vTexCoord + vec2(0.0,  uTexelSize.y)).rgb;
                    vec3 w = texture2D(uCurrentTex, vTexCoord + vec2(-uTexelSize.x, 0.0)).rgb;
                    vec3 e = texture2D(uCurrentTex, vTexCoord + vec2( uTexelSize.x, 0.0)).rgb;

                    float yc = luma601(center);
                    float thresh = mix(0.03, 0.16, uNoiseStrength);
                    float wn = exp(-abs(luma601(n) - yc) / thresh);
                    float ws = exp(-abs(luma601(s) - yc) / thresh);
                    float ww = exp(-abs(luma601(w) - yc) / thresh);
                    float we = exp(-abs(luma601(e) - yc) / thresh);
                    float wSum = 1.0 + wn + ws + ww + we;

                    vec3 spatial = (center + n * wn + s * ws + w * ww + e * we) / wSum;
                    float spatialLuma = mix(yc, luma601(spatial), 0.55 * uNoiseStrength);
                    vec3 chromaFiltered = mix(center, spatial, 0.85 * uNoiseStrength);
                    float cfLuma = luma601(chromaFiltered);
                    denoised = clamp(chromaFiltered + (spatialLuma - cfLuma), 0.0, 1.0);

                    if (uUseTemporal > 0.5) {
                        vec3 prev = texture2D(uPrevTex, vTexCoord).rgb;
                        vec3 diff = abs(denoised - prev);
                        float motion = max(diff.r, max(diff.g, diff.b));
                        float staticMask = 1.0 - smoothstep(0.03, 0.12, motion);
                        float tAlpha = 0.28 * uNoiseStrength * staticMask;
                        denoised = mix(denoised, prev, tAlpha);
                    }
                }

                vec3 result = denoised;
                if (uSharpStrength > 0.005) {
                    vec3 n = texture2D(uCurrentTex, vTexCoord + vec2(0.0, -uTexelSize.y)).rgb;
                    vec3 s = texture2D(uCurrentTex, vTexCoord + vec2(0.0,  uTexelSize.y)).rgb;
                    vec3 w = texture2D(uCurrentTex, vTexCoord + vec2(-uTexelSize.x, 0.0)).rgb;
                    vec3 e = texture2D(uCurrentTex, vTexCoord + vec2( uTexelSize.x, 0.0)).rgb;

                    float yc = luma601(denoised);
                    float yn = luma601(n);
                    float ys = luma601(s);
                    float yw = luma601(w);
                    float ye = luma601(e);

                    float avgY = 0.25 * (yn + ys + yw + ye);
                    float minY = min(yc, min(min(yn, ys), min(yw, ye)));
                    float maxY = max(yc, max(max(yn, ys), max(yw, ye)));

                    float detail = yc - avgY;
                    float coring = smoothstep(0.008, 0.03, abs(detail));
                    float targetY = yc + detail * (uSharpStrength * 1.45) * coring;
                    targetY = clamp(targetY, minY, maxY);
                    result = clamp(denoised + (targetY - yc), 0.0, 1.0);
                }

                gl_FragColor = vec4(result, 1.0);
            }
        """

        // Fast 4-tap hardware-bilinear GPU Bicubic interpolation
        private const val BICUBIC_FRAGMENT_SHADER = """
            precision mediump float;
            varying highp vec2 vTexCoord;
            uniform sampler2D uTexture;
            uniform highp vec2 uTexSize;

            vec4 cubicWeights(float v) {
                vec4 n = vec4(1.0, 2.0, 3.0, 4.0) - v;
                vec4 s = n * n * n;
                float x = s.x;
                float y = s.y - 4.0 * s.x;
                float z = s.z - 4.0 * s.y + 6.0 * s.x;
                float w = 6.0 - x - y - z;
                return vec4(x, y, z, w) * 0.16666667;
            }

            void main() {
                highp vec2 invTexSize = 1.0 / uTexSize;
                highp vec2 coords = vTexCoord * uTexSize - 0.5;
                highp vec2 fxy = fract(coords);
                coords -= fxy;

                vec4 xcubic = cubicWeights(fxy.x);
                vec4 ycubic = cubicWeights(fxy.y);

                highp vec4 c = vec4(coords.x - 0.5, coords.x + 1.5, coords.y - 0.5, coords.y + 1.5);
                vec4 s = vec4(xcubic.xz + xcubic.yw, ycubic.xz + ycubic.yw);
                highp vec4 offset = c + vec4(xcubic.yw, ycubic.yw) / s;
                offset *= invTexSize.xxyy;

                vec3 sample0 = texture2D(uTexture, offset.xz).rgb;
                vec3 sample1 = texture2D(uTexture, offset.yz).rgb;
                vec3 sample2 = texture2D(uTexture, offset.xw).rgb;
                vec3 sample3 = texture2D(uTexture, offset.yw).rgb;

                float sx = s.x / (s.x + s.y);
                float sy = s.z / (s.z + s.w);

                vec3 color = mix(
                    mix(sample3, sample2, sx),
                    mix(sample1, sample0, sx),
                    sy
                );
                gl_FragColor = vec4(color, 1.0);
            }
        """

        // Direct textured blit pass
        private const val BLIT_FRAGMENT_SHADER = """
            precision mediump float;
            varying highp vec2 vTexCoord;
            uniform sampler2D uTexture;
            void main() {
                gl_FragColor = vec4(texture2D(uTexture, vTexCoord).rgb, 1.0);
            }
        """
    }

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var boundSurface: Surface? = null

    private var enhanceProgram = 0
    private var enhancePosLoc = -1
    private var enhanceTexLoc = -1
    private var enhanceCurrTexUniform = -1
    private var enhancePrevTexUniform = -1
    private var enhanceTexelUniform = -1
    private var enhanceNoiseUniform = -1
    private var enhanceSharpUniform = -1
    private var enhanceTemporalUniform = -1

    private var bicubicProgram = 0
    private var bicubicPosLoc = -1
    private var bicubicTexLoc = -1
    private var bicubicTexUniform = -1
    private var bicubicTexSizeUniform = -1

    private var blitProgram = 0
    private var blitPosLoc = -1
    private var blitTexLoc = -1
    private var blitTexUniform = -1

    // Pre-allocated reusable geometry buffers (zero per-frame allocations)
    private val quadPosBuffer: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        .apply { position(0) }

    // Identity UV buffer for FBO-to-FBO passes (preserves top=0.0 row ordering)
    private val fboTexCoordBuffer: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
        .apply { position(0) }

    // Vertically flipped UV buffer for final Surface blit (top of image -> y=+1)
    private val screenTexCoordBuffer: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
        .apply { position(0) }

    // Ping-pong input textures
    private var inputTexA = 0
    private var inputTexB = 0
    private var useTexAAsCurrent = true
    private var hasValidPrevFrame = false
    private var texWidth = 0
    private var texHeight = 0

    // Reusable FBOs and textures for Pass 1 (enhance) and Pass 2 (upscale)
    private var enhanceFbo = 0
    private var enhanceFboTex = 0
    private var enhanceFboW = 0
    private var enhanceFboH = 0

    private var upscaleFbo = 0
    private var upscaleFboTex = 0
    private var upscaleFboW = 0
    private var upscaleFboH = 0

    private var maxGpuTextureSize = MAX_UPSCALE_DIMENSION
    private var glInitialized = false
    private var glBroken = false

    fun renderFrame(
        rgbxBuffer: ByteBuffer,
        width: Int,
        height: Int,
        surface: Surface,
        surfaceWidth: Int,
        surfaceHeight: Int,
        dstRect: Rect,
        config: VideoEnhancementConfig
    ): Boolean {
        if (glBroken || width <= 0 || height <= 0 || surfaceWidth <= 0 || surfaceHeight <= 0 || !surface.isValid) {
            return false
        }

        if (!ensureContextAndSurface(surface)) {
            return false
        }

        return try {
            ensureInputTextures(width, height)

            val currTex = if (useTexAAsCurrent) inputTexA else inputTexB
            val prevTex = if (useTexAAsCurrent) inputTexB else inputTexA

            // Upload raw RGBX buffer directly to GPU texture (zero CPU Bitmap copy)
            rgbxBuffer.rewind()
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, currTex)
            GLES20.glTexSubImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                0,
                0,
                width,
                height,
                GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE,
                rgbxBuffer
            )

            var activeTex = currTex
            var activeW = width
            var activeH = height

            // Pass 1: Denoise + Halo-Free Sharpen at source SD resolution
            val needsFilterPass = config.noiseReduction > 0.005f || config.sharpening > 0.005f
            if (needsFilterPass) {
                ensureEnhanceFbo(width, height)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, enhanceFbo)
                GLES20.glViewport(0, 0, width, height)

                GLES20.glUseProgram(enhanceProgram)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, currTex)
                GLES20.glUniform1i(enhanceCurrTexUniform, 0)

                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, prevTex)
                GLES20.glUniform1i(enhancePrevTexUniform, 1)

                GLES20.glUniform2f(enhanceTexelUniform, 1f / width.toFloat(), 1f / height.toFloat())
                GLES20.glUniform1f(enhanceNoiseUniform, config.noiseReduction.coerceIn(0f, 1f))
                GLES20.glUniform1f(enhanceSharpUniform, config.sharpening.coerceIn(0f, 1f))
                GLES20.glUniform1f(
                    enhanceTemporalUniform,
                    if (config.temporalDenoise && hasValidPrevFrame) 1f else 0f
                )

                drawQuad(enhancePosLoc, enhanceTexLoc, fboTexCoordBuffer)
                activeTex = enhanceFboTex
            }

            // Pass 2: GPU Bicubic Upscaling (2x / 3x) into reusable capped FBO
            if (config.upscaleMode.scaleFactor > 1) {
                val cap = minOf(MAX_UPSCALE_DIMENSION, maxGpuTextureSize)
                val (upW, upH) = computeUpscaleDimensions(
                    srcWidth = activeW,
                    srcHeight = activeH,
                    scaleFactor = config.upscaleMode.scaleFactor,
                    maxDimension = cap
                )
                if (upW > activeW || upH > activeH) {
                    ensureUpscaleFbo(upW, upH)
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, upscaleFbo)
                    GLES20.glViewport(0, 0, upW, upH)

                    GLES20.glUseProgram(bicubicProgram)
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, activeTex)
                    GLES20.glUniform1i(bicubicTexUniform, 0)
                    GLES20.glUniform2f(bicubicTexSizeUniform, activeW.toFloat(), activeH.toFloat())

                    drawQuad(bicubicPosLoc, bicubicTexLoc, fboTexCoordBuffer)
                    activeTex = upscaleFboTex
                    activeW = upW
                    activeH = upH
                }
            }

            // Pass 3: Present to SurfaceView preserving aspect ratio (dstRect) & black pillarbox/letterbox
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            val vpWidth = dstRect.width().coerceAtLeast(1)
            val vpHeight = dstRect.height().coerceAtLeast(1)
            val vpX = dstRect.left
            val vpY = surfaceHeight - dstRect.bottom
            GLES20.glViewport(vpX, vpY, vpWidth, vpHeight)

            GLES20.glUseProgram(blitProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, activeTex)
            GLES20.glUniform1i(blitTexUniform, 0)
            drawQuad(blitPosLoc, blitTexLoc, screenTexCoordBuffer)

            val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            if (!swapped) {
                val err = EGL14.eglGetError()
                Log.w(TAG, "eglSwapBuffers failed: 0x${Integer.toHexString(err)}")
                if (err == EGL14.EGL_BAD_SURFACE || err == EGL14.EGL_CONTEXT_LOST) {
                    releaseSurface()
                }
                return false
            }

            useTexAAsCurrent = !useTexAAsCurrent
            hasValidPrevFrame = true
            true
        } catch (t: Throwable) {
            Log.e(TAG, "GL rendering error, falling back to Canvas: ${t.message}", t)
            glBroken = true
            releaseAll()
            false
        }
    }

    private fun drawQuad(posLoc: Int, texLoc: Int, texCoordBuf: FloatBuffer) {
        quadPosBuffer.position(0)
        texCoordBuf.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, quadPosBuffer)
        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, texCoordBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)
    }

    private fun ensureContextAndSurface(surface: Surface): Boolean {
        if (!glInitialized) {
            if (!initEglContext()) {
                glBroken = true
                return false
            }
        }

        if (boundSurface !== surface || eglSurface == EGL14.EGL_NO_SURFACE) {
            releaseSurface()
            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, surfaceAttribs, 0)
            if (eglSurface == null || eglSurface == EGL14.EGL_NO_SURFACE) {
                val err = EGL14.eglGetError()
                Log.e(TAG, "eglCreateWindowSurface failed: 0x${Integer.toHexString(err)}")
                eglSurface = EGL14.EGL_NO_SURFACE
                glBroken = true
                return false
            }
            boundSurface = surface
        }

        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            val err = EGL14.eglGetError()
            Log.e(TAG, "eglMakeCurrent failed: 0x${Integer.toHexString(err)}")
            glBroken = true
            return false
        }

        if (enhanceProgram == 0) {
            if (!initShaders()) {
                glBroken = true
                return false
            }
        }
        return true
    }

    private fun initEglContext(): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false

        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            return false
        }

        val configAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
            numConfigs[0] <= 0 || configs[0] == null
        ) {
            return false
        }
        eglConfig = configs[0]

        val ctxAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
            EGL14.EGL_NONE
        )
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (eglContext == null || eglContext == EGL14.EGL_NO_CONTEXT) {
            return false
        }
        glInitialized = true
        return true
    }

    private fun initShaders(): Boolean {
        val maxSize = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxSize, 0)
        if (maxSize[0] > 0) {
            maxGpuTextureSize = maxSize[0]
        }

        enhanceProgram = buildProgram(VERTEX_SHADER, ENHANCE_FRAGMENT_SHADER)
        bicubicProgram = buildProgram(VERTEX_SHADER, BICUBIC_FRAGMENT_SHADER)
        blitProgram = buildProgram(VERTEX_SHADER, BLIT_FRAGMENT_SHADER)
        if (enhanceProgram == 0 || bicubicProgram == 0 || blitProgram == 0) {
            return false
        }

        enhancePosLoc = GLES20.glGetAttribLocation(enhanceProgram, "aPosition")
        enhanceTexLoc = GLES20.glGetAttribLocation(enhanceProgram, "aTexCoord")
        enhanceCurrTexUniform = GLES20.glGetUniformLocation(enhanceProgram, "uCurrentTex")
        enhancePrevTexUniform = GLES20.glGetUniformLocation(enhanceProgram, "uPrevTex")
        enhanceTexelUniform = GLES20.glGetUniformLocation(enhanceProgram, "uTexelSize")
        enhanceNoiseUniform = GLES20.glGetUniformLocation(enhanceProgram, "uNoiseStrength")
        enhanceSharpUniform = GLES20.glGetUniformLocation(enhanceProgram, "uSharpStrength")
        enhanceTemporalUniform = GLES20.glGetUniformLocation(enhanceProgram, "uUseTemporal")

        bicubicPosLoc = GLES20.glGetAttribLocation(bicubicProgram, "aPosition")
        bicubicTexLoc = GLES20.glGetAttribLocation(bicubicProgram, "aTexCoord")
        bicubicTexUniform = GLES20.glGetUniformLocation(bicubicProgram, "uTexture")
        bicubicTexSizeUniform = GLES20.glGetUniformLocation(bicubicProgram, "uTexSize")

        blitPosLoc = GLES20.glGetAttribLocation(blitProgram, "aPosition")
        blitTexLoc = GLES20.glGetAttribLocation(blitProgram, "aTexCoord")
        blitTexUniform = GLES20.glGetUniformLocation(blitProgram, "uTexture")
        return true
    }

    private fun ensureInputTextures(width: Int, height: Int) {
        if (texWidth == width && texHeight == height && inputTexA != 0 && inputTexB != 0) return

        deleteTexture(inputTexA)
        deleteTexture(inputTexB)
        inputTexA = createRgbaTexture(width, height)
        inputTexB = createRgbaTexture(width, height)
        texWidth = width
        texHeight = height
        useTexAAsCurrent = true
        hasValidPrevFrame = false
    }

    private fun ensureEnhanceFbo(width: Int, height: Int) {
        if (enhanceFbo != 0 && enhanceFboW == width && enhanceFboH == height) return

        deleteFbo(enhanceFbo, enhanceFboTex)
        val res = createFbo(width, height)
        enhanceFbo = res.first
        enhanceFboTex = res.second
        enhanceFboW = width
        enhanceFboH = height
    }

    private fun ensureUpscaleFbo(width: Int, height: Int) {
        if (upscaleFbo != 0 && upscaleFboW == width && upscaleFboH == height) return

        deleteFbo(upscaleFbo, upscaleFboTex)
        val res = createFbo(width, height)
        upscaleFbo = res.first
        upscaleFboTex = res.second
        upscaleFboW = width
        upscaleFboH = height
    }

    private fun createRgbaTexture(width: Int, height: Int): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val texId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_RGBA,
            width,
            height,
            0,
            GLES20.GL_RGBA,
            GLES20.GL_UNSIGNED_BYTE,
            null
        )
        return texId
    }

    private fun createFbo(width: Int, height: Int): Pair<Int, Int> {
        val texId = createRgbaTexture(width, height)
        val fbos = IntArray(1)
        GLES20.glGenFramebuffers(1, fbos, 0)
        val fboId = fbos[0]
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER,
            GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D,
            texId,
            0
        )
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        return fboId to texId
    }

    private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link failed: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun deleteTexture(texId: Int) {
        if (texId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
        }
    }

    private fun deleteFbo(fboId: Int, texId: Int) {
        if (fboId != 0) {
            GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
        }
        deleteTexture(texId)
    }

    fun releaseSurface() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                eglDisplay,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_CONTEXT
            )
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                eglSurface = EGL14.EGL_NO_SURFACE
            }
        }
        boundSurface = null
    }

    fun releaseAll() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            if (eglSurface != EGL14.EGL_NO_SURFACE && eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
            }
            deleteTexture(inputTexA)
            deleteTexture(inputTexB)
            inputTexA = 0
            inputTexB = 0
            texWidth = 0
            texHeight = 0
            hasValidPrevFrame = false

            deleteFbo(enhanceFbo, enhanceFboTex)
            enhanceFbo = 0
            enhanceFboTex = 0
            enhanceFboW = 0
            enhanceFboH = 0

            deleteFbo(upscaleFbo, upscaleFboTex)
            upscaleFbo = 0
            upscaleFboTex = 0
            upscaleFboW = 0
            upscaleFboH = 0

            if (enhanceProgram != 0) {
                GLES20.glDeleteProgram(enhanceProgram)
                enhanceProgram = 0
            }
            if (bicubicProgram != 0) {
                GLES20.glDeleteProgram(bicubicProgram)
                bicubicProgram = 0
            }
            if (blitProgram != 0) {
                GLES20.glDeleteProgram(blitProgram)
                blitProgram = 0
            }

            releaseSurface()

            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
        eglConfig = null
        glInitialized = false
    }
}
