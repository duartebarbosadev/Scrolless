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
import com.scrolless.app.core.data.database.model.ReelCountEntity
import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.DailyReelCount
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.LocalDateTime
import junit.framework.TestCase.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class ReelCountStoreImplTest : BaseTest() {

    private val monday = LocalDate.of(2026, 3, 2)
    private val timeProvider = MutableTimeProvider(monday)
    private val dao = mockk<ReelCountDao>(relaxed = true)
    private val store = ReelCountStoreImpl(timeProvider = timeProvider, reelCountDao = dao)

    @Test
    fun `increment counts against the day it happens, not the day the store was made`() = runTest {
        val tuesday = monday.plusDays(1)
        timeProvider.currentDate = tuesday

        store.increment(BlockableApp.REELS)

        coVerify(exactly = 1) { dao.increment(tuesday, BlockableApp.REELS) }
        coVerify(exactly = 0) { dao.increment(monday, any()) }
    }

    @Test
    fun `observeDay maps one day of rows by app`() = runTest {
        every { dao.observeRange(monday, monday) } returns flowOf(
            listOf(
                ReelCountEntity(monday, BlockableApp.REELS, 3),
                ReelCountEntity(monday, BlockableApp.FACEBOOK, 2),
            ),
        )

        assertEquals(mapOf(BlockableApp.REELS to 3, BlockableApp.FACEBOOK to 2), store.observeDay(monday).first())
    }

    @Test
    fun `observeRange includes both ends`() = runTest {
        val sunday = monday.plusDays(6)
        every { dao.observeRange(monday, sunday) } returns flowOf(
            listOf(
                ReelCountEntity(monday, BlockableApp.REELS, 3),
                ReelCountEntity(sunday, BlockableApp.REELS, 4),
            ),
        )

        assertEquals(
            listOf(
                DailyReelCount(monday, BlockableApp.REELS, 3),
                DailyReelCount(sunday, BlockableApp.REELS, 4),
            ),
            store.observeRange(monday, sunday).first(),
        )
    }

    @Test
    fun `clearing a day deletes only that day`() = runTest {
        val yesterday = monday.minusDays(1)

        store.clearDay(yesterday)

        coVerify(exactly = 1) { dao.deleteDay(yesterday) }
        coVerify(exactly = 0) { dao.deleteDay(monday) }
    }

    private class MutableTimeProvider(var currentDate: LocalDate) : TimeProvider {
        override fun currentTimeInMillis(): Long = 0L

        override fun localDateNow(): LocalDate = currentDate

        override fun localDateTimeNow(): LocalDateTime = currentDate.atStartOfDay()
    }
}
