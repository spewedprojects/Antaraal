package com.gratus.antaraal.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gratus.antaraal.MainActivity
import com.gratus.antaraal.R
import com.gratus.antaraal.services.routines.RoutineSessionManager

object NotificationHelper {
    const val ROUTINE_STATUS_NOTIFICATION_ID = 5001
    private const val REMINDER_NOTIFICATION_ID = 200

    const val BLOCKER_GROUP_KEY = "com.gratus.antaraal.BLOCKER_GROUP"
    const val BLOCKER_SUMMARY_ID = 5000
    const val ACCESSIBILITY_ALERT_ID = 5002
    private const val ALERTS_CHANNEL_ID = "antaraal_alerts"

    fun clearAccessibilityAlertNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.cancel(ACCESSIBILITY_ALERT_ID)
    }

    fun verifyAccessibilityIntegrity(context: Context): Boolean {
        val safeContext = context.createDeviceProtectedStorageContext()
        if (!isPrefsInitialized) {
            prefs = safeContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        }

        if (safeContext.isAccessibilityServiceEnabledForBlocker()) {
            clearAccessibilityAlertNotification(safeContext)
            return true
        }

        val mindfulEnabled = prefs.getBoolean("mindful_launch_enabled", false)
        val hasActiveRoutines = runCatching {
            com.gratus.antaraal.routine.Routines.getAll().any { it.isEnabled }
        }.getOrDefault(false)

        if (!mindfulEnabled && !hasActiveRoutines) {
            return false
        }

        if (ActivityCompat.checkSelfPermission(
                safeContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val manager =
            safeContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            ALERTS_CHANNEL_ID,
            "Antarāl Service Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts when Accessibility permission required for Mindful Launch is disabled"
        }
        manager.createNotificationChannel(channel)

        val settingsIntent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendingIntent = PendingIntent.getActivity(
            safeContext,
            ACCESSIBILITY_ALERT_ID,
            settingsIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val message = if (mindfulEnabled) {
            "Mindful Launch is paused because Accessibility was disabled. Tap to re-enable."
        } else {
            "Please re-enable Antarāl's Accessibility Service for active routines to work."
        }

        val notification = NotificationCompat.Builder(safeContext, ALERTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Antarāl Accessibility Disabled")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(safeContext).notify(ACCESSIBILITY_ALERT_ID, notification)
        } catch (_: SecurityException) {
        }
        return false
    }

    fun Context.createNotificationChannel() {
        val notificationManager =
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        notificationManager.createNotificationChannel(
            NotificationChannel(
                BLOCKER_CHANNEL_ID,
                getString(R.string.blocker_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.blocker_channel_description)
                setSound(null, null)
                setBypassDnd(true)
            }
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(
                ROUTINE_STATUS_CHANNEL_ID,
                getString(R.string.routine_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = getString(R.string.routine_channel_description)
                setShowBadge(false)
                setSound(null, null)
            }
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(
                REMINDER_CHANNEL_ID,
                getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.reminder_channel_description)
                setBypassDnd(true)
            }
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(
                FOCUS_MODE_CHANNEL_ID,
                getString(R.string.focus_mode_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.focus_mode_channel_description)
                setBypassDnd(true)
            }
        )
    }

    fun syncRoutineNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val activeNames = RoutineSessionManager.getActiveRoutineNames()

        if (activeNames.isEmpty()) {
            manager.cancel(ROUTINE_STATUS_NOTIFICATION_ID)
            return
        }

        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return

        val pendingIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).apply {
                putExtra(
                    "navigate_to_routines",
                    true
                )
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val contentText = if (activeNames.size == 1) {
            context.getString(R.string.routine_active_single, activeNames[0])
        } else {
            context.getString(R.string.active_routines_list, activeNames.joinToString(", "))
        }

        val notification = NotificationCompat.Builder(context, ROUTINE_STATUS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.routines))
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()

        manager.notify(ROUTINE_STATUS_NOTIFICATION_ID, notification)
    }

    fun showReminderNotification(context: Context, packageName: String, timeRemaining: Long) {
        val appName = try {
            context.packageManager.getApplicationLabel(
                context.packageManager.getApplicationInfo(packageName, 0)
            )
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }

        val minutes = (timeRemaining / 60000).toInt()

        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
            .setContentTitle(context.getString(R.string.time_limit_reminder))
            .setContentText(
                context.resources.getQuantityString(
                    R.plurals.app_will_be_blocked_in,
                    minutes,
                    appName,
                    minutes
                )
            )
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(context).notify(
                REMINDER_NOTIFICATION_ID + packageName.hashCode(),
                builder.build()
            )
        }
    }
}
