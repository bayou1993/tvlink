package com.tvtools.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Launch smoke test.
 *
 * A fresh install shows welcome and personalization. A returning user can land on Home or
 * the controls for their automatically reconnected TV.
 */
@RunWith(AndroidJUnit4::class)
class AppLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesToSetupHomeOrConnectedDevice() {
        assertLaunchScreen()
        composeRule.activityRule.scenario.recreate()
        assertLaunchScreen()
    }

    private fun assertLaunchScreen() {
        composeRule.waitUntil(timeoutMillis = 20_000) { launchScreenVisible() }

        assertTrue(
            "Expected welcome, guided setup, Home, or the connected device controls to be visible",
            launchScreenVisible(),
        )
    }

    private fun launchScreenVisible() =
        welcomeNodes().isNotEmpty() || onboardingNodes().isNotEmpty() ||
            homeNodes().isNotEmpty() || connectedDeviceNodes().isNotEmpty()

    private fun welcomeNodes() =
        composeRule.onAllNodesWithText(composeRule.activity.getString(R.string.welcome_title)).fetchSemanticsNodes()

    private fun onboardingNodes() =
        composeRule.onAllNodesWithText(composeRule.activity.getString(R.string.skip)).fetchSemanticsNodes()

    private fun homeNodes() =
        composeRule.onAllNodesWithText(composeRule.activity.getString(R.string.app_name)).fetchSemanticsNodes()

    private fun connectedDeviceNodes() = composeRule
        .onAllNodesWithContentDescription(composeRule.activity.getString(R.string.remote_control))
        .fetchSemanticsNodes()
}
