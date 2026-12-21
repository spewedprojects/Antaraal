package com.gratus.antaraal.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import com.gratus.antaraal.R
import com.gratus.antaraal.util.AppLockManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    onNavigateToRoutines: () -> Unit,
    onNavigateToWebsiteBlocklist: () -> Unit,
    onRequestUnlock: (String, () -> Unit) -> Unit = { _, onVerified -> onVerified() }
) {
    var currentScreen by remember { mutableStateOf<SettingsScreenRoute>(SettingsScreenRoute.Main) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP &&
                (currentScreen == SettingsScreenRoute.MindfulLaunch ||
                    currentScreen == SettingsScreenRoute.MindfulLaunchApps) &&
                AppLockManager.shouldRequireChallenge()
            ) {
                currentScreen = SettingsScreenRoute.Main
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AnimatedVisibility(
                visible = currentScreen == SettingsScreenRoute.Main,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                MediumTopAppBar(
                    title = { Text(stringResource(R.string.settings)) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    scrollBehavior = scrollBehavior
                )
            }
        }
    ) { paddingValues ->
        AnimatedContent(
            targetState = currentScreen,
            transitionSpec = {
                if (targetState != SettingsScreenRoute.Main) {
                    slideInHorizontally(
                        initialOffsetX = { it },
                        animationSpec = tween(100)
                    ) + fadeIn(animationSpec = tween(100)) togetherWith
                            slideOutHorizontally(
                                targetOffsetX = { -it / 3 },
                                animationSpec = tween(100)
                            ) + fadeOut(animationSpec = tween(100))
                } else {
                    slideInHorizontally(
                        initialOffsetX = { -it / 3 },
                        animationSpec = tween(100)
                    ) + fadeIn(animationSpec = tween(100)) togetherWith
                            slideOutHorizontally(
                                targetOffsetX = { it },
                                animationSpec = tween(100)
                            ) + fadeOut(animationSpec = tween(100))
                }
            },
            label = "settings_screen_transition"
        ) { screen ->
            when (screen) {
                SettingsScreenRoute.Main -> MainSettingsContent(
                    contentPadding = paddingValues,
                    onNavigate = { currentScreen = it },
                    onNavigateToRoutines = onNavigateToRoutines,
                    onNavigateToWebsiteBlocklist = onNavigateToWebsiteBlocklist,
                    onRequestUnlock = onRequestUnlock
                )

                // Pomodoro removed

                SettingsScreenRoute.Notifications -> NotificationSettingsContent(
                    onBackPressed = { currentScreen = SettingsScreenRoute.Main }
                )

                SettingsScreenRoute.MindfulLaunch -> MindfulLaunchSettingsContent(
                    onBackPressed = { currentScreen = SettingsScreenRoute.Main },
                    onNavigateToApps = { currentScreen = SettingsScreenRoute.MindfulLaunchApps }
                )

                SettingsScreenRoute.MindfulLaunchApps -> MindfulLaunchAppsScreen(
                    onBackPressed = { currentScreen = SettingsScreenRoute.MindfulLaunch },
                    onRequestUnlock = onRequestUnlock
                )
            }
        }
    }
}

