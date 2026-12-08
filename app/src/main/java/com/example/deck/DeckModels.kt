package com.example.deck

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.net.Protocol

enum class DeckGridSize(val columns: Int, val rows: Int, val label: String) {
    GRID_2X3(2, 3, "2 × 3 (6)"),
    GRID_3X2(3, 2, "3 × 2 (6)"),
    GRID_3X3(3, 3, "3 × 3 (9)"),
    GRID_4X2(4, 2, "4 × 2 (8)"),
    GRID_4X3(4, 3, "4 × 3 (12)");

    val capacity: Int get() = columns * rows

    companion object {
        fun fromDimensions(cols: Int, rows: Int): DeckGridSize {
            return values().firstOrNull { it.columns == cols && it.rows == rows } ?: GRID_3X2
        }
    }
}

enum class DeckIconKey(val label: String, val icon: ImageVector) {
    SCENE("Scene", Icons.Default.ViewAgenda),
    GAMEPAD("Gaming", Icons.Default.SportsEsports),
    TV("HDMI Capture", Icons.Default.Tv),
    CAMERA("Camera", Icons.Default.CameraAlt),
    FLIP_CAM("Flip Camera", Icons.Default.Cameraswitch),
    MIC("Microphone", Icons.Default.Mic),
    MIC_OFF("Mic Muted", Icons.Default.MicOff),
    VOLUME_UP("Volume +", Icons.AutoMirrored.Filled.VolumeUp),
    VOLUME_DOWN("Volume -", Icons.Default.VolumeDown),
    HEADPHONES("Monitor", Icons.Default.Headphones),
    RECORD("Record", Icons.Default.RadioButtonChecked),
    STREAM("Live Stream", Icons.Default.LiveTv),
    STOP("Stop", Icons.Default.Stop),
    LAYERS("PNG Overlay", Icons.Default.Layers),
    IMAGE("Logo Badge", Icons.Default.Image),
    TEXT("Text Banner", Icons.Default.TextFields),
    WALLPAPER("Backdrop", Icons.Default.Wallpaper),
    FULLSCREEN("Fullscreen", Icons.Default.Fullscreen),
    SPARKLES("SD+ Enhance", Icons.Default.AutoAwesome),
    ASPECT("Aspect Ratio", Icons.Default.AspectRatio),
    PIP_SIZE("PiP Size", Icons.Default.PhotoSizeSelectLarge),
    FIT_SCREEN("Fit / Fill", Icons.Default.FitScreen),
    GRID("Page Grid", Icons.Default.GridView),
    ARROW_NEXT("Next Page", Icons.AutoMirrored.Filled.ArrowForward),
    ARROW_PREV("Prev Page", Icons.AutoMirrored.Filled.ArrowBack),
    POWER("Power / Alert", Icons.Default.PowerSettingsNew);

    companion object {
        fun fromName(name: String?): DeckIconKey =
            values().firstOrNull { it.name == name } ?: SCENE
    }
}

enum class DeckActionType(
    val label: String,
    val needsTargetId: Boolean = false,
    val isLocalNavigation: Boolean = false
) {
    SWITCH_SCENE("Switch Scene", needsTargetId = true),
    TOGGLE_SOURCE("Toggle Source", needsTargetId = true),
    TOGGLE_OVERLAY("Toggle Overlay", needsTargetId = true),
    MUTE_MIC("Mute / Unmute Mic"),
    MUTE_CAPTURE("Mute / Unmute Capture"),
    ADJUST_GAIN_UP("Increase Audio Gain", needsTargetId = true),
    ADJUST_GAIN_DOWN("Decrease Audio Gain", needsTargetId = true),
    TOGGLE_LOCAL_MONITOR("Toggle Local Monitor"),
    TOGGLE_REC("Start / Stop Recording"),
    START_REC("Start Recording"),
    STOP_REC("Stop Recording"),
    TOGGLE_STREAM("Go Live / Stop Stream"),
    START_STREAM("Start Streaming"),
    STOP_STREAM("Stop Streaming"),
    TOGGLE_CAMERA("Toggle Camera PiP"),
    FLIP_CAMERA("Flip Camera Lens"),
    PIP_SIZE("Cycle PiP Size"),
    ASPECT_RATIO("Cycle Camera Aspect"),
    FIT_FILL("Toggle Fit / Fill"),
    TOGGLE_ENHANCEMENT("Toggle SD+ Enhancement"),
    TOGGLE_FULLSCREEN_PROGRAM("Program Fullscreen"),
    NEXT_PAGE("Next Controller Page", isLocalNavigation = true),
    PREV_PAGE("Previous Controller Page", isLocalNavigation = true),
    GO_TO_PAGE("Go To Page", needsTargetId = true, isLocalNavigation = true);

    companion object {
        fun fromName(name: String?): DeckActionType =
            values().firstOrNull { it.name == name } ?: SWITCH_SCENE

        fun isDestructiveDefault(type: DeckActionType): Boolean = when (type) {
            TOGGLE_STREAM, START_STREAM, STOP_STREAM, STOP_REC -> true
            else -> false
        }
    }
}

