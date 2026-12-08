package com.example.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.studio.BackdropConfig
import com.example.studio.BackdropStyle
import com.example.studio.SceneConfig
import com.example.studio.StreamConfig
import com.example.studio.StreamPlatformPreset
import com.example.studio.TextOverlayConfig
import com.example.studio.TextPosition

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScenesManagerSheet(
    scenes: List<SceneConfig>,
    activeSceneId: String,
    onSelectScene: (String) -> Unit,
    onCreateScene: (String) -> Unit,
    onRenameScene: (String, String) -> Unit,
    onDuplicateScene: (String) -> Unit,
    onDeleteScene: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SceneConfig?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF131724),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Scenes",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    )
                    Text(
                        text = "Each scene stores its own sources, overlays & camera layout",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    )
                }
                Button(
                    onClick = { showCreateDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("create_scene_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Scene", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                scenes.forEach { scene ->
                    val isActive = scene.id == activeSceneId
                    val sourceCount = listOf(
                        scene.hdmiEnabled,
                        scene.cameraLayout != CameraLayout.OFF,
                        scene.pngOverlayEnabled && scene.pngOverlayUri != null,
                        scene.logoOverlay.enabled && scene.logoOverlay.uri != null,
                        scene.textOverlay.enabled,
                        scene.backdrop.enabled
                    ).count { it }

                    Surface(
                        color = if (isActive) Color(0xFF1E3A8A).copy(alpha = 0.45f) else Color(0xFF1A2030),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isActive) Color(0xFF60A5FA) else Color(0xFF2A3248)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onSelectScene(scene.id) }
                                    .padding(vertical = 4.dp)
                                    .testTag("scene_row_${scene.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = if (isActive) "Active Scene" else null,
                                    tint = if (isActive) Color(0xFF34D399) else Color(0xFF475569),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = scene.name,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "$sourceCount active source${if (sourceCount == 1) "" else "s"}",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { renameTarget = scene },
                                    modifier = Modifier.testTag("rename_scene_${scene.id}")
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Rename ${scene.name}",
                                        tint = Color(0xFFCBD5E1),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDuplicateScene(scene.id) },
                                    modifier = Modifier.testTag("duplicate_scene_${scene.id}")
                                ) {
                                    Icon(
                                        Icons.Default.ContentCopy,
                                        contentDescription = "Duplicate ${scene.name}",
                                        tint = Color(0xFFCBD5E1),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteScene(scene.id) },
                                    enabled = scenes.size > 1,
                                    modifier = Modifier.testTag("delete_scene_${scene.id}")
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete ${scene.name}",
                                        tint = if (scenes.size > 1) Color(0xFFF87171) else Color(0xFF475569),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    if (showCreateDialog) {
        var nameInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create New Scene") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Scene Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF3B82F6),
                        unfocusedBorderColor = Color(0xFF334155),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.testTag("new_scene_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateScene(nameInput)
                        showCreateDialog = false
                    },
                    modifier = Modifier.testTag("confirm_create_scene_button")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel", color = Color.White) }
            },
            containerColor = Color(0xFF1E2232),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }

    renameTarget?.let { target ->
        var nameInput by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Scene") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Scene Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF3B82F6),
                        unfocusedBorderColor = Color(0xFF334155),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.testTag("rename_scene_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameScene(target.id, nameInput)
                        renameTarget = null
                    },
                    modifier = Modifier.testTag("confirm_rename_scene_button")
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = Color.White) }
            },
            containerColor = Color(0xFF1E2232),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcesManagerSheet(
    scene: SceneConfig,
    hasUsbAttached: Boolean,
    onToggleHdmi: (Boolean) -> Unit,
    onToggleCamera: () -> Unit,
    onOpenCameraSheet: () -> Unit,
    onTogglePngOverlay: () -> Unit,
    onPickPngOverlay: () -> Unit,
    onToggleLogoOverlay: () -> Unit,
    onPickLogoOverlay: () -> Unit,
    onClearLogoOverlay: () -> Unit,
    onUpdateTextOverlay: (TextOverlayConfig) -> Unit,
    onUpdateBackdrop: (BackdropConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF131724),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Sources — ${scene.name}",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )

            // 1. HDMI USB Capture Source
            SourceToggleRow(
                icon = Icons.Default.Tv,
                title = "HDMI USB Capture",
                subtitle = if (hasUsbAttached) "Capture device connected" else "No capture card connected",
                checked = scene.hdmiEnabled,
                onCheckedChange = onToggleHdmi,
                tag = "source_toggle_hdmi"
            )

            // 2. Camera Source
            SourceActionRow(
                icon = Icons.Default.CameraAlt,
                title = "Camera Input (${scene.cameraLayout.label})",
                subtitle = if (scene.cameraFront) "Front Lens" else "Back Lens",
                enabled = scene.cameraLayout != CameraLayout.OFF,
                onToggle = onToggleCamera,
                actionLabel = "Configure",
                onAction = onOpenCameraSheet,
                toggleTag = "source_toggle_camera",
                actionTag = "source_config_camera"
            )

            // 3. PNG Overlay
            SourceActionRow(
                icon = Icons.Default.Layers,
                title = "PNG Image Overlay",
                subtitle = if (scene.pngOverlayUri != null) "Image loaded" else "No image chosen",
                enabled = scene.pngOverlayEnabled && scene.pngOverlayUri != null,
                onToggle = onTogglePngOverlay,
                actionLabel = "Choose Image",
                onAction = onPickPngOverlay,
                toggleTag = "source_toggle_png",
                actionTag = "source_pick_png"
            )

            // 4. Logo Badge Overlay
            SourceActionRow(
                icon = Icons.Default.Image,
                title = "Channel Logo Badge",
                subtitle = if (scene.logoOverlay.uri != null) "Corner badge active" else "Optional second logo image",
                enabled = scene.logoOverlay.enabled && scene.logoOverlay.uri != null,
                onToggle = onToggleLogoOverlay,
                actionLabel = if (scene.logoOverlay.uri != null) "Change / Clear" else "Choose Logo",
                onAction = {
                    if (scene.logoOverlay.uri == null) onPickLogoOverlay() else onClearLogoOverlay()
                },
                toggleTag = "source_toggle_logo",
                actionTag = "source_pick_logo"
            )

            // 5. Text / Lower-Third Overlay Editor
            Surface(
                color = Color(0xFF1A2030),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (scene.textOverlay.enabled) Color(0xFF3B82F6) else Color(0xFF2A3248)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.TextFields, contentDescription = null, tint = Color(0xFF60A5FA))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Text / Lower-Third", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        Switch(
                            checked = scene.textOverlay.enabled,
                            onCheckedChange = { onUpdateTextOverlay(scene.textOverlay.copy(enabled = it)) },
                            modifier = Modifier.testTag("source_toggle_text")
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = scene.textOverlay.headline,
                        onValueChange = { onUpdateTextOverlay(scene.textOverlay.copy(headline = it)) },
                        label = { Text("Headline") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF3B82F6),
                            unfocusedBorderColor = Color(0xFF334155),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("text_overlay_headline_input")
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = scene.textOverlay.subheadline,
                        onValueChange = { onUpdateTextOverlay(scene.textOverlay.copy(subheadline = it)) },
                        label = { Text("Subtitle") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF3B82F6),
                            unfocusedBorderColor = Color(0xFF334155),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TextPosition.values().forEach { pos ->
                            FilterChip(
                                selected = scene.textOverlay.position == pos,
                                onClick = { onUpdateTextOverlay(scene.textOverlay.copy(position = pos)) },
                                label = { Text(pos.label, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }

            // 6. Scene Backdrop Card Editor
            Surface(
                color = Color(0xFF1A2030),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (scene.backdrop.enabled) Color(0xFF10B981) else Color(0xFF2A3248)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Wallpaper, contentDescription = null, tint = Color(0xFF34D399))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Scene Backdrop Screen", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        Switch(
                            checked = scene.backdrop.enabled,
                            onCheckedChange = { onUpdateBackdrop(scene.backdrop.copy(enabled = it)) },
                            modifier = Modifier.testTag("source_toggle_backdrop")
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = scene.backdrop.title,
                        onValueChange = { onUpdateBackdrop(scene.backdrop.copy(title = it)) },
                        label = { Text("Banner Title") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF10B981),
                            unfocusedBorderColor = Color(0xFF334155),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BackdropStyle.values().forEach { style ->
                            FilterChip(
                                selected = scene.backdrop.style == style,
                                onClick = { onUpdateBackdrop(scene.backdrop.copy(style = style)) },
                                label = { Text(style.label, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SourceToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Surface(
        color = Color(0xFF1A2030),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (checked) Color(0xFF3B82F6) else Color(0xFF2A3248)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(icon, contentDescription = null, tint = Color(0xFF93C5FD))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(title, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.5.sp)
                    Text(subtitle, color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(tag)
            )
        }
    }
}

@Composable
private fun SourceActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: () -> Unit,
    actionLabel: String,
    onAction: () -> Unit,
    toggleTag: String,
    actionTag: String
) {
    Surface(
        color = Color(0xFF1A2030),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (enabled) Color(0xFF3B82F6) else Color(0xFF2A3248)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(icon, contentDescription = null, tint = Color(0xFF93C5FD))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(title, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.5.sp)
                    Text(subtitle, color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
            }
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag(actionTag)
            ) {
                Text(actionLabel, fontSize = 11.sp)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Switch(
                checked = enabled,
                onCheckedChange = { onToggle() },
                modifier = Modifier.testTag(toggleTag)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamSettingsSheet(
    streamConfig: StreamConfig,
    isStreaming: Boolean,
    streamStatusText: String,
    onSelectPlatform: (StreamPlatformPreset) -> Unit,
    onUpdateServerUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onUpdateBitrate: (Int) -> Unit,
    onUpdateFps: (Int) -> Unit,
    onStartStreaming: () -> Unit,
    onStopStreaming: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showKey by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF131724),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Stream Destination",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isStreaming) Color(0xFF7F1D1D) else Color(0xFF1E293B)
                ) {
                    Text(
                        text = streamStatusText,
                        color = if (isStreaming) Color(0xFFFCA5A5) else Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text("Platform Preset", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StreamPlatformPreset.values().forEach { preset ->
                    FilterChip(
                        selected = streamConfig.platform == preset,
                        onClick = { onSelectPlatform(preset) },
                        label = { Text(preset.label, fontWeight = FontWeight.Bold, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF2563EB),
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("stream_platform_${preset.name}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = streamConfig.serverUrl,
                onValueChange = onUpdateServerUrl,
                label = { Text("RTMP Ingest Server URL") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF3B82F6),
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stream_server_url_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = streamConfig.streamKey,
                onValueChange = onUpdateStreamKey,
                label = { Text("Stream Key (${streamConfig.platform.keyHint})") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showKey) "Hide stream key" else "Show stream key",
                            tint = Color(0xFF94A3B8)
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF3B82F6),
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stream_key_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text("Video Bitrate & Frame Rate", color = Color(0xFF94A3B8), fontSize = 12.sp)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2500, 3500, 6000).forEach { kbps ->
                    FilterChip(
                        selected = streamConfig.videoBitrateKbps == kbps,
                        onClick = { onUpdateBitrate(kbps) },
                        label = { Text("${kbps / 1000f} Mbps", fontSize = 11.sp) }
                    )
                }
                listOf(30, 60).forEach { fps ->
                    FilterChip(
                        selected = streamConfig.fps == fps,
                        onClick = { onUpdateFps(fps) },
                        label = { Text("${fps}fps", fontSize = 11.sp) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    if (isStreaming) onStopStreaming() else onStartStreaming()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isStreaming) Color(0xFFDC2626) else Color(0xFF10B981)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("stream_go_live_button")
            ) {
                Icon(
                    imageVector = if (isStreaming) Icons.Default.Stop else Icons.Default.RadioButtonChecked,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isStreaming) "Stop Stream" else "Go Live (${streamConfig.platform.label})",
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}
