package com.gratus.antaraal.screens

import android.app.Application
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.testing.TestLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.gratus.antaraal.ui.AntaraalTheme
import com.gratus.antaraal.util.AppLockManager
import com.gratus.antaraal.util.prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class SettingsScreenLockTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }
    }

    private fun enableMindfulLaunchAndAppLock() {
        prefs.edit(commit = true) { putBoolean("mindful_launch_enabled", true) }
        AppLockManager.setPasscode("1234", AppLockManager.LockType.PIN)
    }

    @Test
    fun settingsContent_resetsMindfulLaunchToMainOnStopWhenChallengeRequired() {
        enableMindfulLaunchAndAppLock()
        val lifecycleOwner = TestLifecycleOwner(initialState = Lifecycle.State.RESUMED)

        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    SettingsContent(
                        onNavigateToRoutines = {},
                        onNavigateToWebsiteBlocklist = {}
                    )
                }
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Mindful Launch Settings"))
        composeRule.onNodeWithText("Mindful Launch Settings").performClick()
        composeRule.onNodeWithText("Selected Apps").assertIsDisplayed()

        composeRule.runOnIdle {
            lifecycleOwner.currentState = Lifecycle.State.CREATED
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("App Lock").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Selected Apps").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun settingsContent_resetsMindfulLaunchAppsToMainOnStopWhenChallengeRequired() {
        enableMindfulLaunchAndAppLock()
        val lifecycleOwner = TestLifecycleOwner(initialState = Lifecycle.State.RESUMED)

        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    SettingsContent(
                        onNavigateToRoutines = {},
                        onNavigateToWebsiteBlocklist = {}
                    )
                }
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Mindful Launch Settings"))
        composeRule.onNodeWithText("Mindful Launch Settings").performClick()
        composeRule.onNodeWithText("Selected Apps").performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            lifecycleOwner.currentState = Lifecycle.State.CREATED
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("App Lock").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Selected Apps").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun settingsContent_staysOnMindfulLaunchOnStopWhenChallengeNotRequired() {
        val lifecycleOwner = TestLifecycleOwner(initialState = Lifecycle.State.RESUMED)

        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                    SettingsContent(
                        onNavigateToRoutines = {},
                        onNavigateToWebsiteBlocklist = {}
                    )
                }
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Mindful Launch Settings"))
        composeRule.onNodeWithText("Mindful Launch Settings").performClick()
        composeRule.onNodeWithText("Selected Apps").assertIsDisplayed()

        composeRule.runOnIdle {
            lifecycleOwner.currentState = Lifecycle.State.CREATED
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Selected Apps").assertIsDisplayed()
    }

    @Test
    fun mainSettingsContent_usesRequestUnlockWhenActiveAndSingleVerifyWhenMindfulLaunchOff() {
        enableMindfulLaunchAndAppLock()
        val unlockRequests = mutableListOf<String>()

        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                MainSettingsContent(
                    onNavigate = {},
                    onNavigateToRoutines = {},
                    onNavigateToWebsiteBlocklist = {},
                    onRequestUnlock = { description, _ -> unlockRequests += description }
                )
            }
        }

        composeRule.onNodeWithText("App Lock").performClick()
        composeRule.onNodeWithText("Change App Lock Code").performClick()
        assertEquals(
            listOf("disable App Lock", "change the App Lock code"),
            unlockRequests
        )
    }

    @Test
    fun mainSettingsContent_showsSinglePasscodeDialogWhenMindfulLaunchIsOff() {
        AppLockManager.setPasscode("1234", AppLockManager.LockType.PIN)
        prefs.edit(commit = true) { putBoolean("mindful_launch_enabled", false) }

        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                MainSettingsContent(
                    onNavigate = {},
                    onNavigateToRoutines = {},
                    onNavigateToWebsiteBlocklist = {},
                    onRequestUnlock = { _, _ -> throw AssertionError("Should not request 10x20s challenge") }
                )
            }
        }

        composeRule.onNodeWithText("App Lock").performClick()
        composeRule.onNodeWithText("Verify App Lock").assertIsDisplayed()
    }
}
