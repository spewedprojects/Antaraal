package com.gratus.antaraal.util

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class AppLockManagerTest {

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }
    }

    @Test
    fun shouldRequireChallenge_onlyTrueWhenLockEnabledAndMindfulLaunchActive() {
        assertFalse(AppLockManager.shouldRequireChallenge())

        prefs.edit(commit = true) { putBoolean("mindful_launch_enabled", true) }
        assertFalse(AppLockManager.shouldRequireChallenge())

        AppLockManager.setPasscode("1234", AppLockManager.LockType.PIN)
        assertTrue(AppLockManager.shouldRequireChallenge())

        AppLockManager.setLockEnabled(false)
        assertFalse(AppLockManager.shouldRequireChallenge())

        AppLockManager.setLockEnabled(true)
        prefs.edit(commit = true) { putBoolean("mindful_launch_enabled", false) }
        assertFalse(AppLockManager.shouldRequireChallenge())
    }

    @Test
    fun setLockEnabled_withoutPasscodeRemainsDisabled() {
        AppLockManager.setLockEnabled(true)
        assertFalse(AppLockManager.isLockEnabled())
    }

    @Test
    fun verifyPasscode_acceptsConfiguredCodeAndRejectsWrongCode() {
        AppLockManager.setPasscode("ab12CD", AppLockManager.LockType.ALPHANUMERIC)
        assertEquals(AppLockManager.LockType.ALPHANUMERIC, AppLockManager.getLockType())
        assertTrue(AppLockManager.verifyPasscode("ab12CD"))
        assertFalse(AppLockManager.verifyPasscode("ab12cd"))
        assertFalse(AppLockManager.verifyPasscode("1234"))
    }

    @Test
    fun getLockType_invalidStoredValueFallsBackToPin() {
        prefs.edit(commit = true) { putString("app_lock_type", "UNKNOWN_MODE") }
        assertEquals(AppLockManager.LockType.PIN, AppLockManager.getLockType())
    }
}
