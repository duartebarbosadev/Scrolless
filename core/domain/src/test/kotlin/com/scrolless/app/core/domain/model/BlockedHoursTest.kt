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
import com.scrolless.app.core.model.BlockedWindow
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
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

    @Test
    fun `nothing is blocked by default`() {
        assertTrue(BlockedHours.NONE.isEmpty)
        assertFalse(BlockedHours.NONE.isBlockedAt(on(MONDAY, 10)))
        assertNull(BlockedHours.NONE.endOfBlockAt(on(MONDAY, 10)))
        assertNull(BlockedHours.NONE.nextBlockAfter(on(MONDAY, 10)))
        assertNull(BlockedHours.NONE.millisUntilNextBlocked(on(MONDAY, 10).atZone(UTC)))
    }

    @Test
    fun `a window must start and end on a half-hour step, on some day`() {
        assertThrows(IllegalArgumentException::class.java) { BlockedWindow(time(9, 15), time(10), EVERY_DAY) }
        assertThrows(IllegalArgumentException::class.java) { BlockedWindow(time(9), time(10), emptySet()) }
    }

    @Test
    fun `a window blocks from its start up to its end, on its days`() {
        val workHours = hours(window(9, 18, WEEKDAYS))

        assertTrue(workHours.isBlockedAt(on(MONDAY, 9)))
        assertTrue(workHours.isBlockedAt(on(FRIDAY, 17, 59)))
        assertFalse(workHours.isBlockedAt(on(FRIDAY, 18)))
        assertFalse(workHours.isBlockedAt(on(MONDAY, 8, 59)))
        assertFalse(workHours.isBlockedAt(on(SATURDAY, 10)))
    }

    @Test
    fun `a window across midnight belongs to the day it starts on`() {
        val fridayNight = hours(window(22, 7, setOf(FRIDAY)))

        assertTrue(fridayNight.isBlockedAt(on(FRIDAY, 22)))
        // Saturday isn't picked, but Friday's window runs on into it
        assertTrue(fridayNight.isBlockedAt(on(SATURDAY, 3)))
        assertTrue(fridayNight.isBlockedAt(on(SATURDAY, 6, 59)))
        assertFalse(fridayNight.isBlockedAt(on(SATURDAY, 7)))
        assertFalse(fridayNight.isBlockedAt(on(SATURDAY, 23)))
        // Friday's own early hours belong to Thursday, which isn't picked
        assertFalse(fridayNight.isBlockedAt(on(FRIDAY, 3)))
    }

    @Test
    fun `a window that ends at midnight stays on its own day`() {
        val evening = hours(window(18, 0, setOf(MONDAY)))

        assertTrue(evening.isBlockedAt(on(MONDAY, 23, 59)))
        assertFalse(evening.isBlockedAt(on(TUESDAY, 0)))
    }

    @Test
    fun `a window from midnight blocks the mornings of its own days, not the night before`() {
        // Each row has its own days now, so rows meeting at midnight no longer join into one night
        val weekdayMornings = hours(window(0, 7, WEEKDAYS), window(22, 0, setOf(SUNDAY)))

        assertTrue(weekdayMornings.isBlockedAt(on(MONDAY, 3)))
        assertFalse(weekdayMornings.isBlockedAt(on(SATURDAY, 3)))
        assertTrue(weekdayMornings.isBlockedAt(on(SUNDAY, 23)))
    }

    @Test
    fun `windows on different days add up`() {
        // 09:00 to 18:00 on weekdays, and 23:00 to 07:00 every day
        val blocked = hours(window(9, 18, WEEKDAYS), window(23, 7, EVERY_DAY))

        assertTrue(blocked.isBlockedAt(on(MONDAY, 12)))
        assertTrue(blocked.isBlockedAt(on(SATURDAY, 23, 30)))
        assertTrue(blocked.isBlockedAt(on(SUNDAY, 6)))
        assertFalse(blocked.isBlockedAt(on(SATURDAY, 12)))
        assertFalse(blocked.isBlockedAt(on(MONDAY, 20)))
    }

    @Test
    fun `overlapping windows block until the last of them ends`() {
        val blocked = hours(window(9, 12, EVERY_DAY), window(11, 14, setOf(MONDAY)))

        assertEquals(on(MONDAY, 14), blocked.endOfBlockAt(on(MONDAY, 10)))
        assertEquals(on(TUESDAY, 12), blocked.endOfBlockAt(on(TUESDAY, 10)))
    }

    @Test
    fun `a block ends where it ends, the morning after across midnight`() {
        val fridayNight = hours(window(22, 7, setOf(FRIDAY)))

        assertEquals(on(SATURDAY, 7), fridayNight.endOfBlockAt(on(FRIDAY, 23)))
        assertEquals(on(SATURDAY, 7), fridayNight.endOfBlockAt(on(SATURDAY, 2, 45)))
        assertNull(fridayNight.endOfBlockAt(on(SATURDAY, 8)))
    }

    @Test
    fun `the whole day on days in a row ends at midnight after the last of them`() {
        val wholeWeekdays = hours(window(0, 12, WEEKDAYS), window(12, 0, WEEKDAYS))

        assertEquals(on(SATURDAY, 0), wholeWeekdays.endOfBlockAt(on(WEDNESDAY, 10)))
        assertEquals(on(SATURDAY, 0), wholeWeekdays.endOfBlockAt(on(FRIDAY, 23, 59)))
    }

    @Test
    fun `a window from midnight to midnight blocks the whole of its days`() {
        val wholeWeekend = hours(window(0, 0, setOf(SATURDAY, SUNDAY)))

        assertFalse(wholeWeekend.isBlockedAt(on(FRIDAY, 23, 59)))
        assertTrue(wholeWeekend.isBlockedAt(on(SATURDAY, 0)))
        assertTrue(wholeWeekend.isBlockedAt(on(SUNDAY, 23, 59)))
        assertFalse(wholeWeekend.isBlockedAt(on(MONDAY, 0).plusDays(7)))
        assertEquals(on(MONDAY, 0).plusDays(7), wholeWeekend.endOfBlockAt(on(SATURDAY, 10)))
        assertEquals(on(SATURDAY, 0), wholeWeekend.nextBlockAfter(on(MONDAY, 10)))
    }

    @Test
    fun `a window that ends where it starts runs a whole day from its start`() {
        val mondayOn = hours(window(9, 9, setOf(MONDAY)))

        assertFalse(mondayOn.isBlockedAt(on(MONDAY, 8, 59)))
        assertTrue(mondayOn.isBlockedAt(on(MONDAY, 9)))
        assertTrue(mondayOn.isBlockedAt(on(TUESDAY, 8, 59)))
        assertFalse(mondayOn.isBlockedAt(on(TUESDAY, 9)))
        assertEquals(on(TUESDAY, 9), mondayOn.endOfBlockAt(on(MONDAY, 20)))
    }

    @Test
    fun `a block that never ends has no end and no next start`() {
        listOf(
            hours(window(0, 0, EVERY_DAY)),
            hours(window(0, 12, EVERY_DAY), window(12, 0, EVERY_DAY)),
        ).forEach { always ->
            assertTrue(always.isBlockedAt(on(MONDAY, 5, 10)))
            assertNull(always.endOfBlockAt(on(MONDAY, 5, 10)))
            assertNull(always.nextBlockAfter(on(MONDAY, 5)))
            assertEquals(0L, always.millisUntilNextBlocked(on(MONDAY, 5).atZone(UTC)))
        }
    }

    @Test
    fun `the next block skips the days not picked`() {
        val workHours = hours(window(9, 18, WEEKDAYS))

        assertEquals(on(MONDAY, 9).plusWeeks(1), workHours.nextBlockAfter(on(SATURDAY, 8)))
        assertEquals(49 * HOUR_MILLIS, workHours.millisUntilNextBlocked(on(SATURDAY, 8).atZone(UTC)))
        assertEquals(HOUR_MILLIS, workHours.millisUntilNextBlocked(on(MONDAY, 8).atZone(UTC)))
        assertEquals(0L, workHours.millisUntilNextBlocked(on(MONDAY, 9).atZone(UTC)))
        assertEquals(10 * MINUTE_MILLIS, workHours.millisUntilNextBlocked(on(MONDAY, 8, 50).atZone(UTC)))
        // From Sunday 07:00 a Saturday night window is six days and fifteen hours away
        assertEquals((6 * 24 + 15) * HOUR_MILLIS, hours(window(22, 7, setOf(SATURDAY))).millisUntilNextBlocked(on(SUNDAY, 7).atZone(UTC)))
    }

    @Test
    fun `the next block is the next start, not more of the block on now`() {
        val workHours = hours(window(9, 18, WEEKDAYS))

        assertEquals(on(TUESDAY, 9), workHours.nextBlockAfter(on(MONDAY, 10)))
    }

    @Test
    fun `the time until the next block follows a clock change`() {
        // Lisbon's clocks went back an hour at 02:00 on Sunday 25 October 2026
        val lisbon = ZoneId.of("Europe/Lisbon")
        val workHours = hours(window(9, 18, WEEKDAYS))

        // Saturday 22:00 to Monday 09:00 is 35 hours on the clock, but 36 really pass
        assertEquals(36 * HOUR_MILLIS, workHours.millisUntilNextBlocked(LocalDateTime.of(2026, 10, 24, 22, 0).atZone(lisbon)))
        // They went forward on Sunday 29 March, so Saturday 28 22:00 to Monday 09:00 is only 34 hours
        assertEquals(34 * HOUR_MILLIS, workHours.millisUntilNextBlocked(LocalDateTime.of(2026, 3, 28, 22, 0).atZone(lisbon)))
    }

    @Test
    fun `when the clocks go back, the next block is still ahead in the second of the repeated hours`() {
        // Lisbon's clocks went back from 02:00 to 01:00 on Sunday 25 October 2026, so 01:10 came twice
        val firstPass = LocalDateTime.of(2026, 10, 25, 1, 10).atZone(ZoneId.of("Europe/Lisbon"))
        val night = hours(BlockedWindow(time(1, 30), time(7), EVERY_DAY))

        assertEquals(20 * MINUTE_MILLIS, night.millisUntilNextBlocked(firstPass))
        assertEquals(20 * MINUTE_MILLIS, night.millisUntilNextBlocked(firstPass.withLaterOffsetAtOverlap()))
    }

    @Test
    fun `a Thursday night window seen on Friday morning`() {
        val thursdayNight = hours(window(22, 7, setOf(THURSDAY)))

        assertTrue(thursdayNight.isBlockedAt(on(FRIDAY, 6)))
        assertEquals(on(FRIDAY, 7), thursdayNight.endOfBlockAt(on(FRIDAY, 6)))
    }

    private fun time(hour: Int, minute: Int = 0): LocalTime = LocalTime.of(hour, minute)

    private fun window(start: Int, end: Int, days: Set<DayOfWeek>) = BlockedWindow(time(start), time(end), days)

    private fun hours(vararg windows: BlockedWindow) = BlockedHours(windows.toList())

    /** [hour] on [day] of the week of Monday 26 October 2026. */
    private fun on(day: DayOfWeek, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 10, 26, hour, minute).plusDays(day.ordinal.toLong())

    private companion object {
        const val MINUTE_MILLIS = 60_000L
        const val HOUR_MILLIS = 60 * MINUTE_MILLIS
        val EVERY_DAY = DayOfWeek.entries.toSet()
        val WEEKDAYS = EVERY_DAY - SATURDAY - SUNDAY
    }
}
