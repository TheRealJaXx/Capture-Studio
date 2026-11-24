package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Broadcast-grade Rule-of-Thirds grid + 90% action safe box + center crosshair.
 */
@Composable
fun BroadcastSafeGuidesOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(200)),
        modifier = modifier.fillMaxSize()
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("broadcast_safe_guides")
        ) {
            val w = size.width
            val h = size.height
            val gridColor = Color.White.copy(alpha = 0.28f)
            val safeColor = Color(0xFF38BDF8).copy(alpha = 0.40f)

            // Rule of Thirds lines
            drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.dp.toPx())
            drawLine(gridColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), strokeWidth = 1.dp.toPx())
            drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.dp.toPx())
            drawLine(gridColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), strokeWidth = 1.dp.toPx())

            // 90% Broadcast Action-Safe Frame
            val marginW = w * 0.05f
            val marginH = h * 0.05f
            drawRect(
                color = safeColor,
                topLeft = Offset(marginW, marginH),
                size = Size(w - marginW * 2f, h - marginH * 2f),
                style = Stroke(width = 1.2.dp.toPx())
            )

            // Center Crosshair
            val cx = w / 2f
            val cy = h / 2f
            val cross = 12.dp.toPx()
            drawLine(safeColor, Offset(cx - cross, cy), Offset(cx + cross, cy), strokeWidth = 1.5.dp.toPx())
            drawLine(safeColor, Offset(cx, cy - cross), Offset(cx, cy + cross), strokeWidth = 1.5.dp.toPx())
        }
    }
}

/**
 * Full-screen Scene Slate overlay for STARTING_SOON (with live countdown) or BE RIGHT BACK.
 */
@Composable
fun SceneSlateOverlay(
    scene: SceneSlateMode,
    countdownSec: Int,
    streamTitle: String,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = scene != SceneSlateMode.LIVE,
        enter = fadeIn(tween(300)),
        exit = fadeOut(tween(300)),
        modifier = modifier.fillMaxSize()
    ) {
        val infinite = rememberInfiniteTransition(label = "slate_pulse")
        val pulseAlpha by infinite.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "slate_alpha"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF060913),
                            Color(0xFF111A36),
                            Color(0xFF090D18)
                        )
                    )
                )
                .testTag("scene_slate_overlay"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(32.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E3A8A).copy(alpha = 0.45f))
                        .border(2.dp, Color(0xFF60A5FA).copy(alpha = pulseAlpha), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (scene == SceneSlateMode.STARTING_SOON) Icons.Default.Timer else Icons.Default.Coffee,
                        contentDescription = null,
                        tint = Color(0xFF93C5FD),
                        modifier = Modifier.size(34.dp)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Surface(
                    color = Color(0xFF1E293B).copy(alpha = 0.85f),
                    shape = RoundedCornerShape(999.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3B82F6).copy(alpha = 0.5f))
                ) {
                    Text(
                        text = streamTitle.ifBlank { "CAPTURE STUDIO" }.uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = Color(0xFF93C5FD),
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp
                        ),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = scene.headline,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        letterSpacing = 1.5.sp
                    ),
                    textAlign = TextAlign.Center
                )

                if (scene == SceneSlateMode.STARTING_SOON) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val mins = countdownSec / 60
                    val secs = countdownSec % 60
                    Text(
                        text = String.format("%02d:%02d", mins, secs),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF60A5FA),
                            fontSize = 56.sp
                        )
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = scene.subline,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = Color(0xFF94A3B8)
                    ),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Animated Studio Lower Third Banner (bottom-left).
 */
@Composable
fun LowerThirdBanner(
    visible: Boolean,
    title: String,
    subtitle: String,
    accent: LowerThirdAccent,
    isLive: Boolean,
    hasTickerBelow: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(
                start = 24.dp,
                end = 24.dp,
                bottom = if (hasTickerBelow) 96.dp else 72.dp
            ),
        contentAlignment = Alignment.BottomStart
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(spring()) { -it } + fadeIn(),
            exit = slideOutHorizontally { -it } + fadeOut()
        ) {
            Surface(
                color = Color(0xFF0A0E19).copy(alpha = 0.90f),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, accent.glowColor.copy(alpha = 0.55f)),
                shadowElevation = 10.dp,
                modifier = Modifier.testTag("lower_third_banner")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 18.dp)
                ) {
                    // Glowing vertical accent bar
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(56.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(accent.glowColor, accent.primaryColor)
                                )
                            )
                    )

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isLive) {
                                Surface(
                                    color = Color(0xFFDC2626),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = "LIVE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color.White,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 9.sp,
                                            letterSpacing = 0.8.sp
                                        ),
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = title.ifBlank { "Capture Studio Host" },
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    fontSize = 16.sp
                                )
                            )
                        }
                        if (subtitle.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = accent.glowColor,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Scrolling Broadcast Marquee Ticker along the bottom edge.
 */
@Composable
fun ScrollingNewsTicker(
    visible: Boolean,
    text: String,
    accent: LowerThirdAccent,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = visible && text.isNotBlank(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            Surface(
                color = Color(0xFF090D18).copy(alpha = 0.90f),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, accent.primaryColor.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scrolling_news_ticker")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Surface(
                        color = accent.primaryColor,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "LIVE FEED",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Color.White,
                                fontWeight = FontWeight.Black,
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "$text     •     $text     •     $text",
                        maxLines = 1,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .basicMarquee(iterations = Int.MAX_VALUE)
                    )
                }
            }
        }
    }
}

/**
 * Tap-to-focus animated reticle shown briefly on camera preview tap.
 */
@Composable
fun FocusReticleOverlay(
    focusOffset: Offset?,
    modifier: Modifier = Modifier
) {
    if (focusOffset == null) return
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (focusOffset.x - 32.dp.toPx()).roundToInt(),
                        (focusOffset.y - 32.dp.toPx()).roundToInt()
                    )
                }
                .size(64.dp)
                .border(2.dp, Color(0xFF38BDF8), RoundedCornerShape(12.dp))
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF38BDF8).copy(alpha = 0.7f))
            )
        }
    }
}
