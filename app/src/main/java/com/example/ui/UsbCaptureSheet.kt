package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsInputHdmi
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.UsbOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsbCaptureSheet(
    attachedDeviceName: String?,
    deviceVendorId: Int?,
    deviceProductId: Int?,
    hasUsbPermission: Boolean,
    qualityLabel: String,
    onRequestUsbPermission: () -> Unit,
    onScanUsbDevices: () -> Unit,
    onOpenQualitySettings: () -> Unit,
    onOpenFullSetupScreen: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isAttached = attachedDeviceName != null
    val isActive = isAttached && hasUsbPermission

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
                        imageVector = Icons.Default.SettingsInputHdmi,
                        contentDescription = "USB Capture Card",
                        tint = when {
                            isActive -> Color(0xFF10B981)
                            isAttached -> Color(0xFFF59E0B)
                            else -> Color(0xFF60A5FA)
                        },
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "USB HDMI Capture Device",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        )
                        Text(
                            text = "Connect UVC HDMI capture dongles via USB-C OTG",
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
                        .testTag("close_usb_capture_sheet")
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

            // Device Status Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = when {
                    isActive -> Color(0xFF0E2620)
                    isAttached -> Color(0xFF271F0E)
                    else -> Color(0xFF1C2131)
                },
                border = BorderStroke(
                    1.5.dp,
                    when {
                        isActive -> Color(0xFF10B981)
                        isAttached -> Color(0xFFF59E0B)
                        else -> Color(0xFF334155)
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isActive -> Color(0xFF065F46)
                                        isAttached -> Color(0xFF78350F)
                                        else -> Color(0xFF1E293B)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when {
                                    isActive -> Icons.Default.CheckCircle
                                    isAttached -> Icons.Default.Usb
                                    else -> Icons.Default.UsbOff
                                },
                                contentDescription = null,
                                tint = when {
                                    isActive -> Color(0xFF34D399)
                                    isAttached -> Color(0xFFFBBF24)
                                    else -> Color(0xFF94A3B8)
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    isActive -> "USB Capture Active"
                                    isAttached -> "USB Permission Required"
                                    else -> "No USB Capture Card Found"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = when {
                                    isActive -> "$attachedDeviceName • $qualityLabel"
                                    isAttached -> "$attachedDeviceName is plugged in. Tap below to grant Android USB access."
                                    else -> "Plug your HDMI USB capture card into USB-C OTG, then tap Grant / Scan USB Device."
                                },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 12.sp
                                )
                            )
                            if (deviceVendorId != null && deviceProductId != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = String.format("VID: %04X  •  PID: %04X", deviceVendorId, deviceProductId),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Primary USB Permission / Reconnect Action Button
                    Button(
                        onClick = {
                            onRequestUsbPermission()
                            if (isAttached) onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = when {
                                isActive -> Color(0xFF059669)
                                isAttached -> Color(0xFF2563EB)
                                else -> Color(0xFF2563EB)
                            },
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("sheet_grant_usb_permission_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Usb,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when {
                                isActive -> "Reconnect / Re-open USB Stream"
                                isAttached -> "Grant USB Permission"
                                else -> "Scan & Grant USB Permission"
                            },
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onScanUsbDevices,
                            border = BorderStroke(1.dp, Color(0xFF3B82F6)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF93C5FD)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("sheet_scan_usb_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Rescan USB", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        if (isActive) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenQualitySettings()
                                },
                                border = BorderStroke(1.dp, Color(0xFF10B981)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF6EE7B7)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("sheet_usb_quality_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Resolution", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenFullSetupScreen()
                                },
                                border = BorderStroke(1.dp, Color(0xFF475569)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFCBD5E1)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_full_usb_setup_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("USB Setup", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Helpful note explaining camera fallback vs USB capture
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF171C2A),
                border = BorderStroke(1.dp, Color(0xFF283044)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onDismiss()
                        onOpenFullSetupScreen()
                    }
                    .testTag("usb_setup_screen_link")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tip: Camera mode stays active as fallback until a USB capture card is connected and permission is granted. Tap here for full USB & system permissions check.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.OpenInNew,
                        contentDescription = "Open USB Setup",
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
