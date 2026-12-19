/*
 * Copyright (C) 2026 Scrolless
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.scrolless.app.core.data.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.scrolless.app.core.data.database.model.ReelCountEntity
import com.scrolless.app.core.model.BlockableApp
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/**
 * [androidx.room.Room] DAO for [ReelCountEntity] related operations.
 */
@Dao
abstract class ReelCountDao {

    @Query("SELECT * FROM reel_counts WHERE date >= :start AND date <= :endInclusive ORDER BY date ASC")
    abstract fun observeRange(start: LocalDate, endInclusive: LocalDate): Flow<List<ReelCountEntity>>

    @Query("DELETE FROM reel_counts WHERE date = :date")
    abstract suspend fun deleteDay(date: LocalDate)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertIfMissing(entity: ReelCountEntity)

    @Query("UPDATE reel_counts SET count = count + 1 WHERE date = :date AND app = :app")
    protected abstract suspend fun addOne(date: LocalDate, app: BlockableApp)

    // Two statements because SQLite's UPSERT is missing on the older Android versions we support.
    @Transaction
    open suspend fun increment(date: LocalDate, app: BlockableApp) {
        insertIfMissing(ReelCountEntity(date, app, 0))
        addOne(date, app)
    }
}
