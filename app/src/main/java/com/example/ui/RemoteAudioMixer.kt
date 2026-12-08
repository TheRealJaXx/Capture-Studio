package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.net.DiscoveredFeed
import com.example.net.Protocol
import com.example.net.RemoteAudioStats

@Composable
fun AudioChannelStrip(
    title: String,
    isCapture: Boolean,
    isAvailable: Boolean,
    gain: Float,
    isMuted: Boolean,
    meter: Protocol.SourceMeter,
    isListening: Boolean,
    monitorVolume: Float,
    audioStats: RemoteAudioStats?,
    onGainChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleListen: () -> Unit,
    onMonitorVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var localGain by remember { mutableFloatStateOf(gain) }

    if (!isDragging) {
        localGain = gain
    }

    val themeColor = if (isCapture) Color(0xFFF59E0B) else Color(0xFF00E5FF)

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131620)),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            if (isMuted) Color(0xFFEF4444).copy(alpha = 0.8f) else Color(0xFF242A3B)
        ),
        modifier = modifier
            .fillMaxHeight()
            .alpha(if (isAvailable) 1f else 0.45f)
            .testTag("channel_strip_${title.lowercase()}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    val dbSteps = listOf(0, -5, -12, -16, -18, -20, -30, -40, -50, -60)
                    dbSteps.forEach { db ->
                        Text(
                            text = "$db",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = Color(0xFF64748B),
                                fontSize = 8.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                SegmentedLedLadder(
                    rmsDb = meter.rms,
                    peakDb = meter.peak,
                    isAmber = isCapture,
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(12.dp)
                )

                Spacer(modifier = Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    HardwareStyleVerticalFader(
                        value = localGain,
                        enabled = isAvailable,
                        accentColor = themeColor,
                        onValueChange = {
                            isDragging = true
                            localGain = it
                            onGainChange(it)
                        },
                        onDragEnd = {
                            isDragging = false
                            onGainChange(localGain)
                        },
                        tag = "fader_${title.lowercase()}"
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = isAvailable, onClick = onToggleMute)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isMuted) Color(0xFF7F1D1D) else themeColor.copy(alpha = 0.15f),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isMuted) {
                                if (isCapture) Icons.AutoMirrored.Filled.VolumeMute else Icons.Default.MicOff
                            } else {
                                if (isCapture) Icons.Default.SportsEsports else Icons.Default.Mic
                            },
                            contentDescription = if (isMuted) "Muted" else title,
                            tint = if (isMuted) Color(0xFFF87171) else themeColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = if (isMuted) Color(0xFFEF4444) else Color.White,
                            fontWeight = FontWeight.Black,
                            fontSize = 11.sp,
                            letterSpacing = 0.6.sp
                        )
                    )
                    Text(
                        text = if (isMuted) "MUTED" else "${(localGain * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (isMuted) Color(0xFFEF4444) else Color(0xFF94A3B8),
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp
                        )
                    )
                }
            }

            if (isCapture) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    color = if (isListening) Color(0xFF1E3A8A) else Color(0xFF191F2D),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isListening) Color(0xFF60A5FA) else Color(0xFF263044)
                    ),
                    modifier = Modifier
                        .clickable(enabled = isAvailable, onClick = onToggleListen)
                        .testTag("listen_toggle_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = "Listen",
                            tint = if (isListening) Color(0xFF93C5FD) else Color(0xFF94A3B8),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isListening) "MONITOR ON" else "MONITOR",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isListening) Color.White else Color(0xFFCBD5E1)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedLedLadder(
    rmsDb: Float,
    peakDb: Float,
    isAmber: Boolean,
    modifier: Modifier = Modifier
) {
    val totalBars = 18
    val targetFrac = ((rmsDb - (-60f)) / 60f).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xFF0C0E14))
            .padding(vertical = 2.dp, horizontal = 1.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        for (i in (totalBars - 1) downTo 0) {
            val barFrac = i.toFloat() / (totalBars - 1).toFloat()
            val isLit = barFrac <= targetFrac

            val litColor = when {
                i >= 16 -> Color(0xFFEF4444)
                isAmber -> Color(0xFFF59E0B)
                else -> Color(0xFF00E5FF)
            }
            val unlitColor = if (isAmber) Color(0xFF1E150E) else Color(0xFF0F1824)

            Surface(
                shape = RoundedCornerShape(1.dp),
                color = if (isLit) litColor else unlitColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            ) {}
        }
    }
}

