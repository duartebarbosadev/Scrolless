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
package com.scrolless.app.feature.home.dialogs

import com.scrolless.app.core.model.BlockedHours
import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class BlockedHoursDialogTest {

    private val weekdays = DayOfWeek.entries.toSet() - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY

    @Test
    fun `the rows are saved together on the days picked`() {
        val saved = blockedHoursOf(listOf(TimeRange(time(9), time(17)), TimeRange(time(22), time(8))), weekdays)

        assertEquals(listOf(time(9) to time(17), time(22) to time(8)), saved.ranges())
        assertEquals(weekdays, saved.days)
        assertEquals((BlockedHours.range(time(9), time(17)) + BlockedHours.range(time(22), time(8))).onDays(weekdays), saved)
    }

    @Test
    fun `rows that overlap or meet at midnight are saved as one block`() {
        val saved = blockedHoursOf(listOf(TimeRange(time(0), time(7)), TimeRange(time(22), time(0)), TimeRange(time(6), time(7))), weekdays)

        assertEquals(listOf(time(22) to time(7)), saved.ranges())
    }

    @Test
    fun `no rows block nothing, on every day`() {
        assertEquals(BlockedHours.NONE, blockedHoursOf(emptyList(), emptySet()))
    }

    private fun time(hour: Int): LocalTime = LocalTime.of(hour, 0)
}
