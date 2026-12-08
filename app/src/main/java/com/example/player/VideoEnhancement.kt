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
    BICUBIC_2X("2x", 2, "2x GPU Scale"),
    BICUBIC_3X("3x", 3, "3x GPU Scale")
}

enum class UpscalerAlgorithm(
    val label: String,
    val subtitle: String
) {
    BICUBIC("Bicubic", "Smooth"),
    CATMULL_ROM("Catmull-Rom", "Crisp Cubic"),
    FSR_EASU("FSR EASU", "Edge-Adaptive"),
    LANCZOS2("Lanczos2", "Anti-Ring Sharp")
}

enum class ColorGradePreset(
    val label: String,
    val subtitle: String
) {
    NATURAL("Natural", "Neutral"),
    SONY_PVM("Sony PVM", "Studio Calibrated"),
    CRT_TRINITRON("Trinitron", "Warm CRT"),
    PS2_VIVID("PS2 Vivid", "Clear & Punchy"),
    NTSC_ARCADE("Arcade RGB", "High Contrast")
}

data class VideoEnhancementConfig(
    val enabled: Boolean = false,
    val noiseReduction: Float = 0.35f,
    val temporalDenoise: Boolean = true,
    val sharpening: Float = 0.40f,
    val upscaleMode: UpscaleMode = UpscaleMode.BICUBIC_2X,
    val forceAspect43: Boolean = false,
    val upscalerAlgorithm: UpscalerAlgorithm = UpscalerAlgorithm.FSR_EASU,
    val compositeCleanup: Float = 0.35f,
    val debanding: Float = 0.25f,
    val colorGradePreset: ColorGradePreset = ColorGradePreset.SONY_PVM,
    val blackLevelExpand: Float = 0.45f,
    val contrast: Float = 1.08f,
    val vibrance: Float = 0.25f,
    val warmth: Float = 0.0f, // -1.0 (cool) .. +1.0 (warm)
    val scanlines: Float = 0.0f
) {
    fun summary(): String {
        if (!enabled) return "Off"
        val parts = mutableListOf<String>()
        if (upscaleMode.scaleFactor > 1) {
            parts += "${upscaleMode.label} ${upscalerAlgorithm.label}"
        } else {
            parts += upscaleMode.label
        }
        if (colorGradePreset != ColorGradePreset.NATURAL) {
            parts += colorGradePreset.label
        }
        if (noiseReduction > 0.005f) parts += "NR ${(noiseReduction * 100).toInt()}%"
        if (sharpening > 0.005f) parts += "Sharp ${(sharpening * 100).toInt()}%"
        if (forceAspect43) parts += "4:3"
        return parts.joinToString(" · ")
    }
}

/**
 * Applies curated analogue colour grading and signal cleanup values for a chosen preset
 * while preserving the user's current master enable, scale factor, upscaler algorithm, and 4:3 lock.
 */
