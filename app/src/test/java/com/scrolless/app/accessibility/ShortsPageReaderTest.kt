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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortsPageReaderTest {

    @Test
    fun `reads the page filling the pager`() {
        assertEquals(4, fillingPageIndex(listOf(ShortsPage(1_000, 4)), pagerHeightPx = 1_000))
        assertEquals(5, fillingPageIndex(listOf(ShortsPage(50, 4), ShortsPage(950, 5)), pagerHeightPx = 1_000))
        assertEquals(6, fillingPageIndex(listOf(ShortsPage(900, 6)), pagerHeightPx = 1_000))
    }

    @Test
    fun `reads nothing mid swipe`() {
        assertNull(fillingPageIndex(listOf(ShortsPage(200, 4), ShortsPage(800, 5)), pagerHeightPx = 1_000))
        assertNull(fillingPageIndex(listOf(ShortsPage(899, 4)), pagerHeightPx = 1_000))
    }

    @Test
    fun `reads nothing without pages, a pager or an index`() {
        assertNull(fillingPageIndex(emptyList(), pagerHeightPx = 1_000))
        assertNull(fillingPageIndex(listOf(ShortsPage(1_000, 4)), pagerHeightPx = 0))
        assertNull(fillingPageIndex(listOf(ShortsPage(1_000, null)), pagerHeightPx = 1_000))
        assertNull(fillingPageIndex(listOf(ShortsPage(1_000, -1)), pagerHeightPx = 1_000))
    }
}
