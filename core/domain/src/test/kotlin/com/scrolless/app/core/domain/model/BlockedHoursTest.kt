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
package com.scrolless.app.core.domain.model

import com.scrolless.app.core.model.BlockedHours
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedHoursTest {

    private val nights = BlockedHours.range(time(22), time(7))

    @Test
    fun `nothing is blocked by default`() {
        assertTrue(BlockedHours.NONE.isEmpty)
        assertFalse(BlockedHours.NONE.isBlockedAt(at(10)))
        assertNull(BlockedHours.NONE.millisUntilNextBlocked(at(10)))
        assertEquals(emptyList<Pair<LocalTime, LocalTime>>(), BlockedHours.NONE.ranges())
        assertEquals(Duration.ZERO, BlockedHours.NONE.blockedPerDay)
    }

    @Test
    fun `a range blocks from its start up to its end, across midnight too`() {
        assertTrue(nights.isBlockedAt(at(22)))
        assertTrue(nights.isBlockedAt(at(3)))
        assertTrue(nights.isBlockedAt(at(6, 59)))
        assertFalse(nights.isBlockedAt(at(7)))
        assertFalse(nights.isBlockedAt(at(21, 59)))
        assertEquals(Duration.ofHours(9), nights.blockedPerDay)
    }

    @Test
    fun `ranges can start and end on the half hour`() {
        val morning = BlockedHours.range(time(9), time(15, 30))

        assertTrue(morning.isBlockedAt(at(15, 29)))
        assertFalse(morning.isBlockedAt(at(15, 30)))
        assertEquals(Duration.ofMinutes(390), morning.blockedPerDay)
    }

    @Test
    fun `a range must start and end on a half-hour step, at different times`() {
        assertThrows(IllegalArgumentException::class.java) { BlockedHours.range(time(9, 15), time(10)) }
        assertThrows(IllegalArgumentException::class.java) { BlockedHours.range(time(9), time(9)) }
    }

    @Test
    fun `plus joins two ranges and overlaps tells if they share any time`() {
        val work = BlockedHours.range(time(9), time(17))
        val lunch = BlockedHours.range(time(12), time(13))

        assertEquals(work, work + lunch)
        assertTrue(work.overlaps(lunch))
        assertFalse(work.overlaps(nights))
    }

    @Test
    fun `endOfBlockAt finds where the block ends, across midnight too`() {
        assertEquals(time(7), nights.endOfBlockAt(at(23)))
        assertEquals(time(7), nights.endOfBlockAt(at(2, 45)))
        assertNull(nights.endOfBlockAt(at(12)))
        assertEquals(time(15, 30), BlockedHours.range(time(9), time(15, 30)).endOfBlockAt(at(15, 10)))
    }

    @Test
    fun `the time until the next block wraps past midnight`() {
        val blocked = BlockedHours.range(time(1), time(1, 30))

        assertEquals(0L, blocked.millisUntilNextBlocked(at(1, 15)))
        assertEquals(30 * MINUTE_MILLIS, blocked.millisUntilNextBlocked(at(0, 30)))
        assertEquals(150 * MINUTE_MILLIS, blocked.millisUntilNextBlocked(at(22, 30)))
        assertEquals(10 * MINUTE_MILLIS, BlockedHours.range(time(15, 30), time(16)).millisUntilNextBlocked(at(15, 20)))
    }

    @Test
    fun `ranges merge neighbouring times and keep overnight ranges whole`() {
        val blocked = BlockedHours.range(time(9), time(15, 30)) + BlockedHours.range(time(16), time(17)) +
            BlockedHours.range(time(20), time(6))

        assertEquals(listOf(time(9) to time(15, 30), time(16) to time(17), time(20) to time(6)), blocked.ranges())
        assertEquals(listOf(time(9) to time(17)), (BlockedHours.range(time(9), time(12)) + BlockedHours.range(time(12), time(17))).ranges())
    }

    @Test
    fun `blocking the whole day is one range`() {
        val blocked = BlockedHours.range(time(0), time(12)) + BlockedHours.range(time(12), time(0))

        assertEquals(listOf(LocalTime.MIDNIGHT to LocalTime.MIDNIGHT), blocked.ranges())
        assertEquals(time(5), blocked.endOfBlockAt(at(5, 10)))
    }

    private fun time(hour: Int, minute: Int = 0): LocalTime = LocalTime.of(hour, minute)

    private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 10, 30, hour, minute)

    private companion object {
        const val MINUTE_MILLIS = 60_000L
    }
}
