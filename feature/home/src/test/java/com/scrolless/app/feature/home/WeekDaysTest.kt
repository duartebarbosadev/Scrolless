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

import com.scrolless.app.feature.home.components.formatDays
import com.scrolless.app.feature.home.components.weekDays
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.WEDNESDAY
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekDaysTest {

    private val weekdays = DayOfWeek.entries.toSet() - SATURDAY - SUNDAY

    @Test
    fun `the week starts on the locale's first day`() {
        assertEquals(MONDAY, weekDays(Locale.UK).first())
        assertEquals(SUNDAY, weekDays(Locale.US).first())
        assertEquals(DayOfWeek.entries.toSet(), weekDays(Locale.US).toSet())
    }

    @Test
    fun `three or more days in a row are a span`() {
        assertEquals("Mon–Fri", formatDays(weekdays, Locale.UK))
        assertEquals("Mon–Fri", formatDays(weekdays, Locale.US))
    }

    @Test
    fun `two days in a row or days apart are listed`() {
        assertEquals("Sat, Sun", formatDays(setOf(SATURDAY, SUNDAY), Locale.UK))
        assertEquals("Mon, Wed, Fri", formatDays(setOf(MONDAY, WEDNESDAY, FRIDAY), Locale.UK))
    }

    @Test
    fun `a span across the end of the week stays whole`() {
        assertEquals("Fri–Mon", formatDays(setOf(FRIDAY, SATURDAY, SUNDAY, MONDAY), Locale.UK))
        // Sunday starts the week in the US, so the weekend wraps there
        assertEquals("Sat, Sun", formatDays(setOf(SATURDAY, SUNDAY), Locale.US))
        assertEquals("Fri–Sun", formatDays(setOf(FRIDAY, SATURDAY, SUNDAY), Locale.US))
    }

    @Test
    fun `day names follow the locale`() {
        assertEquals("lun.–ven.", formatDays(weekdays, Locale.FRANCE))
    }
}
