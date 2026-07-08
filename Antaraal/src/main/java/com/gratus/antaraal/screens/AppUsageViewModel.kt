package com.gratus.antaraal.screens

import android.app.usage.UsageStatsManager
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.columnSeries
import com.gratus.antaraal.util.ScreenUsageHelper
import com.gratus.antaraal.util.MindfulLaunchManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import com.gratus.antaraal.R

@Stable
data class AppUsageStats(
    val applicationInfo: ApplicationInfo,
    val label: String,
    val totalTime: Long
)

data class WeeklyUsageData(
    val dayOfWeek: String,
    val totalUsageHours: Float,
    val timestamp: Long = 0L
)

enum class UsageRange { TODAY, LAST_7_DAYS }
enum class UsageSortOrder { TIME_DESC, NAME_ASC }

sealed class ChartDataState {
    object Loading : ChartDataState()
    data class Daily(val data: List<WeeklyUsageData>, val title: String) : ChartDataState()
    data class Hourly(val data: List<Float>, val title: String) : ChartDataState()
}

class AppUsageViewModel(
    private val context: android.content.Context,
    private val usageStatsManager: UsageStatsManager?,
    private val launcherApps: LauncherApps?,
    private val packageManager: PackageManager,
    private val packageName: String,
    private val skipInit: Boolean = false
): ViewModel() {

    val modelProducer = CartesianChartModelProducer()

    private val _appUsageStats = mutableStateOf<List<AppUsageStats>>(emptyList())
    val appUsageStats: State<List<AppUsageStats>> = _appUsageStats

    private val _chartDataState = mutableStateOf<ChartDataState>(ChartDataState.Loading)
    val chartDataState: State<ChartDataState> = _chartDataState

    private val _totalUsage = mutableLongStateOf(1L)
    val totalUsage: State<Long> = _totalUsage

    private val _isLoading = mutableStateOf(false)
    val isLoading: State<Boolean> = _isLoading

    private val _isShowingAllApps = mutableStateOf(false)
    val isShowingAllApps: State<Boolean> = _isShowingAllApps

    private val _selectedDayTimestamp = mutableStateOf<Long?>(null)

    // Offset means days if TODAY, calendar weeks if LAST_7_DAYS
    private val _timeOffset = mutableIntStateOf(0) 
    val timeOffset: State<Int> = _timeOffset

    private val _selectedDayIndex = mutableStateOf<Int?>(null)
    val selectedDayIndex: State<Int?> = _selectedDayIndex

    private val _canGoPrevious = mutableStateOf(true)
    val canGoPrevious: State<Boolean> = _canGoPrevious

    var selectedRange by mutableStateOf(UsageRange.TODAY)
        private set

    var selectedSort by mutableStateOf(UsageSortOrder.TIME_DESC)
        private set

    private var isInitialized = false

    init {
        if (!skipInit) {
            viewModelScope.launch {
                if (!isInitialized) {
                    _isLoading.value = true
                    loadInitialData()
                    isInitialized = true
                }
            }
        }
    }

    fun setDummyData(stats: List<AppUsageStats>, weekly: List<WeeklyUsageData>, total: Long) {
        _appUsageStats.value = stats
        _chartDataState.value = ChartDataState.Daily(weekly, "This Week")
        _totalUsage.longValue = total
        _isLoading.value = false
    }

    fun setRange(range: UsageRange) {
        selectedRange = range
        _timeOffset.intValue = 0
        _isShowingAllApps.value = false
        _selectedDayIndex.value = null
        _selectedDayTimestamp.value = null
        loadChartData()
        filterAndSortData()
    }

    fun setSort(sort: UsageSortOrder) {
        selectedSort = sort
        _isShowingAllApps.value = false
        filterAndSortData()
    }

    fun showAllApps() {
        _isShowingAllApps.value = true
    }

    fun selectDayByIndex(index: Int, timestamp: Long) {
        if (selectedRange == UsageRange.LAST_7_DAYS) {
            _selectedDayIndex.value = index
            _selectedDayTimestamp.value = timestamp
            _isShowingAllApps.value = false
            filterAndSortData()
        }
    }

    fun clearDaySelection() {
        _selectedDayIndex.value = null
        _selectedDayTimestamp.value = null
        filterAndSortData()
    }

    fun previousTime() {
        _timeOffset.intValue -= 1
        _selectedDayIndex.value = null
        _selectedDayTimestamp.value = null
        loadChartData()
        filterAndSortData()
    }

    fun nextTime() {
        if (_timeOffset.intValue < 0) {
            _timeOffset.intValue += 1
            _selectedDayIndex.value = null
            _selectedDayTimestamp.value = null
            loadChartData()
            filterAndSortData()
        }
    }

    private suspend fun loadInitialData() {
        withContext(Dispatchers.IO) {
            try {
                loadChartDataSync()
                filterAndSortDataSync()
            } catch (_: Exception) {
            } finally {
                withContext(Dispatchers.Main) {
                    _isLoading.value = false
                }
            }
        }
    }

    private fun loadChartData() {
        viewModelScope.launch(Dispatchers.IO) {
            loadChartDataSync()
        }
    }

    private suspend fun loadChartDataSync() {
        if (selectedRange == UsageRange.LAST_7_DAYS) {
            val weeklyData = generateWeeklyData()
            val title = formatWeeklyTitle()
            withContext(Dispatchers.Main) {
                _chartDataState.value = ChartDataState.Daily(weeklyData, title)
                if (weeklyData.any { it.totalUsageHours > 0 }) {
                    modelProducer.runTransaction {
                        columnSeries { series(weeklyData.map { (it.totalUsageHours * 60).toLong() }) }
                    }
                }
            }
        } else {
            val (dayStart, dayEnd) = calculateTimeRange()
            val hourlyBuckets = generateHourlyData(dayStart, dayEnd)
            val title = formatDailyTitle(dayStart)
            withContext(Dispatchers.Main) {
                _chartDataState.value = ChartDataState.Hourly(hourlyBuckets, title)
                if (hourlyBuckets.any { it > 0 }) {
                    modelProducer.runTransaction {
                        columnSeries { series(hourlyBuckets.map { (it * 60).toLong() }) }
                    }
                }
            }
        }
    }

    private fun formatWeeklyTitle(): String {
        val cal = Calendar.getInstance()
        cal.firstDayOfWeek = Calendar.MONDAY
        cal.add(Calendar.WEEK_OF_YEAR, _timeOffset.intValue)
        cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        val startFormat = SimpleDateFormat("MMM d", Locale.getDefault()).format(cal.time)
        cal.set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
        val endFormat = SimpleDateFormat("MMM d", Locale.getDefault()).format(cal.time)
        return "$startFormat - $endFormat"
    }

    private fun formatDailyTitle(timestamp: Long): String {
        if (_timeOffset.intValue == 0) return context.getString(R.string.today)
        return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(timestamp)
    }

    private fun generateHourlyData(dayStart: Long, dayEnd: Long): List<Float> {
        return if (usageStatsManager != null) {
            val mindfulApps = MindfulLaunchManager.getMindfulApps().toSet()
            ScreenUsageHelper.fetchHourlyScreenTime(
                usageStatsManager, 
                dayStart, 
                dayEnd, 
                targetPackage = null,
                mindfulApps = mindfulApps,
                myPackageName = packageName
            ).toList()
        } else {
            List(24) { 0f }
        }
    }

    private fun generateWeeklyData(): List<WeeklyUsageData> {
        val dayFormat = SimpleDateFormat("EEE", Locale.getDefault())
        val result = mutableListOf<WeeklyUsageData>()
        val now = System.currentTimeMillis()

        for (i in 0..6) {
            val cal = Calendar.getInstance()
            cal.firstDayOfWeek = Calendar.MONDAY
            cal.add(Calendar.WEEK_OF_YEAR, _timeOffset.intValue)
            cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            cal.add(Calendar.DAY_OF_YEAR, i)

            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)

            val startMillis = cal.timeInMillis
            val dayLabel = dayFormat.format(cal.time)

            cal.set(Calendar.HOUR_OF_DAY, 23)
            cal.set(Calendar.MINUTE, 59)
            cal.set(Calendar.SECOND, 59)
            cal.set(Calendar.MILLISECOND, 999)

            val endMillis = minOf(cal.timeInMillis, now)

            val totalUsageMs = if (endMillis > startMillis && usageStatsManager != null) {
                ScreenUsageHelper.calculateUsage(context, usageStatsManager, startMillis, endMillis)
                    .filter { (pkg, _) -> pkg != packageName && !MindfulLaunchManager.isMindfulApp(pkg) }
                    .values.sum()
            } else 0L

            result.add(
                WeeklyUsageData(
                    dayOfWeek = dayLabel,
                    totalUsageHours = totalUsageMs / 3600000f,
                    timestamp = startMillis
                )
            )
        }
        
        viewModelScope.launch {
            _canGoPrevious.value = _timeOffset.intValue > -13
        }
        return result
    }

    private fun filterAndSortData() {
        viewModelScope.launch(Dispatchers.IO) {
            filterAndSortDataSync()
        }
    }

    private suspend fun filterAndSortDataSync() {
        val (startTime, endTime) = calculateTimeRange()
        
        val rawMap = if (usageStatsManager != null) {
            ScreenUsageHelper.calculateUsage(context, usageStatsManager, startTime, endTime)
        } else emptyMap()
        
        val stats = processUsageMap(rawMap)
        
        val sortedStats = when (selectedSort) {
            UsageSortOrder.TIME_DESC -> stats.sortedByDescending { it.totalTime }
            UsageSortOrder.NAME_ASC -> stats.sortedBy { it.label }
        }

        withContext(Dispatchers.Main) {
            _totalUsage.longValue = sortedStats.sumOf { it.totalTime }.coerceAtLeast(1L)
            _appUsageStats.value = sortedStats
        }
    }

    private fun processUsageMap(usageMap: Map<String, Long>): List<AppUsageStats> {
        return usageMap
            .filter { it.value > 5000 && it.key != packageName && !MindfulLaunchManager.isMindfulApp(it.key) }
            .mapNotNull { (pkg, totalTime) ->
                try {
                    if (packageManager.getLaunchIntentForPackage(pkg) == null) return@mapNotNull null

                    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        packageManager.getApplicationInfo(
                            pkg,
                            PackageManager.ApplicationInfoFlags.of(0)
                        )
                    } else {
                        packageManager.getApplicationInfo(pkg, 0)
                    }
                    val label = packageManager.getApplicationLabel(info).toString()

                    launcherApps?.getApplicationInfo(
                        pkg,
                        0, Process.myUserHandle()
                    )?.let { info ->
                        AppUsageStats(
                            applicationInfo = info,
                            label = label,
                            totalTime = totalTime
                        )
                    }
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
    }

    private fun calculateTimeRange(): Pair<Long, Long> {
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()

        return when {
            _selectedDayTimestamp.value != null -> {
                cal.timeInMillis = _selectedDayTimestamp.value!!
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                start to minOf(cal.timeInMillis, now)
            }
            selectedRange == UsageRange.TODAY -> {
                cal.add(Calendar.DAY_OF_YEAR, _timeOffset.intValue)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis
                
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                start to minOf(cal.timeInMillis, now)
            }
            else -> {
                cal.firstDayOfWeek = Calendar.MONDAY
                cal.add(Calendar.WEEK_OF_YEAR, _timeOffset.intValue)
                cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                val start = cal.timeInMillis

                cal.set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                start to minOf(cal.timeInMillis, now)
            }
        }
    }
}
