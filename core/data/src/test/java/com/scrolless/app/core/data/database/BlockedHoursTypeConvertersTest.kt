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
package com.scrolless.app.core.data.database

import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockedWindow
import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class BlockedHoursTypeConvertersTest {

    private val converters = BlockedHoursTypeConverters()
    private val weekdays = DayOfWeek.entries.toSet() - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY

    @Test
    fun `windows are stored as their times and ISO day numbers, in order`() {
        val blockedHours = BlockedHours(
            listOf(
                BlockedWindow(LocalTime.of(23, 0), LocalTime.of(7, 0), DayOfWeek.entries.toSet()),
                BlockedWindow(LocalTime.of(9, 0), LocalTime.of(18, 30), weekdays),
            ),
        )

        val stored = converters.fromBlockedHours(blockedHours)

        assertEquals("23:00-07:00/1234567;09:00-18:30/12345", stored)
        assertEquals(blockedHours, converters.toBlockedHours(stored))
    }

    @Test
    fun `no windows are stored as an empty string`() {
        assertEquals("", converters.fromBlockedHours(BlockedHours.NONE))
        assertEquals(BlockedHours.NONE, converters.toBlockedHours(""))
    }

    @Test
    fun `days are stored Monday first whatever order they were picked in`() {
        val stored = converters.fromBlockedHours(
            BlockedHours(listOf(BlockedWindow(LocalTime.of(22, 0), LocalTime.MIDNIGHT, setOf(DayOfWeek.SUNDAY, DayOfWeek.FRIDAY)))),
        )

        assertEquals("22:00-00:00/57", stored)
    }

    @Test
    fun `a whole day is stored as midnight to midnight`() {
        val wholeDay = BlockedHours(listOf(BlockedWindow(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT, weekdays)))

        assertEquals("00:00-00:00/12345", converters.fromBlockedHours(wholeDay))
        assertEquals(wholeDay, converters.toBlockedHours("00:00-00:00/12345"))
    }

    @Test
    fun `text that doesn't parse reads as no blocked hours`() {
        listOf(
            "rubbish",
            // No days
            "09:00-18:00",
            "09:00-18:00/",
            // No such day
            "09:00-18:00/8",
            "09:00-18:00/0",
            // Off the half-hour step
            "09:15-18:00/12345",
            "25:00-18:00/12345",
            // One bad window spoils the rest
            "09:00-18:00/12345;;",
        ).forEach { text ->
            assertEquals(text, BlockedHours.NONE, converters.toBlockedHours(text))
        }
    }
}
