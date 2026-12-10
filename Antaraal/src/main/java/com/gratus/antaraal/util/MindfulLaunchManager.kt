package com.gratus.antaraal.util

import androidx.core.content.edit
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale

object MindfulLaunchManager {

    const val DEFAULT_WARNING_MESSAGE =
        "Take a deep breath.\nDo you really need to open this app right now?"

    enum class HardBlockSource {
        APP_BLOCKED_UNTIL,
        SCHEDULED_PERIOD
    }

    data class ActiveHardBlock(
        val unblockAtMs: Long,
        val source: HardBlockSource
    )

    data class ScheduledBlockPeriod(
        val slot: Int,
        val isEnabled: Boolean,
        val startHour: Int,
        val startMinute: Int,
        val durationMinutes: Int
    ) {
        fun getActiveEndMs(nowMs: Long = System.currentTimeMillis()): Long? {
            if (!isEnabled || durationMinutes <= 0) return null
            val zone = ZoneId.systemDefault()
            val nowZdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            val today = nowZdt.toLocalDate()

            // Check yesterday's window first (handles overnight periods crossing midnight)
            val yesterdayStart = today.minusDays(1).atTime(startHour, startMinute).atZone(zone)
            val yesterdayStartMs = yesterdayStart.toInstant().toEpochMilli()
            val yesterdayEndMs = yesterdayStart.plusMinutes(durationMinutes.toLong()).toInstant().toEpochMilli()

            // Check today's window
            val todayStart = today.atTime(startHour, startMinute).atZone(zone)
            val todayStartMs = todayStart.toInstant().toEpochMilli()
            val todayEndMs = todayStart.plusMinutes(durationMinutes.toLong()).toInstant().toEpochMilli()

            var latestActiveEnd: Long? = null
            if (nowMs in yesterdayStartMs until yesterdayEndMs) {
                latestActiveEnd = yesterdayEndMs
            }
            if (nowMs in todayStartMs until todayEndMs) {
                latestActiveEnd = maxOf(latestActiveEnd ?: 0L, todayEndMs)
            }
            return latestActiveEnd
        }
    }

    fun isEnabled(): Boolean {
        return prefs.getBoolean("mindful_launch_enabled", false)
    }

    fun getDurationSeconds(): Int {
        return prefs.getInt("mindful_launch_duration", 10)
    }

    fun getWarningMessage(): String {
        return prefs.getString("mindful_launch_warning", "") ?: ""
    }

    // ---------- Issue #5: Per-App Warning Message ----------

    fun getAppWarningMessage(pkg: String): String {
        return prefs.getString("mindful_launch_warning_$pkg", "") ?: ""
    }

    fun setAppWarningMessage(pkg: String, message: String) {
        val trimmed = message.trim()
        prefs.edit {
            if (trimmed.isEmpty()) {
                remove("mindful_launch_warning_$pkg")
            } else {
                putString("mindful_launch_warning_$pkg", trimmed)
            }
        }
    }

    fun getEffectiveWarningMessage(pkg: String): String {
        val perApp = getAppWarningMessage(pkg)
        if (perApp.isNotBlank()) return perApp
        val global = getWarningMessage()
        if (global.isNotBlank()) return global
        return DEFAULT_WARNING_MESSAGE
    }

    // ---------- Issue #6: Per-App Strict "Blocked Until Time of Day" ----------

    fun getAppBlockedUntilMs(pkg: String): Long {
        return prefs.getLong("mindful_app_blocked_until_$pkg", 0L)
    }

    fun isAppStrictlyBlocked(pkg: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        return nowMs < getAppBlockedUntilMs(pkg)
    }

    fun computeNextOccurrenceMillis(
        hour: Int,
        minute: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMs) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    /**
     * Strictly blocks [pkg] until [targetMs]. Cannot be shortened once active.
     */
    fun setAppBlockedUntil(pkg: String, targetMs: Long): Boolean {
        val currentBlock = getAppBlockedUntilMs(pkg)
        val now = System.currentTimeMillis()
        if (targetMs <= now) return false
        if (currentBlock > now && targetMs < currentBlock) {
            // Strict commitment: disallow shortening an active lock
            return false
        }
        val updatedApps = getMindfulApps().toMutableSet().apply { add(pkg) }
        prefs.edit {
            putStringSet("mindful_launch_apps", updatedApps)
            putLong("mindful_app_blocked_until_$pkg", targetMs)
            remove("mindful_launch_unlocked_until_$pkg")
        }
        return true
    }

