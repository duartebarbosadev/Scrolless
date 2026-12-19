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
package com.scrolless.app.accessibility

import com.scrolless.app.core.model.BlockOption
import com.scrolless.app.core.model.BlockedHours
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelLimitScopeTest {

    private val nights = BlockedHours.range(LocalTime.of(22, 0), LocalTime.of(7, 0))
    private val noon = LocalDate.of(2026, 1, 1).atTime(12, 0)
    private val night = LocalDate.of(2026, 1, 1).atTime(23, 0)

    @Test
    fun `an uncounted app is left alone by the reel limit`() {
        assertTrue(skipsReelLimit(BlockOption.ReelLimit, nights, countsReels = false, now = noon))
    }

    @Test
    fun `blocked hours still apply to an uncounted app`() {
        assertFalse(skipsReelLimit(BlockOption.ReelLimit, nights, countsReels = false, now = night))
    }

    @Test
    fun `counted apps and other modes are never skipped`() {
        assertFalse(skipsReelLimit(BlockOption.ReelLimit, nights, countsReels = true, now = noon))
        assertFalse(skipsReelLimit(BlockOption.DailyLimit, nights, countsReels = false, now = noon))
    }
}
