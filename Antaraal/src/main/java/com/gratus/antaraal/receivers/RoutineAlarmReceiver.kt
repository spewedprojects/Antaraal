package com.gratus.antaraal.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gratus.antaraal.services.routines.RoutineSessionManager
import com.gratus.antaraal.util.NotificationHelper
import com.gratus.antaraal.util.isPrefsInitialized
import com.gratus.antaraal.util.prefs

class RoutineAlarmReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val safeContext = context.createDeviceProtectedStorageContext()
        if (!isPrefsInitialized) {
            prefs = safeContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        }
        RoutineSessionManager.evaluateAndSync(safeContext)
        NotificationHelper.syncRoutineNotification(safeContext)
    }
}