data class DeckButtonConfig(
    val id: String,
    val slotIndex: Int,
    val label: String,
    val iconKey: DeckIconKey = DeckIconKey.SCENE,
    val customImagePath: String? = null,
    val bgColorArgb: Long = 0xFF1A2236,
    val accentColorArgb: Long = 0xFF3B82F6,
    val sizeScale: Float = 1.0f,
    val requireConfirmation: Boolean = false,
    val actionType: DeckActionType,
    val targetId: String? = null,
    val floatArg: Float? = null
)

data class DeckPageConfig(
    val id: String,
    val name: String,
    val columns: Int = 3,
    val rows: Int = 2,
    val buttons: List<DeckButtonConfig> = emptyList()
) {
    val capacity: Int get() = (columns.coerceIn(2, 4)) * (rows.coerceIn(2, 4))
}

data class DeckLayoutProfile(
    val id: String,
    val name: String,
    val pages: List<DeckPageConfig>
)

data class DeckStore(
    val activeLayoutId: String,
    val activePageIndex: Int,
    val layouts: List<DeckLayoutProfile>
) {
    val activeLayout: DeckLayoutProfile
        get() = layouts.firstOrNull { it.id == activeLayoutId } ?: layouts.first()

    val safePageIndex: Int
        get() = activePageIndex.coerceIn(0, (activeLayout.pages.size - 1).coerceAtLeast(0))

    val activePage: DeckPageConfig
        get() = activeLayout.pages[safePageIndex]
}

object DeckColorPalette {
    val backgroundSwatches = listOf(
        0xFF1A2236, // Studio Slate
        0xFF1E3A8A, // Cobalt Blue
        0xFF064E3B, // Emerald
        0xFF7F1D1D, // Broadcast Crimson
        0xFF78350F, // Amber
        0xFF3B0764, // Royal Violet
        0xFF0F172A  // Onyx Black
    )

    val accentSwatches = listOf(
        0xFF3B82F6, // Electric Blue
        0xFF10B981, // Mint Green
        0xFFEF4444, // Live Red
        0xFFF59E0B, // Warm Gold
        0xFFA855F7, // Neon Purple
        0xFF06B6D4, // Cyan
        0xFFE2E8F0  // Crisp White
    )
}

/**
 * Computes whether a Stream Deck button should illuminate its tally indicator based ONLY
 * on the authoritative [Protocol.FeedState] received from the main Capture Studio device.
 */
fun isDeckButtonActive(
    button: DeckButtonConfig,
    feedState: Protocol.FeedState,
    isConnected: Boolean
): Boolean {
    if (!isConnected) return false
    return when (button.actionType) {
        DeckActionType.SWITCH_SCENE -> button.targetId == feedState.activeSceneId
        DeckActionType.TOGGLE_SOURCE -> when (button.targetId) {
            "hdmi" -> feedState.hdmiVisible
            "camera" -> feedState.cameraVisible
            "png" -> feedState.overlayVisible
            "logo" -> feedState.logoVisible
            "text" -> feedState.textOverlayVisible
            "backdrop" -> feedState.backdropVisible
            else -> false
        }
        DeckActionType.TOGGLE_OVERLAY -> when (button.targetId) {
            "logo" -> feedState.logoVisible
            "text" -> feedState.textOverlayVisible
            else -> feedState.overlayVisible
        }
        DeckActionType.MUTE_MIC -> feedState.micMuted
        DeckActionType.MUTE_CAPTURE -> feedState.captureMuted
        DeckActionType.TOGGLE_LOCAL_MONITOR -> feedState.localMonitor
        DeckActionType.TOGGLE_REC, DeckActionType.START_REC -> feedState.isRecording
        DeckActionType.TOGGLE_STREAM, DeckActionType.START_STREAM -> feedState.isStreaming
        DeckActionType.TOGGLE_CAMERA -> feedState.cameraVisible
        DeckActionType.FLIP_CAMERA -> feedState.cameraFront
        DeckActionType.FIT_FILL -> feedState.scaleModeFill
        DeckActionType.TOGGLE_ENHANCEMENT -> feedState.enhancementEnabled
        DeckActionType.TOGGLE_FULLSCREEN_PROGRAM -> feedState.programFullscreen
        DeckActionType.STOP_REC,
        DeckActionType.STOP_STREAM,
        DeckActionType.ADJUST_GAIN_UP,
        DeckActionType.ADJUST_GAIN_DOWN,
        DeckActionType.PIP_SIZE,
        DeckActionType.ASPECT_RATIO,
        DeckActionType.NEXT_PAGE,
        DeckActionType.PREV_PAGE,
        DeckActionType.GO_TO_PAGE -> false
    }
}
