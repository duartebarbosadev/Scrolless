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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReelLimitInputTest {

    @Test
    fun `a whole number in range is accepted`() {
        assertEquals(1, parseReelLimit("1"))
        assertEquals(25, parseReelLimit("25"))
        assertEquals(9999, parseReelLimit("9999"))
    }

    @Test
    fun `spaces around the number are ignored`() {
        assertEquals(40, parseReelLimit(" 40 "))
    }

    @Test
    fun `zero, negatives, blanks and words are rejected`() {
        assertNull(parseReelLimit("0"))
        assertNull(parseReelLimit("-5"))
        assertNull(parseReelLimit(""))
        assertNull(parseReelLimit("  "))
        assertNull(parseReelLimit("ten"))
        assertNull(parseReelLimit("2.5"))
    }

    @Test
    fun `a number above the maximum is rejected`() {
        assertNull(parseReelLimit("10000"))
        assertNull(parseReelLimit("99999999999999"))
    }
}
