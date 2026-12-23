package com.gratus.antaraal.screens

import android.app.Application
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.os.Looper
import android.os.Process
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.gratus.antaraal.util.MindfulLaunchManager
import com.gratus.antaraal.util.ScreenUsageHelper
import com.gratus.antaraal.util.prefs
import com.gratus.usagepeek.data.AppEntity
import com.gratus.usagepeek.data.DailyTotalEntity
import com.gratus.usagepeek.data.UsageDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class AppUsageViewModelTest {

    private lateinit var context: Context
    private lateinit var usageDb: UsageDb
    private lateinit var usageStatsManager: UsageStatsManager
    private lateinit var launcherApps: LauncherApps

    private val mindfulPkg = "com.example.doomscroll"
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }
        usageDb = UsageDb.get(context)
        runBlocking(Dispatchers.IO) { usageDb.clearAllTables() }
        usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

        MindfulLaunchManager.setMindfulApps(setOf(mindfulPkg))
        registerLaunchableApp(mindfulPkg, "Doomscroll")
        registerLaunchableApp(context.packageName, "Antaraal")
    }

    @After
    fun tearDown() {
        runBlocking(Dispatchers.IO) { usageDb.clearAllTables() }
    }

    private fun registerLaunchableApp(pkg: String, label: String) {
        val shadowPm = shadowOf(context.packageManager)
        val component = ComponentName(pkg, "$pkg.MainActivity")
        val appInfo = ApplicationInfo().apply {
            packageName = pkg
            name = label
            nonLocalizedLabel = label
        }
        val activityInfo = ActivityInfo().apply {
            packageName = pkg
            name = component.className
            applicationInfo = appInfo
            exported = true
        }
        shadowPm.addActivityIfNotPresent(component)
        shadowPm.addOrUpdateActivity(activityInfo)
        shadowPm.addIntentFilterForActivity(
            component,
            android.content.IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
        )
        shadowOf(launcherApps).addApplicationInfo(Process.myUserHandle(), pkg, appInfo)
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(20L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun mindfulAppUsage_isIncludedInWeeklyChartTotalAndPreviousDayCheck() = runBlocking {
        val dao = usageDb.dao()
        val today = Calendar.getInstance()
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val todayStr = dateFmt.format(Date(today.timeInMillis))
        val yesterdayStr = dateFmt.format(Date(yesterday.timeInMillis))

        dao.ensureAppRow(AppEntity(mindfulPkg, "Doomscroll"))
        dao.ensureAppRow(AppEntity(context.packageName, "Antaraal"))
        dao.insertDaily(DailyTotalEntity(mindfulPkg, todayStr, 3600, 1, 3600, 3600, 3600f))
        dao.insertDaily(DailyTotalEntity(context.packageName, todayStr, 600, 1, 600, 600, 600f))
        dao.insertDaily(DailyTotalEntity(mindfulPkg, yesterdayStr, 1800, 1, 1800, 1800, 1800f))

        val viewModel = AppUsageViewModel(
            context = context,
            usageStatsManager = null,
            launcherApps = launcherApps,
            packageManager = context.packageManager,
            packageName = context.packageName,
            skipInit = true
        )

        viewModel.setRange(UsageRange.TODAY)
        waitUntil { viewModel.appUsageStats.value.isNotEmpty() && viewModel.chartDataState.value is ChartDataState.Hourly }

        assertTrue(viewModel.canGoPrevious.value)
        val todayStats = viewModel.appUsageStats.value
        assertEquals(listOf(mindfulPkg), todayStats.map { it.applicationInfo.packageName })
        assertEquals(3_600_000L, viewModel.totalUsage.value)

        viewModel.setRange(UsageRange.LAST_7_DAYS)
        waitUntil { viewModel.chartDataState.value is ChartDataState.Daily }

        val dailyData = (viewModel.chartDataState.value as ChartDataState.Daily).data
        val expectedHours = if (today.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY) 1.0 else 1.5
        assertEquals(expectedHours, dailyData.sumOf { it.totalUsageHours.toDouble() }, 0.01)
    }

    @Test
    fun fetchHourlyScreenTime_includesMindfulAppsAndExcludesOwnPackage() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayStart = cal.timeInMillis
        val dayEnd = dayStart + 3 * 3600_000L

        val shadowUsm = shadowOf(usageStatsManager)
        shadowUsm.addEvent(mindfulPkg, dayStart + 3600_000L, UsageEvents.Event.ACTIVITY_RESUMED)
        shadowUsm.addEvent(mindfulPkg, dayStart + 3600_000L + 1800_000L, UsageEvents.Event.ACTIVITY_PAUSED)
        shadowUsm.addEvent(context.packageName, dayStart + 2 * 3600_000L, UsageEvents.Event.ACTIVITY_RESUMED)
        shadowUsm.addEvent(context.packageName, dayStart + 2 * 3600_000L + 1800_000L, UsageEvents.Event.ACTIVITY_PAUSED)

        val buckets = ScreenUsageHelper.fetchHourlyScreenTime(
            usageStatsManager = usageStatsManager,
            dayStart = dayStart,
            dayEnd = dayEnd,
            targetPackage = null,
            myPackageName = context.packageName
        )

        assertEquals(0.5f, buckets[1], 0.001f)
        assertEquals(0.0f, buckets[2], 0.001f)
    }
}
