package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.dagus.data.service.SupabaseConfigResolver
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w600dp-h960dp-port-xhdpi")
class PortraitTabletAdaptiveTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun disableLiveNetwork() {
            SupabaseConfigResolver.disableNetworkForTests = true
        }

        @JvmStatic
        @AfterClass
        fun restoreLiveNetwork() {
            SupabaseConfigResolver.disableNetworkForTests = false
        }
    }

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `portrait tablet shows scrollable side rail, direct Ajustes button, and two-pane POS`() {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("login_username_input").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("login_username_input").performTextInput("admin")
        composeTestRule.onNodeWithTag("login_password_input").performTextInput("dagus2026")
        composeTestRule.onNodeWithTag("login_submit_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag("rail_pos_screen").fetchSemanticsNodes().isNotEmpty()
        }

        assertTrue(composeTestRule.onAllNodesWithTag("rail_settings_screen").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("tablet_topbar_settings_button").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithTag("tablet_pos_cart_pane").fetchSemanticsNodes().isNotEmpty())

        // Verify direct top-bar Ajustes button works on portrait tablet
        composeTestRule.onNodeWithTag("tablet_topbar_settings_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(composeTestRule.onAllNodesWithTag("settings_tab_users").fetchSemanticsNodes().isNotEmpty())

        // Logout works without snackbar overlap
        composeTestRule.onNodeWithTag("rail_logout_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("login_username_input").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
