/*
 * UsagePeek
 * Copyright (C) 2026 spewedprojects <rkharat98@live.com>
 *
 * This file is part of UsagePeek Application - https://wwww.github.com/spewedprojects/UsagePeek
 *
 * UsagePeek is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * See the LICENSE file for details.
 */

package com.gratus.usagepeek

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import androidx.core.view.isVisible
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.gratus.antaraal.R
import com.gratus.antaraal.util.MindfulLaunchManager
import com.gratus.antaraal.util.ScreenUsageHelper
import com.gratus.usagepeek.data.AppEntity
import com.gratus.usagepeek.data.DailyTotalEntity
import com.gratus.usagepeek.data.ResetWorker
import com.gratus.usagepeek.data.UsageDao
import com.gratus.usagepeek.data.UsageDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class OverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val usageTotals = ConcurrentHashMap<String, Long>() // seconds today per package
    private lateinit var windowManager: WindowManager
    private lateinit var bubbleView: View
    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f

    private lateinit var dao: UsageDao
    private val sessionLock = Any()
    private var currentPackage = ""
    private var currentClass = ""
    private var sessionStart = 0L
    private var timerRunning = false
    @Volatile
    private var currentTrackedDate = formatDate(System.currentTimeMillis())

    private lateinit var powerManager: PowerManager
    @Volatile
    private var isScreenOn = true

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                }
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED -> {
                    val now = System.currentTimeMillis()
                    val today = formatDate(now)
                    if (today != currentTrackedDate) {
                        serviceScope.launch(Dispatchers.IO) {
                            handleDateRollover(today, now)
                        }
                    }
                }
            }
        }
    }

    private val prefs by lazy {
        createDeviceProtectedStorageContext().getSharedPreferences("prefs", MODE_PRIVATE)
    }

    companion object {
        private const val MONO_GAP_THRESHOLD_MS = 120_000L
        private const val SYSTEM_RECONCILE_INTERVAL_TICKS = 30
        private const val ACCESSIBILITY_CHECK_INTERVAL_TICKS = 60
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning

        private fun formatDate(millis: Long): String {
            return Instant.ofEpochMilli(millis)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .toString()
        }

        private fun startOfDayMillis(millis: Long): Long {
            val cal = Calendar.getInstance().apply { timeInMillis = millis }
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
    }

    private fun saveSessionState(pkg: String, startWall: Long, startMono: Long) {
        prefs.edit()
            .putString("session_pkg", pkg)
            .putLong("session_start_wall", startWall)
            .putLong("session_start_mono", startMono)
            .apply()
    }

    private fun clearSessionState() {
        prefs.edit()
            .remove("session_pkg")
            .remove("session_start_wall")
            .remove("session_start_mono")
            .apply()
    }

    /**
     * Atomically claims and clears the current active session so it can never be flushed twice
     * (e.g., when both onDestroy and coroutine finally run).
     */
    private fun takeActiveSessionSnapshot(endWall: Long): Triple<String, Long, Long>? {
        synchronized(sessionLock) {
            val pkg = currentPackage
            val start = sessionStart
            currentPackage = ""
            currentClass = ""
            sessionStart = 0L
            clearSessionState()
            if (pkg.isBlank() || start <= 0L || endWall <= start) {
                return null
            }
            return Triple(pkg, start, endWall)
        }
    }

    private suspend fun persistSessionToDb(packageName: String, startWall: Long, endWall: Long) {
        if (packageName.isBlank() || endWall <= startWall) return
        val startDay = formatDate(startWall)
        val endDay = formatDate(endWall)
        val usm = getSystemService(UsageStatsManager::class.java)

        try {
            dao.ensureAppRow(AppEntity(packageName, packageName))
            if (startDay == endDay) {
                syncSinglePackageForDay(packageName, startDay, startWall, endWall, usm)
            } else {
                val midnight = startOfDayMillis(endWall)
                if (midnight > startWall) {
                    syncSinglePackageForDay(packageName, startDay, startWall, midnight - 1, usm)
                }
                if (endWall > midnight) {
                    syncSinglePackageForDay(packageName, endDay, midnight, endWall, usm)
                }
            }
        } catch (e: Exception) {
            Log.e("OverlayService", "persistSessionToDb error", e)
        }
    }

    /**
     * Writes authoritative cumulative usage for [packageName] on [dateStr] so DB totals never
     * double-count on top of rows synced by ScreenUsageHelper.syncUsageHistory.
     */
    private suspend fun syncSinglePackageForDay(
        packageName: String,
        dateStr: String,
        windowStart: Long,
        windowEnd: Long,
        usm: UsageStatsManager?
    ) {
        val dayStart = startOfDayMillis(windowStart)
        val sysSecs = if (usm != null) {
            val sysMs = ScreenUsageHelper.fetchUsageInMs(usm, dayStart, windowEnd, packageName)[packageName] ?: 0L
            (sysMs / 1000L).toInt().coerceIn(0, 86_400)
        } else {
            0
        }

        val trackedSecs = if (dateStr == currentTrackedDate) {
            (usageTotals[packageName] ?: 0L).toInt().coerceIn(0, 86_400)
        } else {
            ((windowEnd - windowStart) / 1000L).toInt().coerceIn(0, 86_400)
        }

        // System event stream is authoritative when non-zero; otherwise fall back to tracked seconds.
        val resolvedSecs = if (sysSecs > 0) sysSecs else trackedSecs
        if (dateStr == currentTrackedDate && sysSecs > 0) {
            usageTotals[packageName] = sysSecs.toLong()
        }
        if (resolvedSecs <= 0) return

        val existing = dao.totalsForDate(dateStr).firstOrNull { it.packageName == packageName }
        if (existing != null) {
            dao.updateSeconds(packageName, dateStr, resolvedSecs)
        } else {
            dao.insertDaily(
                DailyTotalEntity(
                    packageName = packageName,
                    date = dateStr,
                    seconds = resolvedSecs,
                    openCount = 1,
                    minSession = resolvedSecs,
                    maxSession = resolvedSecs,
                    avgSession = resolvedSecs.toFloat()
                )
            )
        }
    }

    private suspend fun handleDateRollover(newDate: String, nowWall: Long) {
        val prevSnapshot: Triple<String, Long, Long>?
        val continuingPkg: String
        val continuingCls: String

        synchronized(sessionLock) {
            if (currentTrackedDate == newDate) return
            continuingPkg = currentPackage
            continuingCls = currentClass
            val prevStart = sessionStart
            currentTrackedDate = newDate
            usageTotals.clear()

            if (continuingPkg.isNotBlank() && prevStart > 0L && isScreenOn) {
                prevSnapshot = Triple(continuingPkg, prevStart, nowWall)
                sessionStart = nowWall
                saveSessionState(continuingPkg, sessionStart, SystemClock.elapsedRealtime())
            } else {
                prevSnapshot = if (continuingPkg.isNotBlank() && prevStart > 0L) {
                    Triple(continuingPkg, prevStart, nowWall)
                } else {
                    null
                }
                currentPackage = ""
                currentClass = ""
                sessionStart = 0L
                clearSessionState()
            }
        }

        if (prevSnapshot != null) {
            persistSessionToDb(prevSnapshot.first, prevSnapshot.second, prevSnapshot.third)
        }

        val usm = getSystemService(UsageStatsManager::class.java)
        if (usm != null) {
            reconcileTodayFromSystem(usm)
        }
    }

    private fun reconcileTodayFromSystem(usm: UsageStatsManager) {
        try {
            val todayMap = ScreenUsageHelper.fetchAppUsageTodayTillNow(usm)
            for ((pkg, secs) in todayMap) {
                if (secs >= 0L) {
                    usageTotals[pkg] = secs.coerceAtMost(86_400L)
                }
            }
        } catch (e: Exception) {
            Log.e("OverlayService", "Failed to reconcile today usage from system", e)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        currentTrackedDate = formatDate(System.currentTimeMillis())
        powerManager = getSystemService(PowerManager::class.java)
        isScreenOn = powerManager.isInteractive

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiver(systemEventReceiver, filter)

        createNotificationChannelIfNeeded()
        val notif = NotificationCompat.Builder(this, "overlay")
            .setSmallIcon(R.drawable.ic_stat_usagepeek)
            .setContentTitle("UsagePeek running")
            .setOngoing(true)
            .build()
        startForeground(1, notif)

        windowManager = getSystemService()!!
        bubbleView = LayoutInflater.from(this).inflate(R.layout.overlay_bubble, null)
        bubbleView.isVisible = false

        dao = UsageDb.get(this).dao()

        // Recover interrupted session safely without double-crediting
        run {
            val savedPkg = prefs.getString("session_pkg", "") ?: ""
            val savedStartWall = prefs.getLong("session_start_wall", 0L)
            val savedStartMono = prefs.getLong("session_start_mono", 0L)

            if (savedPkg.isNotBlank() && savedStartWall > 0L) {
                val nowWall = System.currentTimeMillis()
                val nowMono = SystemClock.elapsedRealtime()
                val monoDiff = nowMono - savedStartMono

                if (monoDiff > MONO_GAP_THRESHOLD_MS || nowMono < savedStartMono) {
                    clearSessionState()
                } else {
                    val restoredStartWall = nowWall - monoDiff
                    if (formatDate(restoredStartWall) == currentTrackedDate) {
                        synchronized(sessionLock) {
                            sessionStart = restoredStartWall
                            currentPackage = savedPkg
                            saveSessionState(currentPackage, sessionStart, nowMono)
                        }
                    } else {
                        clearSessionState()
                    }
                }
            }
        }

        serviceScope.launch(Dispatchers.IO) {
            try {
                val usageStats = getSystemService(UsageStatsManager::class.java)
                val today = currentTrackedDate

                // 1. Seed today immediately from system stats (fast) + DB fallback
                if (usageStats != null) {
                    reconcileTodayFromSystem(usageStats)
                }
                if (usageTotals.isEmpty()) {
                    val totals = dao.totalsForDate(today)
                    for (row in totals) {
                        usageTotals[row.packageName] = row.seconds.toLong()
                    }
                }

                // 2. Sync full 8-day history in background
                if (usageStats != null) {
                    ScreenUsageHelper.syncUsageHistory(this@OverlayService, usageStats, dao)
                    reconcileTodayFromSystem(usageStats)
                }

                dao.checkpointDb(SimpleSQLiteQuery("PRAGMA wal_checkpoint(FULL)"))
            } catch (e: Exception) {
                Log.e("OverlayService", "Failed to sync usage history on start", e)
            }
        }

        startTimerLoop()

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            x = 0
            y = 200
        }

        val request = PeriodicWorkRequestBuilder<ResetWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(
                Duration.between(
                    LocalDateTime.now(),
                    LocalDateTime.now().with(LocalTime.MAX)
                )
            )
            .build()
        WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork("daily-reset", ExistingPeriodicWorkPolicy.KEEP, request)

        bubbleView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(bubbleView, params)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(bubbleView, params)
    }

    private fun startTimerLoop() {
        if (timerRunning) return
        timerRunning = true
        val usageStats = getSystemService(UsageStatsManager::class.java)

        serviceScope.launch {
            var tickCounter = 0
            var accessibilityTickCounter = 0
            try {
                while (isActive) {
                    val now = System.currentTimeMillis()
                    val today = formatDate(now)
                    if (today != currentTrackedDate) {
                        withContext(Dispatchers.IO) {
                            handleDateRollover(today, now)
                        }
                    }

                    if (!isScreenOn) {
                        val snapshot = takeActiveSessionSnapshot(now)
                        if (snapshot != null) {
                            withContext(Dispatchers.IO) {
                                persistSessionToDb(snapshot.first, snapshot.second, snapshot.third)
                            }
                            withContext(Dispatchers.Main) { bubbleView.isVisible = false }
                        }
                        delay(2000)
                        continue
                    }

                    val (nowPkg, nowCls) = getForegroundComponentOptimized(
                        usageStats,
                        currentPackage,
                        currentClass
                    )

                    var snapshotToCommit: Triple<String, Long, Long>? = null
                    var newlyEnteredMindfulPkg: String? = null

                    synchronized(sessionLock) {
                        if (currentPackage.isBlank() && nowPkg.isNotBlank()) {
                            currentPackage = nowPkg
                            currentClass = nowCls
                            sessionStart = now
                            saveSessionState(currentPackage, sessionStart, SystemClock.elapsedRealtime())
                            if (MindfulLaunchManager.isMindfulApp(nowPkg)) {
                                newlyEnteredMindfulPkg = nowPkg
                            }
                        } else if (nowPkg == currentPackage && nowPkg.isNotBlank()) {
                            currentClass = nowCls.ifBlank { currentClass }
                            usageTotals.merge(nowPkg, 1L) { a, b -> (a + b).coerceAtMost(86_400L) }
                        } else if (nowPkg != currentPackage) {
                            if (currentPackage.isNotBlank() && sessionStart > 0L) {
                                snapshotToCommit = Triple(currentPackage, sessionStart, now)
                            }
                            currentPackage = nowPkg
                            currentClass = nowCls
                            if (nowPkg.isNotBlank()) {
                                sessionStart = now
                                saveSessionState(currentPackage, sessionStart, SystemClock.elapsedRealtime())
                                if (MindfulLaunchManager.isMindfulApp(nowPkg)) {
                                    newlyEnteredMindfulPkg = nowPkg
                                }
                            } else {
                                sessionStart = 0L
                                clearSessionState()
                            }
                        }
                    }

                    snapshotToCommit?.let { snap ->
                        serviceScope.launch(Dispatchers.IO) {
                            persistSessionToDb(
                                snap.first,
                                snap.second,
                                snap.third
                            )
                        }
                    }

                    tickCounter++
                    if (newlyEnteredMindfulPkg != null || tickCounter >= SYSTEM_RECONCILE_INTERVAL_TICKS) {
                        tickCounter = 0
                        val pkgToSync = newlyEnteredMindfulPkg ?: nowPkg
                        if (pkgToSync.isNotBlank() && MindfulLaunchManager.isMindfulApp(pkgToSync)) {
                            serviceScope.launch(Dispatchers.IO) {
                                val dayStart = startOfDayMillis(now)
                                val sysMs = ScreenUsageHelper.fetchUsageInMs(
                                    usageStats,
                                    dayStart,
                                    System.currentTimeMillis(),
                                    pkgToSync
                                )[pkgToSync] ?: 0L
                                val sysSecs = (sysMs / 1000L).coerceIn(0L, 86_400L)
                                if (sysSecs > 0L) {
                                    usageTotals[pkgToSync] = sysSecs
                                }
                            }
                        }
                    }

                    accessibilityTickCounter++
                    if (accessibilityTickCounter >= ACCESSIBILITY_CHECK_INTERVAL_TICKS) {
                        accessibilityTickCounter = 0
                        serviceScope.launch(Dispatchers.IO) {
                            com.gratus.antaraal.util.NotificationHelper.verifyAccessibilityIntegrity(this@OverlayService)
                        }
                    }

                    withContext(Dispatchers.Main) {
                        val show = nowPkg.isNotBlank() &&
                                nowPkg != packageName &&
                                MindfulLaunchManager.isMindfulApp(nowPkg)
                        bubbleView.isVisible = show
                        if (show) {
                            val tv = bubbleView.findViewById<TextView>(R.id.bubbleText)
                            val secs = usageTotals[nowPkg] ?: 0L
                            tv.text = formatHMS(secs)
                        }
                    }

                    delay(1000)
                }
            } finally {
                val snapshot = takeActiveSessionSnapshot(System.currentTimeMillis())
                if (snapshot != null) {
                    withContext(Dispatchers.IO) {
                        persistSessionToDb(snapshot.first, snapshot.second, snapshot.third)
                        dao.checkpointDb(SimpleSQLiteQuery("PRAGMA wal_checkpoint(FULL)"))
                    }
                }
            }
        }
    }

    /**
     * Tracks (packageName, className) pairs across ACTIVITY_RESUMED and ACTIVITY_PAUSED events so:
     * 1. Intra-package activity transitions don't falsely drop foreground state.
     * 2. Exiting an app (or getting dismissed by MindfulLaunchActivity to a launcher that emits no
     *    fresh RESUMED event) immediately detects ACTIVITY_PAUSED and stops ticking.
     * 3. Long passive sessions (>60s watching video with 0 events) preserve [lastKnownPkg].
     */
    private fun getForegroundComponentOptimized(
        usm: UsageStatsManager,
        lastKnownPkg: String,
        lastKnownCls: String
    ): Pair<String, String> {
        val end = System.currentTimeMillis()
        val begin = end - 60_000L

        val events = usm.queryEvents(begin, end)
        val event = UsageEvents.Event()

        val resumedTs = HashMap<String, Long>()
        val pausedTs = HashMap<String, Long>()
        val componentToPkg = HashMap<String, String>()
        val componentToCls = HashMap<String, String>()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            val cls = event.className ?: ""
            val key = "$pkg/$cls"

            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    val prev = resumedTs[key] ?: 0L
                    if (event.timeStamp >= prev) {
                        resumedTs[key] = event.timeStamp
                        componentToPkg[key] = pkg
                        componentToCls[key] = cls
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED -> {
                    val prev = pausedTs[key] ?: 0L
                    if (event.timeStamp >= prev) {
                        pausedTs[key] = event.timeStamp
                    }
                }
            }
        }

        // Find the most recently resumed component that has NOT been subsequently paused
        var activeKey: String? = null
        var activeTs = 0L
        for ((key, rTs) in resumedTs) {
            val pTs = pausedTs[key] ?: 0L
            if (rTs >= pTs && rTs > activeTs) {
                activeTs = rTs
                activeKey = key
            }
        }

        if (activeKey != null) {
            return (componentToPkg[activeKey] ?: "") to (componentToCls[activeKey] ?: "")
        }

        // No currently unpaused component resumed in the last 60s:
        // Check if our lastKnown component explicitly paused in the last 60s.
        if (lastKnownPkg.isNotBlank()) {
            val lastKey = "$lastKnownPkg/$lastKnownCls"
            val wasExplicitlyPaused = if (lastKnownCls.isNotBlank()) {
                (pausedTs[lastKey] ?: 0L) > (resumedTs[lastKey] ?: 0L)
            } else {
                pausedTs.keys.any { it.startsWith("$lastKnownPkg/") }
            }
            if (wasExplicitlyPaused) {
                return "" to ""
            }
        }

        return lastKnownPkg to lastKnownCls
    }

    private fun formatHMS(totalSecs: Long): String {
        val h = totalSecs / 3600
        val m = (totalSecs % 3600) / 60
        val s = totalSecs % 60
        return "%02d:%02d:%02d".format(h, m, s)
    }

    private fun createNotificationChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                "overlay",
                "UsagePeek Overlay",
                NotificationManager.IMPORTANCE_MIN
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int) = START_STICKY

    override fun onDestroy() {
        _isRunning.value = false
        val snapshot = takeActiveSessionSnapshot(System.currentTimeMillis())
        if (snapshot != null) {
            runBlocking(Dispatchers.IO) {
                persistSessionToDb(snapshot.first, snapshot.second, snapshot.third)
            }
        }

        try {
            prefs.edit().putBoolean("overlay_active", false).apply()
        } catch (_: Exception) {
        }

        super.onDestroy()
        try {
            unregisterReceiver(systemEventReceiver)
        } catch (_: Exception) {
        }
        try {
            windowManager.removeView(bubbleView)
        } catch (_: Exception) {
        }
        serviceScope.cancel()
    }
}
