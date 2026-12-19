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

/**
 * The rectangular area of a view, used to position cover overlays
 * precisely over blocked content like a video player.
 */
internal data class ContentBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isVisible: Boolean get() = width > 0 && height > 0

    operator fun contains(other: ContentBounds): Boolean =
        other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

    /**
     * Checks whether this control sits below [player] and within its horizontal edges.
     * Allows a gap up to the control's own height so spacing scales with the UI instead of relying
     * on fixed pixels. Both rectangles must have positive dimensions and use the same coordinates.
     */
    fun isDirectlyBelow(player: ContentBounds): Boolean = isVisible && player.isVisible &&
        top >= player.bottom && top - player.bottom <= height &&
        left >= player.left && right <= player.right
}
