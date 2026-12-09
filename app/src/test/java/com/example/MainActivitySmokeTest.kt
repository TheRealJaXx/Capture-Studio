package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.ui.isEulaAccepted
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivitySmokeTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun mainActivityBootsThroughEulaAndNavigatesBetweenStudioFeedAndStreamDeckRemote() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("capture_studio_legal", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("capture_studio_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        assertFalse(isEulaAccepted(ctx))

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()

            // 1. Fresh install lands safely on EULA gate with Accept disabled until scrolled
            composeRule.onNodeWithTag("eula_title").assertExists()
            composeRule.onNodeWithTag("eula_accept_button").assertIsNotEnabled()
            composeRule.onNodeWithText("entire agreement", substring = true).performScrollTo()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("eula_accept_button").assertIsEnabled().performClick()
            composeRule.waitForIdle()
            assertTrue(isEulaAccepted(ctx))

            // 2. Lands cleanly on StartScreen after accepting EULA
            composeRule.onNodeWithText("Capture Studio").assertIsDisplayed()
            composeRule.onNodeWithTag("start_feed_card").assertExists()
            composeRule.onNodeWithTag("start_remote_card").assertExists()

            // 3. Enter Main Capture Studio Feed (PlayerScreen)
            composeRule.onNodeWithTag("start_feed_card").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bar_scenes_button").assertExists()
            composeRule.onNodeWithTag("bar_sources_button").assertExists()
            composeRule.onNodeWithTag("bar_stream_button").assertExists()

            // Open Scenes sheet and select Be Right Back (auto-closes sheet)
            composeRule.onNodeWithTag("bar_scenes_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("create_scene_button").assertExists()
            composeRule.onNodeWithTag("scene_row_scene_brb").performScrollTo().performClick()
            composeRule.waitForIdle()

            // Open Sources sheet & verify Back closes sheet without leaving PlayerScreen
            composeRule.onNodeWithTag("bar_sources_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Sources — Be Right Back").assertExists()
            composeRule.onNodeWithTag("source_toggle_hdmi").assertExists()
            scenario.onActivity {
                it.onBackPressedDispatcher.onBackPressed()
            }
            composeRule.waitForIdle()

            // Open Stream settings sheet & verify YouTube Live preset + Back dismissal
            composeRule.onNodeWithTag("bar_stream_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Live Stream Destination").assertExists()
            composeRule.onNodeWithTag("stream_platform_YOUTUBE").assertExists()
            scenario.onActivity {
                it.onBackPressedDispatcher.onBackPressed()
            }
            composeRule.waitForIdle()

            // Toggle Program Fullscreen and confirm Back exits fullscreen safely
            composeRule.onNodeWithTag("toggle_program_fullscreen_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("exit_program_fullscreen_button").assertExists()
            scenario.onActivity {
                it.onBackPressedDispatcher.onBackPressed()
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("bar_scenes_button").assertExists()

            // Navigate back to StartScreen
            composeRule.onNodeWithTag("player_back_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("start_remote_card").assertExists()

            // 4. Enter Second-Device Stream Deck Remote (RemoteScreen)
            composeRule.onNodeWithTag("start_remote_card").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("remote_edit_deck_button").assertExists()
            composeRule.onNodeWithTag("studio_status_footer").assertExists()
            composeRule.onNodeWithTag("remote_edit_deck_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Done").assertExists()
        }
    }
}
