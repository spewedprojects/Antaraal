package com.gratus.antaraal.screens

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserHandle
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gratus.antaraal.R
import com.gratus.antaraal.util.AppLockManager
import com.gratus.antaraal.util.MindfulLaunchManager
import com.gratus.antaraal.util.append
import com.gratus.antaraal.util.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindfulLaunchSettingsContent(
    onBackPressed: () -> Unit,
    onNavigateToApps: () -> Unit
) {
    BackHandler { onBackPressed() }
    val context = LocalContext.current
    var duration by remember { mutableIntStateOf(MindfulLaunchManager.getDurationSeconds()) }
    var warningMessage by remember { mutableStateOf(MindfulLaunchManager.getWarningMessage()) }
    var limitEnabled by remember { mutableStateOf(MindfulLaunchManager.isLimitEnabled()) }
    var limitCount by remember { mutableIntStateOf(MindfulLaunchManager.getLimitCount()) }
    val selectedAppsCount = remember { MindfulLaunchManager.getMindfulApps().size }

    var period1 by remember { mutableStateOf(MindfulLaunchManager.getScheduledBlockPeriod(1)) }
    var period2 by remember { mutableStateOf(MindfulLaunchManager.getScheduledBlockPeriod(2)) }
    var editingTimePeriodSlot by remember { mutableStateOf<Int?>(null) }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        topBar = {
            MediumTopAppBar(
                title = { Text(stringResource(R.string.mindful_launch_settings)) },
                navigationIcon = {
                    IconButton(onClick = onBackPressed) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                scrollBehavior = scrollBehavior
            )
        },
        contentWindowInsets = WindowInsets(0.dp),
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = innerPadding.append(16.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.automation),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            item {
                SettingsCard(index = 0, listSize = 2) {
                    ListItem(
                        modifier = Modifier
                            .clickable { onNavigateToApps() }
                            .padding(4.dp),
                        headlineContent = {
                            Text(
                                stringResource(R.string.mindful_launch_apps),
                                style = MaterialTheme.typography.titleMedium
                            )
                        },
                        supportingContent = {
                            Text(
                                stringResource(R.string.mindful_launch_apps_description),
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (selectedAppsCount == 1) "1 app" else "$selectedAppsCount apps",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            item {
                SettingsCard(index = 1, listSize = 2) {
                    NumberSettingItem(
                        label = stringResource(R.string.mindful_launch_duration),
                        value = duration,
                        range = 3..60,
                        suffix = "s",
                        onValueChange = {
                            duration = it
                            prefs.edit { putInt("mindful_launch_duration", it) }
                        }
                    )
                }
            }

            // Default Global Warning Message Box
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.mindful_launch_warning),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            item {
                SettingsCard(index = 0, listSize = 1) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        OutlinedTextField(
                            value = warningMessage,
                            onValueChange = {
                                warningMessage = it
                                prefs.edit { putString("mindful_launch_warning", it) }
                            },
                            placeholder = {
                                Text(
                                    stringResource(R.string.mindful_launch_warning_hint),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent
                            )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Used as the default message unless an app has its own custom message configured in Selected Apps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Daily Launch Limits
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.mindful_launch_limit),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            item {
                SettingsCard(index = 0, listSize = if (limitEnabled) 2 else 1) {
                    ListItem(
                        modifier = Modifier
                            .clickable {
                                limitEnabled = !limitEnabled
                                prefs.edit {
                                    putBoolean(
                                        "mindful_launch_limit_enabled",
                                        limitEnabled
                                    )
                                }
                            }
                            .padding(4.dp),
                        headlineContent = {
                            Text(
                                stringResource(R.string.enable_launch_limit),
                                style = MaterialTheme.typography.titleMedium
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = limitEnabled,
                                onCheckedChange = {
                                    limitEnabled = it
                                    prefs.edit {
                                        putBoolean(
                                            "mindful_launch_limit_enabled",
                                            it
                                        )
                                    }
                                }
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }

            if (limitEnabled) {
                item {
                    SettingsCard(index = 1, listSize = 2) {
                        NumberSettingItem(
                            label = stringResource(R.string.launch_limit_count),
                            value = limitCount,
                            range = 1..100,
                            suffix = stringResource(R.string.launches_suffix),
                            onValueChange = {
                                limitCount = it
                                prefs.edit { putInt("mindful_launch_limit_count", it) }
                            }
                        )
                    }
                }
            }

            // Issue #8: Two Global Scheduled Daily Block Periods
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Scheduled Block Periods",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                )
                Text(
                    text = "Hard-block all selected Mindful apps during up to two daily periods (skips countdown completely).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            item {
                SettingsCard(index = 0, listSize = 2) {
                    ScheduledBlockPeriodCardContent(
                        context = context,
                        title = "Block Period 1",
                        period = period1,
                        onPeriodChange = { updated ->
                            period1 = updated
                            MindfulLaunchManager.saveScheduledBlockPeriod(updated)
                        },
                        onPickStartTime = { editingTimePeriodSlot = 1 }
                    )
                }
            }

            item {
                SettingsCard(index = 1, listSize = 2) {
                    ScheduledBlockPeriodCardContent(
                        context = context,
                        title = "Block Period 2",
                        period = period2,
                        onPeriodChange = { updated ->
                            period2 = updated
                            MindfulLaunchManager.saveScheduledBlockPeriod(updated)
                        },
                        onPickStartTime = { editingTimePeriodSlot = 2 }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    editingTimePeriodSlot?.let { slot ->
        val current = if (slot == 1) period1 else period2
        MindfulTimePickerDialog(
            title = "Period $slot Start Time",
            initialHour = current.startHour,
            initialMinute = current.startMinute,
            is24Hour = DateFormat.is24HourFormat(context),
            onDismiss = { editingTimePeriodSlot = null },
            onConfirm = { h, m ->
                val updated = current.copy(startHour = h, startMinute = m)
                if (slot == 1) period1 = updated else period2 = updated
                MindfulLaunchManager.saveScheduledBlockPeriod(updated)
                editingTimePeriodSlot = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduledBlockPeriodCardContent(
    context: Context,
    title: String,
    period: MindfulLaunchManager.ScheduledBlockPeriod,
    onPeriodChange: (MindfulLaunchManager.ScheduledBlockPeriod) -> Unit,
    onPickStartTime: () -> Unit
) {
    val startStr = remember(period.startHour, period.startMinute) {
        formatHourMinute(context, period.startHour, period.startMinute)
    }
    val endTotalMins = period.startHour * 60 + period.startMinute + period.durationMinutes
    val crossesMidnight = endTotalMins >= 24 * 60
    val endHour = (endTotalMins / 60) % 24
    val endMin = endTotalMins % 60
    val endStr = remember(endHour, endMin, crossesMidnight) {
        val base = formatHourMinute(context, endHour, endMin)
        if (crossesMidnight) "$base (+1d)" else base
    }
    val durationLabel = remember(period.durationMinutes) {
        formatDurationMinutes(period.durationMinutes)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            modifier = Modifier
                .clickable { onPeriodChange(period.copy(isEnabled = !period.isEnabled)) }
                .padding(4.dp),
            headlineContent = {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
            },
            supportingContent = {
                Text(
                    text = "$startStr – $endStr ($durationLabel)",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (period.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingContent = {
                Switch(
                    checked = period.isEnabled,
                    onCheckedChange = { onPeriodChange(period.copy(isEnabled = it)) }
                )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )

        if (period.isEnabled) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Start time",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    OutlinedButton(
                        onClick = onPickStartTime,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = startStr)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Duration",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val next = (period.durationMinutes - 15).coerceAtLeast(15)
                                onPeriodChange(period.copy(durationMinutes = next))
                            },
                            enabled = period.durationMinutes > 15
                        ) {
                            Text("-", style = MaterialTheme.typography.titleLarge)
                        }
                        Text(
                            text = durationLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        IconButton(
                            onClick = {
                                val next = (period.durationMinutes + 15).coerceAtMost(720)
                                onPeriodChange(period.copy(durationMinutes = next))
                            },
                            enabled = period.durationMinutes < 720
                        ) {
                            Text("+", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }

                val quickDurations = listOf(30, 60, 120, 240, 360, 480)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickDurations.forEach { mins ->
                        FilterChip(
                            selected = period.durationMinutes == mins,
                            onClick = { onPeriodChange(period.copy(durationMinutes = mins)) },
                            label = { Text(formatDurationMinutes(mins)) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindfulTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    is24Hour: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit
) {
    val pickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = is24Hour
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                TimePicker(state = pickerState)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(pickerState.hour, pickerState.minute) }) {
                Text("Select")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private fun formatHourMinute(context: Context, hour: Int, minute: Int): String {
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return DateFormat.getTimeFormat(context).format(cal.time)
}

private fun formatEpochTime(context: Context, epochMs: Long): String {
    val timeStr = DateFormat.getTimeFormat(context).format(Date(epochMs))
    val nowCal = Calendar.getInstance()
    val targetCal = Calendar.getInstance().apply { timeInMillis = epochMs }
    val differentDay =
        nowCal.get(Calendar.YEAR) != targetCal.get(Calendar.YEAR) ||
                nowCal.get(Calendar.DAY_OF_YEAR) != targetCal.get(Calendar.DAY_OF_YEAR)
    return if (differentDay) "$timeStr tomorrow" else timeStr
}

private fun formatDurationMinutes(totalMinutes: Int): String {
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

data class BlacklistedApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap,
    val isBlacklisted: Boolean,
    val user: UserHandle,
    val isSystemApp: Boolean = false,
    val customMessage: String = "",
    val blockedUntilMs: Long = 0L
)

sealed class AllowedAppsState {
    object Loading : AllowedAppsState()
    data class Success(val apps: List<BlacklistedApp>) : AllowedAppsState()
}

class MindfulLaunchAppsViewModel(
    private val launcherApps: LauncherApps,
    private val packageManager: PackageManager,
    private val currentPackageName: String
) : ViewModel() {

    private val _uiState = mutableStateOf<AllowedAppsState>(AllowedAppsState.Loading)
    val uiState: State<AllowedAppsState> = _uiState

    private var allApps = listOf<BlacklistedApp>()

    enum class FilterType { ALL, USER_APPS, SYSTEM_APPS }

    private val _filterType = mutableStateOf(FilterType.ALL)
    val filterType: State<FilterType> = _filterType

    private val _searchQuery = mutableStateOf("")
    val searchQuery: State<String> = _searchQuery

    init {
        loadApps()
    }

    private fun loadApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val profiles = launcherApps.profiles
                val allAppsList = mutableListOf<BlacklistedApp>()

                profiles.forEach { userHandle ->
                    val launcherActivities = launcherApps.getActivityList(null, userHandle)
                        .distinctBy { it.applicationInfo.packageName }

                    val profileSystemApps =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                            launcherApps.getPreInstalledSystemPackages(userHandle)
                                .mapNotNull { pkg ->
                                    runCatching {
                                        packageManager.getApplicationInfo(pkg, 0)
                                    }.getOrNull()
                                }
                        } else {
                            emptyList()
                        }

                    val combined =
                        (launcherActivities.map { it.applicationInfo } + profileSystemApps)
                            .distinctBy { it.packageName }
                            .filter { it.packageName != currentPackageName }
                            .map { appInfo ->
                                val originalIcon = appInfo.loadIcon(packageManager)
                                val badgedIcon =
                                    packageManager.getUserBadgedIcon(originalIcon, userHandle)
                                val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                                        (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

                                BlacklistedApp(
                                    packageName = appInfo.packageName,
                                    label = appInfo.loadLabel(packageManager).toString(),
                                    icon = badgedIcon.toBitmap().asImageBitmap(),
                                    isBlacklisted = MindfulLaunchManager.isMindfulApp(appInfo.packageName),
                                    user = userHandle,
                                    isSystemApp = isSys,
                                    customMessage = MindfulLaunchManager.getAppWarningMessage(appInfo.packageName),
                                    blockedUntilMs = MindfulLaunchManager.getAppBlockedUntilMs(appInfo.packageName)
                                )
                            }
                    allAppsList.addAll(combined)
                }
                allAppsList.sortedBy { it.label }
            }
            allApps = apps
            updateFilteredList()
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
        updateFilteredList()
    }

    fun setFilterType(type: FilterType) {
        _filterType.value = type
        updateFilteredList()
    }

    private fun updateFilteredList() {
        val query = _searchQuery.value
        val type = _filterType.value
        val filtered = allApps.filter { app ->
            val matchesQuery = query.isEmpty() ||
                    app.label.contains(query, ignoreCase = true) ||
                    app.packageName.contains(query, ignoreCase = true)

            val matchesFilter = when (type) {
                FilterType.ALL -> true
                FilterType.USER_APPS -> !app.isSystemApp
                FilterType.SYSTEM_APPS -> app.isSystemApp
            }

            matchesQuery && matchesFilter
        }.sortedWith(compareByDescending<BlacklistedApp> { it.isBlacklisted }.thenBy { it.label })

        _uiState.value = AllowedAppsState.Success(filtered)
    }

    fun toggleApp(app: BlacklistedApp): Boolean {
        if (app.isBlacklisted && MindfulLaunchManager.isAppStrictlyBlocked(app.packageName)) {
            return false
        }
        val currentSet = MindfulLaunchManager.getMindfulApps().toMutableSet()
        if (app.isBlacklisted) {
            currentSet.remove(app.packageName)
        } else {
            currentSet.add(app.packageName)
        }
        MindfulLaunchManager.setMindfulApps(currentSet)

        allApps = allApps.map {
            if (it.packageName == app.packageName && it.user == app.user) {
                it.copy(isBlacklisted = !it.isBlacklisted)
            } else {
                it
            }
        }
        updateFilteredList()
        return true
    }

    fun removeApp(app: BlacklistedApp): Boolean {
        if (!MindfulLaunchManager.isMindfulApp(app.packageName)) return true
        if (MindfulLaunchManager.isAppStrictlyBlocked(app.packageName)) {
            return false
        }
        val currentSet = MindfulLaunchManager.getMindfulApps().toMutableSet()
        currentSet.remove(app.packageName)
        MindfulLaunchManager.setMindfulApps(currentSet)

        allApps = allApps.map {
            if (it.packageName == app.packageName) {
                it.copy(isBlacklisted = false)
            } else {
                it
            }
        }
        updateFilteredList()
        return true
    }

    fun updateAppMessage(pkg: String, message: String) {
        MindfulLaunchManager.setAppWarningMessage(pkg, message)
        val saved = MindfulLaunchManager.getAppWarningMessage(pkg)
        allApps = allApps.map {
            if (it.packageName == pkg) it.copy(customMessage = saved) else it
        }
        updateFilteredList()
    }

    fun lockAppUntil(pkg: String, targetMs: Long): Boolean {
        val ok = MindfulLaunchManager.setAppBlockedUntil(pkg, targetMs)
        if (!ok) return false
        allApps = allApps.map {
            if (it.packageName == pkg) {
                it.copy(isBlacklisted = true, blockedUntilMs = targetMs)
            } else {
                it
            }
        }
        updateFilteredList()
        return true
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MindfulLaunchAppsScreen(
    onBackPressed: () -> Unit,
    onRequestUnlock: (String, () -> Unit) -> Unit = { _, onVerified -> onVerified() }
) {
    BackHandler { onBackPressed() }

    val context = LocalContext.current
    val launcherApps =
        remember { context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps }
    val packageManager = remember { context.packageManager }
    val currentPackageName = remember { context.packageName }

    val viewModel: MindfulLaunchAppsViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                MindfulLaunchAppsViewModel(launcherApps, packageManager, currentPackageName) as T
        }
    )

    var configuringAppPkg by remember { mutableStateOf<String?>(null) }

    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets(0),
        topBar = {
            Column {
                MediumTopAppBar(
                    title = { Text(stringResource(R.string.mindful_launch_apps)) },
                    navigationIcon = {
                        IconButton(onClick = onBackPressed) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    scrollBehavior = scrollBehavior
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = viewModel.searchQuery.value,
                        onValueChange = viewModel::onSearchQueryChange,
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                stringResource(R.string.search_apps),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (viewModel.searchQuery.value.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Clear search"
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(28.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        )
                    )

                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { expanded = true }) {
                            Icon(
                                imageVector = Icons.Default.FilterList,
                                contentDescription = "Filter Apps"
                            )
                        }
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All Apps") },
                                onClick = {
                                    viewModel.setFilterType(MindfulLaunchAppsViewModel.FilterType.ALL)
                                    expanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("User Apps") },
                                onClick = {
                                    viewModel.setFilterType(MindfulLaunchAppsViewModel.FilterType.USER_APPS)
                                    expanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("System Apps") },
                                onClick = {
                                    viewModel.setFilterType(MindfulLaunchAppsViewModel.FilterType.SYSTEM_APPS)
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (val uiState = viewModel.uiState.value) {
                is AllowedAppsState.Loading -> {
                    ContainedLoadingIndicator(modifier = Modifier.align(Alignment.Center))
                }

                is AllowedAppsState.Success -> {
                    if (uiState.apps.isEmpty()) {
                        Text(
                            text = stringResource(R.string.no_apps_found),
                            modifier = Modifier.align(Alignment.Center),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp)
                        ) {
                            itemsIndexed(
                                items = uiState.apps,
                                key = { _, app -> app.packageName + app.user.hashCode() }
                            ) { index, app ->
                                BlacklistItem(
                                    context = context,
                                    app = app,
                                    index = index,
                                    listSize = uiState.apps.size,
                                    onToggle = {
                                        if (app.isBlacklisted) {
                                            if (MindfulLaunchManager.isAppStrictlyBlocked(app.packageName)) {
                                                Toast.makeText(
                                                    context,
                                                    "App is strictly locked until ${formatEpochTime(context, app.blockedUntilMs)}",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            } else if (AppLockManager.shouldRequireChallenge()) {
                                                onRequestUnlock("remove ${app.label} from Mindful Launch") {
                                                    val ok = viewModel.removeApp(app)
                                                    if (!ok) {
                                                        Toast.makeText(
                                                            context,
                                                            "App is strictly locked until ${formatEpochTime(context, MindfulLaunchManager.getAppBlockedUntilMs(app.packageName))}",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    }
                                                }
                                            } else {
                                                viewModel.removeApp(app)
                                            }
                                        } else {
                                            viewModel.toggleApp(app)
                                        }
                                    },
                                    onConfigure = {
                                        configuringAppPkg = app.packageName
                                    }
                                )
                            }
                        }
                    }

                    val targetApp = configuringAppPkg?.let { pkg ->
                        uiState.apps.firstOrNull { it.packageName == pkg }
                    }
                    if (targetApp != null) {
                        PerAppMindfulConfigDialog(
                            context = context,
                            app = targetApp,
                            onDismiss = { configuringAppPkg = null },
                            onSaveMessage = { msg ->
                                viewModel.updateAppMessage(targetApp.packageName, msg)
                            },
                            onCommitBlockUntil = { targetMs ->
                                val ok = viewModel.lockAppUntil(targetApp.packageName, targetMs)
                                if (!ok) {
                                    Toast.makeText(
                                        context,
                                        "New block time must be later than the active block time",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                ok
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BlacklistItem(
    context: Context,
    app: BlacklistedApp,
    index: Int,
    listSize: Int,
    onToggle: () -> Unit,
    onConfigure: () -> Unit
) {
    val now = System.currentTimeMillis()
    val isStrictlyBlocked = app.blockedUntilMs > now

    SettingsCard(index = index, listSize = listSize) {
        ListItem(
            modifier = Modifier
                .clickable {
                    if (app.isBlacklisted) {
                        onConfigure()
                    } else {
                        onToggle()
                    }
                }
                .padding(4.dp),
            leadingContent = {
                Image(
                    bitmap = app.icon,
                    contentDescription = app.label,
                    modifier = Modifier.size(40.dp)
                )
            },
            headlineContent = {
                Text(app.label, style = MaterialTheme.typography.titleMedium)
            },
            supportingContent = if (app.isBlacklisted) {
                {
                    when {
                        isStrictlyBlocked -> {
                            Text(
                                text = "Blocked until ${formatEpochTime(context, app.blockedUntilMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        app.customMessage.isNotBlank() -> {
                            Text(
                                text = "Message: ${app.customMessage}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        else -> {
                            Text(
                                text = "Tap to set app message or block until time",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else null,
            trailingContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (app.isBlacklisted) {
                        IconButton(onClick = onConfigure) {
                            Icon(
                                imageVector = if (isStrictlyBlocked) Icons.Rounded.Lock else Icons.Rounded.Tune,
                                contentDescription = "Configure ${app.label}",
                                tint = if (isStrictlyBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = app.isBlacklisted,
                        enabled = !isStrictlyBlocked,
                        onCheckedChange = { onToggle() }
                    )
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

@Composable
private fun PerAppMindfulConfigDialog(
    context: Context,
    app: BlacklistedApp,
    onDismiss: () -> Unit,
    onSaveMessage: (String) -> Unit,
    onCommitBlockUntil: (Long) -> Boolean
) {
    var messageDraft by remember(app.packageName, app.customMessage) {
        mutableStateOf(app.customMessage)
    }
    var showTimePicker by remember { mutableStateOf(false) }
    var pendingLockTargetMs by remember { mutableStateOf<Long?>(null) }

    val now = System.currentTimeMillis()
    val isCurrentlyLocked = app.blockedUntilMs > now

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = app.label,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Issue #5: Per-app message
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Custom Mindful Message",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = messageDraft,
                        onValueChange = { messageDraft = it },
                        placeholder = {
                            Text(
                                text = MindfulLaunchManager.getWarningMessage()
                                    .ifBlank { MindfulLaunchManager.DEFAULT_WARNING_MESSAGE },
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        trailingIcon = {
                            if (messageDraft.isNotEmpty()) {
                                IconButton(onClick = { messageDraft = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear message")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Text(
                        text = "Leave blank to use the global warning message.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()

                // Issue #6: Strict Block Until Time of Day
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Strict Time Lock",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                    if (isCurrentlyLocked) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = "Locked until ${formatEpochTime(context, app.blockedUntilMs)}. Cannot be cancelled early.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { showTimePicker = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Extend Lock Time")
                        }
                    } else {
                        Text(
                            text = "Keep this app completely inaccessible until a chosen time of day (countdown disabled; cannot be undone in-app).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { showTimePicker = true },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Block Until Time of Day...")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveMessage(messageDraft)
                    onDismiss()
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )

    if (showTimePicker) {
        val cal = Calendar.getInstance().apply {
            if (isCurrentlyLocked) {
                timeInMillis = app.blockedUntilMs
            } else {
                add(Calendar.HOUR_OF_DAY, 2)
            }
        }
        MindfulTimePickerDialog(
            title = "Block ${app.label} Until",
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = DateFormat.is24HourFormat(context),
            onDismiss = { showTimePicker = false },
            onConfirm = { h, m ->
                showTimePicker = false
                val targetMs = MindfulLaunchManager.computeNextOccurrenceMillis(h, m)
                if (isCurrentlyLocked && targetMs <= app.blockedUntilMs) {
                    Toast.makeText(
                        context,
                        "Extended time must be later than ${formatEpochTime(context, app.blockedUntilMs)}",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    pendingLockTargetMs = targetMs
                }
            }
        )
    }

    pendingLockTargetMs?.let { targetMs ->
        val formatted = formatEpochTime(context, targetMs)
        AlertDialog(
            onDismissRequest = { pendingLockTargetMs = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Confirm Strict Lock") },
            text = {
                Text(
                    "Block ${app.label} completely until $formatted?\n\n" +
                            "Even the Mindful countdown will not work, and this lock cannot be turned off until $formatted."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveMessage(messageDraft)
                        onCommitBlockUntil(targetMs)
                        pendingLockTargetMs = null
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Lock Until $formatted")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingLockTargetMs = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Preview(name = "Mindful Launch Settings", showSystemUi = true)
@Composable
fun MindfulLaunchSettingsScreenPreview() {
    com.gratus.antaraal.previews.PreviewWrapper(darkTheme = false) {
        MindfulLaunchSettingsContent(
            onBackPressed = {},
            onNavigateToApps = {}
        )
    }
}
