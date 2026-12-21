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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.edit
import androidx.core.view.WindowCompat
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

private data class PendingLockedAction(
    val actionDescription: String,
    val onVerified: () -> Unit
)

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
            var pendingLockedAction by remember { mutableStateOf<PendingLockedAction?>(null) }
            var lockResetNonce by remember { mutableIntStateOf(0) }

            val requestUnlock: (String, () -> Unit) -> Unit = { description, onVerified ->
                if (AppLockManager.shouldRequireChallenge()) {
                    pendingLockedAction = PendingLockedAction(description, onVerified)
                    lockResetNonce++
                } else {
                    onVerified()
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && pendingLockedAction != null) {
                        lockResetNonce++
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
                            HomeContent(
                                onNavigateToRoutines = { navController.navigate(Screen.Routines) },
                                onNavigateToBlacklist = { navController.navigate(Screen.MindfulLaunchApps) },
                                onNavigateToWebsiteBlocklist = { navController.navigate(Screen.WebsiteBlocklist) },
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
                                onNavigateToSettings = { navController.navigate(Screen.Settings) },
                                onNavigateToUsage = {
                                    navController.navigate(Screen.Usage)
                                },
                                onLongClickUsage = {
                                    startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
                                },
                                onRequestUnlock = requestUnlock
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
                            MindfulLaunchAppsScreen(
                                onBackPressed = { navController.popBackStack() },
                                onRequestUnlock = requestUnlock
                            )
                        }

                        composable<Screen.Settings> {
                            SettingsContent(
                                onNavigateToRoutines = { navController.navigate(Screen.Routines) },
                                onNavigateToWebsiteBlocklist = { navController.navigate(Screen.WebsiteBlocklist) },
                                onRequestUnlock = requestUnlock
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

                pendingLockedAction?.let { activeChallenge ->
                    val focusManager = LocalFocusManager.current
                    LaunchedEffect(activeChallenge) {
                        focusManager.clearFocus(force = true)
                    }
                    Dialog(
                        onDismissRequest = {
                            pendingLockedAction = null
                        },
                        properties = DialogProperties(
                            dismissOnBackPress = true,
                            dismissOnClickOutside = false,
                            usePlatformDefaultWidth = false,
                            decorFitsSystemWindows = false,
                            windowTitle = "App Lock"
                        )
                    ) {
                        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
                        val isDark = isSystemInDarkTheme()
                        SideEffect {
                            dialogWindow?.let { window ->
                                val controller = WindowCompat.getInsetsController(window, window.decorView)
                                controller.isAppearanceLightStatusBars = !isDark
                                controller.isAppearanceLightNavigationBars = !isDark
                            }
                        }
                        key(activeChallenge, lockResetNonce) {
                            AppLockGateScreen(
                                actionDescription = activeChallenge.actionDescription,
                                onCancel = {
                                    pendingLockedAction = null
                                },
                                onUnlocked = {
                                    pendingLockedAction = null
                                    activeChallenge.onVerified()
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
