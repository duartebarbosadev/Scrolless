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
import com.scrolless.app.feature.home.components.pickShortDayNames
import com.scrolless.app.feature.home.components.weekDays
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.format.TextStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekDaysTest {

    private val weekdays = DayOfWeek.entries.toSet() - SATURDAY - SUNDAY
    private val mondayFirst = weekDays(Locale.UK)
    private val sundayFirst = weekDays(Locale.US)
    private val english = DayOfWeek.entries.associateWith { it.getDisplayName(TextStyle.SHORT, Locale.UK) }

    @Test
    fun `the week starts on the locale's first day`() {
        assertEquals(MONDAY, mondayFirst.first())
        assertEquals(SUNDAY, sundayFirst.first())
        assertEquals(DayOfWeek.entries.toSet(), sundayFirst.toSet())
    }

    @Test
    fun `three or more days in a row are a span`() {
        assertEquals("Mon–Fri", formatDays(weekdays, mondayFirst, english))
        assertEquals("Mon–Fri", formatDays(weekdays, sundayFirst, english))
        assertEquals("Mon–Wed, Fri", formatDays(setOf(MONDAY, TUESDAY, WEDNESDAY, FRIDAY), mondayFirst, english))
    }

    @Test
    fun `two days in a row or days apart are listed`() {
        assertEquals("Sat, Sun", formatDays(setOf(SATURDAY, SUNDAY), mondayFirst, english))
        assertEquals("Mon, Wed, Fri", formatDays(setOf(MONDAY, WEDNESDAY, FRIDAY), mondayFirst, english))
    }

    @Test
    fun `a span across the end of the week stays whole`() {
        assertEquals("Fri–Mon", formatDays(setOf(FRIDAY, SATURDAY, SUNDAY, MONDAY), mondayFirst, english))
        // Sunday starts the week in the US, so the weekend wraps there
        assertEquals("Sat, Sun", formatDays(setOf(SATURDAY, SUNDAY), sundayFirst, english))
        assertEquals("Fri–Sun", formatDays(setOf(FRIDAY, SATURDAY, SUNDAY), sundayFirst, english))
    }

    @Test
    fun `abbreviations are used unless they're whole words`() {
        // As ICU names the days in English and in Portugal's Portuguese
        val englishShort = DayOfWeek.entries.associateWith { it.getDisplayName(TextStyle.SHORT, Locale.UK).take(2) }
        val portugal = mapOf(
            MONDAY to "segunda", TUESDAY to "terça", WEDNESDAY to "quarta", DayOfWeek.THURSDAY to "quinta",
            FRIDAY to "sexta", SATURDAY to "sábado", SUNDAY to "domingo",
        )
        val portugalShort = mapOf(
            MONDAY to "seg", TUESDAY to "ter", WEDNESDAY to "qua", DayOfWeek.THURSDAY to "qui", FRIDAY to "sex",
            SATURDAY to "sáb", SUNDAY to "dom",
        )

        assertEquals(english, pickShortDayNames(abbreviated = english, short = englishShort))
        assertEquals(portugalShort, pickShortDayNames(abbreviated = portugal, short = portugalShort))
        assertEquals("seg–qua, sex", formatDays(setOf(MONDAY, TUESDAY, WEDNESDAY, FRIDAY), mondayFirst, portugalShort))
    }
}