@Composable
private fun HardwareStyleVerticalFader(
    value: Float,
    enabled: Boolean,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
    tag: String
) {
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnEnd by rememberUpdatedState(onDragEnd)
    val thumbHeight = 26.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxHeight()
            .width(42.dp)
            .testTag(tag)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                var acc = 0f
                detectVerticalDragGestures(
                    onDragStart = { acc = latestValue },
                    onDragEnd = { latestOnEnd() },
                    onDragCancel = { latestOnEnd() },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val travel = (size.height - thumbHeight.toPx()).coerceAtLeast(1f)
                        acc = (acc - dragAmount / travel).coerceIn(0f, 1f)
                        latestOnChange(acc)
                    }
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        val v = value.coerceIn(0f, 1f)
        val travelDp = (maxHeight - thumbHeight).coerceAtLeast(0.dp)

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(6.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFF0A0C11))
                .border(1.dp, Color(0xFF181C26), RoundedCornerShape(3.dp))
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .width(4.dp)
                .height(travelDp * v + thumbHeight / 2)
                .clip(RoundedCornerShape(2.dp))
                .background(accentColor)
        )

        Surface(
            color = Color(0xFF262B38),
            shape = RoundedCornerShape(7.dp),
            border = BorderStroke(1.dp, Color(0xFF3E475B)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = travelDp * (1f - v))
                .size(width = 38.dp, height = thumbHeight)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(accentColor)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionBottomSheet(
    discoveredFeeds: List<DiscoveredFeed>,
    manualIp: String,
    pin: String,
    onManualIpChange: (String) -> Unit,
    onPinChange: (String) -> Unit,
    onSelectDiscovered: (DiscoveredFeed) -> Unit,
    onConnectManual: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF161824),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = "Connect to Capture Studio",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = pin,
                onValueChange = onPinChange,
                label = { Text("Studio Pairing PIN (4-digit)") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF3B82F6),
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pin_input_field")
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Discovered Studios on Wi-Fi:",
                style = MaterialTheme.typography.labelMedium.copy(color = Color(0xFF94A3B8))
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (discoveredFeeds.isEmpty()) {
                Surface(
                    color = Color(0xFF1E2232),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Wifi,
                            contentDescription = null,
                            tint = Color(0xFF64748B),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Searching for Capture Studio via mDNS...",
                            style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF94A3B8))
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    discoveredFeeds.forEach { feed ->
                        Surface(
                            color = Color(0xFF1E2436),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFF3B82F6)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectDiscovered(feed) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = feed.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    )
                                    Text(
                                        text = "${feed.host}:${feed.port}",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = Color(0xFF94A3B8),
                                            fontFamily = FontFamily.Monospace
                                        )
                                    )
                                }
                                Button(
                                    onClick = { onSelectDiscovered(feed) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                                ) {
                                    Text("Connect")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Manual Connection (Router Fallback):",
                style = MaterialTheme.typography.labelMedium.copy(color = Color(0xFF94A3B8))
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = manualIp,
                    onValueChange = onManualIpChange,
                    label = { Text("Studio IP Address") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF3B82F6),
                        unfocusedBorderColor = Color(0xFF334155),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_ip_input_field")
                )

                Spacer(modifier = Modifier.width(10.dp))

                Button(
                    onClick = onConnectManual,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("manual_connect_button")
                ) {
                    Text("Connect")
                }
            }
        }
    }
}
