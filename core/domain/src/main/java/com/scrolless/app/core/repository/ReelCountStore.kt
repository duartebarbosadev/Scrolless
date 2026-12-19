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
package com.scrolless.app.core.repository

import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.DailyReelCount
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Stores how many reels were viewed per app per day. */
interface ReelCountStore {
    /** Adds one reel to today's count for [app]. */
    suspend fun increment(app: BlockableApp)

    suspend fun clearDay(date: LocalDate)

    /** Counts for [date]. Apps with no reels that day are absent. */
    fun observeDay(date: LocalDate): Flow<Map<BlockableApp, Int>>

    /** Counts from [start] to [endInclusive], oldest first. Days with no reels are absent. */
    fun observeRange(start: LocalDate, endInclusive: LocalDate): Flow<List<DailyReelCount>>
}
