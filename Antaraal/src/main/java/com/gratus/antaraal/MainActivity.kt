package com.gratus.antaraal

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.gratus.antaraal.intro.AppIntroActivity
import com.gratus.antaraal.navigation.Screen
import com.gratus.antaraal.screens.*
import com.gratus.antaraal.ui.AntaraalTheme
import com.gratus.antaraal.util.applyDefaults
import com.gratus.antaraal.util.*

class MainActivity: ComponentActivity() {
    private var hasCheckedPermissions = false

    private val usageStatsManager by lazy { getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager }
    private val launcherApps by lazy { getSystemService(LAUNCHER_APPS_SERVICE) as LauncherApps }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyDefaults()

        val shouldNavigateToRoutines = intent?.getBooleanExtra("navigate_to_routines", false) == true

        setContent {
            val navController = rememberNavController()
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentDestination = navBackStackEntry?.destination
            val showAccessibilityDialog = remember { mutableStateOf(false) }

            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            var hasUnlockedChallengeThisSession by remember { mutableStateOf(false) }
            var requireGateNow by remember { mutableStateOf(AppLockManager.shouldGateAppNow()) }
            var lockResetNonce by remember { mutableIntStateOf(0) }

            DisposableEffect(lifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    when (event) {
                        androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                            if (!hasUnlockedChallengeThisSession) {
                                requireGateNow = AppLockManager.shouldGateAppNow()
                            }
                        }
                        androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                            hasUnlockedChallengeThisSession = false
                            requireGateNow = AppLockManager.shouldGateAppNow()
                            lockResetNonce++
                        }
                        else -> {}
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(shouldNavigateToRoutines) {
                if (shouldNavigateToRoutines) {
                    navController.navigate(Screen.Routines) { launchSingleTop = true }
                }
            }

            AntaraalTheme {
                if (requireGateNow && !hasUnlockedChallengeThisSession) {
                    key(lockResetNonce) {
                        AppLockGateScreen(
                            onUnlocked = {
                                hasUnlockedChallengeThisSession = true
                                requireGateNow = false
                            }
                        )
                    }
                } else {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.surface
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = Screen.Home,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                PaddingValues(
                                    innerPadding.calculateStartPadding(LayoutDirection.Ltr),
                                    0.dp,
                                    innerPadding.calculateEndPadding(LayoutDirection.Ltr),
                                    innerPadding.calculateBottomPadding()
                                )
                            ),
                        enterTransition = {
                            fadeIn(animationSpec = tween(300)) +
                                    slideIntoContainer(
                                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                                        animationSpec = spring(
                                            dampingRatio = 0.8f,
                                            stiffness = 300f
                                        )
                                    )
                        },
                        exitTransition = {
                            fadeOut(animationSpec = tween(300)) +
                                    slideOutOfContainer(
                                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                                        animationSpec = spring(
                                            dampingRatio = 0.8f,
                                            stiffness = 300f
                                        )
                                    )
                        },
                        popEnterTransition = {
                            fadeIn(animationSpec = tween(300)) +
                                    slideIntoContainer(
                                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                                        animationSpec = spring(
                                            dampingRatio = 0.8f,
                                            stiffness = 300f
                                        )
                                    )
                        },
                        popExitTransition = {
                            fadeOut(animationSpec = tween(300)) +
                                    slideOutOfContainer(
                                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                                        animationSpec = spring(
                                            dampingRatio = 0.8f,
                                            stiffness = 300f
                                        )
                                    )
                        }
                    ) {
                        composable<Screen.Home> {
                            val guardProtectedAction: (() -> Unit) -> Unit = { action ->
                                if (AppLockManager.shouldGateAppNow() && !hasUnlockedChallengeThisSession) {
                                    requireGateNow = true
                                    lockResetNonce++
                                } else {
                                    action()
                                }
                            }

                            HomeContent(
                                onNavigateToRoutines = { guardProtectedAction { navController.navigate(Screen.Routines) } },
                                onNavigateToBlacklist = { guardProtectedAction { navController.navigate(Screen.MindfulLaunchApps) } },
                                onNavigateToWebsiteBlocklist = { guardProtectedAction { navController.navigate(Screen.WebsiteBlocklist) } },
                                onNavigateToIntro = {
                                    startActivity(
                                        Intent(
                                            this@MainActivity,
                                            AppIntroActivity::class.java
                                        )
                                    )
                                },
                                onRequestAccessibility = {
                                    showAccessibilityDialog.value = true
                                },
                                blacklistedAppsCount = MindfulLaunchManager.getMindfulApps().size,
                                onNavigateToSettings = { guardProtectedAction { navController.navigate(Screen.Settings) } },
                                onNavigateToUsage = {
                                    navController.navigate(Screen.Usage)
                                },
                                onLongClickUsage = {
                                    startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
                                },
                                onBeforeDisableMindfulLaunch = {
                                    if (AppLockManager.isLockEnabled() && !hasUnlockedChallengeThisSession) {
                                        requireGateNow = true
                                        lockResetNonce++
                                        false
                                    } else {
                                        true
                                    }
                                },
                                onMindfulLaunchStateChanged = { enabled ->
                                    if (!enabled) {
                                        requireGateNow = false
                                    }
                                }
                            )
                        }

                        composable<Screen.DailyLimit> { backStackEntry ->
                            val route = backStackEntry.toRoute<Screen.DailyLimit>()
                            val pkgName = route.packageName
                            val application =
                                remember(pkgName) { packageManager.getApplicationInfo(pkgName, 0) }
                            val appIcon = remember(application) {
                                packageManager.getApplicationIcon(application)
                            }
                            val appName = remember(application) {
                                packageManager.getApplicationLabel(application).toString()
                            }
                            val existingLimitMinutes =
                                remember(pkgName) { (AppLimits.getLimit(pkgName) / 60000).toInt() }
                            var weekOffset by remember { mutableIntStateOf(0) }
                            val dailyData by remember(pkgName, weekOffset) {
                                derivedStateOf {
                                    getDailyUsageForLastWeek(
                                        pkgName,
                                        usageStatsManager,
                                        weekOffset
                                    )
                                }
                            }

                            DailyLimitScreen(
                                appName = appName,
                                appIcon = appIcon,
                                packageName = pkgName,
                                existingLimitMinutes = existingLimitMinutes,
                                dailyData = dailyData,
                                onSave = { minutes ->
                                    AppLimits.setLimit(pkgName, minutes)
                                    AppLimits.save()
                                    navController.popBackStack()
                                },
                                onRemove = {
                                    AppLimits.removeLimit(pkgName)
                                    AppLimits.save()
                                    navController.popBackStack()
                                },
                                onBackPressed = { navController.popBackStack() },
                                weekOffset = weekOffset,
                                onWeekChange = { newOffset -> weekOffset = newOffset },
                                canGoPrevious = weekOffset > -4
                            )
                        }

                        composable<Screen.Routines> {
                            RoutinesScreen(
                                onBackPress = { navController.popBackStack() },
                                onCreateRoutine = { navController.navigate(Screen.CreateRoutine(null)) },
                                onEditRoutine = { routine ->
                                    navController.navigate(
                                        Screen.CreateRoutine(
                                            routine.id
                                        )
                                    )
                                }
                            )
                        }

                        composable<Screen.CreateRoutine> { backStackEntry ->
                            val route = backStackEntry.toRoute<Screen.CreateRoutine>()
                            CreateRoutineScreen(
                                routineId = route.routineId,
                                onBackPressed = { navController.popBackStack() },
                                onSaveComplete = { navController.popBackStack() }
                            )
                        }

                        composable<Screen.Usage> {
                            UsageScreenWrapper(
                                context = this@MainActivity,
                                usageStatsManager = usageStatsManager,
                                launcherApps = launcherApps,
                                packageManager = packageManager,
                                currentPackageName = packageName,
                                onBackPressed = { navController.popBackStack() },
                                onAppClick = { appUsageStats ->
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = android.net.Uri.parse("package:${appUsageStats.applicationInfo.packageName}")
                                    }
                                    startActivity(intent)
                                }
                            )
                        }

                        composable<Screen.MindfulLaunchApps> {
                            MindfulLaunchAppsScreen(onBackPressed = { navController.popBackStack() })
                        }

                        composable<Screen.Settings> {
                            SettingsContent(
                                onNavigateToRoutines = { navController.navigate(Screen.Routines) },
                                onNavigateToWebsiteBlocklist = { navController.navigate(Screen.WebsiteBlocklist) }
                            )
                        }

                        composable<Screen.WebsiteBlocklist> {
                            WebsiteBlocklistScreen(onBackPressed = { navController.popBackStack() })
                        }
                    }

                    if (showAccessibilityDialog.value) {
                        AlertDialog(
                            onDismissRequest = { showAccessibilityDialog.value = false },
                            title = {
                                Text(stringResource(R.string.accessibility_service))
                            },
                            text = {
                                Text(stringResource(R.string.accessibility_service_description))
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        showAccessibilityDialog.value = false
                                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                    }
                                ) {
                                    Text(stringResource(R.string.agree))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showAccessibilityDialog.value = false }) {
                                    Text(stringResource(R.string.cancel))
                                }
                            }
                        )
                    }
                }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!hasCheckedPermissions && !prefs.getBoolean("first_run", true)) {
            hasCheckedPermissions = true
            checkAndRequestMissingPermissions()
        }
    }
}
