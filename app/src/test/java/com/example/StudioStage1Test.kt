package com.example

import com.example.net.Protocol
import com.example.player.ScaleMode
import com.example.studio.BackdropStyle
import com.example.studio.SceneRepository
import com.example.studio.StreamConfig
import com.example.studio.StreamPlatformPreset
import com.example.studio.StudioCommandActions
import com.example.studio.TextPosition
import com.example.ui.CameraLayout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioStage1Test {

    @Test
    fun sceneRepositoryDefaultScenesAndCrudPersistence() {
        val tempDir = createTempDirectory("scene_repo_test").toFile()
        try {
            val file = File(tempDir, "studio_scenes.json")
            val repo = SceneRepository(file)

            val initial = repo.loadStore()
            assertEquals(5, initial.scenes.size)
            assertEquals("Gameplay", initial.activeScene.name)
            assertTrue(file.exists())

            // Create scene
            val created = repo.createScene(initial, "Boss Rush")
            assertEquals(6, created.scenes.size)
            assertEquals("Boss Rush", created.activeScene.name)
            val createdId = created.activeScene.id

            // Rename scene
            val renamed = repo.renameScene(created, createdId, "Retro Speedrun")
            assertEquals("Retro Speedrun", renamed.scenes.first { it.id == createdId }.name)

            // Update sources on scene
            val updatedSources = repo.updateScene(renamed, createdId) { s ->
                s.copy(
                    hdmiEnabled = true,
                    hdmiScaleMode = ScaleMode.FILL,
                    cameraLayout = CameraLayout.PIP_BOTTOM_RIGHT,
                    textOverlay = s.textOverlay.copy(
                        enabled = true,
                        headline = "WORLD RECORD PACE",
                        position = TextPosition.BOTTOM_CENTER
                    ),
                    backdrop = s.backdrop.copy(
                        enabled = true,
                        style = BackdropStyle.GRADIENT_EMERALD
                    )
                )
            }

            // Duplicate scene
            val duplicated = repo.duplicateScene(updatedSources, createdId)
            assertEquals(7, duplicated.scenes.size)
            assertEquals("Retro Speedrun Copy", duplicated.activeScene.name)
            assertNotEquals(createdId, duplicated.activeScene.id)
            assertEquals(CameraLayout.PIP_BOTTOM_RIGHT, duplicated.activeScene.cameraLayout)
            assertTrue(duplicated.activeScene.textOverlay.enabled)

            // Reload fresh from disk to confirm durability
            val repo2 = SceneRepository(file)
            val reloaded = repo2.loadStore()
            assertEquals(7, reloaded.scenes.size)
            assertEquals(duplicated.activeScene.id, reloaded.activeSceneId)
            assertEquals("WORLD RECORD PACE", reloaded.activeScene.textOverlay.headline)

            // Delete scene down to 1 -> last scene cannot be deleted
            var pruned = reloaded
            while (pruned.scenes.size > 1) {
                val idToRemove = pruned.scenes.last().id
                pruned = repo2.deleteScene(pruned, idToRemove)
            }
            assertEquals(1, pruned.scenes.size)
            val afterAttemptedDeleteLast = repo2.deleteScene(pruned, pruned.scenes.first().id)
            assertEquals(1, afterAttemptedDeleteLast.scenes.size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun protocolV2StateCommandAndAckRoundTripWithLegacyCompat() {
        val state = Protocol.FeedState(
            captureGain = 0.9f,
            captureMuted = false,
            micGain = 0.65f,
            micMuted = true,
            micAvailable = true,
            localMonitor = false,
            audioStreaming = true,
            activeSceneId = "scene_intermission",
            activeSceneName = "Intermission",
            scenes = listOf(
                Protocol.SceneSummary("scene_gameplay", "Gameplay"),
                Protocol.SceneSummary("scene_intermission", "Intermission")
            ),
            hdmiVisible = true,
            cameraVisible = true,
            cameraFront = true,
            overlayVisible = true,
            logoVisible = true,
            textOverlayVisible = true,
            backdropVisible = false,
            isRecording = true,
            recordingDurationSec = 142L,
            isStreaming = true,
            streamStatusText = "Live • YouTube Live",
            enhancementEnabled = true,
            programFullscreen = true,
            scaleModeFill = true
        )

        val stateJson = Protocol.createStateMessage(state)
        val parsedState = Protocol.parseStateMessage(JSONObject(stateJson))
        assertEquals(state.activeSceneId, parsedState.activeSceneId)
        assertEquals(state.activeSceneName, parsedState.activeSceneName)
        assertEquals(2, parsedState.scenes.size)
        assertTrue(parsedState.cameraVisible)
        assertTrue(parsedState.logoVisible)
        assertTrue(parsedState.textOverlayVisible)
        assertTrue(parsedState.isRecording)
        assertEquals(142L, parsedState.recordingDurationSec)
        assertTrue(parsedState.isStreaming)
        assertEquals("Live • YouTube Live", parsedState.streamStatusText)
        assertTrue(parsedState.enhancementEnabled)
        assertTrue(parsedState.programFullscreen)
        assertTrue(parsedState.scaleModeFill)

        // Legacy payload missing v2 fields still parses safely with defaults
        val legacyJson = JSONObject("""{"t":"state","captureGain":0.5,"micMuted":true}""")
        val parsedLegacy = Protocol.parseStateMessage(legacyJson)
        assertEquals(0.5f, parsedLegacy.captureGain, 0.001f)
        assertTrue(parsedLegacy.micMuted)
        assertEquals("scene_gameplay", parsedLegacy.activeSceneId)
        assertFalse(parsedLegacy.isRecording)

        // Command & ACK round-trip
        val cmdStr = Protocol.createCommandMessage(
            cmdId = "abc123",
            action = StudioCommandActions.SWITCH_SCENE,
            targetId = "scene_brb",
            floatArg = 0.8f,
            boolArg = true
        )
        val parsedCmd = Protocol.parseCommandMessage(JSONObject(cmdStr))
        assertEquals("abc123", parsedCmd.cmdId)
        assertEquals(StudioCommandActions.SWITCH_SCENE, parsedCmd.action)
        assertEquals("scene_brb", parsedCmd.targetId)
        assertEquals(0.8f, parsedCmd.floatArg ?: 0f, 0.001f)
        assertEquals(true, parsedCmd.boolArg)

        val ackStr = Protocol.createCommandAckMessage(
            cmdId = "abc123",
            ok = true,
            action = StudioCommandActions.SWITCH_SCENE,
            message = "Switched to Be Right Back"
        )
        val parsedAck = Protocol.parseCommandAckMessage(JSONObject(ackStr))
        assertEquals("abc123", parsedAck.cmdId)
        assertTrue(parsedAck.ok)
        assertEquals(StudioCommandActions.SWITCH_SCENE, parsedAck.action)
        assertEquals("Switched to Be Right Back", parsedAck.message)
    }

    @Test
    fun streamConfigBuildsIngestUrlCleanly() {
        val cfg = StreamConfig(
            platform = StreamPlatformPreset.YOUTUBE,
            serverUrl = "rtmp://a.rtmp.youtube.com/live2/",
            streamKey = "/abcd-1234-efgh"
        )
        assertEquals("rtmp://a.rtmp.youtube.com/live2/abcd-1234-efgh", cfg.effectiveIngestUrl())
    }
}
