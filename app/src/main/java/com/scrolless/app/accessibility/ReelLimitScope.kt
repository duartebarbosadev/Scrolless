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
import java.time.LocalDateTime

/** True when the reel limit leaves an app alone because its reels aren't counted. Blocked hours still apply to it. */
internal fun skipsReelLimit(option: BlockOption, blockedHours: BlockedHours, countsReels: Boolean, now: LocalDateTime): Boolean =
    option == BlockOption.ReelLimit && !countsReels && !blockedHours.isBlockedAt(now)
