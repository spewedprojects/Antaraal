package com.gratus.antaraal

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import com.gratus.antaraal.ui.AntaraalTheme
import com.gratus.antaraal.util.MindfulLaunchManager
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@SuppressLint("CustomSplashScreen")
class MindfulLaunchActivity: ComponentActivity() {

    private var targetPackageState by mutableStateOf("")
    private var launchNonce by mutableLongStateOf(0L)

    companion object {
        @Volatile
        var activeTargetPackage: String? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialPkg = intent?.getStringExtra("target_package") ?: ""
        if (initialPkg.isBlank()) {
            finish()
            return
        }
        targetPackageState = initialPkg
        launchNonce = SystemClock.elapsedRealtime()

        setContent {
            val isDark = isSystemInDarkTheme()
            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
            }

            AntaraalTheme(darkTheme = isDark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    key(targetPackageState, launchNonce) {
                        MindfulLaunchScreen(
                            targetPackage = targetPackageState,
                            onFinished = { finish() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newPkg = intent.getStringExtra("target_package") ?: ""
        if (newPkg.isNotBlank() && newPkg != targetPackageState) {
            targetPackageState = newPkg
            activeTargetPackage = newPkg
            launchNonce = SystemClock.elapsedRealtime()
        }
    }

    override fun onResume() {
        super.onResume()
        if (targetPackageState.isNotBlank()) {
            activeTargetPackage = targetPackageState
        }
    }

    override fun onStop() {
        super.onStop()
        if (activeTargetPackage == targetPackageState) {
            activeTargetPackage = null
        }
        if (!isChangingConfigurations) {
            finish()
        }
    }

    override fun onDestroy() {
        if (activeTargetPackage == targetPackageState) {
            activeTargetPackage = null
        }
        super.onDestroy()
    }
}

enum class LaunchPhase {
    TIME_BLOCKED,
    LIMIT_REACHED,
    COUNTDOWN,
    DURATION_PICKER
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MindfulLaunchScreen(
    targetPackage: String,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val packageManager = context.packageManager

    val appInfo = remember(targetPackage) {
        try {
            packageManager.getApplicationInfo(targetPackage, 0)
        } catch (_: Exception) {
            null
        }
    }
    val appLabel = remember(appInfo) {
        appInfo?.loadLabel(packageManager)?.toString() ?: targetPackage
    }
    val appIconBitmap = remember(appInfo) {
        appInfo?.loadIcon(packageManager)?.let { drawableToBitmap(it) }
    }

    val warningMessage = remember(targetPackage) {
        MindfulLaunchManager.getEffectiveWarningMessage(targetPackage)
    }
    val totalCountdownSeconds = remember { MindfulLaunchManager.getDurationSeconds() }

    var activeHardBlock by remember(targetPackage) {
        mutableStateOf(MindfulLaunchManager.getActiveHardBlock(targetPackage))
    }

    var phase by remember(targetPackage) {
        mutableStateOf(
            when {
                activeHardBlock != null -> LaunchPhase.TIME_BLOCKED
                MindfulLaunchManager.isLaunchLimitReached(targetPackage) -> LaunchPhase.LIMIT_REACHED
                else -> LaunchPhase.COUNTDOWN
            }
        )
    }

    var secondsLeft by remember { mutableIntStateOf(totalCountdownSeconds) }

    var selectedMinutes by remember { mutableIntStateOf(10) }
    val quickOptions = listOf(5, 10, 15, 30, 45, 60)

    val sendHome = {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(homeIntent)
        onFinished()
    }

    BackHandler {
        sendHome()
    }

    LaunchedEffect(targetPackage, phase) {
        while (phase != LaunchPhase.TIME_BLOCKED) {
            val block = MindfulLaunchManager.getActiveHardBlock(targetPackage)
            if (block != null) {
                activeHardBlock = block
                phase = LaunchPhase.TIME_BLOCKED
                break
            }
            delay(1000L.milliseconds)
        }
    }

    if (phase == LaunchPhase.COUNTDOWN) {
        LaunchedEffect(secondsLeft) {
            if (secondsLeft > 0) {
                delay(1000L.milliseconds)
                secondsLeft -= 1
            } else {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                vibrator.vibrate(
                    VibrationEffect.createOneShot(
                        200,
                        VibrationEffect.DEFAULT_AMPLITUDE
                    )
                )
                phase = LaunchPhase.DURATION_PICKER
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.surfaceContainer
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 32.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(80.dp)
                ) {
                    if (appIconBitmap != null) {
                        Image(
                            bitmap = appIconBitmap.asImageBitmap(),
                            contentDescription = appLabel,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.HourglassEmpty,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = appLabel,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                val launches = MindfulLaunchManager.getDailyLaunchCount(targetPackage)
                val limit = MindfulLaunchManager.getLimitCount()
                if (MindfulLaunchManager.isLimitEnabled()) {
                    Text(
                        text = "Launches today: $launches / $limit",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Launches today: $launches",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = phase,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(500)) togetherWith
                                fadeOut(animationSpec = tween(500))
                    },
                    label = "phase_transition"
                ) { targetPhase ->
                    when (targetPhase) {
                        LaunchPhase.TIME_BLOCKED -> {
                            val formattedUnblockTime = remember(activeHardBlock) {
                                val unblockMs = activeHardBlock?.unblockAtMs ?: return@remember ""
                                val timeStr = android.text.format.DateFormat.getTimeFormat(context)
                                    .format(java.util.Date(unblockMs))
                                val nowCal = java.util.Calendar.getInstance()
                                val targetCal = java.util.Calendar.getInstance().apply {
                                    timeInMillis = unblockMs
                                }
                                val isDifferentDay =
                                    nowCal.get(java.util.Calendar.YEAR) != targetCal.get(java.util.Calendar.YEAR) ||
                                            nowCal.get(java.util.Calendar.DAY_OF_YEAR) != targetCal.get(java.util.Calendar.DAY_OF_YEAR)
                                if (isDifferentDay) "$timeStr tomorrow" else timeStr
                            }
                            val titleText =
                                if (activeHardBlock?.source == MindfulLaunchManager.HardBlockSource.APP_BLOCKED_UNTIL) {
                                    "Blocked Until $formattedUnblockTime"
                                } else {
                                    "Scheduled Block Active"
                                }
                            val bodyText = if (formattedUnblockTime.isNotBlank()) {
                                "This app is strictly locked until $formattedUnblockTime. Countdown unlocking is disabled during active block periods."
                            } else {
                                "This app is currently locked during a scheduled block period."
                            }

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                shape = RoundedCornerShape(28.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = "Blocked",
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = titleText,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = bodyText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        LaunchPhase.LIMIT_REACHED -> {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                shape = RoundedCornerShape(28.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = "Locked",
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "Launch Limit Reached",
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "You have reached your daily launch limit for this app. Go do something productive!",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        LaunchPhase.COUNTDOWN -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(
                                            alpha = 0.7f
                                        )
                                    ),
                                    shape = RoundedCornerShape(24.dp)
                                ) {
                                    Text(
                                        text = warningMessage,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            lineHeight = 24.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(48.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(120.dp)
                                ) {
                                    val animatedProgress by animateFloatAsState(
                                        targetValue = if (totalCountdownSeconds > 0) {
                                            secondsLeft.toFloat() / totalCountdownSeconds.toFloat()
                                        } else {
                                            0f
                                        },
                                        animationSpec = tween(1000, easing = LinearEasing),
                                        label = "countdown_progress"
                                    )
                                    CircularProgressIndicator(
                                        progress = { animatedProgress },
                                        modifier = Modifier.fillMaxSize(),
                                        strokeWidth = 8.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.primaryContainer.copy(
                                            alpha = 0.3f
                                        ),
                                    )
                                    Text(
                                        text = "$secondsLeft",
                                        style = MaterialTheme.typography.displayMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        LaunchPhase.DURATION_PICKER -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Text(
                                    text = "Choose duration",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "How long do you need the app for?",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(24.dp))

                                FlowRow(
                                    maxItemsInEachRow = 3,
                                    horizontalArrangement = Arrangement.spacedBy(
                                        8.dp,
                                        Alignment.CenterHorizontally
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    quickOptions.forEach { mins ->
                                        val selected = selectedMinutes == mins
                                        FilterChip(
                                            selected = selected,
                                            onClick = { selectedMinutes = mins },
                                            label = { Text("$mins min") },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ),
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(24.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Timer,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Duration: $selectedMinutes min",
                                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Slider(
                                    value = selectedMinutes.toFloat(),
                                    onValueChange = { selectedMinutes = it.toInt() },
                                    valueRange = 1f..120f,
                                    steps = 119
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (phase) {
                    LaunchPhase.TIME_BLOCKED,
                    LaunchPhase.LIMIT_REACHED -> {
                        Button(
                            onClick = { sendHome() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(28.dp)
                        ) {
                            Text(
                                text = "Go Back",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onError
                            )
                        }
                    }

                    LaunchPhase.COUNTDOWN -> {
                        OutlinedButton(
                            onClick = { sendHome() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(28.dp)
                        ) {
                            Text(
                                text = "Nevermind",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }

                    else -> {
                        Button(
                            onClick = {
                                val block = MindfulLaunchManager.getActiveHardBlock(targetPackage)
                                if (block != null) {
                                    activeHardBlock = block
                                    phase = LaunchPhase.TIME_BLOCKED
                                    return@Button
                                }
                                MindfulLaunchManager.unlockApp(targetPackage, selectedMinutes)
                                val launchIntent =
                                    packageManager.getLaunchIntentForPackage(targetPackage)
                                if (launchIntent != null) {
                                    context.startActivity(launchIntent)
                                }
                                onFinished()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(28.dp)
                        ) {
                            Text(
                                text = "Unlock & Open",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        TextButton(
                            onClick = { sendHome() }
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }

    val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 144
    val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 144

    val bitmap = createBitmap(width, height)
    val canvas = Canvas(bitmap)

    // Save previous bounds to prevent mutation side-effects in the OS layout cache
    val oldBounds = drawable.bounds
    drawable.setBounds(0, 0, width, height)
    drawable.draw(canvas)
    drawable.bounds = oldBounds

    return bitmap
}
