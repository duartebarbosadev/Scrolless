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

internal data class ShortsPage(val heightPx: Int, val index: Int?)

private const val FILLING_FRACTION = 0.9f

internal fun fillingPageIndex(pages: List<ShortsPage>, pagerHeightPx: Int): Int? {
    if (pagerHeightPx <= 0) return null
    return pages.firstOrNull { it.heightPx >= pagerHeightPx * FILLING_FRACTION }?.index?.takeIf { it >= 0 }
}
