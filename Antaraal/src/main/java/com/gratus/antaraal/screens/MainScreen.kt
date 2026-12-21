package com.gratus.antaraal.screens

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.net.toUri
import com.gratus.antaraal.R
import com.gratus.antaraal.ui.Typography
import com.gratus.antaraal.util.isAccessibilityServiceEnabledForBlocker
import com.gratus.antaraal.util.prefs
import com.gratus.usagepeek.OverlayService
import android.provider.Settings
import kotlinx.coroutines.delay
import android.app.usage.UsageStatsManager
import android.content.Context
import com.gratus.antaraal.util.UsageCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(
    onNavigateToRoutines: () -> Unit,
    onNavigateToBlacklist: () -> Unit,
    onNavigateToWebsiteBlocklist: () -> Unit,
    onNavigateToIntro: () -> Unit,
    onRequestAccessibility: () -> Unit,
    @Suppress("UNUSED_PARAMETER") slideProgress: Float = 0f,
    onSlideProgressChange: (Float) -> Unit = {},
    blacklistedAppsCount: Int = 0,
    onNavigateToSettings: () -> Unit,
    onNavigateToUsage: () -> Unit,
    onLongClickUsage: () -> Unit,
    onRequestUnlock: (String, () -> Unit) -> Unit = { _, onVerified -> onVerified() }
) {
    val context = LocalContext.current
    val usm = remember { context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager }
    var todayScreenTimeMs by remember { mutableLongStateOf(0L) }
    
    val formattedScreenTime = remember(todayScreenTimeMs) {
        if (todayScreenTimeMs == 0L) {
            "View Time"
        } else {
            val totalMinutes = todayScreenTimeMs / (1000 * 60)
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
        }
    }
    
    // Track toggle state & live accessibility health so UI never shows false ACTIVE state
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isMindfulLaunchEnabled by remember {
        mutableStateOf(prefs.getBoolean("mindful_launch_enabled", false))
    }
    var hasAccessibility by remember {
        mutableStateOf(context.isAccessibilityServiceEnabledForBlocker())
    }

    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                isMindfulLaunchEnabled = prefs.getBoolean("mindful_launch_enabled", false)
                hasAccessibility = context.isAccessibilityServiceEnabledForBlocker()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000L)
            hasAccessibility = context.isAccessibilityServiceEnabledForBlocker()
            isMindfulLaunchEnabled = prefs.getBoolean("mindful_launch_enabled", false)
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        rememberTopAppBarState()
    )

    LaunchedEffect(Unit) {
        if (prefs.getBoolean("first_run", true)) {
            onNavigateToIntro()
        }
        withContext(Dispatchers.IO) {
            val totalUsage = UsageCalculator.getTodayUsageMap(usm).values.sum()
            withContext(Dispatchers.Main) {
                todayScreenTimeMs = totalUsage
            }
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1).sp
                        )
                    )
                },
                actions = {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = onNavigateToUsage,
                                onLongClick = onLongClickUsage
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BarChart,
                            contentDescription = "App Usage",
                            tint = LocalContentColor.current
                        )
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.surface
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Spacer(Modifier.height(4.dp))

            val isEffectivelyActive = isMindfulLaunchEnabled && hasAccessibility
            val isPausedMissingPermission = isMindfulLaunchEnabled && !hasAccessibility

            FocusHeader(
                onSlideProgress = onSlideProgressChange,
                isEnabled = isEffectivelyActive,
                isPausedMissingPermission = isPausedMissingPermission,
                onClick = {
                    if (context.isAccessibilityServiceEnabledForBlocker()) {
                        hasAccessibility = true
                        val currentlyEnabled = prefs.getBoolean("mindful_launch_enabled", false)
                        if (currentlyEnabled) {
                            onRequestUnlock("deactivate Mindful Launch") {
                                prefs.edit { putBoolean("mindful_launch_enabled", false) }
                                isMindfulLaunchEnabled = false
                            }
                        } else {
                            prefs.edit { putBoolean("mindful_launch_enabled", true) }
                            isMindfulLaunchEnabled = true
                        }
                    } else {
                        hasAccessibility = false
                        onRequestAccessibility()
                    }
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigateToBlacklist() }
                            .padding(vertical = 20.dp, horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Block,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Column {
                            Text(
                                text = "Blacklist",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "$blacklistedAppsCount apps",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = onNavigateToUsage,
                                onLongClick = onLongClickUsage
                            )
                            .padding(vertical = 20.dp, horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.BarChart,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Screen-On Today",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formattedScreenTime,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
            
            Spacer(Modifier.height(8.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onNavigateToSettings() },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Configure Routines & Website block",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun FocusHeader(
    onSlideProgress: (Float) -> Unit,
    isEnabled: Boolean,
    isPausedMissingPermission: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HoldToFocusAnchor(
            onProgressChanged = onSlideProgress,
            isActive = isEnabled,
            isPausedMissingPermission = isPausedMissingPermission,
            onTrigger = onClick
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Mindful Launch",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = Typography.DMSerif
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (isPausedMissingPermission) {
                Text(
                    text = "Paused — Accessibility permission disabled",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun HoldToFocusAnchor(
    onProgressChanged: (Float) -> Unit,
    isActive: Boolean,
    isPausedMissingPermission: Boolean = false,
    onTrigger: () -> Unit
) {
    var isPressing by remember { mutableStateOf(false) }
    val progressAnim = remember { Animatable(0f) }

    val activeColor = when {
        isPausedMissingPermission -> MaterialTheme.colorScheme.error
        isActive -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val innerCoreColor by animateColorAsState(
        targetValue = if (isPressing || isActive || isPausedMissingPermission) activeColor.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = tween(durationMillis = 100),
        label = "core_color"
    )

    LaunchedEffect(progressAnim.value) {
        onProgressChanged(progressAnim.value)
        if (progressAnim.value >= 1f) {
            isPressing = false
            onTrigger()
            progressAnim.snapTo(0f)
        }
    }

    LaunchedEffect(isPressing) {
        if (isPressing) {
            progressAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 1000,
                    easing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1f)
                )
            )
        } else {
            if (progressAnim.value < 1f) {
                progressAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessHigh
                    )
                )
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(160.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        try {
                            isPressing = true
                            awaitRelease()
                        } finally {
                            isPressing = false
                        }
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ringStrokeWidth = 4.dp.toPx()

            drawCircle(
                color = trackColor,
                style = Stroke(width = ringStrokeWidth)
            )

            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = if ((isActive || isPausedMissingPermission) && !isPressing) 360f else progressAnim.value * 360f,
                useCenter = false,
                style = Stroke(width = ringStrokeWidth, cap = StrokeCap.Round)
            )
        }

        Surface(
            modifier = Modifier.size(148.dp),
            shape = CircleShape,
            color = innerCoreColor,
            tonalElevation = 1.dp
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = if (isPausedMissingPermission) Icons.Rounded.Warning else Icons.Filled.Waves,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    tint = if (isPressing || isActive || isPausedMissingPermission) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        isPressing -> "HOLDING..."
                        isPausedMissingPermission -> "HOLD TO FIX"
                        isActive -> "ACTIVE"
                        else -> "HOLD TO START"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.5.sp
                    ),
                    color = if (isPressing || isActive || isPausedMissingPermission) activeColor else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Preview(name = "Home Screen", showSystemUi = true)
@Composable
fun HomeScreenPreview() {
    com.gratus.antaraal.previews.PreviewWrapper(darkTheme = false) {
        HomeContent(
            onNavigateToRoutines = {},
            onNavigateToBlacklist = {},
            onNavigateToWebsiteBlocklist = {},
            onNavigateToIntro = {},
            onRequestAccessibility = {},
            onNavigateToSettings = {},
            onNavigateToUsage = {},
            onLongClickUsage = {}
        )
    }
}

@Preview(name = "Focus Toggle Header")
@Composable
fun FocusHeaderPreview() {
    com.gratus.antaraal.previews.PreviewWrapper {
        FocusHeader(
            onSlideProgress = {},
            isEnabled = false,
            onClick = {}
        )
    }
}

