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
package com.scrolless.app.core.blocking.handler

import com.scrolless.app.core.model.BlockingResult
import timber.log.Timber

/**
 * Blocks content once the reels viewed today reach the configured limit.
 *
 * @param reelLimit Reels allowed per day.
 * @param reelsToday Reels counted so far today, across every app that counts them.
 */
class ReelLimitBlockHandler(private val reelLimit: Int, private val reelsToday: suspend () -> Int) : BlockOptionHandler {

    override suspend fun shouldBlockContent(currentDailyUsage: Long): Boolean {
        val count = reelsToday()
        val shouldBlock = count >= reelLimit
        Timber.d("ReelLimit.shouldBlock: reels=%d, limit=%d -> shouldBlock=%s", count, reelLimit, shouldBlock)
        return shouldBlock
    }

    override suspend fun onPeriodicCheck(currentDailyUsage: Long, elapsedTime: Long): BlockingResult {
        val count = reelsToday()
        return if (count >= reelLimit) {
            Timber.v("ReelLimit.onPeriodic reached: reels=%d, limit=%d", count, reelLimit)
            BlockingResult.BlockNow
        } else {
            BlockingResult.CheckLater(CHECK_AGAIN_MILLIS)
        }
    }

    override suspend fun onExitContent(sessionStartMillis: Long, sessionEndMillis: Long) {
        Timber.v("ReelLimit.onExit: session=%d", sessionEndMillis - sessionStartMillis)
    }

    private companion object {
        const val CHECK_AGAIN_MILLIS = 1_000L
    }
}
