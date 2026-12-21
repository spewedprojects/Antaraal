package com.gratus.antaraal.screens

import android.app.Application
import android.content.Context
import android.content.pm.LauncherApps
import android.os.UserHandle
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.gratus.antaraal.util.MindfulLaunchManager
import com.gratus.antaraal.util.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MindfulLaunchAppsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var launcherApps: LauncherApps

    private val personalUser: UserHandle = UserHandle.getUserHandleForUid(0)
    private val workUser: UserHandle = UserHandle.getUserHandleForUid(100_000)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun fakeApp(
        packageName: String,
        label: String,
        user: UserHandle,
        isBlacklisted: Boolean
    ) = BlacklistedApp(
        packageName = packageName,
        label = label,
        icon = ImageBitmap(1, 1),
        isBlacklisted = isBlacklisted,
        user = user
    )

    private fun createViewModel(initialApps: List<BlacklistedApp>) = MindfulLaunchAppsViewModel(
        launcherApps = launcherApps,
        packageManager = context.packageManager,
        currentPackageName = context.packageName,
        ioDispatcher = testDispatcher,
        appsLoader = { initialApps }
    )

    @Test
    fun toggleApp_addingPackageUpdatesAllProfilesMatchingPackageName() = runTest(testDispatcher) {
        val personal = fakeApp("com.example.chat", "Chat", personalUser, isBlacklisted = false)
        val work = fakeApp("com.example.chat", "Chat", workUser, isBlacklisted = false)
        val viewModel = createViewModel(listOf(personal, work))
        advanceUntilIdle()

        val result = viewModel.toggleApp(personal)
        assertTrue(result)
        assertTrue(MindfulLaunchManager.isMindfulApp("com.example.chat"))

        val apps = (viewModel.uiState.value as AllowedAppsState.Success).apps
        assertEquals(2, apps.size)
        assertTrue(apps.all { it.isBlacklisted })
    }

    @Test
    fun removeApp_clearsAllProfilesMatchingPackageName() = runTest(testDispatcher) {
        MindfulLaunchManager.setMindfulApps(setOf("com.example.chat"))
        val personal = fakeApp("com.example.chat", "Chat", personalUser, isBlacklisted = true)
        val work = fakeApp("com.example.chat", "Chat", workUser, isBlacklisted = true)
        val viewModel = createViewModel(listOf(personal, work))
        advanceUntilIdle()

        val result = viewModel.removeApp(personal)
        assertTrue(result)
        assertFalse(MindfulLaunchManager.isMindfulApp("com.example.chat"))

        val apps = (viewModel.uiState.value as AllowedAppsState.Success).apps
        assertTrue(apps.none { it.isBlacklisted })
    }

    @Test
    fun removeApp_strictlyBlockedPackageReturnsFalseAndKeepsState() = runTest(testDispatcher) {
        val futureMs = System.currentTimeMillis() + 60 * 60 * 1000L
        assertTrue(MindfulLaunchManager.setAppBlockedUntil("com.example.video", futureMs))

        val video = fakeApp("com.example.video", "Video", personalUser, isBlacklisted = true)
        val viewModel = createViewModel(listOf(video))
        advanceUntilIdle()

        assertFalse(viewModel.removeApp(video))
        assertFalse(viewModel.toggleApp(video))
        assertTrue(MindfulLaunchManager.isMindfulApp("com.example.video"))

        val apps = (viewModel.uiState.value as AllowedAppsState.Success).apps
        assertTrue(apps.single().isBlacklisted)
    }

    @Test
    fun removeApp_whenAlreadyAbsentFromPrefsStillSyncsUiState() = runTest(testDispatcher) {
        val staleBlacklisted = fakeApp("com.example.stale", "Stale", personalUser, isBlacklisted = true)
        val viewModel = createViewModel(listOf(staleBlacklisted))
        advanceUntilIdle()

        assertTrue(viewModel.removeApp(staleBlacklisted))
        assertFalse(MindfulLaunchManager.isMindfulApp("com.example.stale"))

        val apps = (viewModel.uiState.value as AllowedAppsState.Success).apps
        assertFalse(apps.single().isBlacklisted)
    }
}
