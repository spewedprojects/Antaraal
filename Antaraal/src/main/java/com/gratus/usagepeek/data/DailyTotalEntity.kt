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

import androidx.room.Entity

@Entity(tableName = "daily_totals", primaryKeys = ["packageName", "date"])
data class DailyTotalEntity(
    val packageName: String,
    val date: String,          // yyyy-MM-dd
    var seconds: Int,
    var openCount: Int,
    var minSession: Int,
    var maxSession: Int,
    var avgSession: Float
)