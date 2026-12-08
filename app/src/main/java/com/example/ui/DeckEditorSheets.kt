package com.example.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Upload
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deck.DeckActionType
import com.example.deck.DeckButtonConfig
import com.example.deck.DeckColorPalette
import com.example.deck.DeckGridSize
import com.example.deck.DeckIconKey
import com.example.deck.DeckPageConfig
import com.example.deck.DeckStore
import com.example.net.Protocol
import com.example.studio.StudioSourceType
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DeckButtonEditorSheet(
    slotIndex: Int,
    existingButton: DeckButtonConfig?,
    availableScenes: List<Protocol.SceneSummary>,
    totalPages: Int,
    pendingImportedImagePath: String?,
    onRequestImportImage: () -> Unit,
    onClearPendingImage: () -> Unit,
    onSaveButton: (DeckButtonConfig) -> Unit,
    onDeleteButton: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialAction = existingButton?.actionType ?: DeckActionType.SWITCH_SCENE

    var label by remember(existingButton?.id, slotIndex) {
        mutableStateOf(existingButton?.label ?: "New Button")
    }
    var iconKey by remember(existingButton?.id, slotIndex) {
        mutableStateOf(existingButton?.iconKey ?: DeckIconKey.SCENE)
    }
    var customImagePath by remember(existingButton?.id, slotIndex, pendingImportedImagePath) {
        mutableStateOf(pendingImportedImagePath ?: existingButton?.customImagePath)
    }
    var bgColorArgb by remember(existingButton?.id, slotIndex) {
        mutableLongStateOf(existingButton?.bgColorArgb ?: DeckColorPalette.backgroundSwatches.first())
    }
    var accentColorArgb by remember(existingButton?.id, slotIndex) {
        mutableLongStateOf(existingButton?.accentColorArgb ?: DeckColorPalette.accentSwatches.first())
    }
    var sizeScale by remember(existingButton?.id, slotIndex) {
        mutableFloatStateOf(existingButton?.sizeScale ?: 1.0f)
    }
    var actionType by remember(existingButton?.id, slotIndex) {
        mutableStateOf(initialAction)
    }
    var targetId by remember(existingButton?.id, slotIndex) {
        mutableStateOf(
            existingButton?.targetId ?: when (initialAction) {
                DeckActionType.SWITCH_SCENE -> availableScenes.firstOrNull()?.id ?: "scene_gameplay"
                DeckActionType.TOGGLE_SOURCE -> StudioSourceType.HDMI_CAPTURE.key
                DeckActionType.TOGGLE_OVERLAY -> StudioSourceType.PNG_OVERLAY.key
                DeckActionType.ADJUST_GAIN_UP, DeckActionType.ADJUST_GAIN_DOWN -> Protocol.SRC_CAPTURE
                DeckActionType.GO_TO_PAGE -> "0"
                else -> ""
            }
        )
    }
    var requireConfirmation by remember(existingButton?.id, slotIndex) {
        mutableStateOf(existingButton?.requireConfirmation ?: DeckActionType.isDestructiveDefault(initialAction))
    }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (existingButton != null) "Edit Deck Button (Slot ${slotIndex + 1})" else "Add Deck Button (Slot ${slotIndex + 1})",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            )

            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Button Label") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF3B82F6),
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("deck_btn_label_input")
            )

            // Icon or Custom Image Picker
            Text("Icon or Custom Image", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRequestImportImage,
                    modifier = Modifier.testTag("deck_btn_import_image")
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import Image", fontSize = 12.sp)
                }

                if (!customImagePath.isNullOrBlank()) {
                    val previewBitmap = remember(customImagePath) {
                        runCatching { BitmapFactory.decodeFile(customImagePath) }.getOrNull()
                    }
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Custom button image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, Color(0xFF60A5FA), RoundedCornerShape(8.dp))
                        )
                    }
                    TextButton(onClick = {
                        customImagePath = null
                        onClearPendingImage()
                    }) {
                        Text("Clear Image", color = Color(0xFFF87171), fontSize = 11.sp)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DeckIconKey.values().forEach { key ->
                    FilterChip(
                        selected = customImagePath == null && iconKey == key,
                        onClick = {
                            customImagePath = null
                            onClearPendingImage()
                            iconKey = key
                        },
                        leadingIcon = {
                            Icon(key.icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(key.label, fontSize = 11.sp) }
                    )
                }
            }

            // Colors
            Text("Button Fill & Accent Color", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DeckColorPalette.backgroundSwatches.forEach { argb ->
                    val selected = bgColorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) Color.White else Color(0xFF475569),
                                shape = CircleShape
                            )
                            .clickable { bgColorArgb = argb },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DeckColorPalette.accentSwatches.forEach { argb ->
                    val selected = accentColorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) Color.White else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { accentColorArgb = argb }
                    )
                }
            }

            // Action Type
            Text("Studio Action", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                DeckActionType.values().forEach { type ->
                    FilterChip(
                        selected = actionType == type,
                        onClick = {
                            actionType = type
                            requireConfirmation = DeckActionType.isDestructiveDefault(type)
                            targetId = when (type) {
                                DeckActionType.SWITCH_SCENE -> availableScenes.firstOrNull()?.id ?: "scene_gameplay"
                                DeckActionType.TOGGLE_SOURCE -> StudioSourceType.HDMI_CAPTURE.key
                                DeckActionType.TOGGLE_OVERLAY -> StudioSourceType.PNG_OVERLAY.key
                                DeckActionType.ADJUST_GAIN_UP, DeckActionType.ADJUST_GAIN_DOWN -> Protocol.SRC_CAPTURE
                                DeckActionType.GO_TO_PAGE -> "0"
                                else -> ""
                            }
                        },
                        label = { Text(type.label, fontSize = 11.sp) },
                        modifier = Modifier.testTag("deck_action_chip_${type.name}")
                    )
                }
            }

            // Contextual Target Picker
            if (actionType.needsTargetId) {
                Text("Target", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                val targetOptions: List<Pair<String, String>> = when (actionType) {
                    DeckActionType.SWITCH_SCENE -> {
                        if (availableScenes.isNotEmpty()) {
                            availableScenes.map { it.id to it.name }
                        } else {
                            listOf(
                                "scene_gameplay" to "Gameplay",
                                "scene_starting_soon" to "Starting Soon",
                                "scene_brb" to "Be Right Back",
                                "scene_intermission" to "Intermission",
                                "scene_ending" to "Ending Screen"
                            )
                        }
                    }
                    DeckActionType.TOGGLE_SOURCE -> StudioSourceType.values().map { it.key to it.displayName }
                    DeckActionType.TOGGLE_OVERLAY -> listOf(
                        StudioSourceType.PNG_OVERLAY.key to "PNG Overlay",
                        StudioSourceType.LOGO_OVERLAY.key to "Logo Badge",
                        StudioSourceType.TEXT_OVERLAY.key to "Text / Lower-Third"
                    )
                    DeckActionType.ADJUST_GAIN_UP, DeckActionType.ADJUST_GAIN_DOWN -> listOf(
                        Protocol.SRC_CAPTURE to "Game Audio",
                        Protocol.SRC_MIC to "Microphone"
                    )
                    DeckActionType.GO_TO_PAGE -> (0 until totalPages).map { idx ->
                        idx.toString() to "Page ${idx + 1}"
                    }
                    else -> emptyList()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    targetOptions.forEach { (idVal, display) ->
                        FilterChip(
                            selected = targetId == idVal,
                            onClick = { targetId = idVal },
                            label = { Text(display, fontSize = 11.sp) }
                        )
                    }
                }
            }

            // Button Scale
            Text("Button Label Size (${(sizeScale * 100).toInt()}%)", color = Color(0xFF94A3B8), fontSize = 12.sp)
            Slider(
                value = sizeScale,
                onValueChange = { sizeScale = it.coerceIn(0.85f, 1.15f) },
                valueRange = 0.85f..1.15f
            )

            // Optional confirmation dialog toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Confirm Before Triggering", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Recommended for Go Live / Stop Recording", color = Color(0xFF94A3B8), fontSize = 11.sp)
                }
                Switch(
                    checked = requireConfirmation,
                    onCheckedChange = { requireConfirmation = it },
                    modifier = Modifier.testTag("deck_btn_confirm_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (existingButton != null) {
                    OutlinedButton(
                        onClick = { onDeleteButton(existingButton.id) },
                        border = BorderStroke(1.dp, Color(0xFFEF4444)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFF87171)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("deck_btn_delete")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Remove")
                    }
                }
                Button(
                    onClick = {
                        val floatArg = when (actionType) {
                            DeckActionType.ADJUST_GAIN_UP -> 0.10f
                            DeckActionType.ADJUST_GAIN_DOWN -> -0.10f
                            else -> null
                        }
                        onSaveButton(
                            DeckButtonConfig(
                                id = existingButton?.id ?: "btn_${UUID.randomUUID().toString().take(8)}",
                                slotIndex = slotIndex,
                                label = label.trim().ifEmpty { actionType.label },
                                iconKey = iconKey,
                                customImagePath = customImagePath,
                                bgColorArgb = bgColorArgb,
                                accentColorArgb = accentColorArgb,
                                sizeScale = sizeScale,
                                requireConfirmation = requireConfirmation,
                                actionType = actionType,
                                targetId = targetId.ifBlank { null },
                                floatArg = floatArg
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("deck_btn_save")
                ) {
                    Text("Save Button", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeckLayoutManagerSheet(
    deckStore: DeckStore,
    onSelectLayout: (String) -> Unit,
    onCreateLayout: (String) -> Unit,
    onRenameLayout: (String, String) -> Unit,
    onDuplicateLayout: (String) -> Unit,
    onDeleteLayout: (String) -> Unit,
    onSelectPage: (Int) -> Unit,
    onAddPage: (String) -> Unit,
    onDeletePage: (String) -> Unit,
    onSetGridSize: (String, DeckGridSize) -> Unit,
    onExportLayout: () -> Unit,
    onImportLayout: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCreateLayoutDialog by remember { mutableStateOf(false) }
    var showAddPageDialog by remember { mutableStateOf(false) }
    var renameLayoutTarget by remember { mutableStateOf<String?>(null) }

    val activeLayout = deckStore.activeLayout
    val activePage: DeckPageConfig = deckStore.activePage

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Deck Layouts & Pages",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                )
                Button(
                    onClick = { showCreateLayoutDialog = true },
                    modifier = Modifier.testTag("deck_create_layout_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Layout", fontSize = 12.sp)
                }
            }

            // Saved Named Layouts
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                deckStore.layouts.forEach { layout ->
                    val isActive = layout.id == activeLayout.id
                    Surface(
                        color = if (isActive) Color(0xFF1E3A8A).copy(alpha = 0.45f) else Color(0xFF1A2030),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (isActive) Color(0xFF60A5FA) else Color(0xFF2A3248)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onSelectLayout(layout.id) }
                                    .padding(vertical = 4.dp)
                            ) {
                                Text(layout.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text("${layout.pages.size} page(s)", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                            Row {
                                IconButton(onClick = { renameLayoutTarget = layout.id }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Rename layout", tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDuplicateLayout(layout.id) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Duplicate layout", tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteLayout(layout.id) },
                                    enabled = deckStore.layouts.size > 1
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete layout",
                                        tint = if (deckStore.layouts.size > 1) Color(0xFFF87171) else Color(0xFF475569),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pages inside Active Layout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pages in ${activeLayout.name}", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(
                    onClick = { showAddPageDialog = true },
                    modifier = Modifier.testTag("deck_add_page_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Page", fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activeLayout.pages.forEachIndexed { idx, p ->
                    val selected = idx == deckStore.safePageIndex
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectPage(idx) },
                        label = { Text(p.name, fontSize = 12.sp) },
                        trailingIcon = if (activeLayout.pages.size > 1) {
                            {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete ${p.name}",
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clickable { onDeletePage(p.id) }
                                )
                            }
                        } else null
                    )
                }
            }

            // Grid Size for active page
            Text("Grid Size (${activePage.name})", color = Color(0xFF94A3B8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            val currentGrid = DeckGridSize.fromDimensions(activePage.columns, activePage.rows)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DeckGridSize.values().forEach { grid ->
                    FilterChip(
                        selected = currentGrid == grid,
                        onClick = { onSetGridSize(activePage.id, grid) },
                        label = { Text(grid.label, fontSize = 11.5.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF2563EB),
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("deck_grid_${grid.columns}x${grid.rows}")
                    )
                }
            }

            // Export / Import Controller Layout JSON
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onExportLayout,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("deck_export_json_button")
                ) {
                    Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export JSON", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onImportLayout,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("deck_import_json_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import JSON", fontSize = 12.sp)
                }
            }
        }
    }

    if (showCreateLayoutDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateLayoutDialog = false },
            title = { Text("New Controller Layout") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Layout Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onCreateLayout(name)
                    showCreateLayoutDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateLayoutDialog = false }) { Text("Cancel") }
            },
            containerColor = Color(0xFF1E2232),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }

    if (showAddPageDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPageDialog = false },
            title = { Text("Add Controller Page") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Page Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onAddPage(name)
                    showAddPageDialog = false
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddPageDialog = false }) { Text("Cancel") }
            },
            containerColor = Color(0xFF1E2232),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }

    renameLayoutTarget?.let { id ->
        val curName = deckStore.layouts.firstOrNull { it.id == id }?.name.orEmpty()
        var name by remember(id) { mutableStateOf(curName) }
        AlertDialog(
            onDismissRequest = { renameLayoutTarget = null },
            title = { Text("Rename Layout") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Layout Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameLayout(id, name)
                    renameLayoutTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameLayoutTarget = null }) { Text("Cancel") }
            },
            containerColor = Color(0xFF1E2232),
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }
}
