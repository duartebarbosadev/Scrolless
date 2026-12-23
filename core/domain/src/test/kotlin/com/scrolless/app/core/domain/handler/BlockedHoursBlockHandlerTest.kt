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

import com.scrolless.app.core.blocking.handler.BlockOptionHandler
import com.scrolless.app.core.blocking.handler.BlockedHoursBlockHandler
import com.scrolless.app.core.blocking.time.TimeProvider
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockedWindow
import com.scrolless.app.core.model.BlockingResult
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedHoursBlockHandlerTest {

    private var localNow: LocalDateTime = LocalDateTime.of(2026, 12, 6, 12, 0)
    private var zone: ZoneId = ZoneOffset.UTC
    private val timeProvider = object : TimeProvider {
        override fun currentTimeInMillis(): Long = 0L
        override fun localDateNow(): LocalDate = localNow.toLocalDate()
        override fun localDateTimeNow(): LocalDateTime = localNow
        override fun zonedDateTimeNow(): ZonedDateTime = localNow.atZone(zone)
    }
    private val mode = FakeModeHandler()

    // Blocks 22:00 to 07:00
    private val handler = BlockedHoursBlockHandler(
        mode,
        BlockedHours(listOf(BlockedWindow(LocalTime.of(22, 0), LocalTime.of(7, 0), DayOfWeek.entries.toSet()))),
        timeProvider,
    )

    @Test
    fun `a blocked hour blocks without asking the mode`() = runTest {
        localNow = LocalDateTime.of(2026, 12, 6, 22, 0)

        assertTrue(handler.onEnterContent(currentDailyUsage = 0L))
        assertTrue(handler.shouldBlockContent(currentDailyUsage = 0L))
        assertEquals(BlockingResult.BlockNow, handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))
        assertEquals(0, mode.calls)
    }

    @Test
    fun `outside the blocked hours the mode decides`() = runTest {
        mode.block = false
        assertFalse(handler.onEnterContent(currentDailyUsage = 0L))

        mode.block = true
        assertTrue(handler.shouldBlockContent(currentDailyUsage = 0L))

        mode.periodic = BlockingResult.BlockNow
        assertEquals(BlockingResult.BlockNow, handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))
    }

    @Test
    fun `a mode with nothing to check is checked again when the next blocked hour starts`() = runTest {
        localNow = LocalDateTime.of(2026, 12, 6, 21, 59, 30)
        mode.periodic = BlockingResult.Continue

        assertEquals(BlockingResult.CheckLater(30_000L), handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))
    }

    @Test
    fun `the next check is whichever comes first, the mode's or the next blocked hour`() = runTest {
        localNow = LocalDateTime.of(2026, 12, 6, 21, 59, 30)

        mode.periodic = BlockingResult.CheckLater(60_000L)
        assertEquals(BlockingResult.CheckLater(30_000L), handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))

        mode.periodic = BlockingResult.CheckLater(10_000L)
        assertEquals(BlockingResult.CheckLater(10_000L), handler.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))
    }

    @Test
    fun `on a day not picked the mode decides and is checked again when a picked day's block starts`() = runTest {
        // 6 December 2026 is a Sunday; block 22:00 to 07:00 on Mondays only
        val mondayNights = BlockedHoursBlockHandler(
            mode,
            BlockedHours(listOf(BlockedWindow(LocalTime.of(22, 0), LocalTime.of(7, 0), setOf(DayOfWeek.MONDAY)))),
            timeProvider,
        )
        localNow = LocalDateTime.of(2026, 12, 6, 23, 0)
        mode.block = false
        mode.periodic = BlockingResult.Continue

        assertFalse(mondayNights.onEnterContent(currentDailyUsage = 0L))
        assertEquals(BlockingResult.CheckLater(23 * HOUR_MILLIS), mondayNights.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))

        // Tuesday 03:00 is still Monday night's block
        localNow = LocalDateTime.of(2026, 12, 8, 3, 0)
        assertTrue(mondayNights.onEnterContent(currentDailyUsage = 0L))
    }

    @Test
    fun `the next blocked hour is checked on time across a clock change`() = runTest {
        // Lisbon's clocks went back an hour at 02:00 on Sunday 25 October 2026, so from Saturday
        // 21:00 to 22:00 the next day is 26 hours, not 25
        zone = ZoneId.of("Europe/Lisbon")
        localNow = LocalDateTime.of(2026, 10, 24, 21, 0)
        val sundayNights = BlockedHoursBlockHandler(
            mode,
            BlockedHours(listOf(BlockedWindow(LocalTime.of(22, 0), LocalTime.of(7, 0), setOf(DayOfWeek.SUNDAY)))),
            timeProvider,
        )
        mode.periodic = BlockingResult.Continue

        assertEquals(BlockingResult.CheckLater(26 * HOUR_MILLIS), sundayNights.onPeriodicCheck(currentDailyUsage = 0L, elapsedTime = 0L))
    }

    @Test
    fun `leaving is recorded by the mode, even during a blocked hour`() = runTest {
        localNow = LocalDateTime.of(2026, 12, 6, 23, 0)

        handler.onExitContent(sessionStartMillis = 1_000L, sessionEndMillis = 3_000L)

        assertEquals(1_000L to 3_000L, mode.exited)
    }

    private class FakeModeHandler : BlockOptionHandler {
        var block = false
        var periodic: BlockingResult = BlockingResult.Continue
        var calls = 0
        var exited: Pair<Long, Long>? = null

        override suspend fun shouldBlockContent(currentDailyUsage: Long): Boolean {
            calls++
            return block
        }

        override suspend fun onPeriodicCheck(currentDailyUsage: Long, elapsedTime: Long): BlockingResult {
            calls++
            return periodic
        }

        override suspend fun onExitContent(sessionStartMillis: Long, sessionEndMillis: Long) {
            exited = sessionStartMillis to sessionEndMillis
        }
    }

    private companion object {
        const val HOUR_MILLIS = 60 * 60_000L
    }
}
