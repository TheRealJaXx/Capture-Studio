package com.example

import com.example.deck.DeckActionType
import com.example.deck.DeckButtonConfig
import com.example.deck.DeckGridSize
import com.example.deck.DeckIconKey
import com.example.deck.DeckRepository
import com.example.deck.isDeckButtonActive
import com.example.net.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.io.path.createTempDirectory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeckStage3Test {

    @Test
    fun deckRepositoryCrudGridResizeDragSwapAndPersistence() {
        val tempDir = createTempDirectory("deck_repo_test").toFile()
        try {
            val file = File(tempDir, "deck_layouts.json")
            val repo = DeckRepository(file)

            var store = repo.loadStore()
            assertEquals(1, store.layouts.size)
            assertEquals("Studio Default", store.activeLayout.name)
            assertEquals(4, store.activeLayout.pages.size)
            assertEquals("Scenes", store.activePage.name)
            assertEquals(6, store.activePage.buttons.size)
            assertTrue(file.exists())

            // Swap slot 0 and slot 4 (drag & drop reorder)
            val pageId = store.activePage.id
            val originalSlot0Id = store.activePage.buttons.first { it.slotIndex == 0 }.id
            val originalSlot4Id = store.activePage.buttons.first { it.slotIndex == 4 }.id
            store = repo.moveOrSwapButton(store, pageId, fromSlot = 0, toSlot = 4)
            assertEquals(originalSlot0Id, store.activePage.buttons.first { it.slotIndex == 4 }.id)
            assertEquals(originalSlot4Id, store.activePage.buttons.first { it.slotIndex == 0 }.id)

            // Expand grid to 4x3 (12 capacity) and add button in slot 10
            store = repo.setPageGridSize(store, pageId, DeckGridSize.GRID_4X3)
            assertEquals(4, store.activePage.columns)
            assertEquals(3, store.activePage.rows)

            store = repo.upsertButton(
                store,
                pageId,
                DeckButtonConfig(
                    id = "btn_custom_10",
                    slotIndex = 10,
                    label = "Lower Third",
                    iconKey = DeckIconKey.TEXT,
                    actionType = DeckActionType.TOGGLE_OVERLAY,
                    targetId = "text",
                    requireConfirmation = true
                )
            )
            assertEquals("Lower Third", store.activePage.buttons.first { it.slotIndex == 10 }.label)

            // Shrink grid back to 2x3 (capacity 6) -> slots >= 6 cleanly trimmed
            store = repo.setPageGridSize(store, pageId, DeckGridSize.GRID_2X3)
            assertEquals(2, store.activePage.columns)
            assertEquals(3, store.activePage.rows)
            assertTrue(store.activePage.buttons.all { it.slotIndex < 6 })

            // Reload from disk to verify persistence
            val repoReloaded = DeckRepository(file)
            val reloaded = repoReloaded.loadStore()
            assertEquals(2, reloaded.activePage.columns)
            assertEquals(3, reloaded.activePage.rows)
            assertEquals(originalSlot0Id, reloaded.activePage.buttons.first { it.slotIndex == 4 }.id)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun deckLayoutAndPageCrudPlusExportImportRoundTrip() {
        val tempDir = createTempDirectory("deck_export_test").toFile()
        try {
            val file = File(tempDir, "deck_layouts.json")
            val repo = DeckRepository(file)
            var store = repo.loadStore()

            // Create & duplicate named layouts
            store = repo.createLayout(store, "Retro Console Deck")
            assertEquals(2, store.layouts.size)
            assertEquals("Retro Console Deck", store.activeLayout.name)

            store = repo.addPage(store, "PS2 Filters")
            assertEquals(2, store.activeLayout.pages.size)
            assertEquals(1, store.safePageIndex)

            val page = store.activePage
            store = repo.upsertButton(
                store,
                page.id,
                DeckButtonConfig(
                    id = "btn_img",
                    slotIndex = 0,
                    label = "Enhancer",
                    iconKey = DeckIconKey.SPARKLES,
                    customImagePath = "/data/user/0/local/secret.png",
                    actionType = DeckActionType.TOGGLE_ENHANCEMENT
                )
            )

            // Export JSON strips local private image path cleanly
            val exportedJson = repo.exportLayoutJson(store.activeLayout)
            assertFalse(exportedJson.contains("/data/user/0/local/secret.png"))

            val importRes = repo.importLayoutJson(store, exportedJson)
            assertTrue(importRes.isSuccess)
            val importedStore = importRes.getOrThrow()
            assertEquals(3, importedStore.layouts.size)
            assertEquals("Retro Console Deck (2)", importedStore.activeLayout.name)
            assertNotEquals(store.activeLayout.id, importedStore.activeLayout.id)
            assertNull(importedStore.layouts.last().pages[1].buttons.first().customImagePath)

            // Invalid JSON fails cleanly
            assertTrue(repo.importLayoutJson(importedStore, "{not valid json").isFailure)

            // Delete layouts protects final layout
            var pruned = importedStore
            while (pruned.layouts.size > 1) {
                pruned = repo.deleteLayout(pruned, pruned.layouts.last().id)
            }
            assertEquals(1, pruned.layouts.size)
            val afterLastDelete = repo.deleteLayout(pruned, pruned.layouts.first().id)
            assertEquals(1, afterLastDelete.layouts.size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun authoritativeDeckTallyReflectsFeedStateOnlyWhenConnected() {
        val state = Protocol.FeedState(
            activeSceneId = "scene_brb",
            hdmiVisible = false,
            cameraVisible = true,
            overlayVisible = true,
            logoVisible = false,
            textOverlayVisible = true,
            backdropVisible = true,
            micMuted = true,
            captureMuted = false,
            isRecording = true,
            isStreaming = true,
            enhancementEnabled = true,
            programFullscreen = true
        )

        val sceneBtn = DeckButtonConfig(
            id = "b1",
            slotIndex = 0,
            label = "BRB",
            actionType = DeckActionType.SWITCH_SCENE,
            targetId = "scene_brb"
        )
        val liveBtn = DeckButtonConfig(
            id = "b2",
            slotIndex = 1,
            label = "LIVE",
            actionType = DeckActionType.TOGGLE_STREAM
        )
        val logoBtn = DeckButtonConfig(
            id = "b3",
            slotIndex = 2,
            label = "Logo",
            actionType = DeckActionType.TOGGLE_OVERLAY,
            targetId = "logo"
        )

        // When disconnected, authoritative tally MUST stay false
        assertFalse(isDeckButtonActive(sceneBtn, state, isConnected = false))
        assertFalse(isDeckButtonActive(liveBtn, state, isConnected = false))

        // When connected, tally mirrors exact main studio state
        assertTrue(isDeckButtonActive(sceneBtn, state, isConnected = true))
        assertTrue(isDeckButtonActive(liveBtn, state, isConnected = true))
        assertFalse(isDeckButtonActive(logoBtn, state, isConnected = true))
    }
}
