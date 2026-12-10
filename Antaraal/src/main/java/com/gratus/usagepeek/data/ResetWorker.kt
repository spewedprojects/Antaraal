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

package com.gratus.usagepeek.data

import android.app.usage.UsageStatsManager
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.gratus.antaraal.util.ScreenUsageHelper


class ResetWorker(
    ctx: Context,
    params: WorkerParameters
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val dao = UsageDb.get(applicationContext).dao()
        val usm = applicationContext.getSystemService(UsageStatsManager::class.java)
        if (usm != null) {
            ScreenUsageHelper.syncUsageHistory(applicationContext, usm, dao)
        }
        return Result.success()
    }
}