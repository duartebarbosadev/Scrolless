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
package com.scrolless.app.feature.home

import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.DailyReelCount
import com.scrolless.app.core.repository.BlockingConfigRepository
import com.scrolless.app.core.repository.ReelCountStore
import com.scrolless.app.core.repository.SessionSegmentStore
import com.scrolless.app.core.repository.UserSettingsStore
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelReelCountTest {

    private val today = LocalDate.now()
    private val yesterday = today.minusDays(1)

    private val userSettingsStore = mockk<UserSettingsStore> {
        every { getFirstLaunchAt() } returns flowOf(0L)
        every { getFirstLaunchDate() } returns flowOf(today.minusDays(7))
        every { getHasSeenReviewPrompt() } returns flowOf(true)
        every { getReviewPromptAttemptCount() } returns flowOf(0)
        every { getReviewPromptLastAttemptAt() } returns flowOf(0L)
        every { getHasSeenAccessibilityExplainer() } returns flowOf(true)
        every { getHasSeenBackgroundSetup() } returns flowOf(true)
        every { getPauseUntil() } returns flowOf(0L)
        every { getPauseDuration() } returns flowOf(0L)
    }
    private val blockingConfigRepository = mockk<BlockingConfigRepository> {
        every { observeConfig() } returns flowOf(mockk(relaxed = true))
    }
    private val sessionSegmentStore = mockk<SessionSegmentStore> {
        every { observeTotalDuration(any()) } returns flowOf(0L)
        every { getListSessionSegments(any(), any()) } returns flowOf(emptyList())
        every { getDailyUsageTotals(any(), any()) } returns flowOf(emptyList())
    }
    private val reelCountStore = mockk<ReelCountStore> {
        every { observeDay(today) } returns flowOf(mapOf(BlockableApp.REELS to 3))
        every { observeDay(yesterday) } returns flowOf(mapOf(BlockableApp.REELS to 12, BlockableApp.FACEBOOK to 4))
        every { observeRange(LocalDate.EPOCH, today) } returns flowOf(
            listOf(
                DailyReelCount(today, BlockableApp.REELS, 3),
                DailyReelCount(yesterday, BlockableApp.REELS, 12),
                DailyReelCount(yesterday, BlockableApp.FACEBOOK, 4),
            ),
        )
    }

    // Its own scheduler is never advanced, so the view model's wait for midnight stays asleep.
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `reel count follows the selected day`() = runBlocking {
        val viewModel = HomeViewModel(userSettingsStore, blockingConfigRepository, sessionSegmentStore, reelCountStore)

        awaitReelCount(viewModel, date = today, count = 3)
        viewModel.onUsageAnalyticsDateSelected(yesterday)
        awaitReelCount(viewModel, date = yesterday, count = 16)
    }

    @Test
    fun `weekday reel averages start at the first day with reels`() = runBlocking {
        val viewModel = HomeViewModel(userSettingsStore, blockingConfigRepository, sessionSegmentStore, reelCountStore)

        // Only yesterday and today have reels, so only their weekdays get an average
        val averages = withTimeout(5_000) {
            viewModel.uiState.first { it.usageAnalytics.weekdayReelAverages.isNotEmpty() }.usageAnalytics.weekdayReelAverages
        }
        assertEquals(mapOf(yesterday.dayOfWeek to 16.0, today.dayOfWeek to 3.0), averages)
    }

    private suspend fun awaitReelCount(viewModel: HomeViewModel, date: LocalDate, count: Int) {
        withTimeout(5_000) {
            viewModel.uiState.first { it.usageAnalytics.selectedDate == date && it.usageAnalytics.dayReelCount == count }
        }
    }
}