    // ---------- Issue #8: Two Global Scheduled Daily Block Periods ----------

    fun getScheduledBlockPeriod(slot: Int): ScheduledBlockPeriod {
        require(slot == 1 || slot == 2)
        val defaultHour = if (slot == 1) 9 else 22
        val defaultDuration = if (slot == 1) 120 else 480
        return ScheduledBlockPeriod(
            slot = slot,
            isEnabled = prefs.getBoolean("mindful_block_period_${slot}_enabled", false),
            startHour = prefs.getInt("mindful_block_period_${slot}_start_hour", defaultHour),
            startMinute = prefs.getInt("mindful_block_period_${slot}_start_min", 0),
            durationMinutes = prefs.getInt("mindful_block_period_${slot}_duration_min", defaultDuration)
        )
    }

    fun saveScheduledBlockPeriod(period: ScheduledBlockPeriod) {
        require(period.slot == 1 || period.slot == 2)
        prefs.edit {
            putBoolean("mindful_block_period_${period.slot}_enabled", period.isEnabled)
            putInt("mindful_block_period_${period.slot}_start_hour", period.startHour.coerceIn(0, 23))
            putInt("mindful_block_period_${period.slot}_start_min", period.startMinute.coerceIn(0, 59))
            putInt("mindful_block_period_${period.slot}_duration_min", period.durationMinutes.coerceIn(15, 1439))
        }
    }

    fun getActiveHardBlock(pkg: String, nowMs: Long = System.currentTimeMillis()): ActiveHardBlock? {
        val appBlockedUntil = getAppBlockedUntilMs(pkg)
        var bestEndMs = 0L
        var bestSource: HardBlockSource? = null

        if (appBlockedUntil > nowMs) {
            bestEndMs = appBlockedUntil
            bestSource = HardBlockSource.APP_BLOCKED_UNTIL
        }

        for (slot in 1..2) {
            val periodEnd = getScheduledBlockPeriod(slot).getActiveEndMs(nowMs)
            if (periodEnd != null && periodEnd > bestEndMs) {
                bestEndMs = periodEnd
                bestSource = HardBlockSource.SCHEDULED_PERIOD
            }
        }

        return if (bestSource != null && bestEndMs > nowMs) {
            ActiveHardBlock(unblockAtMs = bestEndMs, source = bestSource)
        } else {
            null
        }
    }

    fun isHardBlocked(pkg: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        return getActiveHardBlock(pkg, nowMs) != null
    }

    // ---------- Limits & App Set ----------

    fun isLimitEnabled(): Boolean {
        return prefs.getBoolean("mindful_launch_limit_enabled", false)
    }

    fun getLimitCount(): Int {
        return prefs.getInt("mindful_launch_limit_count", 5)
    }

    fun getMindfulApps(): Set<String> {
        return prefs.getStringSet("mindful_launch_apps", emptySet()) ?: emptySet()
    }

    fun setMindfulApps(apps: Set<String>) {
        prefs.edit {
            putStringSet("mindful_launch_apps", apps)
        }
    }

    fun isMindfulApp(pkg: String): Boolean {
        return getMindfulApps().contains(pkg)
    }

    private fun getTodayDateString(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    fun getDailyLaunchCount(pkg: String): Int {
        val dateStr = getTodayDateString()
        return prefs.getInt("mindful_launch_count_${pkg}_${dateStr}", 0)
    }

    fun incrementDailyLaunchCount(pkg: String) {
        val dateStr = getTodayDateString()
        val currentCount = getDailyLaunchCount(pkg)
        prefs.edit {
            putInt("mindful_launch_count_${pkg}_${dateStr}", currentCount + 1)
        }
    }

    fun isLaunchLimitReached(pkg: String): Boolean {
        if (!isLimitEnabled()) return false
        return getDailyLaunchCount(pkg) >= getLimitCount()
    }

    fun isCurrentlyUnlocked(pkg: String): Boolean {
        val now = System.currentTimeMillis()
        if (isHardBlocked(pkg, now)) return false
        val unlockedUntil = prefs.getLong("mindful_launch_unlocked_until_$pkg", 0L)
        return now < unlockedUntil
    }

    fun unlockApp(pkg: String, durationMinutes: Int) {
        if (isHardBlocked(pkg)) return
        val unlockedUntil = System.currentTimeMillis() + durationMinutes * 60 * 1000L
        prefs.edit {
            putLong("mindful_launch_unlocked_until_$pkg", unlockedUntil)
        }
        incrementDailyLaunchCount(pkg)
    }
}
