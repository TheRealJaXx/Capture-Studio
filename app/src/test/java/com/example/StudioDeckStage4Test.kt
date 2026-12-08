package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.example.capture.QualityMode
import com.example.capture.UvcCaptureEngine
import com.example.deck.DeckActionType
import com.example.deck.DeckButtonConfig
import com.example.deck.DeckGridSize
import com.example.deck.DeckRepository
import com.example.net.ConnectionStatus
import com.example.net.Protocol
import com.example.net.RemoteAudioStats
import com.example.player.MjpegPlayer
import com.example.player.PlayerStats
import com.example.player.ScaleMode
import com.example.ui.DeckButtonEditorSheet
import com.example.ui.DeckLayoutManagerSheet
import com.example.ui.PlayerScreen
import com.example.ui.RemoteScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioDeckStage4Test {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun remoteScreenRendersStreamDeckWithoutSponsorAndGuardsDestructiveButton() {
        val store = DeckRepository.defaultStore().copy(activePageIndex = 1) // Production page ("Go Live" requires confirm)
        var executedBtn: DeckButtonConfig? = null

        composeTestRule.setContent {
            RemoteScreen(
                connectionStatus = ConnectionStatus.CONNECTED,
                discoveredFeeds = emptyList(),
                connectedFeedIp = "192.168.1.40",
                latencyMs = 12L,
                feedState = Protocol.FeedState(
                    activeSceneId = "scene_gameplay",
                    activeSceneName = "Gameplay",
                    isRecording = false,
                    isStreaming = false,
                    streamStatusText = "Offline"
                ),
                micMeter = Protocol.SourceMeter.SILENCE,
                captureMeter = Protocol.SourceMeter.SILENCE,
                audioStats = RemoteAudioStats(),
                isListening = false,
                monitorVolume = 1.0f,
                onSetGain = { _, _ -> },
                onSetMute = { _, _ -> },
                onButtonClick = {},
                onToggleListen = {},
                onSetMonitorVolume = {},
                onConnectToFeed = { _, _ -> },
                onReconnect = {},
                onNavigateBack = {},
                deckStore = store,
                lastCommandAck = Protocol.CommandAck(
                    cmdId = "c1",
                    ok = true,
                    action = "SWITCH_SCENE",
                    message = "Scene: Gameplay"
                ),
                onExecuteDeckButton = { executedBtn = it }
            )
        }

        // Legacy sponsor/placeholder banner is gone
        composeTestRule.onNodeWithText("SPONSOR AD PLACEHOLDER").assertDoesNotExist()
        composeTestRule.onNodeWithTag("sponsor_bottom_banner").assertDoesNotExist()

        // Studio status footer shows authoritative scene & ack message
        composeTestRule.onNodeWithTag("studio_status_footer").assertIsDisplayed()
        composeTestRule.onNodeWithText("SCENE: GAMEPLAY").assertIsDisplayed()
        composeTestRule.onNodeWithText("✓ Scene: Gameplay").assertIsDisplayed()

        // Tapping destructive Go Live button shows confirmation dialog & blocks immediate execution
        composeTestRule.onNodeWithTag("deck_slot_0").performClick()
        assertEquals(null, executedBtn)
        composeTestRule.onNodeWithTag("confirm_deck_action_dialog").assertIsDisplayed()

        // Confirming executes command
        composeTestRule.onNodeWithTag("confirm_deck_action_yes").performClick()
        assertNotNull(executedBtn)
        assertEquals(DeckActionType.TOGGLE_STREAM, executedBtn!!.actionType)
    }

    @Test
    fun remoteScreenPagingEditModeAndEmptySlotAddFlow() {
        var store by mutableStateOf(DeckRepository.defaultStore())
        var editMode by mutableStateOf(false)

        composeTestRule.setContent {
            RemoteScreen(
                connectionStatus = ConnectionStatus.CONNECTED,
                discoveredFeeds = emptyList(),
                connectedFeedIp = "192.168.1.40",
                latencyMs = 9L,
                feedState = Protocol.FeedState(activeSceneId = "scene_gameplay", activeSceneName = "Gameplay"),
                micMeter = Protocol.SourceMeter.SILENCE,
                captureMeter = Protocol.SourceMeter.SILENCE,
                audioStats = RemoteAudioStats(),
                isListening = false,
                monitorVolume = 1.0f,
                onSetGain = { _, _ -> },
                onSetMute = { _, _ -> },
                onButtonClick = {},
                onToggleListen = {},
                onSetMonitorVolume = {},
                onConnectToFeed = { _, _ -> },
                onReconnect = {},
                onNavigateBack = {},
                deckStore = store,
                deckEditMode = editMode,
                onToggleDeckEditMode = { editMode = !editMode },
                onSelectDeckPage = { idx -> store = store.copy(activePageIndex = idx) }
            )
        }

        composeTestRule.onNodeWithText("Gameplay").assertIsDisplayed()

        // Page forward to Production
        composeTestRule.onNodeWithTag("shortcuts_next_page").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Go Live").assertIsDisplayed()

        // Toggle Edit Mode on
        composeTestRule.onNodeWithTag("remote_edit_deck_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(editMode)
        composeTestRule.onNodeWithText("Done").assertIsDisplayed()
    }

    @Test
    fun deckButtonEditorSheetCreatesAndSavesCustomButton() {
        var saved: DeckButtonConfig? = null
        composeTestRule.setContent {
            DeckButtonEditorSheet(
                slotIndex = 2,
                existingButton = null,
                availableScenes = listOf(
                    Protocol.SceneSummary("scene_gameplay", "Gameplay"),
                    Protocol.SceneSummary("scene_brb", "Be Right Back")
                ),
                totalPages = 4,
                pendingImportedImagePath = null,
                onRequestImportImage = {},
                onClearPendingImage = {},
                onSaveButton = { saved = it },
                onDeleteButton = {},
                onDismiss = {}
            )
        }

        composeTestRule.onNodeWithTag("deck_btn_label_input").performScrollTo().performTextReplacement("Cut to BRB")
        composeTestRule.onNodeWithTag("deck_action_chip_TOGGLE_REC").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("deck_btn_confirm_switch").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("deck_btn_save").performScrollTo().performClick()

        assertNotNull(saved)
        assertEquals(2, saved!!.slotIndex)
        assertEquals("Cut to BRB", saved!!.label)
        assertEquals(DeckActionType.TOGGLE_REC, saved!!.actionType)
        assertTrue(saved!!.requireConfirmation)
    }

    @Test
    fun deckLayoutManagerSheetChangesGridAndTriggersExportImport() {
        val store = DeckRepository.defaultStore()
        var gridPicked: DeckGridSize? = null
        var exported = false
        var imported = false

        composeTestRule.setContent {
            DeckLayoutManagerSheet(
                deckStore = store,
                onSelectLayout = {},
                onCreateLayout = {},
                onRenameLayout = { _, _ -> },
                onDuplicateLayout = {},
                onDeleteLayout = {},
                onSelectPage = {},
                onAddPage = {},
                onDeletePage = {},
                onSetGridSize = { _, grid -> gridPicked = grid },
                onExportLayout = { exported = true },
                onImportLayout = { imported = true },
                onDismiss = {}
            )
        }

        composeTestRule.onNodeWithTag("deck_grid_4x3").performScrollTo().performClick()
        assertEquals(DeckGridSize.GRID_4X3, gridPicked)

        composeTestRule.onNodeWithTag("deck_export_json_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("deck_import_json_button").performScrollTo().performClick()
        assertTrue(exported)
        assertTrue(imported)
    }

    @Test
    fun playerScreenProgramFullscreenHidesStudioBarsAndShowsExitPill() {
        val mjpegPlayer = MjpegPlayer {}
        val uvcEngine = UvcCaptureEngine(mjpegPlayer, { _, _, _, _ -> }, {})
        var fullscreen by mutableStateOf(false)

        composeTestRule.setContent {
            PlayerScreen(
                uvcCaptureEngine = uvcEngine,
                mjpegPlayer = mjpegPlayer,
                stats = PlayerStats(),
                currentQualityMode = QualityMode.DEFAULT_720P_60,
                supportedQualityModes = listOf(QualityMode.DEFAULT_720P_60),
                scaleMode = ScaleMode.FIT,
                isStatsOverlayVisible = false,
                availableAudioDevices = emptyList(),
                selectedAudioDevice = null,
                audioVolume = 1.0f,
                isAudioMuted = false,
                localMonitorEnabled = false,
                feedServerIp = "127.0.0.1",
                feedPin = "1234",
                isRemoteConnected = false,
                feedbackWarningVisible = false,
                onSelectQualityMode = {},
                onToggleScaleMode = {},
                onToggleStatsOverlay = {},
                onSelectAudioDevice = {},
                onAudioVolumeChange = {},
                onToggleAudioMute = {},
                onToggleLocalMonitor = {},
                onDismissFeedbackWarning = {},
                onNavigateBack = {},
                isProgramFullscreen = fullscreen,
                onToggleProgramFullscreen = { fullscreen = !fullscreen }
            )
        }

        composeTestRule.onNodeWithTag("bar_scenes_button").assertExists()
        composeTestRule.onNodeWithTag("toggle_program_fullscreen_button").performClick()
        composeTestRule.waitForIdle()

        assertTrue(fullscreen)
        composeTestRule.onNodeWithTag("bar_scenes_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("exit_program_fullscreen_button").assertIsDisplayed()

        composeTestRule.onNodeWithTag("exit_program_fullscreen_button").performClick()
        composeTestRule.waitForIdle()
        assertFalse(fullscreen)
        composeTestRule.onNodeWithTag("bar_scenes_button").assertExists()
    }
}
