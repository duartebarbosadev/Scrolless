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

class BlockedHoursOfMaskTest {

    @Test
    fun `an empty mask is no blocked hours`() {
        assertEquals(BlockedHours.NONE, blockedHoursOfMask(0L))
    }

    @Test
    fun `neighbouring half hours become one window, across midnight too`() {
        // 22:00 to 07:00
        assertEquals(BlockedHours(listOf(window(22, 7, EVERY_DAY))), blockedHoursOfMask(slots(44 until 48) or slots(0 until 14)))
        // 09:00 to 15:30 and 16:00 to 17:00
        assertEquals(
            BlockedHours(listOf(BlockedWindow(LocalTime.of(9, 0), LocalTime.of(15, 30), EVERY_DAY), window(16, 17, EVERY_DAY))),
            blockedHoursOfMask(slots(18 until 31) or slots(32 until 34)),
        )
    }

    @Test
    fun `the whole day becomes two windows`() {
        assertEquals(
            BlockedHours(listOf(window(0, 12, EVERY_DAY), window(12, 0, EVERY_DAY))),
            blockedHoursOfMask(slots(0 until 48)),
        )
    }

    @Test
    fun `skipped days from builds of the weekday change are kept`() {
        // 22:00 to 07:00, skipping Saturday (bit 53) and Sunday (bit 54)
        val mask = slots(44 until 48) or slots(0 until 14) or (1L shl 53) or (1L shl 54)

        assertEquals(BlockedHours(listOf(window(22, 7, EVERY_DAY - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY))), blockedHoursOfMask(mask))
    }

    private fun slots(range: IntRange): Long = range.fold(0L) { mask, slot -> mask or (1L shl slot) }

    private fun window(start: Int, end: Int, days: Set<DayOfWeek>) = BlockedWindow(LocalTime.of(start, 0), LocalTime.of(end, 0), days)

    private companion object {
        val EVERY_DAY = DayOfWeek.entries.toSet()
    }
}
