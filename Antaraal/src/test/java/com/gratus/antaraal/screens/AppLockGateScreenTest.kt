package com.gratus.antaraal.screens

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.gratus.antaraal.ui.AntaraalTheme
import com.gratus.antaraal.util.AppLockManager
import com.gratus.antaraal.util.prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class AppLockGateScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }
        AppLockManager.setPasscode("1234", AppLockManager.LockType.PIN)
    }

    @Test
    fun cancelButton_invokesOnCancelWithoutUnlocking() {
        var cancelled = false
        var unlocked = false

        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                AppLockGateScreen(
                    actionDescription = "disable App Lock",
                    onCancel = { cancelled = true },
                    onUnlocked = { unlocked = true }
                )
            }
        }

        composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(cancelled)
        assertFalse(unlocked)
    }

    @Test
    fun validEntry_advancesCountAndStartsCooldown() {
        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                AppLockGateScreen(
                    actionDescription = "deactivate Mindful Launch",
                    onCancel = {},
                    onUnlocked = {}
                )
            }
        }

        composeRule.onNodeWithText("Enter PIN").performTextInput("1")
        composeRule.onNodeWithText("Enter PIN").performTextInput("2")
        composeRule.onNodeWithText("Enter PIN").performTextInput("3")
        composeRule.onNodeWithText("Enter PIN").performTextInput("4")
        composeRule.onNodeWithText("Verify Entry (1/10)").performClick()

        composeRule.onNodeWithText("1 / 10 verified").assertIsDisplayed()
        composeRule.onNodeWithText("Entry 2 of 10").assertIsDisplayed()
    }

    @Test
    fun backgroundSurface_doesNotExposeSpuriousClickActionOrPassClicksThrough() {
        var backgroundClicks = 0

        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Button(onClick = { backgroundClicks++ }) {
                        Text("Behind Overlay")
                    }
                    AppLockGateScreen(
                        actionDescription = "disable App Lock",
                        onCancel = {},
                        onUnlocked = {}
                    )
                }
            }
        }

        val rootNode = composeRule.onRoot().fetchSemanticsNode()
        assertFalse(SemanticsActions.OnClick in rootNode.config)
        composeRule.onNodeWithText("App Lock").performClick()
        assertEquals(0, backgroundClicks)
    }

    @Test
    fun modalDialogHosting_isolatesAppLockGateScreenInDialogWindow() {
        var cancelled = false

        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                Dialog(
                    onDismissRequest = { cancelled = true },
                    properties = DialogProperties(
                        dismissOnBackPress = true,
                        dismissOnClickOutside = false,
                        usePlatformDefaultWidth = false,
                        decorFitsSystemWindows = false,
                        windowTitle = "App Lock"
                    )
                ) {
                    AppLockGateScreen(
                        actionDescription = "open Mindful Launch settings",
                        onCancel = { cancelled = true },
                        onUnlocked = {}
                    )
                }
            }
        }

        composeRule.onNode(isDialog()).assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        assertTrue(cancelled)
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp-mdpi")
    fun cancelButton_onCompactViewportIsScrollableAndClickable() {
        var cancelled = false

        composeRule.setContent {
            AntaraalTheme(darkTheme = false) {
                AppLockGateScreen(
                    actionDescription = "disable App Lock",
                    onCancel = { cancelled = true },
                    onUnlocked = {}
                )
            }
        }

        composeRule.onNodeWithText("Cancel").performScrollTo().performClick()
        assertTrue(cancelled)
    }
}
