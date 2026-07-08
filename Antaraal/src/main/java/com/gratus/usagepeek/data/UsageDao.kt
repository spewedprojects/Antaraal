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

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import androidx.sqlite.db.SimpleSQLiteQuery

@Dao
interface UsageDao {

    /* ---------- inserts ---------- */

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensureAppRow(app: AppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDaily(d: DailyTotalEntity)

    /* ---------- atomic daily upsert ---------- */

    @Query("""
        UPDATE daily_totals SET
            seconds    = seconds + :delta,
            openCount  = openCount + 1,
            minSession = MIN(minSession, :delta),
            maxSession = MAX(maxSession, :delta),
            avgSession = (seconds + :delta) * 1.0 / (openCount + 1)
        WHERE packageName = :pkg AND date = :date
    """)
    fun bumpDaily(pkg: String, date: String, delta: Int): Int    // returns rows updated

    // ---------- DAO: add this inside UsageDao interface ----------
    @Query("SELECT * FROM daily_totals WHERE date = :date")
    suspend fun totalsForDate(date: String): List<DailyTotalEntity>
// ---------- end DAO snippet ----------

    @Query("UPDATE daily_totals SET seconds = :seconds WHERE packageName = :pkg AND date = :date")
    suspend fun updateSeconds(pkg: String, date: String, seconds: Int)



    @Transaction
    suspend fun upsertDaily(pkg: String, date: String, delta: Int) {
        val changed = bumpDaily(pkg, date, delta)
        if (changed == 0) {
            insertDaily(
                DailyTotalEntity(
                    pkg, date,
                    seconds = delta,
                    openCount = 1,
                    minSession = delta,
                    maxSession = delta,
                    avgSession = delta.toFloat()
                )
            )
        }
    }

    /* ---------- queries for UI ---------- */

    @Query("SELECT * FROM daily_totals WHERE packageName = :pkg ORDER BY date DESC LIMIT 30")
    fun last30Days(pkg: String): Flow<List<DailyTotalEntity>>

    @androidx.room.RawQuery
    fun checkpointDb(query: androidx.sqlite.db.SimpleSQLiteQuery): Int
}