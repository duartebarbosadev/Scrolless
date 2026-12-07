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

import com.scrolless.app.core.blocking.time.TimeProvider
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockingResult
import timber.log.Timber

/**
 * Blocks everything during [blockedHours], whatever the mode, and leaves the rest of the day to
 * [modeHandler].
 *
 * During a blocked hour the mode isn't asked at all, so its allowance isn't spent or started.
 */
class BlockedHoursBlockHandler(
    private val modeHandler: BlockOptionHandler,
    private val blockedHours: BlockedHours,
    private val timeProvider: TimeProvider,
) : BlockOptionHandler {

    private fun isBlockedHour(): Boolean = blockedHours.isBlockedAt(timeProvider.localDateTimeNow())

    override suspend fun onEnterContent(currentDailyUsage: Long): Boolean {
        if (isBlockedHour()) {
            Timber.d("BlockedHours.onEnter: blocked hour -> block=true")
            return true
        }
        return modeHandler.onEnterContent(currentDailyUsage)
    }

    override suspend fun shouldBlockContent(currentDailyUsage: Long): Boolean {
        if (isBlockedHour()) {
            Timber.d("BlockedHours.shouldBlock: blocked hour -> block=true")
            return true
        }
        return modeHandler.shouldBlockContent(currentDailyUsage)
    }

    /** Checks again no later than the start of the next blocked hour, so a session that runs into one is closed on time. */
    override suspend fun onPeriodicCheck(currentDailyUsage: Long, elapsedTime: Long): BlockingResult {
        if (isBlockedHour()) {
            Timber.v("BlockedHours.onPeriodic: blocked hour -> block")
            return BlockingResult.BlockNow
        }
        val untilBlockedHour = blockedHours.millisUntilNextBlocked(timeProvider.localDateTimeNow())
            ?: return modeHandler.onPeriodicCheck(currentDailyUsage, elapsedTime)
        return when (val result = modeHandler.onPeriodicCheck(currentDailyUsage, elapsedTime)) {
            BlockingResult.BlockNow -> result

            // The mode has nothing to check before then
            BlockingResult.Continue -> BlockingResult.CheckLater(untilBlockedHour)

            is BlockingResult.CheckLater -> BlockingResult.CheckLater(minOf(result.delayMillis, untilBlockedHour))
        }
    }

    override suspend fun onExitContent(sessionStartMillis: Long, sessionEndMillis: Long) =
        modeHandler.onExitContent(sessionStartMillis, sessionEndMillis)
}
