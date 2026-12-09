package com.example.ui

import android.app.Activity
import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.deck.DeckButtonConfig
import com.example.deck.DeckGridSize
import com.example.deck.DeckPageConfig
import com.example.deck.DeckRepository
import com.example.deck.DeckStore
import com.example.deck.isDeckButtonActive
import com.example.net.ConnectionStatus
import com.example.net.DiscoveredFeed
import com.example.net.Protocol
import com.example.net.RemoteAudioStats

@Composable
fun RemoteScreen(
    connectionStatus: ConnectionStatus,
    discoveredFeeds: List<DiscoveredFeed>,
    connectedFeedIp: String?,
    latencyMs: Long,
    feedState: Protocol.FeedState,
    micMeter: Protocol.SourceMeter,
    captureMeter: Protocol.SourceMeter,
    audioStats: RemoteAudioStats,
    isListening: Boolean,
    monitorVolume: Float,
    onSetGain: (String, Float) -> Unit,
    onSetMute: (String, Boolean) -> Unit,
    onButtonClick: (String) -> Unit,
    onSetLocalMonitor: (Boolean) -> Unit = {},
    onToggleListen: () -> Unit,
    onSetMonitorVolume: (Float) -> Unit,
    onConnectToFeed: (String, String) -> Unit,
    onReconnect: () -> Unit,
    onNavigateBack: () -> Unit,
    deckStore: DeckStore = DeckRepository.defaultStore(),
    deckEditMode: Boolean = false,
    lastCommandAck: Protocol.CommandAck? = null,
    pendingButtonImagePath: String? = null,
    onToggleDeckEditMode: () -> Unit = {},
    onExecuteDeckButton: (DeckButtonConfig) -> Unit = { btn ->
        onButtonClick(btn.actionType.name)
    },
    onSelectDeckPage: (Int) -> Unit = {},
    onSelectDeckLayout: (String) -> Unit = {},
    onCreateDeckLayout: (String) -> Unit = {},
    onRenameDeckLayout: (String, String) -> Unit = { _, _ -> },
    onDuplicateDeckLayout: (String) -> Unit = {},
    onDeleteDeckLayout: (String) -> Unit = {},
    onAddDeckPage: (String) -> Unit = {},
    onDeleteDeckPage: (String) -> Unit = {},
    onSetDeckPageGridSize: (String, DeckGridSize) -> Unit = { _, _ -> },
    onUpsertDeckButton: (String, DeckButtonConfig) -> Unit = { _, _ -> },
    onRemoveDeckButton: (String, String) -> Unit = { _, _ -> },
    onMoveOrSwapDeckButton: (String, Int, Int) -> Unit = { _, _, _ -> },
    onRequestPickButtonImage: () -> Unit = {},
    onClearPendingButtonImage: () -> Unit = {},
    onExportDeckLayout: () -> Unit = {},
    onImportDeckLayout: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showDisconnectConfirmDialog by remember { mutableStateOf(false) }
    var showConnectionSheet by remember { mutableStateOf(false) }
    var showLayoutManagerSheet by remember { mutableStateOf(false) }
    var editingSlotIndex by remember { mutableStateOf<Int?>(null) }
    var pendingConfirmButton by remember { mutableStateOf<DeckButtonConfig?>(null) }
    var manualIpInput by remember { mutableStateOf(connectedFeedIp ?: "192.168.1.") }
    var pinInput by remember { mutableStateOf("1234") }

    val requestLeave = {
        if (connectionStatus == ConnectionStatus.CONNECTED) {
            showDisconnectConfirmDialog = true
        } else {
            onNavigateBack()
        }
    }

    BackHandler {
        when {
            pendingConfirmButton != null -> pendingConfirmButton = null
            editingSlotIndex != null -> editingSlotIndex = null
            showLayoutManagerSheet -> showLayoutManagerSheet = false
            showConnectionSheet -> showConnectionSheet = false
            showDisconnectConfirmDialog -> showDisconnectConfirmDialog = false
            else -> requestLeave()
        }
    }

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val isConnected = connectionStatus == ConnectionStatus.CONNECTED
    val activePage = deckStore.activePage
    val totalPages = deckStore.activeLayout.pages.size

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0C0E14))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            RemoteTopBar(
                connectionStatus = connectionStatus,
                latencyMs = latencyMs,
                feedState = feedState,
                deckEditMode = deckEditMode,
                onBack = requestLeave,
                onToggleEditMode = onToggleDeckEditMode,
                onOpenLayouts = { showLayoutManagerSheet = true },
                onOpenSetup = { showConnectionSheet = true },
                onReconnect = onReconnect
            )

            Spacer(modifier = Modifier.height(8.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val isWide = maxWidth >= 680.dp
                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(0.42f)
                                .fillMaxHeight(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AudioMixerPair(
                                isConnected = isConnected,
                                feedState = feedState,
                                micMeter = micMeter,
                                captureMeter = captureMeter,
                                audioStats = audioStats,
                                isListening = isListening,
                                monitorVolume = monitorVolume,
                                onSetGain = onSetGain,
                                onSetMute = onSetMute,
                                onToggleListen = onToggleListen,
                                onSetMonitorVolume = onSetMonitorVolume
                            )
                        }

                        StreamDeckGridSection(
                            deckStore = deckStore,
                            activePage = activePage,
                            totalPages = totalPages,
                            feedState = feedState,
                            isConnected = isConnected,
                            editMode = deckEditMode,
                            onPrevPage = {
                                if (deckStore.safePageIndex > 0) onSelectDeckPage(deckStore.safePageIndex - 1)
                            },
                            onNextPage = {
                                if (deckStore.safePageIndex < totalPages - 1) onSelectDeckPage(deckStore.safePageIndex + 1)
                            },
                            onTapSlot = { slotIndex, button ->
                                if (deckEditMode) {
                                    onClearPendingButtonImage()
                                    editingSlotIndex = slotIndex
                                } else if (button != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (button.requireConfirmation) {
                                        pendingConfirmButton = button
                                    } else {
                                        onExecuteDeckButton(button)
                                    }
                                }
                            },
                            onSwapSlots = { fromSlot, toSlot ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onMoveOrSwapDeckButton(activePage.id, fromSlot, toSlot)
                            },
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.9f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AudioMixerPair(
                                isConnected = isConnected,
                                feedState = feedState,
                                micMeter = micMeter,
                                captureMeter = captureMeter,
                                audioStats = audioStats,
                                isListening = isListening,
                                monitorVolume = monitorVolume,
                                onSetGain = onSetGain,
                                onSetMute = onSetMute,
                                onToggleListen = onToggleListen,
                                onSetMonitorVolume = onSetMonitorVolume
                            )
                        }

                        StreamDeckGridSection(
                            deckStore = deckStore,
                            activePage = activePage,
                            totalPages = totalPages,
                            feedState = feedState,
                            isConnected = isConnected,
                            editMode = deckEditMode,
                            onPrevPage = {
                                if (deckStore.safePageIndex > 0) onSelectDeckPage(deckStore.safePageIndex - 1)
                            },
                            onNextPage = {
                                if (deckStore.safePageIndex < totalPages - 1) onSelectDeckPage(deckStore.safePageIndex + 1)
                            },
                            onTapSlot = { slotIndex, button ->
                                if (deckEditMode) {
                                    onClearPendingButtonImage()
                                    editingSlotIndex = slotIndex
                                } else if (button != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (button.requireConfirmation) {
                                        pendingConfirmButton = button
                                    } else {
                                        onExecuteDeckButton(button)
                                    }
                                }
                            },
                            onSwapSlots = { fromSlot, toSlot ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onMoveOrSwapDeckButton(activePage.id, fromSlot, toSlot)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1.25f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            StudioStatusFooter(
                isConnected = isConnected,
                feedState = feedState,
                lastCommandAck = lastCommandAck,
                editMode = deckEditMode,
                onOpenSetup = { showConnectionSheet = true }
            )
        }

        if (showConnectionSheet) {
            ConnectionBottomSheet(
                discoveredFeeds = discoveredFeeds,
                manualIp = manualIpInput,
                pin = pinInput,
                onManualIpChange = { manualIpInput = it },
                onPinChange = { pinInput = it },
                onSelectDiscovered = { feed ->
                    onConnectToFeed(feed.host, pinInput)
                    showConnectionSheet = false
                },
                onConnectManual = {
                    onConnectToFeed(manualIpInput.trim(), pinInput.trim())
                    showConnectionSheet = false
                },
                onDismiss = { showConnectionSheet = false }
            )
        }

        if (showLayoutManagerSheet) {
            DeckLayoutManagerSheet(
                deckStore = deckStore,
                onSelectLayout = onSelectDeckLayout,
                onCreateLayout = onCreateDeckLayout,
                onRenameLayout = onRenameDeckLayout,
                onDuplicateLayout = onDuplicateDeckLayout,
                onDeleteLayout = onDeleteDeckLayout,
                onSelectPage = onSelectDeckPage,
                onAddPage = onAddDeckPage,
                onDeletePage = onDeleteDeckPage,
                onSetGridSize = onSetDeckPageGridSize,
                onExportLayout = {
                    onExportDeckLayout()
                },
                onImportLayout = {
                    onImportDeckLayout()
                },
                onDismiss = { showLayoutManagerSheet = false }
            )
        }

        editingSlotIndex?.let { slotIdx ->
            val existing = activePage.buttons.firstOrNull { it.slotIndex == slotIdx }
            DeckButtonEditorSheet(
                slotIndex = slotIdx,
                existingButton = existing,
                availableScenes = feedState.scenes,
                totalPages = totalPages,
                pendingImportedImagePath = pendingButtonImagePath,
                onRequestImportImage = onRequestPickButtonImage,
                onClearPendingImage = onClearPendingButtonImage,
                onSaveButton = { btn ->
                    onUpsertDeckButton(activePage.id, btn)
                    editingSlotIndex = null
                },
                onDeleteButton = { btnId ->
                    onRemoveDeckButton(activePage.id, btnId)
                    editingSlotIndex = null
                },
                onDismiss = { editingSlotIndex = null }
            )
        }

        pendingConfirmButton?.let { btn ->
            AlertDialog(
                onDismissRequest = { pendingConfirmButton = null },
                title = { Text("Confirm Studio Action") },
                text = { Text("Run \"${btn.label}\" (${btn.actionType.label}) on the main Capture Studio?") },
                confirmButton = {
                    Button(
                        onClick = {
                            val target = btn
                            pendingConfirmButton = null
                            onExecuteDeckButton(target)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        modifier = Modifier.testTag("confirm_deck_action_yes")
                    ) {
                        Text("Execute")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { pendingConfirmButton = null },
                        modifier = Modifier.testTag("confirm_deck_action_cancel")
                    ) {
                        Text("Cancel", color = Color.White)
                    }
                },
                containerColor = Color(0xFF1E2232),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFCBD5E1),
                modifier = Modifier.testTag("confirm_deck_action_dialog")
            )
        }

        if (showDisconnectConfirmDialog) {
            AlertDialog(
                onDismissRequest = { showDisconnectConfirmDialog = false },
                title = { Text("Disconnect from Studio?") },
                text = { Text("Disconnect from the current Capture Studio session and return to Start?") },
                confirmButton = {
                    Button(
                        onClick = {
                            showDisconnectConfirmDialog = false
                            onNavigateBack()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        modifier = Modifier.testTag("confirm_disconnect_button")
                    ) {
                        Text("Disconnect")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showDisconnectConfirmDialog = false },
                        modifier = Modifier.testTag("cancel_disconnect_button")
                    ) {
                        Text("Cancel", color = Color.White)
                    }
                },
                containerColor = Color(0xFF1E2232),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFCBD5E1)
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.AudioMixerPair(
    isConnected: Boolean,
    feedState: Protocol.FeedState,
    micMeter: Protocol.SourceMeter,
    captureMeter: Protocol.SourceMeter,
    audioStats: RemoteAudioStats,
    isListening: Boolean,
    monitorVolume: Float,
    onSetGain: (String, Float) -> Unit,
    onSetMute: (String, Boolean) -> Unit,
    onToggleListen: () -> Unit,
    onSetMonitorVolume: (Float) -> Unit
) {
    AudioChannelStrip(
        title = "MIC/AUX",
        isCapture = false,
        isAvailable = feedState.micAvailable && isConnected,
        gain = feedState.micGain,
        isMuted = feedState.micMuted,
        meter = if (isConnected) micMeter else Protocol.SourceMeter.SILENCE,
        isListening = false,
        monitorVolume = 1.0f,
        audioStats = null,
        onGainChange = { onSetGain(Protocol.SRC_MIC, it) },
        onToggleMute = { onSetMute(Protocol.SRC_MIC, !feedState.micMuted) },
        onToggleListen = {},
        onMonitorVolumeChange = {},
        modifier = Modifier.weight(1f)
    )

    AudioChannelStrip(
        title = "GAME AUDIO",
        isCapture = true,
        isAvailable = isConnected,
        gain = feedState.captureGain,
        isMuted = feedState.captureMuted,
        meter = if (isConnected) captureMeter else Protocol.SourceMeter.SILENCE,
        isListening = isListening,
        monitorVolume = monitorVolume,
        audioStats = if (isListening) audioStats else null,
        onGainChange = { onSetGain(Protocol.SRC_CAPTURE, it) },
        onToggleMute = { onSetMute(Protocol.SRC_CAPTURE, !feedState.captureMuted) },
        onToggleListen = onToggleListen,
        onMonitorVolumeChange = onSetMonitorVolume,
        modifier = Modifier.weight(1f)
    )
}

@Composable
private fun RemoteTopBar(
    connectionStatus: ConnectionStatus,
    latencyMs: Long,
    feedState: Protocol.FeedState,
    deckEditMode: Boolean,
    onBack: () -> Unit,
    onToggleEditMode: () -> Unit,
    onOpenLayouts: () -> Unit,
    onOpenSetup: () -> Unit,
    onReconnect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("remote_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color(0xFF94A3B8),
                    modifier = Modifier.size(18.dp)
                )
            }

            val statusColor = when (connectionStatus) {
                ConnectionStatus.CONNECTED -> Color(0xFF22C55E)
                ConnectionStatus.CONNECTING -> Color(0xFFF59E0B)
                ConnectionStatus.SEARCHING -> Color(0xFF3B82F6)
                ConnectionStatus.LOST -> Color(0xFFEF4444)
            }
            val statusLabel = when (connectionStatus) {
                ConnectionStatus.CONNECTED -> if (latencyMs > 0) "LIVE ${latencyMs}ms" else "CONNECTED"
                ConnectionStatus.CONNECTING -> "CONNECTING"
                ConnectionStatus.SEARCHING -> "SEARCHING"
                ConnectionStatus.LOST -> "OFFLINE"
            }

            Surface(
                color = Color(0xFF141824),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.7f)),
                modifier = Modifier.clickable(onClick = onOpenSetup)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = CircleShape, color = statusColor, modifier = Modifier.size(7.dp)) {}
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = statusLabel,
                        color = statusColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (connectionStatus == ConnectionStatus.LOST) {
                IconButton(onClick = onReconnect, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reconnect", tint = Color(0xFF60A5FA), modifier = Modifier.size(16.dp))
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (connectionStatus == ConnectionStatus.CONNECTED && feedState.isStreaming) {
                Surface(color = Color(0xFF991B1B), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = "ON AIR",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }

            Surface(
                color = if (deckEditMode) Color(0xFF2563EB) else Color(0xFF171C2B),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (deckEditMode) Color(0xFF93C5FD) else Color(0xFF334155)),
                modifier = Modifier
                    .clickable(onClick = onToggleEditMode)
                    .testTag("remote_edit_deck_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Customize Deck", tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (deckEditMode) "Done" else "Edit", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            IconButton(
                onClick = onOpenLayouts,
                modifier = Modifier
                    .size(32.dp)
                    .testTag("remote_deck_layouts_button")
            ) {
                Icon(Icons.Default.DashboardCustomize, contentDescription = "Layouts & Export", tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
            }

            IconButton(
                onClick = onOpenSetup,
                modifier = Modifier
                    .size(32.dp)
                    .testTag("remote_setup_button")
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Setup", tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun StreamDeckGridSection(
    deckStore: DeckStore,
    activePage: DeckPageConfig,
    totalPages: Int,
    feedState: Protocol.FeedState,
    isConnected: Boolean,
    editMode: Boolean,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onTapSlot: (Int, DeckButtonConfig?) -> Unit,
    onSwapSlots: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val safePageIdx = deckStore.safePageIndex
    val slotBounds = remember(activePage.id, activePage.columns, activePage.rows) {
        mutableStateMapOf<Int, Rect>()
    }
    var draggingFromSlot by remember { mutableStateOf<Int?>(null) }
    var dragHoverSlot by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (!editMode) {
                    Modifier.pointerInput(safePageIdx, totalPages) {
                        var dragTotal = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dragTotal = 0f },
                            onDragEnd = {
                                if (dragTotal > 60f) onPrevPage()
                                else if (dragTotal < -60f) onNextPage()
                            },
                            onHorizontalDrag = { _, dragAmount -> dragTotal += dragAmount }
                        )
                    }
                } else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onPrevPage,
                enabled = safePageIdx > 0,
                modifier = Modifier
                    .size(28.dp)
                    .testTag("shortcuts_prev_page")
            ) {
                Icon(
                    imageVector = Icons.Default.ChevronLeft,
                    contentDescription = "Previous page",
                    tint = if (safePageIdx > 0) Color(0xFF00E5FF) else Color(0xFF333A4D),
                    modifier = Modifier.size(20.dp)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                for (p in 0 until totalPages) {
                    val isCur = p == safePageIdx
                    Surface(
                        shape = CircleShape,
                        color = if (isCur) Color(0xFF00E5FF) else Color(0xFF333A4D),
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (isCur) 6.dp else 4.dp)
                    ) {}
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (editMode) {
                        "${activePage.name} • LONG-PRESS DRAG TO REORDER"
                    } else {
                        "${deckStore.activeLayout.name} • ${activePage.name} (${safePageIdx + 1}/$totalPages)"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = if (editMode) Color(0xFF93C5FD) else Color(0xFF94A3B8),
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onNextPage,
                enabled = safePageIdx < totalPages - 1,
                modifier = Modifier
                    .size(28.dp)
                    .testTag("shortcuts_next_page")
            ) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Next page",
                    tint = if (safePageIdx < totalPages - 1) Color(0xFF00E5FF) else Color(0xFF333A4D),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (r in 0 until activePage.rows) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (c in 0 until activePage.columns) {
                        val slotIndex = r * activePage.columns + c
                        val button = activePage.buttons.firstOrNull { it.slotIndex == slotIndex }
                        val isTargetHover = dragHoverSlot == slotIndex && draggingFromSlot != null && draggingFromSlot != slotIndex

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .onGloballyPositioned { coords ->
                                    slotBounds[slotIndex] = coords.boundsInRoot()
                                }
                                .then(
                                    if (editMode && button != null) {
                                        Modifier.pointerInput(slotIndex, activePage.id) {
                                            var curRootPos = Offset.Zero
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { startOffset ->
                                                    draggingFromSlot = slotIndex
                                                    val b = slotBounds[slotIndex]
                                                    curRootPos = if (b != null) b.topLeft + startOffset else startOffset
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    curRootPos += dragAmount
                                                    dragHoverSlot = slotBounds.entries.firstOrNull { (_, rect) ->
                                                        rect.contains(curRootPos)
                                                    }?.key
                                                },
                                                onDragEnd = {
                                                    val from = draggingFromSlot
                                                    val to = dragHoverSlot
                                                    draggingFromSlot = null
                                                    dragHoverSlot = null
                                                    if (from != null && to != null && from != to) {
                                                        onSwapSlots(from, to)
                                                    }
                                                },
                                                onDragCancel = {
                                                    draggingFromSlot = null
                                                    dragHoverSlot = null
                                                }
                                            )
                                        }
                                    } else Modifier
                                )
                        ) {
                            if (button != null) {
                                DeckKeyButton(
                                    button = button,
                                    isActiveTally = isDeckButtonActive(button, feedState, isConnected),
                                    isEnabled = editMode || isConnected || button.actionType.isLocalNavigation,
                                    editMode = editMode,
                                    isDragHover = isTargetHover,
                                    onClick = { onTapSlot(slotIndex, button) }
                                )
                            } else {
                                EmptyDeckSlot(
                                    slotIndex = slotIndex,
                                    editMode = editMode,
                                    isDragHover = isTargetHover,
                                    onClick = { if (editMode) onTapSlot(slotIndex, null) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeckKeyButton(
    button: DeckButtonConfig,
    isActiveTally: Boolean,
    isEnabled: Boolean,
    editMode: Boolean,
    isDragHover: Boolean,
    onClick: () -> Unit
) {
    val accent = Color(button.accentColorArgb)
    val bg = Color(button.bgColorArgb)
    val scale by animateFloatAsState(if (isDragHover) 1.04f else 1f)

    val borderColor = when {
        isDragHover -> Color(0xFF00E5FF)
        editMode -> Color(0xFF60A5FA)
        isActiveTally -> accent
        else -> accent.copy(alpha = 0.55f)
    }

    Surface(
        color = if (isActiveTally) accent.copy(alpha = 0.24f) else bg.copy(alpha = if (isEnabled) 0.92f else 0.45f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (isActiveTally || isDragHover) 2.dp else 1.2.dp, borderColor),
        modifier = Modifier
            .fillMaxSize()
            .scale(scale)
            .clickable(enabled = isEnabled, onClick = onClick)
            .testTag("deck_slot_${button.slotIndex}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (editMode) {
                Icon(
                    imageVector = Icons.Default.DragIndicator,
                    contentDescription = "Reorder",
                    tint = Color(0xFF93C5FD),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .size(14.dp)
                )
            }

            if (isActiveTally) {
                Surface(
                    shape = CircleShape,
                    color = accent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(7.dp)
                ) {}
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val customBmp = remember(button.customImagePath) {
                    button.customImagePath?.let { path ->
                        runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
                    }
                }
                if (customBmp != null) {
                    Image(
                        bitmap = customBmp.asImageBitmap(),
                        contentDescription = button.label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size((26 * button.sizeScale).dp)
                            .clip(RoundedCornerShape(6.dp))
                    )
                } else {
                    Icon(
                        imageVector = button.iconKey.icon,
                        contentDescription = null,
                        tint = if (isActiveTally) Color.White else accent,
                        modifier = Modifier.size((22 * button.sizeScale).dp)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = button.label,
                    color = if (isEnabled) Color.White else Color(0xFF64748B),
                    fontSize = (11 * button.sizeScale).sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptyDeckSlot(
    slotIndex: Int,
    editMode: Boolean,
    isDragHover: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (editMode) Color(0xFF141B2D) else Color(0xFF0E111A),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            when {
                isDragHover -> Color(0xFF00E5FF)
                editMode -> Color(0xFF334155)
                else -> Color(0xFF1A2030)
            }
        ),
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (editMode) {
                    Modifier
                        .clickable(onClick = onClick)
                        .testTag("deck_empty_slot_$slotIndex")
                } else Modifier
            )
    ) {
        if (editMode) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, contentDescription = "Add button", tint = Color(0xFF60A5FA), modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun StudioStatusFooter(
    isConnected: Boolean,
    feedState: Protocol.FeedState,
    lastCommandAck: Protocol.CommandAck?,
    editMode: Boolean,
    onOpenSetup: () -> Unit
) {
    val recMin = feedState.recordingDurationSec / 60
    val recSec = feedState.recordingDurationSec % 60
    val ackError = lastCommandAck != null && !lastCommandAck.ok

    Surface(
        color = Color(0xFF131722),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            when {
                ackError -> Color(0xFFEF4444)
                isConnected -> Color(0xFF00E5FF).copy(alpha = 0.65f)
                else -> Color(0xFF334155)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenSetup)
            .testTag("studio_status_footer")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        !isConnected -> "NOT CONNECTED TO CAPTURE STUDIO"
                        else -> "SCENE: ${feedState.activeSceneName.uppercase()}"
                    },
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val secondaryText = when {
                    lastCommandAck != null ->
                        "${if (lastCommandAck.ok) "✓" else "⚠"} ${lastCommandAck.message}"
                    !isConnected -> "Tap here or Setup to pair via Wi-Fi PIN"
                    editMode -> "Edit mode active: tap any slot to customize, long-press to move"
                    else -> buildString {
                        append(if (feedState.isRecording) String.format("REC %02d:%02d", recMin, recSec) else "REC Idle")
                        append("  •  ")
                        append(if (feedState.isStreaming) feedState.streamStatusText else "Stream Offline")
                    }
                }
                Text(
                    text = secondaryText,
                    color = if (ackError) Color(0xFFFCA5A5) else Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("studio_status_ack_text")
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Connection settings",
                tint = if (isConnected) Color(0xFF00E5FF) else Color(0xFF64748B),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
