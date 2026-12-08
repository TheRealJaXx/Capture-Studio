package com.example.studio

import com.example.player.ScaleMode
import com.example.ui.CameraAspectRatio
import com.example.ui.CameraLayout
import com.example.ui.CameraPipSize

enum class StudioSourceType(val key: String, val displayName: String) {
    HDMI_CAPTURE("hdmi", "HDMI Capture"),
    CAMERA("camera", "Camera Input"),
    PNG_OVERLAY("png", "PNG Overlay"),
    LOGO_OVERLAY("logo", "Logo Badge"),
    TEXT_OVERLAY("text", "Text / Lower-Third"),
    SCENE_BACKDROP("backdrop", "Scene Backdrop");

    companion object {
        fun fromKey(key: String?): StudioSourceType? = values().firstOrNull { it.key == key }
    }
}

enum class TextPosition(val label: String) {
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_CENTER("Bottom Center"),
    TOP_LEFT("Top Left"),
    CENTER("Center")
}

enum class BackdropStyle(
    val label: String,
    val startColorArgb: Long,
    val endColorArgb: Long,
    val accentColorArgb: Long
) {
    SOLID_STUDIO("Studio Dark", 0xFF0A0E17, 0xFF141B2D, 0xFF3B82F6),
    GRADIENT_BLUE("Broadcast Blue", 0xFF0B1530, 0xFF1E3A8A, 0xFF60A5FA),
    GRADIENT_CRIMSON("Live Crimson", 0xFF1F0A14, 0xFF7F1D1D, 0xFFF87171),
    GRADIENT_EMERALD("Arena Emerald", 0xFF071E17, 0xFF065F46, 0xFF34D399),
    GRADIENT_AMBER("BRB Amber", 0xFF1E1306, 0xFF78350F, 0xFFFBBF24)
}

enum class StreamPlatformPreset(
    val label: String,
    val defaultIngestUrl: String,
    val keyHint: String
) {
    YOUTUBE(
        label = "YouTube Live",
        defaultIngestUrl = "rtmp://a.rtmp.youtube.com/live2",
        keyHint = "YouTube Studio > Go Live > Stream Key"
    ),
    TWITCH(
        label = "Twitch",
        defaultIngestUrl = "rtmp://live.twitch.tv/app",
        keyHint = "Twitch Dashboard > Settings > Stream"
    ),
    KICK(
        label = "Kick",
        defaultIngestUrl = "rtmp://fa723fc1b171.global-contribute.live-video.net/app",
        keyHint = "Kick Creator Dashboard > Settings > Stream Key"
    ),
    FACEBOOK(
        label = "Facebook Live",
        defaultIngestUrl = "rtmps://live-api-s.facebook.com:443/rtmp",
        keyHint = "Meta Live Producer > Stream Key"
    ),
    CUSTOM(
        label = "Custom RTMP",
        defaultIngestUrl = "rtmp://",
        keyHint = "Enter full RTMP/RTMPS ingest URL & Stream Key"
    )
}

data class TextOverlayConfig(
    val enabled: Boolean = false,
    val headline: String = "CAPTURE STUDIO LIVE",
    val subheadline: String = "Main Broadcast Feed",
    val position: TextPosition = TextPosition.BOTTOM_LEFT,
    val accentColorArgb: Long = 0xFF3B82F6,
    val textScale: Float = 1.0f
)

data class LogoOverlayConfig(
    val enabled: Boolean = false,
    val uri: String? = null,
    val cx: Float = 0.88f,
    val cy: Float = 0.14f,
    val widthFraction: Float = 0.14f
)

data class BackdropConfig(
    val enabled: Boolean = false,
    val style: BackdropStyle = BackdropStyle.GRADIENT_BLUE,
    val title: String = "STARTING SOON",
    val subtitle: String = "Broadcast starts shortly",
    val showLiveBadge: Boolean = true
)

data class SceneConfig(
    val id: String,
    val name: String,
    val hdmiEnabled: Boolean = true,
    val hdmiScaleMode: ScaleMode = ScaleMode.FIT,
    val cameraLayout: CameraLayout = CameraLayout.OFF,
    val cameraFront: Boolean = false,
    val cameraPipSize: CameraPipSize = CameraPipSize.LARGE,
    val cameraAspectRatio: CameraAspectRatio = CameraAspectRatio.RATIO_4_3,
    val cameraBorder: Boolean = true,
    val pngOverlayEnabled: Boolean = false,
    val pngOverlayUri: String? = null,
    val pngOverlayCx: Float = 0.5f,
    val pngOverlayCy: Float = 0.5f,
    val pngOverlayWidth: Float = 0.35f,
    val logoOverlay: LogoOverlayConfig = LogoOverlayConfig(),
    val textOverlay: TextOverlayConfig = TextOverlayConfig(),
    val backdrop: BackdropConfig = BackdropConfig()
)

data class StudioSceneStore(
    val activeSceneId: String,
    val scenes: List<SceneConfig>
) {
    val activeScene: SceneConfig
        get() = scenes.firstOrNull { it.id == activeSceneId } ?: scenes.first()
}

data class StreamConfig(
    val platform: StreamPlatformPreset = StreamPlatformPreset.YOUTUBE,
    val serverUrl: String = StreamPlatformPreset.YOUTUBE.defaultIngestUrl,
    val streamKey: String = "",
    val videoBitrateKbps: Int = 3500,
    val fps: Int = 30
) {
    fun effectiveIngestUrl(): String {
        val base = serverUrl.trim().trimEnd('/')
        val key = streamKey.trim().trimStart('/')
        if (base.isEmpty()) return ""
        return if (key.isEmpty()) base else "$base/$key"
    }
}

object StudioCommandActions {
    const val SWITCH_SCENE = "SWITCH_SCENE"
    const val TOGGLE_SOURCE = "TOGGLE_SOURCE"
    const val SET_SOURCE_VISIBLE = "SET_SOURCE_VISIBLE"
    const val TOGGLE_OVERLAY = "TOGGLE_OVERLAY"
    const val MUTE_MIC = "MUTE_MIC"
    const val MUTE_CAPTURE = "MUTE_CAPTURE"
    const val ADJUST_GAIN = "ADJUST_GAIN"
    const val SET_GAIN = "SET_GAIN"
    const val TOGGLE_LOCAL_MONITOR = "TOGGLE_LOCAL_MONITOR"
    const val START_REC = "START_REC"
    const val STOP_REC = "STOP_REC"
    const val TOGGLE_REC = "TOGGLE_REC"
    const val START_STREAM = "START_STREAM"
    const val STOP_STREAM = "STOP_STREAM"
    const val TOGGLE_STREAM = "TOGGLE_STREAM"
    const val TOGGLE_CAMERA = "TOGGLE_CAMERA"
    const val FLIP_CAMERA = "FLIP_CAMERA"
    const val PIP_SIZE = "PIP_SIZE"
    const val ASPECT_RATIO = "ASPECT_RATIO"
    const val CAMERA_BORDER = "CAMERA_BORDER"
    const val FIT_FILL = "FIT_FILL"
    const val TOGGLE_ENHANCEMENT = "TOGGLE_ENHANCEMENT"
    const val TOGGLE_FULLSCREEN_PROGRAM = "TOGGLE_FULLSCREEN_PROGRAM"
}
