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

import com.scrolless.app.core.model.BlockedWindow
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class BlockedHoursDialogTest {

    private val everyDay = DayOfWeek.entries.toSet()

    @Test
    fun `a new row starts on every day, at the first suggested times no row has`() {
        val first = emptyList<BlockedWindow>().withNewRow()
        val second = first.withNewRow()

        assertEquals(listOf(window(9, 17, everyDay)), first)
        assertEquals(window(22, 8, everyDay), second.last())
    }

    @Test
    fun `once the suggestions are taken a new row takes the first free hour`() {
        val rows = emptyList<BlockedWindow>().withNewRow().withNewRow().withNewRow()

        assertEquals(window(8, 9, everyDay), rows.last())
    }

    @Test
    fun `days turn on and off per row`() {
        val rows = listOf(window(9, 18, everyDay), window(23, 7, everyDay))
            .withDayToggled(0, DayOfWeek.SATURDAY)
            .withDayToggled(0, DayOfWeek.SUNDAY)

        assertEquals(everyDay - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY, rows[0].days)
        assertEquals(everyDay, rows[1].days)
        assertEquals(everyDay - DayOfWeek.SUNDAY, rows.withDayToggled(0, DayOfWeek.SATURDAY)[0].days)
    }

    @Test
    fun `a row's last day can't be turned off`() {
        val rows = listOf(window(9, 18, setOf(DayOfWeek.MONDAY)))

        assertSame(rows, rows.withDayToggled(0, DayOfWeek.MONDAY))
    }

    @Test
    fun `with the whole day taken a new row still gets the first suggestion`() {
        assertEquals(window(9, 17, everyDay), listOf(window(0, 0, everyDay)).withNewRow().last())
    }

    @Test
    fun `calendar days start at 1 on Sunday`() {
        assertEquals(Calendar.SUNDAY, DayOfWeek.SUNDAY.toCalendarDay())
        assertEquals(Calendar.MONDAY, DayOfWeek.MONDAY.toCalendarDay())
        assertEquals(Calendar.SATURDAY, DayOfWeek.SATURDAY.toCalendarDay())
    }

    private fun window(start: Int, end: Int, days: Set<DayOfWeek>) = BlockedWindow(LocalTime.of(start, 0), LocalTime.of(end, 0), days)
}
