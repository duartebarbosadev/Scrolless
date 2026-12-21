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

import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockedWindow
import com.scrolless.app.feature.home.components.BlockedHoursSummary
import com.scrolless.app.feature.home.components.summarize
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class BlockedHoursCardTest {

    // Wednesday 28 October 2026
    private val wednesdayMorning = LocalDateTime.of(2026, 10, 28, 10, 0)
    private val everyDay = DayOfWeek.entries.toSet()
    private val weekdays = everyDay - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY

    @Test
    fun `no rows say there are none`() {
        assertEquals(BlockedHoursSummary.Empty, summarize(BlockedHours.NONE, wednesdayMorning, isPaused = false))
    }

    @Test
    fun `a block on now says when it ends, with its day when that's days away`() {
        val workHours = hours(window(9, 18, weekdays))
        val wholeWeekdays = hours(window(0, 0, weekdays))

        assertEquals(
            BlockedHoursSummary.OnUntil(LocalDateTime.of(2026, 10, 28, 18, 0), showDay = false),
            summarize(workHours, wednesdayMorning, isPaused = false),
        )
        assertEquals(
            BlockedHoursSummary.OnUntil(LocalDateTime.of(2026, 10, 31, 0, 0), showDay = true),
            summarize(wholeWeekdays, wednesdayMorning, isPaused = false),
        )
    }

    @Test
    fun `an end names its day from exactly a day away, not just because it's tomorrow`() {
        val wednesday = setOf(DayOfWeek.WEDNESDAY)

        // Tomorrow 07:00 is the next 07:00, so the time alone is right
        assertEquals(
            BlockedHoursSummary.OnUntil(LocalDateTime.of(2026, 10, 29, 7, 0), showDay = false),
            summarize(hours(window(9, 7, wednesday)), wednesdayMorning, isPaused = false),
        )
        // It's 10:00 now, so "until 10:00" would read as now
        assertEquals(
            BlockedHoursSummary.OnUntil(LocalDateTime.of(2026, 10, 29, 10, 0), showDay = true),
            summarize(hours(window(10, 10, wednesday)), wednesdayMorning, isPaused = false),
        )
    }

    @Test
    fun `the whole day every day is on all the time, however it's split`() {
        assertEquals(BlockedHoursSummary.AlwaysOn, summarize(hours(window(0, 0, everyDay)), wednesdayMorning, isPaused = false))
        assertEquals(
            BlockedHoursSummary.AlwaysOn,
            summarize(hours(window(0, 12, everyDay), window(12, 0, everyDay)), wednesdayMorning, isPaused = false),
        )
        // Paused, it's listed as the whole day every day instead, even when rows on different days make it up
        val allDayEveryDay = BlockedHoursSummary.Times(listOf(window(0, 0, everyDay)), days = null)
        assertEquals(allDayEveryDay, summarize(hours(window(0, 0, everyDay)), wednesdayMorning, isPaused = true))
        assertEquals(
            allDayEveryDay,
            summarize(hours(window(0, 0, weekdays), window(0, 0, everyDay - weekdays)), wednesdayMorning, isPaused = true),
        )
    }

    @Test
    fun `a whole day on some days is listed with its days when not on now`() {
        val wholeWeekend = everyDay - weekdays

        assertEquals(
            BlockedHoursSummary.Times(listOf(window(0, 0, wholeWeekend)), wholeWeekend),
            summarize(hours(window(0, 0, wholeWeekend)), wednesdayMorning, isPaused = false),
        )
    }

    @Test
    fun `while paused a block on now is listed like any other`() {
        assertEquals(
            BlockedHoursSummary.Times(listOf(window(9, 18, weekdays)), weekdays),
            summarize(hours(window(9, 18, weekdays)), wednesdayMorning, isPaused = true),
        )
    }

    @Test
    fun `up to two rows on the same days are listed by time, with the days unless every day`() {
        assertEquals(
            BlockedHoursSummary.Times(listOf(window(13, 14, everyDay), window(22, 7, everyDay)), days = null),
            summarize(hours(window(22, 7, everyDay), window(13, 14, everyDay)), wednesdayMorning, isPaused = false),
        )
        assertEquals(
            BlockedHoursSummary.Times(listOf(window(20, 22, weekdays)), weekdays),
            summarize(hours(window(20, 22, weekdays)), wednesdayMorning, isPaused = false),
        )
    }

    @Test
    fun `rows on different days are counted, with when the next one starts`() {
        // 09:00 to 18:00 on weekdays and 23:00 to 07:00 every day, seen on Wednesday evening
        val blocked = hours(window(9, 18, weekdays), window(23, 7, everyDay))

        assertEquals(
            BlockedHoursSummary.Schedules(2, LocalDateTime.of(2026, 10, 28, 23, 0), showDay = false),
            summarize(blocked, LocalDateTime.of(2026, 10, 28, 20, 0), isPaused = false),
        )
        // Saturday 10:00 with only a Monday row and a Sunday-night row left: the next starts on Sunday
        val weekend = hours(window(9, 18, setOf(DayOfWeek.MONDAY)), window(22, 23, setOf(DayOfWeek.SUNDAY)))
        assertEquals(
            BlockedHoursSummary.Schedules(2, LocalDateTime.of(2026, 11, 1, 22, 0), showDay = true),
            summarize(weekend, LocalDateTime.of(2026, 10, 31, 10, 0), isPaused = false),
        )
    }

    @Test
    fun `more than two rows are counted even on the same days`() {
        val summary =
            summarize(hours(window(6, 7, everyDay), window(12, 13, everyDay), window(20, 21, everyDay)), wednesdayMorning, isPaused = false)

        assertEquals(BlockedHoursSummary.Schedules(3, LocalDateTime.of(2026, 10, 28, 12, 0), showDay = false), summary)
    }

    private fun window(start: Int, end: Int, days: Set<DayOfWeek>) = BlockedWindow(LocalTime.of(start, 0), LocalTime.of(end, 0), days)

    private fun hours(vararg windows: BlockedWindow) = BlockedHours(windows.toList())
}
