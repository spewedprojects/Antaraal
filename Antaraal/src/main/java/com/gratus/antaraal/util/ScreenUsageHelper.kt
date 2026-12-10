package com.gratus.antaraal.util

import android.app.usage.UsageEvents
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.util.Log
import java.util.Calendar
import com.gratus.usagepeek.data.UsageDao
import com.gratus.usagepeek.data.AppEntity
import com.gratus.usagepeek.data.DailyTotalEntity


object ScreenUsageHelper {

    private const val TAG = "ScreenUsageHelper"

    fun calculateUsage(
        @Suppress("UNUSED_PARAMETER") context: Context,
        usageStatsManager: UsageStatsManager,
        startTime: Long,
        endTime: Long,
        targetPackage: String? = null
    ): Map<String, Long> {
        return fetchUsageInMs(usageStatsManager, startTime, endTime, targetPackage)
    }

    fun fetchUsageInMs(
        usageStatsManager: UsageStatsManager,
        start: Long,
        end: Long,
        targetPackage: String? = null
    ): Map<String, Long> {
        try {
            val eventBasedUsage =
                calculateUsageFromEvents(usageStatsManager, start, end, targetPackage)

            if (eventBasedUsage.isEmpty()) {
                Log.w(TAG, "Event-based tracking returned no data, using UsageStats fallback")
                return calculateUsageFromStats(usageStatsManager, start, end, targetPackage)
            }

            return eventBasedUsage
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching usage", e)
            return calculateUsageFromStats(usageStatsManager, start, end, targetPackage)
        }
    }

