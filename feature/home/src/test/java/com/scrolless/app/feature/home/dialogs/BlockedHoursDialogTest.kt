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
import com.scrolless.app.core.model.BlockedWindow
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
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
    fun `several rows are saved with their own days`() {
        // 09:00 to 18:00 Monday to Friday, plus 23:00 to 07:00 every day
        val rows = emptyList<BlockedWindow>().withNewRow().withNewRow()
            .let { it.withDayToggled(0, DayOfWeek.SATURDAY).withDayToggled(0, DayOfWeek.SUNDAY) }
            .let { listOf(it[0].copy(end = LocalTime.of(18, 0)), it[1].copy(start = LocalTime.of(23, 0), end = LocalTime.of(7, 0))) }
        val saved = BlockedHours(rows)

        assertEquals(listOf(window(9, 18, everyDay - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY), window(23, 7, everyDay)), saved.windows)
        // Saturday 26 December 2026: the night row only
        assertFalse(saved.isBlockedAt(LocalDateTime.of(2026, 12, 26, 12, 0)))
        assertTrue(saved.isBlockedAt(LocalDateTime.of(2026, 12, 26, 23, 30)))
        // Monday 28 December: both
        assertTrue(saved.isBlockedAt(LocalDateTime.of(2026, 12, 28, 12, 0)))
        assertTrue(saved.isBlockedAt(LocalDateTime.of(2026, 12, 28, 3, 0)))
    }

    @Test
    fun `a row from midnight to midnight is saved as the whole day`() {
        val rows = emptyList<BlockedWindow>().withNewRow()
            .let { listOf(it[0].copy(start = LocalTime.MIDNIGHT, end = LocalTime.MIDNIGHT)) }
            .withDayToggled(0, DayOfWeek.MONDAY)
        val saved = BlockedHours(rows)

        assertEquals(listOf(window(0, 0, everyDay - DayOfWeek.MONDAY)), saved.windows)
        // Tuesday 29 December 2026, from its first minute to its last
        assertTrue(saved.isBlockedAt(LocalDateTime.of(2026, 12, 29, 0, 0)))
        assertTrue(saved.isBlockedAt(LocalDateTime.of(2026, 12, 29, 23, 59)))
        // Monday 28 December
        assertFalse(saved.isBlockedAt(LocalDateTime.of(2026, 12, 28, 12, 0)))
    }

    @Test
    fun `with the whole day taken a new row still gets the first suggestion`() {
        assertEquals(window(9, 17, everyDay), listOf(window(0, 0, everyDay)).withNewRow().last())
    }

    private fun window(start: Int, end: Int, days: Set<DayOfWeek>) = BlockedWindow(LocalTime.of(start, 0), LocalTime.of(end, 0), days)
}
