package com.gratus.antaraal

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.material3.ColorScheme
import androidx.work.*
import com.gratus.antaraal.accessibility.BlockerService
import com.gratus.antaraal.receivers.DailySummaryScheduler
import com.gratus.antaraal.services.routines.RoutineAlarmScheduler
import com.gratus.antaraal.services.routines.RoutineSessionManager
import com.gratus.antaraal.util.*
import java.util.concurrent.TimeUnit

class App: Application(), Configuration.Provider {

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(Log.INFO)
            .build()

    override fun onCreate() {
        super.onCreate()

        setupSafePreferences()

        _root_ide_package_.com.gratus.antaraal.util.AppLimits.init(this)
        _root_ide_package_.com.gratus.antaraal.util.Whitelist.init(this)
        _root_ide_package_.com.gratus.antaraal.util.FocusStats.init(this)
        _root_ide_package_.com.gratus.antaraal.util.WebsiteBlocklist.init(this)

        _root_ide_package_.com.gratus.antaraal.scheduleWatcher(this)

        _root_ide_package_.com.gratus.antaraal.services.routines.RoutineSessionManager.evaluateAndSync(this)
        _root_ide_package_.com.gratus.antaraal.util.NotificationHelper.syncRoutineNotification(this)
        _root_ide_package_.com.gratus.antaraal.services.routines.RoutineAlarmScheduler.scheduleAll(this, _root_ide_package_.com.gratus.antaraal.routine.Routines.getAll())

        if (_root_ide_package_.com.gratus.antaraal.util.prefs.getBoolean("daily_summary", false)) {
            _root_ide_package_.com.gratus.antaraal.receivers.DailySummaryScheduler.scheduleDailySummary(this)
        }

        setupCrashHandler()
    }

    private fun setupSafePreferences() {
        val deviceContext = createDeviceProtectedStorageContext()

        deviceContext.moveSharedPreferencesFrom(this, "prefs")

        _root_ide_package_.com.gratus.antaraal.util.prefs = deviceContext.getSharedPreferences("prefs", MODE_PRIVATE)
    }

    private fun setupCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val stackTrace = Log.getStackTraceString(throwable)
            Log.e("AntaraalApp", "CRITICAL CRASH: $stackTrace")

            val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
            val currentTime = System.currentTimeMillis()

            // Alarm to restart BlockerService
            val serviceIntent = Intent(this, _root_ide_package_.com.gratus.antaraal.accessibility.BlockerService::class.java)
            val servicePendingIntent = PendingIntent.getService(
                this,
                111,
                serviceIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            alarmManager.set(AlarmManager.RTC_WAKEUP, currentTime + 1000, servicePendingIntent)

            // Alarm to show DebugActivity with error message
            val debugIntent = Intent(this, _root_ide_package_.com.gratus.antaraal.DebugActivity::class.java).apply {
                putExtra("error", stackTrace)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            val debugPendingIntent = PendingIntent.getActivity(
                this,
                112,
                debugIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            alarmManager.set(AlarmManager.RTC_WAKEUP, currentTime + 1500, debugPendingIntent)

            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        lateinit var colorScheme: ColorScheme
    }
}


fun scheduleWatcher(context: Context) {
    val workRequest = PeriodicWorkRequestBuilder<com.gratus.antaraal.util.AntaraalWorker>(
        15, TimeUnit.MINUTES,
        5, TimeUnit.MINUTES
    ).setConstraints(Constraints.NONE).build()

    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "AntaraalSafetyNet",
        ExistingPeriodicWorkPolicy.KEEP,
        workRequest
    )
}
