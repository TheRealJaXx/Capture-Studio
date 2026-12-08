package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capture.QualityMode
import com.example.player.ColorGradePreset
import com.example.player.PlayerStats
import com.example.player.UpscaleMode
import com.example.player.UpscalerAlgorithm
import com.example.player.VideoEnhancementConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QualitySelectorSheet(
    modes: List<QualityMode>,
    currentMode: QualityMode,
    stats: PlayerStats,
    onSelectMode: (QualityMode) -> Unit,
    onDismiss: () -> Unit,
    videoEnhancement: VideoEnhancementConfig = VideoEnhancementConfig(),
    onSetEnhancementEnabled: (Boolean) -> Unit = {},
    onSetNoiseReduction: (Float) -> Unit = {},
    onSetTemporalDenoise: (Boolean) -> Unit = {},
    onSetSharpening: (Float) -> Unit = {},
    onSelectUpscaleMode: (UpscaleMode) -> Unit = {},
    onSetForceAspect43: (Boolean) -> Unit = {},
    onSelectUpscalerAlgorithm: (UpscalerAlgorithm) -> Unit = {},
    onSetCompositeCleanup: (Float) -> Unit = {},
    onSetDebanding: (Float) -> Unit = {},
    onSelectColorGradePreset: (ColorGradePreset) -> Unit = {},
    onSetBlackLevelExpand: (Float) -> Unit = {},
    onSetContrast: (Float) -> Unit = {},
    onSetVibrance: (Float) -> Unit = {},
    onSetWarmth: (Float) -> Unit = {},
    onSetScanlines: (Float) -> Unit = {},
    onResetEnhancement: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF161822),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = "Quality Selector",
                        tint = Color(0xFF64B5F6),
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Video Quality & Modes",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_quality_sheet")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color(0xFFAAAAAA)
                    )
                }
            }

            // Real-time FPS telemetry bar
            Surface(
                color = Color(0xFF222634),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = "FPS Telemetry",
                            tint = Color(0xFF81C784),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "FPS Telemetry",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = Color(0xFFB0B0B0),
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    }

                    Text(
                        text = "Req: ${stats.requestedFps} | Neg: ${stats.negotiatedFps} | Meas: ${String.format("%.1f", stats.captureFps)}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = Color(0xFF64B5F6),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            Text(
                text = "Select capture resolution and frame rate. Hardware MJPEG modes are read directly from the capture card:",
                style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF9E9E9E)),
                modifier = Modifier.padding(bottom = 12.dp)
            )

            // Mode choices list
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                modes.forEach { mode ->
                    val isSelected = mode.id == currentMode.id
                    val isSupported = mode.isSupportedByCard

                    QualityModeItem(
                        mode = mode,
                        isSelected = isSelected,
                        isSupported = isSupported,
                        onClick = {
                            if (isSupported && !isSelected) {
                                onSelectMode(mode)
                                onDismiss()
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(color = Color(0xFF272B3B))
            Spacer(modifier = Modifier.height(16.dp))

            // Video Enhancement Section (SD / PS2 Composite-to-HDMI GPU Filter)
            VideoEnhancementSection(
                config = videoEnhancement,
                onSetEnabled = onSetEnhancementEnabled,
                onSetNoiseReduction = onSetNoiseReduction,
                onSetTemporalDenoise = onSetTemporalDenoise,
                onSetSharpening = onSetSharpening,
                onSelectUpscaleMode = onSelectUpscaleMode,
                onSetForceAspect43 = onSetForceAspect43,
                onSelectUpscalerAlgorithm = onSelectUpscalerAlgorithm,
                onSetCompositeCleanup = onSetCompositeCleanup,
                onSetDebanding = onSetDebanding,
                onSelectColorGradePreset = onSelectColorGradePreset,
                onSetBlackLevelExpand = onSetBlackLevelExpand,
                onSetContrast = onSetContrast,
                onSetVibrance = onSetVibrance,
                onSetWarmth = onSetWarmth,
                onSetScanlines = onSetScanlines,
                onReset = onResetEnhancement
            )
        }
    }
}

@Composable
private fun VideoEnhancementSection(
    config: VideoEnhancementConfig,
    onSetEnabled: (Boolean) -> Unit,
    onSetNoiseReduction: (Float) -> Unit,
    onSetTemporalDenoise: (Boolean) -> Unit,
    onSetSharpening: (Float) -> Unit,
    onSelectUpscaleMode: (UpscaleMode) -> Unit,
    onSetForceAspect43: (Boolean) -> Unit,
    onSelectUpscalerAlgorithm: (UpscalerAlgorithm) -> Unit,
    onSetCompositeCleanup: (Float) -> Unit,
    onSetDebanding: (Float) -> Unit,
    onSelectColorGradePreset: (ColorGradePreset) -> Unit,
    onSetBlackLevelExpand: (Float) -> Unit,
    onSetContrast: (Float) -> Unit,
    onSetVibrance: (Float) -> Unit,
    onSetWarmth: (Float) -> Unit,
    onSetScanlines: (Float) -> Unit,
    onReset: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("video_enhancement_section")
    ) {
        // Section Header + Master Toggle
        Surface(
            color = Color(0xFF1E2230),
            shape = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                if (config.enabled) Color(0xFF2563EB) else Color(0xFF333A4D)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSetEnabled(!config.enabled) }
                .testTag("enhancement_master_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoFixHigh,
                        contentDescription = "SD Video Enhancement",
                        tint = if (config.enabled) Color(0xFF60A5FA) else Color(0xFF94A3B8),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "SD Video Enhancement (GPU)",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        )
                        Text(
                            text = if (config.enabled) {
                                "Active • ${config.summary()}"
                            } else {
                                "Bypassed • Optimized for PS2 / 480p composite HDMI"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = if (config.enabled) Color(0xFF93C5FD) else Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                        )
                    }
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = onSetEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF2563EB),
                        uncheckedThumbColor = Color(0xFF94A3B8),
                        uncheckedTrackColor = Color(0xFF0F172A)
                    ),
                    modifier = Modifier.testTag("enhancement_master_switch")
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (config.enabled) 1f else 0.55f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Noise Reduction Slider + Temporal sub-toggle
            Surface(
                color = Color(0xFF1B1F2C),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2B3144)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Noise Reduction",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                            Text(
                                text = if (config.noiseReduction <= 0.005f) {
                                    "Disabled (0%)"
                                } else {
                                    "${(config.noiseReduction * 100).toInt()}% • Reduces analogue grain & colour speckling"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color(0xFF94A3B8),
                                    fontSize = 10.sp
                                )
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (config.temporalDenoise && config.noiseReduction > 0.005f) {
                                Color(0xFF1E3A8A)
                            } else {
                                Color(0xFF121622)
                            },
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (config.temporalDenoise && config.noiseReduction > 0.005f) {
                                    Color(0xFF60A5FA)
                                } else {
                                    Color(0xFF334155)
                                }
                            ),
                            modifier = Modifier
                                .clickable(enabled = config.enabled) {
                                    onSetTemporalDenoise(!config.temporalDenoise)
                                }
                                .testTag("enhancement_temporal_toggle")
                        ) {
                            Text(
                                text = if (config.temporalDenoise) "Temporal ON" else "Spatial Only",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Slider(
                        value = config.noiseReduction,
                        onValueChange = onSetNoiseReduction,
                        enabled = config.enabled,
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF60A5FA),
                            activeTrackColor = Color(0xFF2563EB),
                            inactiveTrackColor = Color(0xFF333A4D)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("enhancement_noise_slider")
                    )
                }
            }

            // Edge Sharpening Slider
            Surface(
                color = Color(0xFF1B1F2C),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2B3144)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Edge Sharpening",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                            Text(
                                text = if (config.sharpening <= 0.005f) {
                                    "Disabled (0%)"
                                } else {
                                    "${(config.sharpening * 100).toInt()}% • Halo-free contrast-clamped edges"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color(0xFF94A3B8),
                                    fontSize = 10.sp
                                )
                            )
                        }
                    }

                    Slider(
                        value = config.sharpening,
                        onValueChange = onSetSharpening,
                        enabled = config.enabled,
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF60A5FA),
                            activeTrackColor = Color(0xFF2563EB),
                            inactiveTrackColor = Color(0xFF333A4D)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("enhancement_sharpen_slider")
                    )
                }
            }

            // GPU Upscaling Selection + 4:3 Lock
            Surface(
                color = Color(0xFF1B1F2C),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2B3144)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "GPU UPSCALING",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Color(0xFF93C5FD),
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        )

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (config.forceAspect43) Color(0xFF1E3A8A) else Color(0xFF121622),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (config.forceAspect43) Color(0xFF60A5FA) else Color(0xFF334155)
                            ),
                            modifier = Modifier
                                .clickable(enabled = config.enabled) {
                                    onSetForceAspect43(!config.forceAspect43)
                                }
                                .testTag("enhancement_force_43_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AspectRatio,
                                    contentDescription = "Lock 4:3 Aspect Ratio",
                                    tint = if (config.forceAspect43) Color(0xFF93C5FD) else Color(0xFF94A3B8),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (config.forceAspect43) "4:3 Locked" else "Auto Aspect",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        UpscaleMode.values().forEach { mode ->
                            val selected = config.upscaleMode == mode
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) Color(0xFF2563EB) else Color(0xFF141824),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (selected) Color(0xFF60A5FA) else Color(0xFF333A4D)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(enabled = config.enabled) { onSelectUpscaleMode(mode) }
                                    .testTag("enhancement_upscale_${mode.name}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = mode.subtitle,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = if (selected) Color(0xFFBFDBFE) else Color(0xFF94A3B8),
                                            fontSize = 10.sp
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "UPSCALER SHADER ENGINE",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color(0xFF94A3B8),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            fontSize = 10.sp
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    val algorithms = UpscalerAlgorithm.values().toList()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        algorithms.chunked(2).forEach { rowAlgos ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowAlgos.forEach { algo ->
                                    val selected = config.upscalerAlgorithm == algo
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) Color(0xFF1D4ED8) else Color(0xFF141824),
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            if (selected) Color(0xFF60A5FA) else Color(0xFF333A4D)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable(enabled = config.enabled) {
                                                onSelectUpscalerAlgorithm(algo)
                                            }
                                            .testTag("enhancement_algo_${algo.name}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp)
                                        ) {
                                            Text(
                                                text = algo.label,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                            Text(
                                                text = algo.subtitle,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = if (selected) Color(0xFFBFDBFE) else Color(0xFF94A3B8),
                                                    fontSize = 10.sp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Composite Signal Cleanup & Gradient Debanding
            Surface(
                color = Color(0xFF1B1F2C),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2B3144)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = "ANALOGUE SIGNAL CLEANUP",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color(0xFF93C5FD),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    EnhancementSliderRow(
                        title = "Composite Dot-Crawl & Rainbowing",
                        subtitle = if (config.compositeCleanup <= 0.005f) {
                            "Disabled (0%)"
                        } else {
                            "${(config.compositeCleanup * 100).toInt()}% • YIQ chroma bleed & edge crawl cleanup"
                        },
                        value = config.compositeCleanup,
                        valueRange = 0f..1f,
                        enabled = config.enabled,
                        onValueChange = onSetCompositeCleanup,
                        testTag = "enhancement_composite_slider"
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    EnhancementSliderRow(
                        title = "8-Bit Gradient Debanding",
                        subtitle = if (config.debanding <= 0.005f) {
                            "Disabled (0%)"
                        } else {
                            "${(config.debanding * 100).toInt()}% • Smooths MJPEG sky & dark shadow contours"
                        },
                        value = config.debanding,
                        valueRange = 0f..1f,
                        enabled = config.enabled,
                        onValueChange = onSetDebanding,
                        testTag = "enhancement_deband_slider"
                    )
                }
            }

            // Analogue Color Grader Presets & Fine-Tuning
            Surface(
                color = Color(0xFF1B1F2C),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2B3144)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        text = "ANALOGUE COLOUR GRADER",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color(0xFF93C5FD),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ColorGradePreset.values().forEach { preset ->
                            val selected = config.colorGradePreset == preset
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) Color(0xFF2563EB) else Color(0xFF141824),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (selected) Color(0xFF60A5FA) else Color(0xFF333A4D)
                                ),
                                modifier = Modifier
                                    .clickable(enabled = config.enabled) {
                                        onSelectColorGradePreset(preset)
                                    }
                                    .testTag("enhancement_preset_${preset.name}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                    Text(
                                        text = preset.subtitle,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = if (selected) Color(0xFFBFDBFE) else Color(0xFF94A3B8),
                                            fontSize = 10.sp
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    EnhancementSliderRow(
                        title = "Black Level Expand (16–235 Fix)",
                        subtitle = if (config.blackLevelExpand <= 0.005f) {
                            "Off (0%) • Leaves limited HDMI blacks untouched"
                        } else {
                            "${(config.blackLevelExpand * 100).toInt()}% • Fixes washed-out grey blacks"
                        },
                        value = config.blackLevelExpand,
                        valueRange = 0f..1f,
                        enabled = config.enabled,
                        onValueChange = onSetBlackLevelExpand,
                        testTag = "enhancement_black_slider"
                    )

                    EnhancementSliderRow(
                        title = "Contrast Punch",
                        subtitle = "${(config.contrast * 100).toInt()}% • Dynamic S-curve tonal depth",
                        value = config.contrast,
                        valueRange = 0.8f..1.5f,
                        enabled = config.enabled,
                        onValueChange = onSetContrast,
                        testTag = "enhancement_contrast_slider"
                    )

                    EnhancementSliderRow(
                        title = "Perceptual Color Vibrance",
                        subtitle = if (config.vibrance <= 0.005f) {
                            "Neutral (0%)"
                        } else {
                            "${(config.vibrance * 100).toInt()}% • Lifts muted hues without clipping skin tones"
                        },
                        value = config.vibrance,
                        valueRange = 0f..1f,
                        enabled = config.enabled,
                        onValueChange = onSetVibrance,
                        testTag = "enhancement_vibrance_slider"
                    )

                    EnhancementSliderRow(
                        title = "Phosphor Warmth / Temperature",
                        subtitle = when {
                            config.warmth > 0.04f -> "Warm +${(config.warmth * 100).toInt()}% (9300K->6500K CRT glow)"
                            config.warmth < -0.04f -> "Cool ${(config.warmth * 100).toInt()}% (Crisp daylight)"
                            else -> "Neutral Balance (0%)"
                        },
                        value = config.warmth,
                        valueRange = -1f..1f,
                        enabled = config.enabled,
                        onValueChange = onSetWarmth,
                        testTag = "enhancement_warmth_slider"
                    )

                    EnhancementSliderRow(
                        title = "CRT Scanlines",
                        subtitle = if (config.scanlines <= 0.005f) {
                            "Off (Progressive clean output)"
                        } else {
                            "${(config.scanlines * 100).toInt()}% • Subtle aperture grille scanlines"
                        },
                        value = config.scanlines,
                        valueRange = 0f..1f,
                        enabled = config.enabled,
                        onValueChange = onSetScanlines,
                        testTag = "enhancement_scanlines_slider"
                    )
                }
            }

            // Reset Enhancement Button
            OutlinedButton(
                onClick = onReset,
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF475569)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("enhancement_reset_button")
            ) {
                Icon(
                    imageVector = Icons.Default.RestartAlt,
                    contentDescription = "Reset Enhancement",
                    tint = Color(0xFFCBD5E1),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Reset Video Enhancement",
                    color = Color(0xFFE2E8F0),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun EnhancementSliderRow(
    title: String,
    subtitle: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall.copy(
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall.copy(
                color = Color(0xFF94A3B8),
                fontSize = 10.sp
            )
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFF60A5FA),
                activeTrackColor = Color(0xFF2563EB),
                inactiveTrackColor = Color(0xFF333A4D)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

@Composable
private fun QualityModeItem(
    mode: QualityMode,
    isSelected: Boolean,
    isSupported: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = when {
        isSelected -> Color(0xFF1E2D4A)
        isSupported -> Color(0xFF1F2230)
        else -> Color(0xFF191A22)
    }

    val borderColor = when {
        isSelected -> Color(0xFF42A5F5)
        isSupported -> Color(0xFF2E3244)
        else -> Color(0xFF282830)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(enabled = isSupported, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("quality_item_${mode.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSupported) Color.White else Color(0xFF6B6E7E)
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${mode.targetWidth}x${mode.targetHeight}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = if (isSupported) Color(0xFF90CAF9) else Color(0xFF555562),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                )
            }

            if (!isSupported) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = "Unsupported",
                        tint = Color(0xFFEF5350),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = mode.reasonUnsupported ?: "Not supported by card",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color(0xFFE57373),
                            fontSize = 11.sp
                        )
                    )
                }
            }
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Selected",
                tint = Color(0xFF42A5F5),
                modifier = Modifier.size(22.dp)
            )
        } else if (!isSupported) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF2C2224),
                modifier = Modifier.size(20.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Unavailable",
                    tint = Color(0xFF8B5558),
                    modifier = Modifier.padding(4.dp)
                )
            }
        }
    }
}
