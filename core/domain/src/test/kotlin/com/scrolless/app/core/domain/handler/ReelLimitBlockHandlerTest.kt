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
package com.scrolless.app.core.domain.handler

import com.scrolless.app.core.blocking.handler.ReelLimitBlockHandler
import com.scrolless.app.core.model.BlockingResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelLimitBlockHandlerTest {

    private var reelsToday = 0
    private val handler = ReelLimitBlockHandler(reelLimit = 5, reelsToday = { reelsToday })

    @Test
    fun `below the limit nothing is blocked`() = runTest {
        reelsToday = 4

        assertFalse(handler.onEnterContent(currentDailyUsage = 0L))
        assertFalse(handler.shouldBlockContent(currentDailyUsage = 0L))
        assertEquals(BlockingResult.CheckLater(CHECK_AGAIN_MILLIS), handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))
    }

    @Test
    fun `reaching the limit blocks on entry and on the next check`() = runTest {
        reelsToday = 5

        assertTrue(handler.onEnterContent(currentDailyUsage = 0L))
        assertTrue(handler.shouldBlockContent(currentDailyUsage = 0L))
        assertEquals(BlockingResult.BlockNow, handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))
    }

    @Test
    fun `going over the limit still blocks`() = runTest {
        reelsToday = 9

        assertTrue(handler.shouldBlockContent(currentDailyUsage = 0L))
        assertEquals(BlockingResult.BlockNow, handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))
    }

    @Test
    fun `a swipe to a new reel changes the next answer`() = runTest {
        reelsToday = 4
        assertEquals(BlockingResult.CheckLater(CHECK_AGAIN_MILLIS), handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))

        reelsToday = 5

        assertEquals(BlockingResult.BlockNow, handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))
    }

    @Test
    fun `viewing time does not matter`() = runTest {
        reelsToday = 0

        assertFalse(handler.shouldBlockContent(currentDailyUsage = 99_999_999L))
        assertEquals(
            BlockingResult.CheckLater(CHECK_AGAIN_MILLIS),
            handler.onPeriodicCheck(currentDailyUsage = 99_999_999L, elapsedTime = 99_999_999L),
        )
    }

    private companion object {
        const val CHECK_AGAIN_MILLIS = 1_000L
    }
}
