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
package com.scrolless.app.core.data.repository

import com.scrolless.app.core.blocking.time.TimeProvider
import com.scrolless.app.core.data.database.dao.ReelCountDao
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.DailyReelCount
import com.scrolless.app.core.repository.ReelCountStore
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class ReelCountStoreImpl @Inject constructor(private val timeProvider: TimeProvider, private val reelCountDao: ReelCountDao) :
    ReelCountStore {

    override suspend fun increment(app: BlockableApp) {
        reelCountDao.increment(timeProvider.localDateNow(), app)
    }

    override suspend fun clearDay(date: LocalDate) {
        reelCountDao.deleteDay(date)
    }

    override fun observeDay(date: LocalDate): Flow<Map<BlockableApp, Int>> =
        reelCountDao.observeRange(date, date).map { rows -> rows.associate { it.app to it.count } }

    override fun observeRange(start: LocalDate, endInclusive: LocalDate): Flow<List<DailyReelCount>> =
        reelCountDao.observeRange(start, endInclusive).map { rows -> rows.map { DailyReelCount(it.date, it.app, it.count) } }
}
