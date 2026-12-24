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

import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockedWindow
import com.scrolless.app.core.model.BlockingSettings
import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeUiStateTest {

    private val nightHours = BlockedHours(
        listOf(BlockedWindow(LocalTime.of(22, 0), LocalTime.of(7, 0), DayOfWeek.entries.toSet())),
    )

    @Test
    fun `no mode and no blocked hours is nothing set up`() {
        assertFalse(HomeUiState().hasBlockingSetUp)
    }

    @Test
    fun `blocked hours alone count as blocking set up`() {
        assertTrue(HomeUiState(settings = BlockingSettings(blockedHours = nightHours)).hasBlockingSetUp)
    }

    @Test
    fun `any mode alone counts as blocking set up`() {
        (BlockOption.entries - BlockOption.NothingSelected).forEach { mode ->
            assertTrue("$mode", HomeUiState(blockOption = mode).hasBlockingSetUp)
        }
    }
}
