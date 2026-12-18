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
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset.UTC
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
        assertNull(BlockedHours.NONE.millisUntilNextBlocked(at(10).atZone(UTC)))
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
        assertEquals(at(7).plusDays(1), nights.endOfBlockAt(at(23)))
        assertEquals(at(7), nights.endOfBlockAt(at(2, 45)))
        assertNull(nights.endOfBlockAt(at(12)))
        assertEquals(at(15, 30), BlockedHours.range(time(9), time(15, 30)).endOfBlockAt(at(15, 10)))
    }

    @Test
    fun `the time until the next block wraps past midnight`() {
        val blocked = BlockedHours.range(time(1), time(1, 30))

        assertEquals(0L, blocked.millisUntilNextBlocked(at(1, 15).atZone(UTC)))
        assertEquals(30 * MINUTE_MILLIS, blocked.millisUntilNextBlocked(at(0, 30).atZone(UTC)))
        assertEquals(150 * MINUTE_MILLIS, blocked.millisUntilNextBlocked(at(22, 30).atZone(UTC)))
        assertEquals(10 * MINUTE_MILLIS, BlockedHours.range(time(15, 30), time(16)).millisUntilNextBlocked(at(15, 20).atZone(UTC)))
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
        assertEquals(at(5), blocked.endOfBlockAt(at(5, 10)))
    }

    @Test
    fun `blocked hours saved before days existed apply every day`() {
        // A mask from before days existed has nothing above the times of day
        val saved = BlockedHours(nights.mask)

        assertTrue(saved.isEveryDay)
        assertEquals(DayOfWeek.entries.toSet(), saved.days)
        DayOfWeek.entries.forEach { assertTrue(saved.isBlockedAt(on(it, 23))) }
    }

    @Test
    fun `picking days keeps the times and survives a round trip through the mask`() {
        val weekdays = nights.onDays(WEEKDAYS)

        assertFalse(weekdays.isEveryDay)
        assertEquals(WEEKDAYS, BlockedHours(weekdays.mask).days)
        assertEquals(nights.ranges(), weekdays.ranges())
        assertEquals(nights.blockedPerDay, weekdays.blockedPerDay)
        assertEquals(nights, weekdays.onDays(DayOfWeek.entries.toSet()))
    }

    @Test
    fun `blocked hours need at least one day`() {
        assertThrows(IllegalArgumentException::class.java) { nights.onDays(emptySet()) }
    }

    @Test
    fun `times only block on the days picked`() {
        val workHours = BlockedHours.range(time(9), time(18)).onDays(WEEKDAYS)

        assertTrue(workHours.isBlockedAt(on(MONDAY, 10)))
        assertTrue(workHours.isBlockedAt(on(FRIDAY, 17, 59)))
        assertFalse(workHours.isBlockedAt(on(SATURDAY, 10)))
        assertFalse(workHours.isBlockedAt(on(SUNDAY, 10)))
    }

    @Test
    fun `a block across midnight belongs to the day it starts on`() {
        val fridayNight = nights.onDays(setOf(FRIDAY))

        assertTrue(fridayNight.isBlockedAt(on(FRIDAY, 22)))
        // Saturday isn't picked, but Friday's block runs on into it
        assertTrue(fridayNight.isBlockedAt(on(SATURDAY, 3)))
        assertTrue(fridayNight.isBlockedAt(on(SATURDAY, 6, 59)))
        assertFalse(fridayNight.isBlockedAt(on(SATURDAY, 7)))
        assertFalse(fridayNight.isBlockedAt(on(SATURDAY, 23)))
        // Friday's own early hours are the end of Thursday's block, which isn't picked
        assertFalse(fridayNight.isBlockedAt(on(FRIDAY, 3)))
        assertFalse(fridayNight.isBlockedAt(on(SUNDAY, 3)))
    }

    @Test
    fun `weeknights run into Saturday morning but not Monday morning`() {
        val weeknights = nights.onDays(WEEKDAYS)

        assertTrue(weeknights.isBlockedAt(on(SATURDAY, 6, 59)))
        assertFalse(weeknights.isBlockedAt(on(MONDAY, 3)))
        assertTrue(weeknights.isBlockedAt(on(TUESDAY, 3)))
        assertFalse(weeknights.isBlockedAt(on(SUNDAY, 23)))
    }

    @Test
    fun `a block starting at midnight belongs to that day`() {
        val earlyHours = BlockedHours.range(time(0), time(7)).onDays(setOf(SATURDAY))

        assertTrue(earlyHours.isBlockedAt(on(SATURDAY, 3)))
        assertFalse(earlyHours.isBlockedAt(on(FRIDAY, 3)))
        assertFalse(earlyHours.isBlockedAt(on(SUNDAY, 3)))
    }

    @Test
    fun `blocking the whole day on some days blocks just those days`() {
        val wholeDay = (BlockedHours.range(time(0), time(12)) + BlockedHours.range(time(12), time(0))).onDays(setOf(WEDNESDAY))

        assertTrue(wholeDay.isBlockedAt(on(WEDNESDAY, 0)))
        assertTrue(wholeDay.isBlockedAt(on(WEDNESDAY, 23, 59)))
        assertFalse(wholeDay.isBlockedAt(on(DayOfWeek.THURSDAY, 0)))
        assertEquals(on(DayOfWeek.THURSDAY, 0), wholeDay.endOfBlockAt(on(WEDNESDAY, 10)))
    }

    @Test
    fun `the time until the next block skips the days not picked`() {
        val workHours = BlockedHours.range(time(9), time(18)).onDays(WEEKDAYS)

        assertEquals(49 * HOUR_MILLIS, workHours.millisUntilNextBlocked(on(SATURDAY, 8).atZone(UTC)))
        assertEquals(HOUR_MILLIS, workHours.millisUntilNextBlocked(on(MONDAY, 8).atZone(UTC)))
        assertEquals(0L, workHours.millisUntilNextBlocked(on(MONDAY, 9).atZone(UTC)))
        // Only Saturday night is picked, so from Saturday 07:00 the next block is that night
        assertEquals(15 * HOUR_MILLIS, nights.onDays(setOf(SATURDAY)).millisUntilNextBlocked(on(SATURDAY, 7).atZone(UTC)))
        // ...and from Sunday 07:00 it's six days and fifteen hours away
        assertEquals((6 * 24 + 15) * HOUR_MILLIS, nights.onDays(setOf(SATURDAY)).millisUntilNextBlocked(on(SUNDAY, 7).atZone(UTC)))
    }

    @Test
    fun `a block across midnight ends the morning after, even on a day not picked`() {
        val fridayNight = nights.onDays(setOf(FRIDAY))

        assertEquals(on(SATURDAY, 7), fridayNight.endOfBlockAt(on(FRIDAY, 23)))
        assertEquals(on(SATURDAY, 7), fridayNight.endOfBlockAt(on(SATURDAY, 2)))
        assertNull(fridayNight.endOfBlockAt(on(SUNDAY, 2)))
    }

    @Test
    fun `the whole day on days in a row ends at midnight after the last of them`() {
        val wholeWeekdays = (BlockedHours.range(time(0), time(12)) + BlockedHours.range(time(12), time(0))).onDays(WEEKDAYS)

        assertEquals(on(SATURDAY, 0), wholeWeekdays.endOfBlockAt(on(WEDNESDAY, 10)))
        assertEquals(on(SATURDAY, 0), wholeWeekdays.endOfBlockAt(on(FRIDAY, 23, 59)))
    }

    @Test
    fun `the time until the next block follows a clock change`() {
        // Lisbon's clocks went back an hour at 02:00 on Sunday 25 October 2026
        val lisbon = ZoneId.of("Europe/Lisbon")
        val workHours = BlockedHours.range(time(9), time(18)).onDays(WEEKDAYS)

        // Saturday 22:00 to Monday 09:00 is 35 hours on the clock, but 36 really pass
        assertEquals(36 * HOUR_MILLIS, workHours.millisUntilNextBlocked(LocalDateTime.of(2026, 10, 24, 22, 0).atZone(lisbon)))
        // They went forward on Sunday 29 March, so Saturday 28 22:00 to Monday 09:00 is only 34 hours
        assertEquals(34 * HOUR_MILLIS, workHours.millisUntilNextBlocked(LocalDateTime.of(2026, 3, 28, 22, 0).atZone(lisbon)))
    }

    @Test
    fun `rows that meet at midnight are one overnight block, owned by the day it starts on`() {
        val nightsInTwoRows = (BlockedHours.range(time(0), time(7)) + BlockedHours.range(time(22), time(0))).onDays(WEEKDAYS)

        assertEquals(listOf(time(22) to time(7)), nightsInTwoRows.ranges())
        assertTrue(nightsInTwoRows.isBlockedAt(on(SATURDAY, 3)))
        assertFalse(nightsInTwoRows.isBlockedAt(on(MONDAY, 3)))
        assertTrue(nightsInTwoRows.isBlockedAt(on(TUESDAY, 3)))
    }

    @Test
    fun `plus keeps the days of the first`() {
        val weeknights = nights.onDays(WEEKDAYS)
        val evenings = BlockedHours.range(time(18), time(20)).onDays(setOf(SUNDAY))

        assertEquals(WEEKDAYS, (weeknights + evenings).days)
    }

    private fun time(hour: Int, minute: Int = 0): LocalTime = LocalTime.of(hour, minute)

    /** [hour] on [day] of the week of Monday 26 October 2026. */
    private fun on(day: DayOfWeek, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 10, 26, hour, minute).plusDays(day.ordinal.toLong())

    private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 10, 30, hour, minute)

    private companion object {
        const val MINUTE_MILLIS = 60_000L
        const val HOUR_MILLIS = 60 * MINUTE_MILLIS
        val WEEKDAYS = DayOfWeek.entries.toSet() - SATURDAY - SUNDAY
    }
}
