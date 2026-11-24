package com.example.ui

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BroadcastOnPersonal
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.net.LiveStreamStatus
import com.example.net.StreamPreset
import com.example.net.StreamingPlatform

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamDestinationSheet(
    liveStreamStatus: LiveStreamStatus,
    selectedPlatform: StreamingPlatform,
    serverUrl: String,
    streamKey: String,
    streamPreset: StreamPreset,
    bitrateKbps: Int,
    elapsedSec: Int,
    streamError: String?,
    onSelectPlatform: (StreamingPlatform) -> Unit,
    onServerUrlChange: (String) -> Unit,
    onStreamKeyChange: (String) -> Unit,
    onSelectPreset: (StreamPreset) -> Unit,
    onClearError: () -> Unit,
    onToggleBroadcast: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showStreamKey by remember { mutableStateOf(false) }

    val isLive = liveStreamStatus == LiveStreamStatus.LIVE
    val isConnecting = liveStreamStatus == LiveStreamStatus.CONNECTING
    val isLocked = isLive || isConnecting
    val platformColor = Color(selectedPlatform.accentHex)

    fun pasteStreamKeyFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()
        if (!pasted.isNullOrEmpty()) {
            onClearError()
            onStreamKeyChange(pasted)
            Toast.makeText(context, "Stream key pasted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF141722),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .imePadding()
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.BroadcastOnPersonal,
                        contentDescription = "Go Live RTMP Destination",
                        tint = if (isLive) Color(0xFFEF4444) else platformColor,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Go Live Broadcast",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        )
                        Text(
                            text = "Stream HD H.264 + AAC directly to YouTube & major sites",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp
                            )
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("close_stream_destination_sheet")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color(0xFF94A3B8)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = Color(0xFF262B3D))
            Spacer(modifier = Modifier.height(14.dp))

            // 1. Live Broadcast Status & Action Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = when {
                    isLive -> Color(0xFF2A1215)
                    isConnecting -> Color(0xFF261E0F)
                    streamError != null -> Color(0xFF2A1519)
                    else -> Color(0xFF1C2131)
                },
                border = BorderStroke(
                    1.5.dp,
                    when {
                        isLive -> Color(0xFFEF4444)
                        isConnecting -> Color(0xFFF59E0B)
                        streamError != null -> Color(0xFFF87171)
                        else -> platformColor.copy(alpha = 0.65f)
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(
                                    color = Color(0xFFFBBF24),
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isLive -> Color(0xFFEF4444)
                                                streamError != null -> Color(0xFFF87171)
                                                else -> Color(0xFF64748B)
                                            }
                                        )
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = when {
                                        isLive -> "ON AIR • ${selectedPlatform.shortLabel}"
                                        isConnecting -> "CONNECTING TO ${selectedPlatform.shortLabel}..."
                                        streamError != null -> "STREAM ERROR"
                                        else -> "READY • ${selectedPlatform.displayName.uppercase()}"
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = when {
                                        isLive -> String.format(
                                            "%02d:%02d • %d kbps • %s",
                                            elapsedSec / 60,
                                            elapsedSec % 60,
                                            bitrateKbps,
                                            streamPreset.shortLabel
                                        )
                                        isConnecting -> "Negotiating RTMP handshake & key auth..."
                                        else -> "${streamPreset.label} • ${if (streamKey.isBlank()) "Stream key needed" else "Stream key saved"}"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color(0xFFCBD5E1),
                                        fontSize = 11.sp
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Button(
                            onClick = onToggleBroadcast,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when {
                                    isLive -> Color(0xFFDC2626)
                                    isConnecting -> Color(0xFFD97706)
                                    else -> platformColor
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("toggle_live_broadcast_button")
                        ) {
                            Text(
                                text = when {
                                    isLive -> "END LIVE"
                                    isConnecting -> "CANCEL"
                                    else -> "GO LIVE"
                                },
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                    }

                    if (!streamError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF451A1A),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFFCA5A5),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = streamError,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color(0xFFFECACA),
                                        fontSize = 11.sp
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 2. Streaming Site Selector
            Text(
                text = "STREAMING SITE",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Color(0xFF94A3B8),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StreamingPlatform.values().forEach { platform ->
                    val isSelected = platform == selectedPlatform
                    val chipAccent = Color(platform.accentHex)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) chipAccent.copy(alpha = 0.2f) else Color(0xFF1C2131),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) chipAccent else Color(0xFF2D3548)
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isLocked) {
                                onClearError()
                                onSelectPlatform(platform)
                            }
                            .testTag("platform_chip_${platform.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(chipAccent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = platform.displayName,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = Color.White,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp
                                )
                            )
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = chipAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 3. RTMP / RTMPS Ingest Server URL
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "STREAM SERVER ADDRESS (RTMP / RTMPS)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = Color(0xFF94A3B8),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                )
                if (!isLocked && selectedPlatform.defaultServerUrl.isNotEmpty() && serverUrl != selectedPlatform.defaultServerUrl) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onClearError()
                                onServerUrlChange(selectedPlatform.defaultServerUrl)
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("reset_server_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restore,
                            contentDescription = "Reset default server",
                            tint = Color(0xFF60A5FA),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Reset Default",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF60A5FA)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            OutlinedTextField(
                value = serverUrl,
                onValueChange = {
                    onClearError()
                    onServerUrlChange(it)
                },
                enabled = !isLocked,
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = null,
                        tint = platformColor
                    )
                },
                placeholder = {
                    Text(
                        text = if (selectedPlatform == StreamingPlatform.CUSTOM) {
                            "rtmp://your-server.example.com/live"
                        } else {
                            selectedPlatform.defaultServerUrl
                        },
                        color = Color(0xFF64748B),
                        fontSize = 13.sp
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = platformColor,
                    unfocusedBorderColor = Color(0xFF334155),
                    disabledBorderColor = Color(0xFF262E42),
                    focusedContainerColor = Color(0xFF0E111B),
                    unfocusedContainerColor = Color(0xFF0E111B),
                    disabledContainerColor = Color(0xFF101420)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rtmp_server_url_input")
            )

            // Quick endpoint selector chips for YouTube & Twitch
            if (selectedPlatform == StreamingPlatform.YOUTUBE) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    IngestVariantChip(
                        label = "Primary RTMP",
                        isSelected = serverUrl.trim() == selectedPlatform.defaultServerUrl,
                        enabled = !isLocked,
                        accent = platformColor,
                        onClick = {
                            onClearError()
                            onServerUrlChange(selectedPlatform.defaultServerUrl)
                        },
                        tag = "ingest_chip_youtube_primary"
                    )
                    IngestVariantChip(
                        label = "Encrypted RTMPS",
                        isSelected = serverUrl.trim() == selectedPlatform.encryptedServerUrl,
                        enabled = !isLocked,
                        accent = Color(0xFF34D399),
                        onClick = {
                            onClearError()
                            onServerUrlChange(selectedPlatform.encryptedServerUrl)
                        },
                        tag = "ingest_chip_youtube_rtmps"
                    )
                    selectedPlatform.backupServerUrl?.let { backup ->
                        IngestVariantChip(
                            label = "Backup Server",
                            isSelected = serverUrl.trim() == backup,
                            enabled = !isLocked,
                            accent = Color(0xFF60A5FA),
                            onClick = {
                                onClearError()
                                onServerUrlChange(backup)
                            },
                            tag = "ingest_chip_youtube_backup"
                        )
                    }
                }
            } else if (selectedPlatform == StreamingPlatform.TWITCH) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IngestVariantChip(
                        label = "Global RTMP",
                        isSelected = serverUrl.trim() == selectedPlatform.defaultServerUrl,
                        enabled = !isLocked,
                        accent = platformColor,
                        onClick = {
                            onClearError()
                            onServerUrlChange(selectedPlatform.defaultServerUrl)
                        },
                        tag = "ingest_chip_twitch_rtmp"
                    )
                    IngestVariantChip(
                        label = "Encrypted RTMPS",
                        isSelected = serverUrl.trim() == selectedPlatform.encryptedServerUrl,
                        enabled = !isLocked,
                        accent = Color(0xFF34D399),
                        onClick = {
                            onClearError()
                            onServerUrlChange(selectedPlatform.encryptedServerUrl)
                        },
                        tag = "ingest_chip_twitch_rtmps"
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4. Stream Key Field (Masked + Reveal + Clipboard Paste)
            Text(
                text = "STREAM KEY",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Color(0xFF94A3B8),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            )
            Spacer(modifier = Modifier.height(6.dp))

            OutlinedTextField(
                value = streamKey,
                onValueChange = {
                    onClearError()
                    onStreamKeyChange(it)
                },
                enabled = !isLocked,
                singleLine = true,
                visualTransformation = if (showStreamKey) VisualTransformation.None else PasswordVisualTransformation(),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = null,
                        tint = Color(0xFFFBBF24)
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showStreamKey = !showStreamKey },
                            modifier = Modifier.testTag("toggle_stream_key_visibility")
                        ) {
                            Icon(
                                imageVector = if (showStreamKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showStreamKey) "Hide stream key" else "Show stream key",
                                tint = Color(0xFF94A3B8)
                            )
                        }
                        if (!isLocked) {
                            IconButton(
                                onClick = { pasteStreamKeyFromClipboard() },
                                modifier = Modifier.testTag("paste_stream_key_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentPaste,
                                    contentDescription = "Paste stream key",
                                    tint = Color(0xFF60A5FA)
                                )
                            }
                        }
                    }
                },
                placeholder = {
                    Text(
                        text = selectedPlatform.keyHint,
                        color = Color(0xFF64748B),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    )
                },
                supportingText = {
                    Text(
                        text = selectedPlatform.setupHint,
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFFFBBF24),
                    unfocusedBorderColor = Color(0xFF334155),
                    disabledBorderColor = Color(0xFF262E42),
                    focusedContainerColor = Color(0xFF0E111B),
                    unfocusedContainerColor = Color(0xFF0E111B),
                    disabledContainerColor = Color(0xFF101420)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rtmp_stream_key_input")
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 5. Encoder Quality Preset
            Text(
                text = "ENCODER QUALITY (H.264 VIDEO + AAC AUDIO)",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Color(0xFF94A3B8),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StreamPreset.values().forEach { preset ->
                    val selected = preset == streamPreset
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) Color(0xFF1E3A8A) else Color(0xFF1C2131),
                        border = BorderStroke(
                            1.dp,
                            if (selected) Color(0xFF60A5FA) else Color(0xFF2D3548)
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isLocked) { onSelectPreset(preset) }
                            .testTag("preset_chip_${preset.id}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = if (selected) Color.White else Color(0xFFCBD5E1),
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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

@Composable
private fun IngestVariantChip(
    label: String,
    isSelected: Boolean,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (isSelected) accent.copy(alpha = 0.18f) else Color(0xFF1A1F2E),
        border = BorderStroke(
            1.dp,
            if (isSelected) accent else Color(0xFF334155)
        ),
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (isSelected) Color.White else Color(0xFFCBD5E1),
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.sp
                )
            )
        }
    }
}
