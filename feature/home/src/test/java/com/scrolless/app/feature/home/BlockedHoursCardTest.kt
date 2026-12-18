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

import com.scrolless.app.feature.home.components.isADayOrMoreAway
import java.time.LocalDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedHoursCardTest {

    // Wednesday 28 October 2026
    private val wednesdayMorning = LocalDateTime.of(2026, 10, 28, 10, 0)

    @Test
    fun `an end within a day is shown as just its time`() {
        assertFalse(isADayOrMoreAway(wednesdayMorning, LocalDateTime.of(2026, 10, 28, 18, 0)))
        // Tomorrow 07:00 is the next 07:00, so the time alone is right
        assertFalse(isADayOrMoreAway(wednesdayMorning, LocalDateTime.of(2026, 10, 29, 7, 0)))
    }

    @Test
    fun `an end a day or more away also names its day`() {
        // The whole day Monday to Friday, seen on Wednesday, ends at the start of Saturday
        assertTrue(isADayOrMoreAway(wednesdayMorning, LocalDateTime.of(2026, 10, 31, 0, 0)))
        // 10:00 tomorrow is a day away, so "until 10:00" would read as now
        assertTrue(isADayOrMoreAway(wednesdayMorning, LocalDateTime.of(2026, 10, 29, 10, 0)))
    }
}
