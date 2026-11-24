package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix

enum class SceneSlateMode(
    val id: String,
    val label: String,
    val headline: String,
    val subline: String
) {
    LIVE("LIVE", "Live Program", "", ""),
    STARTING_SOON(
        "STARTING_SOON",
        "Starting Soon",
        "STREAM STARTING SOON",
        "Grab a seat — live feed kicks off momentarily"
    ),
    BRB(
        "BRB",
        "Be Right Back",
        "BE RIGHT BACK",
        "Taking a quick studio break — stay tuned"
    );

    fun next(): SceneSlateMode {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromId(id: String): SceneSlateMode = values().firstOrNull { it.id == id } ?: LIVE
    }
}

enum class LowerThirdAccent(
    val label: String,
    val primaryHex: Long,
    val glowHex: Long
) {
    ELECTRIC_BLUE("Studio Blue", 0xFF2563EB, 0xFF60A5FA),
    CRIMSON_LIVE("Broadcast Red", 0xFFDC2626, 0xFFF87171),
    NEON_EMERALD("Cyber Emerald", 0xFF059669, 0xFF34D399),
    SUNSET_AMBER("Pro Amber", 0xFFD97706, 0xFFFBBF24),
    ROYAL_VIOLET("Creator Violet", 0xFF7C3AED, 0xFFA78BFA);

    val primaryColor: Color get() = Color(primaryHex)
    val glowColor: Color get() = Color(glowHex)
}

enum class CameraColorLook(
    val label: String,
    val shortLabel: String
) {
    NATURAL("Natural", "NAT"),
    CINEMA("Cinema", "CINE"),
    VIVID("Vivid", "VIVID"),
    MONO("Noir B&W", "MONO");

    fun next(): CameraColorLook {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    fun toComposeColorMatrix(): ColorMatrix? {
        return when (this) {
            NATURAL -> null
            CINEMA -> ColorMatrix().apply {
                setToSaturation(0.92f)
                // Warm highlights & crisp contrast
                val contrast = 1.12f
                val translate = (-0.5f * contrast + 0.5f) * 255f
                val m = ColorMatrix(
                    floatArrayOf(
                        contrast * 1.04f, 0f, 0f, 0f, translate + 4f,
                        0f, contrast * 1.0f, 0f, 0f, translate + 1f,
                        0f, 0f, contrast * 0.94f, 0f, translate - 4f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                timesAssign(m)
            }
            VIVID -> ColorMatrix().apply {
                setToSaturation(1.38f)
            }
            MONO -> ColorMatrix().apply {
                setToSaturation(0f)
                val contrast = 1.18f
                val translate = (-0.5f * contrast + 0.5f) * 255f
                timesAssign(
                    ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, translate,
                            0f, contrast, 0f, 0f, translate,
                            0f, 0f, contrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
        }
    }
}
