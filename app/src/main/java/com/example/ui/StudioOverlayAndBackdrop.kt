package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.studio.BackdropConfig
import com.example.studio.TextOverlayConfig
import com.example.studio.TextPosition

/**
 * Full-bleed Studio Backdrop card rendered when the active Scene enables a Backdrop
 * (e.g., Starting Soon, Be Right Back, Intermission, Ending Screen) or HDMI is hidden.
 */
@Composable
fun SceneBackdropLayer(
    backdrop: BackdropConfig,
    isLiveStreaming: Boolean,
    isRecording: Boolean,
    modifier: Modifier = Modifier
) {
    val startColor = Color(backdrop.style.startColorArgb)
    val endColor = Color(backdrop.style.endColorArgb)
    val accent = Color(backdrop.style.accentColorArgb)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(startColor, endColor)))
            .testTag("scene_backdrop_layer"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .widthIn(max = 580.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (backdrop.showLiveBadge) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = accent.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.7f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isLiveStreaming -> Color(0xFFEF4444)
                                        isRecording -> Color(0xFFF59E0B)
                                        else -> accent
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isLiveStreaming -> "ON AIR"
                                isRecording -> "RECORDING"
                                else -> "STUDIO STANDBY"
                            },
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.4.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            Text(
                text = backdrop.title.ifBlank { "CAPTURE STUDIO" },
                style = MaterialTheme.typography.headlineMedium.copy(
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.6.sp
                ),
                textAlign = TextAlign.Center
            )

            if (backdrop.subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = backdrop.subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = Color(0xFFE2E8F0).copy(alpha = 0.85f),
                        fontWeight = FontWeight.Medium
                    ),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Broadcast Text / Lower-Third Overlay rendered on top of the active Program output.
 */
@Composable
fun TextLowerThirdOverlay(
    overlay: TextOverlayConfig,
    modifier: Modifier = Modifier
) {
    if (!overlay.enabled || overlay.headline.isBlank()) return

    val alignment = when (overlay.position) {
        TextPosition.BOTTOM_LEFT -> Alignment.BottomStart
        TextPosition.BOTTOM_CENTER -> Alignment.BottomCenter
        TextPosition.TOP_LEFT -> Alignment.TopStart
        TextPosition.CENTER -> Alignment.Center
    }

    val accent = Color(overlay.accentColorArgb)
    val scale = overlay.textScale.coerceIn(0.75f, 1.4f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 72.dp),
        contentAlignment = alignment
    ) {
        Surface(
            color = Color(0xFF0F172A).copy(alpha = 0.88f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
            shadowElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 420.dp)
                .testTag("text_lower_third_overlay")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height((38 * scale).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = overlay.headline,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = (15 * scale).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (overlay.subheadline.isNotBlank()) {
                        Text(
                            text = overlay.subheadline,
                            color = Color(0xFFCBD5E1),
                            fontWeight = FontWeight.Medium,
                            fontSize = (11.5 * scale).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