    private fun calculateUsageFromEvents(
        usageStatsManager: UsageStatsManager,
        start: Long,
        end: Long,
        targetPackage: String? = null
    ): Map<String, Long> {
        val packageForegroundTimes = mutableMapOf<String, Long>()
        val packageStartTimes = mutableMapOf<String, Long>()

        var usageEvents: UsageEvents
        val event = UsageEvents.Event()

        runCatching {
            val lookBackStart = start - (2 * 60 * 60 * 1000)

            usageEvents = queryEvents(usageStatsManager, lookBackStart, start, targetPackage)

            while (usageEvents.hasNextEvent() && usageEvents.getNextEvent(event)) {
                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        packageStartTimes[event.packageName] = start
                    }

                    UsageEvents.Event.ACTIVITY_PAUSED -> {
                        packageStartTimes.remove(event.packageName)
                    }
                }
            }
        }

        runCatching {
            usageEvents = queryEvents(usageStatsManager, start, end)

            while (usageEvents.hasNextEvent() && usageEvents.getNextEvent(event)) {
                val packageName = event.packageName
                val timestamp = event.timeStamp

                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        packageStartTimes[packageName] = timestamp
                        if (packageStartTimes.count() == 3) {
                            val noisyPackage = packageStartTimes.minByOrNull { it.value }
                            packageStartTimes.remove(noisyPackage!!.key)
                        }
                    }

                    UsageEvents.Event.ACTIVITY_PAUSED -> {
                        packageStartTimes[packageName]?.let { startTime ->
                            val duration = timestamp - startTime
                            packageForegroundTimes[packageName] =
                                packageForegroundTimes.getOrDefault(packageName, 0L) + duration
                            packageStartTimes.remove(packageName)
                        }
                    }
                }
            }

            if (packageStartTimes.isNotEmpty()) {
                val latestPackage = packageStartTimes.maxByOrNull { it.value }
                packageStartTimes[latestPackage!!.key]?.let { startTime ->
                    val duration = end - startTime
                    packageForegroundTimes[latestPackage.key] =
                        packageForegroundTimes.getOrDefault(latestPackage.key, 0L) + duration
                }
            }

        }

        return packageForegroundTimes.filterValues { it > 0L }
    }

    private fun calculateUsageFromStats(
        usageStatsManager: UsageStatsManager,
        start: Long,
        end: Long,
        targetPackage: String? = null
    ): Map<String, Long> {
        val usageMap = mutableMapOf<String, Long>()

        runCatching {
            val stats = usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_BEST,
                start,
                end
            )

            stats?.forEach { usageStat ->
                if (targetPackage == null || usageStat.packageName == targetPackage) {
                    val totalTime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        usageStat.totalTimeVisible
                    } else {
                        usageStat.totalTimeInForeground
                    }

                    if (totalTime > 0) {
                        usageMap[usageStat.packageName] = totalTime
                    }
                }
            }
        }

        return usageMap.filterValues { it > 0L }
    }

    fun fetchAppUsageTodayTillNow(usageStatsManager: UsageStatsManager): Map<String, Long> {
        val midNightCal = Calendar.getInstance()
        midNightCal[Calendar.HOUR_OF_DAY] = 0
        midNightCal[Calendar.MINUTE] = 0
        midNightCal[Calendar.SECOND] = 0
        midNightCal[Calendar.MILLISECOND] = 0

        val start = midNightCal.timeInMillis
        val end = System.currentTimeMillis()
        return fetchUsageInMs(usageStatsManager, start, end).mapValues { it.value / 1000 }
    }

    private fun queryEvents(usageStatsManager: UsageStatsManager, start: Long, end: Long, targetPackage: String? = null) : UsageEvents {
        var usageEvents: UsageEvents
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            usageEvents = usageStatsManager.queryEvents(start, end)
        } else {
            val query = UsageEventsQuery.Builder(
                start,
                end,
            ).setEventTypes(*intArrayOf(UsageEvents.Event.ACTIVITY_RESUMED, UsageEvents.Event.ACTIVITY_PAUSED))

            if (targetPackage != null) {
                query.setPackageNames(targetPackage)
            }

            usageEvents = usageStatsManager.queryEvents(query.build())!!
        }

        return usageEvents
    }

    fun fetchHourlyScreenTime(
        usageStatsManager: UsageStatsManager,
        dayStart: Long,
        dayEnd: Long,
        targetPackage: String? = null,
        mindfulApps: Set<String> = emptySet(),
        myPackageName: String = ""
    ): FloatArray {
        val buckets = FloatArray(24)
        val packageStartTimes = mutableMapOf<String, Long>()

        var usageEvents: UsageEvents
        val event = UsageEvents.Event()

        runCatching {
            usageEvents = queryEvents(usageStatsManager, dayStart, dayEnd)

            while (usageEvents.hasNextEvent() && usageEvents.getNextEvent(event)) {
                val packageName = event.packageName
                if (packageName == myPackageName || mindfulApps.contains(packageName)) continue
                if (targetPackage != null && packageName != targetPackage) continue

                val timestamp = event.timeStamp

                when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        packageStartTimes[packageName] = timestamp
                        if (packageStartTimes.count() == 3) {
                            val noisyPackage = packageStartTimes.minByOrNull { it.value }
                            packageStartTimes.remove(noisyPackage!!.key)
                        }
                    }

                    UsageEvents.Event.ACTIVITY_PAUSED -> {
                        packageStartTimes[packageName]?.let { startTime ->
                            addDurationToBuckets(buckets, dayStart, startTime, timestamp)
                            packageStartTimes.remove(packageName)
                        }
                    }
                }
            }

            if (packageStartTimes.isNotEmpty()) {
                val latestPackage = packageStartTimes.maxByOrNull { it.value }
                packageStartTimes[latestPackage!!.key]?.let { startTime ->
                    addDurationToBuckets(buckets, dayStart, startTime, dayEnd)
                }
            }
        }

        return buckets
    }

    private fun addDurationToBuckets(buckets: FloatArray, dayStart: Long, start: Long, end: Long) {
        var currentStart = start.coerceAtLeast(dayStart)
        val currentEnd = end

        while (currentStart < currentEnd) {
            val hourIndex = ((currentStart - dayStart) / 3600_000L).toInt().coerceIn(0, 23)
            val nextHourBoundary = dayStart + (hourIndex + 1) * 3600_000L
            val segmentEnd = minOf(currentEnd, nextHourBoundary)

            val durationMs = segmentEnd - currentStart
            buckets[hourIndex] += (durationMs / 3600_000f) 

            currentStart = segmentEnd
        }
    }

    suspend fun syncUsageHistory(context: Context, usageStatsManager: UsageStatsManager, dao: UsageDao) {
        val DATE_FMT = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val now = System.currentTimeMillis()
        
        for (i in 0..7) {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val start = cal.timeInMillis
            
            cal.set(Calendar.HOUR_OF_DAY, 23)
            cal.set(Calendar.MINUTE, 59)
            cal.set(Calendar.SECOND, 59)
            cal.set(Calendar.MILLISECOND, 999)
            val end = minOf(cal.timeInMillis, now)
            
            if (end <= start) continue
            
            val dateStr = DATE_FMT.format(java.util.Date(start))
            
            try {
                val systemUsageMap = calculateUsage(context, usageStatsManager, start, end)
                val dbTotals = dao.totalsForDate(dateStr).associateBy { it.packageName }
                
                for ((pkg, sysMs) in systemUsageMap) {
                    val sysSec = (sysMs / 1000).toInt().coerceIn(0, 86_400)
                    if (sysSec <= 0) continue
                    
                    val dbRow = dbTotals[pkg]
                    dao.ensureAppRow(AppEntity(pkg, pkg))
                    if (dbRow != null) {
                        // For today (i == 0), system events are unpruned ground truth; overwrite to heal any drift.
                        // For past days (i > 0), only increase so OS-pruned events never erase cached history.
                        if (i == 0 || sysSec > dbRow.seconds) {
                            dao.updateSeconds(pkg, dateStr, sysSec)
                        }
                    } else {
                        dao.insertDaily(
                            DailyTotalEntity(
                                packageName = pkg,
                                date = dateStr,
                                seconds = sysSec,
                                openCount = 1,
                                minSession = sysSec,
                                maxSession = sysSec,
                                avgSession = sysSec.toFloat()
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e("ScreenUsageHelper", "Error syncing usage for date $dateStr", e)
            }
        }
    }
}