fun applyColorGradePreset(
    current: VideoEnhancementConfig,
    preset: ColorGradePreset
): VideoEnhancementConfig {
    return when (preset) {
        ColorGradePreset.NATURAL -> current.copy(
            colorGradePreset = preset,
            blackLevelExpand = 0.0f,
            contrast = 1.0f,
            vibrance = 0.0f,
            warmth = 0.0f,
            compositeCleanup = 0.20f,
            debanding = 0.15f,
            scanlines = 0.0f
        )
        ColorGradePreset.SONY_PVM -> current.copy(
            colorGradePreset = preset,
            blackLevelExpand = 0.45f,
            contrast = 1.08f,
            vibrance = 0.25f,
            warmth = 0.0f,
            compositeCleanup = 0.35f,
            debanding = 0.25f
        )
        ColorGradePreset.CRT_TRINITRON -> current.copy(
            colorGradePreset = preset,
            blackLevelExpand = 0.50f,
            contrast = 1.12f,
            vibrance = 0.35f,
            warmth = 0.22f,
            compositeCleanup = 0.40f,
            debanding = 0.30f
        )
        ColorGradePreset.PS2_VIVID -> current.copy(
            colorGradePreset = preset,
            blackLevelExpand = 0.65f,
            contrast = 1.15f,
            vibrance = 0.45f,
            warmth = 0.05f,
            compositeCleanup = 0.45f,
            debanding = 0.35f
        )
        ColorGradePreset.NTSC_ARCADE -> current.copy(
            colorGradePreset = preset,
            blackLevelExpand = 0.55f,
            contrast = 1.20f,
            vibrance = 0.55f,
            warmth = -0.05f,
            compositeCleanup = 0.30f,
            debanding = 0.20f
        )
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
 * Lightweight OpenGL ES 2.0 real-time SD video enhancement, upscaling & analogue grading renderer.
 * Runs exclusively on MjpegPlayer's decode thread and renders directly onto the SurfaceView's Surface.
 *
 * Pipeline (zero per-frame heap allocations):
 * 1) Upload incoming RGBX ByteBuffer directly to ping-pong GL_RGBA texture (no CPU Bitmap copy).
 * 2) Pass 1 (at native SD resolution): YIQ composite dot-crawl/chroma cleanup + Rec.601 spatial +
 *    motion-adaptive temporal denoising + gradient-aware debanding + CAS-clamped sharpening.
 * 3) Pass 2 (for 2x / 3x Upscale): Selectable GPU upscaler (Bicubic, Catmull-Rom, Mobile FSR EASU,
 *    or Anti-Ringing Lanczos2) into a reusable capped FBO texture.
 * 4) Pass 3 (Screen Present + Grader): Blits to exact aspect-preserving dstRect with 16-235 black-level
 *    expansion, contrast/midtone curve, perceptual vibrance, phosphor warmth, and display-res scanlines.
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

        // Pass 1: Composite YIQ chroma cleanup + spatial/temporal denoise + deband + halo-free sharpen
        private const val ENHANCE_FRAGMENT_SHADER = """
            precision mediump float;
            varying highp vec2 vTexCoord;
            uniform sampler2D uCurrentTex;
            uniform sampler2D uPrevTex;
            uniform highp vec2 uTexelSize;
            uniform float uNoiseStrength;
            uniform float uSharpStrength;
            uniform float uUseTemporal;
            uniform float uCompositeCleanup;
            uniform float uDebanding;

            float luma601(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            vec3 rgb2yiq(vec3 c) {
                return vec3(
                    0.299 * c.r + 0.587 * c.g + 0.114 * c.b,
                    0.595716 * c.r - 0.274453 * c.g - 0.321263 * c.b,
                    0.211456 * c.r - 0.522591 * c.g + 0.311135 * c.b
                );
            }

            vec3 yiq2rgb(vec3 yiq) {
                return clamp(vec3(
                    yiq.x + 0.9563 * yiq.y + 0.6210 * yiq.z,
                    yiq.x - 0.2721 * yiq.y - 0.6474 * yiq.z,
                    yiq.x - 1.1070 * yiq.y + 1.7046 * yiq.z
                ), 0.0, 1.0);
            }

            void main() {
                vec3 center = texture2D(uCurrentTex, vTexCoord).rgb;
                vec3 n = texture2D(uCurrentTex, vTexCoord + vec2(0.0, -uTexelSize.y)).rgb;
                vec3 s = texture2D(uCurrentTex, vTexCoord + vec2(0.0,  uTexelSize.y)).rgb;
                vec3 w = texture2D(uCurrentTex, vTexCoord + vec2(-uTexelSize.x, 0.0)).rgb;
                vec3 e = texture2D(uCurrentTex, vTexCoord + vec2( uTexelSize.x, 0.0)).rgb;

                vec3 working = center;

                // 1A. Composite video YIQ chroma comb / dot-crawl & rainbow reduction
                if (uCompositeCleanup > 0.005) {
                    vec3 yiqC = rgb2yiq(working);
                    vec3 yiqW = rgb2yiq(w);
                    vec3 yiqE = rgb2yiq(e);
                    // Suppress horizontal subcarrier dot-crawl along smooth vertical spans while keeping sharp edges
                    float lumaEdgeH = abs(yiqW.x - yiqE.x);
                    float chromaWeight = 1.0 - smoothstep(0.06, 0.25, lumaEdgeH);
                    vec2 cleanIQ = mix(yiqC.yz, (yiqW.yz + yiqE.yz) * 0.5, 0.65 * uCompositeCleanup * chromaWeight);
                    // Attenuate false high-frequency subcarrier checkerboard luma ripples
                    float avgHorizY = 0.5 * (yiqW.x + yiqE.x);
                    float dotCrawlRipple = yiqC.x - avgHorizY;
                    float rippleMask = (1.0 - smoothstep(0.02, 0.11, abs(dotCrawlRipple))) *
                                       (1.0 - smoothstep(0.05, 0.20, abs(luma601(n) - luma601(s))));
                    float cleanY = yiqC.x - dotCrawlRipple * (0.35 * uCompositeCleanup * rippleMask);
                    working = yiq2rgb(vec3(cleanY, cleanIQ));
                }

                // 1B. Edge-preserving Rec.601 spatial + motion-adaptive temporal noise reduction
                vec3 denoised = working;
                if (uNoiseStrength > 0.005) {
                    float yc = luma601(working);
                    float thresh = mix(0.03, 0.16, uNoiseStrength);
                    float wn = exp(-abs(luma601(n) - yc) / thresh);
                    float ws = exp(-abs(luma601(s) - yc) / thresh);
                    float ww = exp(-abs(luma601(w) - yc) / thresh);
                    float we = exp(-abs(luma601(e) - yc) / thresh);
                    float wSum = 1.0 + wn + ws + ww + we;

                    vec3 spatial = (working + n * wn + s * ws + w * ww + e * we) / wSum;
                    float spatialLuma = mix(yc, luma601(spatial), 0.55 * uNoiseStrength);
                    vec3 chromaFiltered = mix(working, spatial, 0.85 * uNoiseStrength);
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

                // 1C. Gradient-aware anti-banding / smooth sky & fog debanding
                if (uDebanding > 0.005) {
                    vec3 avg4 = 0.25 * (n + s + w + e);
                    vec3 maxDiff = max(max(abs(n - denoised), abs(s - denoised)),
                                       max(abs(w - denoised), abs(e - denoised)));
                    float flatBandMask = 1.0 - smoothstep(0.008, 0.045, max(maxDiff.r, max(maxDiff.g, maxDiff.b)));
                    float grain = fract(sin(dot(vTexCoord, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
                    denoised = mix(denoised, avg4 + grain * (0.012 * uDebanding), 0.55 * uDebanding * flatBandMask);
                    denoised = clamp(denoised, 0.0, 1.0);
                }

                // 1D. Contrast-Adaptive Halo-Free Sharpening (clamped to local min/max)
                vec3 result = denoised;
                if (uSharpStrength > 0.005) {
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

        // Pass 2A: Fast 4-tap hardware-bilinear B-Spline Bicubic interpolation (ultra-smooth)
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

        // Pass 2B: Fast 5-tap Catmull-Rom Cubic Spline (Jorge Jimenez formulation)
        private const val CATMULL_ROM_FRAGMENT_SHADER = """
            precision mediump float;
            varying highp vec2 vTexCoord;
            uniform sampler2D uTexture;
            uniform highp vec2 uTexSize;

            void main() {
                highp vec2 invTexSize = 1.0 / uTexSize;
                highp vec2 samplePos = vTexCoord * uTexSize;
                highp vec2 texPos1 = floor(samplePos - 0.5) + 0.5;
                highp vec2 f = samplePos - texPos1;
                highp vec2 f2 = f * f;
                highp vec2 f3 = f2 * f;

                vec2 w0 = f2 - 0.5 * (f3 + f);
                vec2 w1 = 1.5 * f3 - 2.5 * f2 + 1.0;
                vec2 w3 = 0.5 * (f3 - f2);
                vec2 w2 = 1.0 - w0 - w1 - w3;

                vec2 w12 = w1 + w2;
                highp vec2 offset12 = w2 / max(w12, vec2(1e-4));

                highp vec2 texPos0 = (texPos1 - 1.0) * invTexSize;
                highp vec2 texPos3 = (texPos1 + 2.0) * invTexSize;
                highp vec2 texPos12 = (texPos1 + offset12) * invTexSize;

                float k0 = w12.x * w0.y;
                float k1 = w0.x * w12.y;
                float k2 = w12.x * w12.y;
                float k3 = w3.x * w12.y;
                float k4 = w12.x * w3.y;

                vec3 result = vec3(0.0);
                result += texture2D(uTexture, vec2(texPos12.x, texPos0.y)).rgb * k0;
                result += texture2D(uTexture, vec2(texPos0.x, texPos12.y)).rgb * k1;
                result += texture2D(uTexture, vec2(texPos12.x, texPos12.y)).rgb * k2;
                result += texture2D(uTexture, vec2(texPos3.x, texPos12.y)).rgb * k3;
                result += texture2D(uTexture, vec2(texPos12.x, texPos3.y)).rgb * k4;

                float norm = k0 + k1 + k2 + k3 + k4;
                gl_FragColor = vec4(clamp(result / max(norm, 1e-4), 0.0, 1.0), 1.0);
            }
        """

        // Pass 2C: Mobile AMD FSR 1.0 EASU (12-tap directional edge-adaptive spatial upsampling)
        private const val FSR_EASU_FRAGMENT_SHADER = """
            precision mediump float;
            varying highp vec2 vTexCoord;
            uniform sampler2D uTexture;
            uniform highp vec2 uTexSize;

            float fsrLuma(vec3 c) {
                return 0.5 * c.g + 0.25 * (c.r + c.b);
            }

            void easuSet(
                inout vec2 dir,
                inout float len,
                vec2 pp,
                bool biS, bool biT, bool biU, bool biV,
                float lA, float lB, float lC, float lD, float lE
            ) {
                float w = 0.0;
                if (biS) w = (1.0 - pp.x) * (1.0 - pp.y);
                if (biT) w = pp.x * (1.0 - pp.y);
                if (biU) w = (1.0 - pp.x) * pp.y;
                if (biV) w = pp.x * pp.y;

                float dc = lD - lC;
                float cb = lC - lB;
                float lenX = max(abs(dc), abs(cb));
                lenX = 1.0 / max(lenX, 1e-4);
                float dirX = lD - lB;
                dir.x += dirX * w;
                lenX = clamp(abs(dirX) * lenX, 0.0, 1.0);
                lenX *= lenX;
                len += lenX * w;

                float ec = lE - lC;
                float ca = lC - lA;
                float lenY = max(abs(ec), abs(ca));
                lenY = 1.0 / max(lenY, 1e-4);
                float dirY = lE - lA;
                dir.y += dirY * w;
                lenY = clamp(abs(dirY) * lenY, 0.0, 1.0);
                lenY *= lenY;
                len += lenY * w;
            }

            void easuTap(
                inout vec3 aC,
                inout float aW,
                vec2 off,
                vec2 dir,
                vec2 len2,
                float lob,
                float clp,
                vec3 c
            ) {
                vec2 v;
                v.x = (off.x * dir.x) + (off.y * dir.y);
                v.y = (off.x * (-dir.y)) + (off.y * dir.x);
                v *= len2;
                float d2 = dot(v, v);
                d2 = min(d2, clp);
                float wB = 0.4 * d2 - 1.0;
                float wA = lob * d2 - 1.0;
                wB *= wB;
                wA *= wA;
                wB = (25.0 / 16.0) * wB - (9.0 / 16.0);
                float w = wB * wA;
                aC += c * w;
                aW += w;
            }

            void main() {
                highp vec2 invSize = 1.0 / uTexSize;
                highp vec2 pp = vTexCoord * uTexSize - 0.5;
                highp vec2 fp = floor(pp);
                pp -= fp;

                highp vec2 p0 = (fp + 0.5) * invSize;
                // 12-tap cross pattern (b,c / e,f,g,h / i,j,k,l / n,o)
                vec3 b = texture2D(uTexture, p0 + vec2( 0.0, -1.0) * invSize).rgb;
                vec3 c = texture2D(uTexture, p0 + vec2( 1.0, -1.0) * invSize).rgb;
                vec3 e = texture2D(uTexture, p0 + vec2(-1.0,  0.0) * invSize).rgb;
                vec3 f = texture2D(uTexture, p0).rgb;
                vec3 g = texture2D(uTexture, p0 + vec2( 1.0,  0.0) * invSize).rgb;
                vec3 h = texture2D(uTexture, p0 + vec2( 2.0,  0.0) * invSize).rgb;
                vec3 i = texture2D(uTexture, p0 + vec2(-1.0,  1.0) * invSize).rgb;
                vec3 j = texture2D(uTexture, p0 + vec2( 0.0,  1.0) * invSize).rgb;
                vec3 k = texture2D(uTexture, p0 + vec2( 1.0,  1.0) * invSize).rgb;
                vec3 l = texture2D(uTexture, p0 + vec2( 2.0,  1.0) * invSize).rgb;
                vec3 n = texture2D(uTexture, p0 + vec2( 0.0,  2.0) * invSize).rgb;
                vec3 o = texture2D(uTexture, p0 + vec2( 1.0,  2.0) * invSize).rgb;

                float bL = fsrLuma(b); float cL = fsrLuma(c);
                float eL = fsrLuma(e); float fL = fsrLuma(f); float gL = fsrLuma(g); float hL = fsrLuma(h);
                float iL = fsrLuma(i); float jL = fsrLuma(j); float kL = fsrLuma(k); float lL = fsrLuma(l);
                float nL = fsrLuma(n); float oL = fsrLuma(o);

                vec2 dir = vec2(0.0);
                float len = 0.0;
                easuSet(dir, len, pp, true,  false, false, false, bL, eL, fL, gL, jL);
                easuSet(dir, len, pp, false, true,  false, false, cL, fL, gL, hL, kL);
                easuSet(dir, len, pp, false, false, true,  false, fL, iL, jL, kL, nL);
                easuSet(dir, len, pp, false, false, false, true,  gL, jL, kL, lL, oL);

                float dirR = dot(dir, dir);
                bool zro = dirR < (1.0 / 32768.0);
                dirR = 1.0 / sqrt(max(dirR, 1e-6));
                dir = zro ? vec2(1.0, 0.0) : dir * dirR;

                len = len * 0.5;
                len *= len;
                float stretch = dot(dir, dir) / max(abs(dir.x), abs(dir.y));
                vec2 len2 = vec2(1.0 + (stretch - 1.0) * len, 1.0 - 0.5 * len);
                float lob = 0.5 + ((1.0 / 4.0 - 0.04) - 0.5) * len;
                float clp = 1.0 / lob;

                vec3 min4 = min(min(f, g), min(j, k));
                vec3 max4 = max(max(f, g), max(j, k));

                vec3 aC = vec3(0.0);
                float aW = 0.0;
                easuTap(aC, aW, vec2( 0.0, -1.0) - pp, dir, len2, lob, clp, b);
                easuTap(aC, aW, vec2( 1.0, -1.0) - pp, dir, len2, lob, clp, c);
                easuTap(aC, aW, vec2(-1.0,  0.0) - pp, dir, len2, lob, clp, e);
                easuTap(aC, aW, vec2( 0.0,  0.0) - pp, dir, len2, lob, clp, f);
                easuTap(aC, aW, vec2( 1.0,  0.0) - pp, dir, len2, lob, clp, g);
                easuTap(aC, aW, vec2( 2.0,  0.0) - pp, dir, len2, lob, clp, h);
                easuTap(aC, aW, vec2(-1.0,  1.0) - pp, dir, len2, lob, clp, i);
                easuTap(aC, aW, vec2( 0.0,  1.0) - pp, dir, len2, lob, clp, j);
                easuTap(aC, aW, vec2( 1.0,  1.0) - pp, dir, len2, lob, clp, k);
                easuTap(aC, aW, vec2( 2.0,  1.0) - pp, dir, len2, lob, clp, l);
                easuTap(aC, aW, vec2( 0.0,  2.0) - pp, dir, len2, lob, clp, n);
                easuTap(aC, aW, vec2( 1.0,  2.0) - pp, dir, len2, lob, clp, o);

                vec3 outColor = clamp(aC / max(aW, 1e-4), min4, max4);
                gl_FragColor = vec4(outColor, 1.0);
            }
        """

        // Pass 2D: 16-tap Lanczos2 windowed Sinc with anti-ringing neighborhood clamping
        private const val LANCZOS2_FRAGMENT_SHADER = """
            precision mediump float;
            varying highp vec2 vTexCoord;
            uniform sampler2D uTexture;
            uniform highp vec2 uTexSize;

            float lanczos2Weight(float x) {
                float ax = abs(x);
                if (ax < 1e-4) return 1.0;
                if (ax >= 2.0) return 0.0;
                float piX = 3.14159265 * ax;
                return (sin(piX) / piX) * (sin(piX * 0.5) / (piX * 0.5));
            }

            void main() {
                highp vec2 invSize = 1.0 / uTexSize;
                highp vec2 pos = vTexCoord * uTexSize - 0.5;
                highp vec2 base = floor(pos);
                highp vec2 f = pos - base;

                vec4 wx = vec4(
                    lanczos2Weight(f.x + 1.0),
                    lanczos2Weight(f.x),
                    lanczos2Weight(f.x - 1.0),
                    lanczos2Weight(f.x - 2.0)
                );
                vec4 wy = vec4(
                    lanczos2Weight(f.y + 1.0),
                    lanczos2Weight(f.y),
                    lanczos2Weight(f.y - 1.0),
                    lanczos2Weight(f.y - 2.0)
                );

                highp vec2 uv00 = (base + 0.5) * invSize;
                vec3 s11 = texture2D(uTexture, uv00).rgb;
                vec3 s21 = texture2D(uTexture, uv00 + vec2(1.0, 0.0) * invSize).rgb;
                vec3 s12 = texture2D(uTexture, uv00 + vec2(0.0, 1.0) * invSize).rgb;
                vec3 s22 = texture2D(uTexture, uv00 + vec2(1.0, 1.0) * invSize).rgb;

                vec3 row0 = texture2D(uTexture, uv00 + vec2(-1.0, -1.0) * invSize).rgb * wx.x +
                            texture2D(uTexture, uv00 + vec2( 0.0, -1.0) * invSize).rgb * wx.y +
                            texture2D(uTexture, uv00 + vec2( 1.0, -1.0) * invSize).rgb * wx.z +
                            texture2D(uTexture, uv00 + vec2( 2.0, -1.0) * invSize).rgb * wx.w;

                vec3 row1 = texture2D(uTexture, uv00 + vec2(-1.0,  0.0) * invSize).rgb * wx.x +
                            s11 * wx.y +
                            s21 * wx.z +
                            texture2D(uTexture, uv00 + vec2( 2.0,  0.0) * invSize).rgb * wx.w;

                vec3 row2 = texture2D(uTexture, uv00 + vec2(-1.0,  1.0) * invSize).rgb * wx.x +
                            s12 * wx.y +
                            s22 * wx.z +
                            texture2D(uTexture, uv00 + vec2( 2.0,  1.0) * invSize).rgb * wx.w;

                vec3 row3 = texture2D(uTexture, uv00 + vec2(-1.0,  2.0) * invSize).rgb * wx.x +
                            texture2D(uTexture, uv00 + vec2( 0.0,  2.0) * invSize).rgb * wx.y +
                            texture2D(uTexture, uv00 + vec2( 1.0,  2.0) * invSize).rgb * wx.z +
                            texture2D(uTexture, uv00 + vec2( 2.0,  2.0) * invSize).rgb * wx.w;

                float norm = (wx.x + wx.y + wx.z + wx.w) * (wy.x + wy.y + wy.z + wy.w);
                vec3 lanczos = (row0 * wy.x + row1 * wy.y + row2 * wy.z + row3 * wy.w) / max(norm, 1e-4);

                // Anti-ringing clamp to 2x2 neighborhood min/max
                vec3 min4 = min(min(s11, s21), min(s12, s22));
                vec3 max4 = max(max(s11, s21), max(s12, s22));
                vec3 clamped = mix(lanczos, clamp(lanczos, min4, max4), 0.90);

                gl_FragColor = vec4(clamp(clamped, 0.0, 1.0), 1.0);
            }
        """

        // Pass 3: Screen Present + Zero-Overhead Analogue Color Grader & Display-Resolution Scanlines
        private const val BLIT_GRADE_FRAGMENT_SHADER = """
            precision mediump float;
            varying highp vec2 vTexCoord;
            uniform sampler2D uTexture;
            uniform float uBlackExpand;
            uniform float uContrast;
            uniform float uVibrance;
            uniform float uWarmth;
            uniform float uScanlines;
            uniform highp float uSourceHeight;
            uniform float uPresetId;

            void main() {
                vec3 c = texture2D(uTexture, vTexCoord).rgb;

                // 1. Analogue limited-range (16-235) to full-range black level expansion
                if (uBlackExpand > 0.005) {
                    float blackPoint = 0.0627 * uBlackExpand;
                    float whitePoint = 1.0 - 0.055 * uBlackExpand;
                    c = clamp((c - blackPoint) / max(whitePoint - blackPoint, 0.2), 0.0, 1.0);
                }

                // 2. Preset tonal & phosphor curve shaping
                if (uPresetId > 2.5 && uPresetId < 3.5) {
                    // PS2_VIVID: lift crushed shadow midtones slightly (gamma ~0.92) without blowing whites
                    c = mix(c, pow(max(c, vec3(0.0001)), vec3(0.91)), 0.65);
                } else if (uPresetId > 0.5 && uPresetId < 1.5) {
                    // SONY_PVM: studio D65 shadow crispness & smooth highlight rolloff
                    vec3 sCurve = c * c * (3.0 - 2.0 * c);
                    c = mix(c, sCurve, 0.14);
                } else if (uPresetId > 1.5 && uPresetId < 2.5) {
                    // CRT_TRINITRON: rich phosphor contrast curve
                    vec3 sCurve = c * c * (3.0 - 2.0 * c);
                    c = mix(c, sCurve, 0.22);
                }

                // 3. Contrast punch around perceptual midpoint
                if (abs(uContrast - 1.0) > 0.005) {
                    c = clamp((c - 0.5) * uContrast + 0.5, 0.0, 1.0);
                }

                // 4. Smart Perceptual Vibrance (boosts muted hues without clipping saturated primaries)
                if (abs(uVibrance) > 0.005) {
                    float luma = dot(c, vec3(0.299, 0.587, 0.114));
                    float maxCh = max(c.r, max(c.g, c.b));
                    float minCh = min(c.r, min(c.g, c.b));
                    float sat = maxCh - minCh;
                    float amt = uVibrance * (1.0 - sat * 0.85);
                    c = clamp(mix(vec3(luma), c, 1.0 + amt), 0.0, 1.0);
                }

                // 5. CRT Color Temperature (Warmth)
                if (abs(uWarmth) > 0.005) {
                    vec3 tint = vec3(1.0 + 0.12 * uWarmth, 1.0 + 0.02 * uWarmth, 1.0 - 0.14 * uWarmth);
                    c = clamp(c * tint, 0.0, 1.0);
                }

                // 6. Optional crisp CRT scanlines aligned to source scanlines at display resolution
                if (uScanlines > 0.005) {
                    float phase = sin(vTexCoord.y * uSourceHeight * 6.2831853);
                    float beam = 0.5 + 0.5 * phase;
                    float lumaBoost = 1.0 + 0.18 * uScanlines;
                    float mask = mix(1.0 - 0.48 * uScanlines, lumaBoost, beam);
                    c = clamp(c * mask, 0.0, 1.0);
                }

                gl_FragColor = vec4(c, 1.0);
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
    private var enhanceCompositeUniform = -1
    private var enhanceDebandUniform = -1

    private class UpscaleProgram(
        val programId: Int,
        val posLoc: Int,
        val texLoc: Int,
        val texUniform: Int,
        val texSizeUniform: Int
    )

    private var bicubicProg: UpscaleProgram? = null
    private var catmullProg: UpscaleProgram? = null
    private var fsrProg: UpscaleProgram? = null
    private var lanczosProg: UpscaleProgram? = null

    private var blitProgram = 0
    private var blitPosLoc = -1
    private var blitTexLoc = -1
    private var blitTexUniform = -1
    private var blitBlackUniform = -1
    private var blitContrastUniform = -1
    private var blitVibranceUniform = -1
    private var blitWarmthUniform = -1
    private var blitScanlinesUniform = -1
    private var blitSrcHeightUniform = -1
    private var blitPresetUniform = -1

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

            // Pass 1: Composite Cleanup + Denoise + Deband + Halo-Free Sharpen at source SD resolution
            val needsFilterPass = config.noiseReduction > 0.005f ||
                config.sharpening > 0.005f ||
                config.compositeCleanup > 0.005f ||
                config.debanding > 0.005f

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
                GLES20.glUniform1f(enhanceCompositeUniform, config.compositeCleanup.coerceIn(0f, 1f))
                GLES20.glUniform1f(enhanceDebandUniform, config.debanding.coerceIn(0f, 1f))

                drawQuad(enhancePosLoc, enhanceTexLoc, fboTexCoordBuffer)
                activeTex = enhanceFboTex
            }

            // Pass 2: Selectable GPU Upscaling (Bicubic / Catmull-Rom / FSR EASU / Lanczos2)
            if (config.upscaleMode.scaleFactor > 1) {
                val cap = minOf(MAX_UPSCALE_DIMENSION, maxGpuTextureSize)
                val (upW, upH) = computeUpscaleDimensions(
                    srcWidth = activeW,
                    srcHeight = activeH,
                    scaleFactor = config.upscaleMode.scaleFactor,
                    maxDimension = cap
                )
                val upProg = selectUpscaleProgram(config.upscalerAlgorithm)
                if ((upW > activeW || upH > activeH) && upProg != null) {
                    ensureUpscaleFbo(upW, upH)
                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, upscaleFbo)
                    GLES20.glViewport(0, 0, upW, upH)

                    GLES20.glUseProgram(upProg.programId)
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, activeTex)
                    GLES20.glUniform1i(upProg.texUniform, 0)
                    GLES20.glUniform2f(upProg.texSizeUniform, activeW.toFloat(), activeH.toFloat())

                    drawQuad(upProg.posLoc, upProg.texLoc, fboTexCoordBuffer)
                    activeTex = upscaleFboTex
                    activeW = upW
                    activeH = upH
                }
            }

            // Pass 3: Present + Analogue Grader + Display-Res Scanlines preserving aspect ratio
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
            GLES20.glUniform1f(blitBlackUniform, config.blackLevelExpand.coerceIn(0f, 1f))
            GLES20.glUniform1f(blitContrastUniform, config.contrast.coerceIn(0.6f, 1.6f))
            GLES20.glUniform1f(blitVibranceUniform, config.vibrance.coerceIn(-0.5f, 1f))
            GLES20.glUniform1f(blitWarmthUniform, config.warmth.coerceIn(-1f, 1f))
            GLES20.glUniform1f(blitScanlinesUniform, config.scanlines.coerceIn(0f, 1f))
            GLES20.glUniform1f(blitSrcHeightUniform, height.toFloat())
            GLES20.glUniform1f(blitPresetUniform, config.colorGradePreset.ordinal.toFloat())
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

    private fun selectUpscaleProgram(algo: UpscalerAlgorithm): UpscaleProgram? {
        return when (algo) {
            UpscalerAlgorithm.BICUBIC -> bicubicProg
            UpscalerAlgorithm.CATMULL_ROM -> catmullProg ?: bicubicProg
            UpscalerAlgorithm.FSR_EASU -> fsrProg ?: bicubicProg
            UpscalerAlgorithm.LANCZOS2 -> lanczosProg ?: bicubicProg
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

    private fun buildUpscaleProgram(fragmentSrc: String): UpscaleProgram? {
        val id = buildProgram(VERTEX_SHADER, fragmentSrc)
        if (id == 0) return null
        return UpscaleProgram(
            programId = id,
            posLoc = GLES20.glGetAttribLocation(id, "aPosition"),
            texLoc = GLES20.glGetAttribLocation(id, "aTexCoord"),
            texUniform = GLES20.glGetUniformLocation(id, "uTexture"),
            texSizeUniform = GLES20.glGetUniformLocation(id, "uTexSize")
        )
    }

    private fun initShaders(): Boolean {
        val maxSize = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxSize, 0)
        if (maxSize[0] > 0) {
            maxGpuTextureSize = maxSize[0]
        }

        enhanceProgram = buildProgram(VERTEX_SHADER, ENHANCE_FRAGMENT_SHADER)
        bicubicProg = buildUpscaleProgram(BICUBIC_FRAGMENT_SHADER)
        catmullProg = buildUpscaleProgram(CATMULL_ROM_FRAGMENT_SHADER)
        fsrProg = buildUpscaleProgram(FSR_EASU_FRAGMENT_SHADER)
        lanczosProg = buildUpscaleProgram(LANCZOS2_FRAGMENT_SHADER)
        blitProgram = buildProgram(VERTEX_SHADER, BLIT_GRADE_FRAGMENT_SHADER)

        if (enhanceProgram == 0 || bicubicProg == null || blitProgram == 0) {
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
        enhanceCompositeUniform = GLES20.glGetUniformLocation(enhanceProgram, "uCompositeCleanup")
        enhanceDebandUniform = GLES20.glGetUniformLocation(enhanceProgram, "uDebanding")

        blitPosLoc = GLES20.glGetAttribLocation(blitProgram, "aPosition")
        blitTexLoc = GLES20.glGetAttribLocation(blitProgram, "aTexCoord")
        blitTexUniform = GLES20.glGetUniformLocation(blitProgram, "uTexture")
        blitBlackUniform = GLES20.glGetUniformLocation(blitProgram, "uBlackExpand")
        blitContrastUniform = GLES20.glGetUniformLocation(blitProgram, "uContrast")
        blitVibranceUniform = GLES20.glGetUniformLocation(blitProgram, "uVibrance")
        blitWarmthUniform = GLES20.glGetUniformLocation(blitProgram, "uWarmth")
        blitScanlinesUniform = GLES20.glGetUniformLocation(blitProgram, "uScanlines")
        blitSrcHeightUniform = GLES20.glGetUniformLocation(blitProgram, "uSourceHeight")
        blitPresetUniform = GLES20.glGetUniformLocation(blitProgram, "uPresetId")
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
            listOf(bicubicProg, catmullProg, fsrProg, lanczosProg).forEach { prog ->
                if (prog != null && prog.programId != 0) {
                    GLES20.glDeleteProgram(prog.programId)
                }
            }
            bicubicProg = null
            catmullProg = null
            fsrProg = null
            lanczosProg = null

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
