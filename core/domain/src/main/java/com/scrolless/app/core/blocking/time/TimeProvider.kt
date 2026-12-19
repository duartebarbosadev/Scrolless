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
package com.scrolless.app.core.blocking.time

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

interface TimeProvider {
    fun currentTimeInMillis(): Long
    fun localDateNow(): LocalDate
    fun localDateTimeNow(): LocalDateTime

    /** The local time now, in the zone whose clock changes it follows. */
    fun zonedDateTimeNow(): ZonedDateTime = localDateTimeNow().atZone(ZoneId.systemDefault())
}

object SystemTimeProvider : TimeProvider {
    override fun currentTimeInMillis(): Long = System.currentTimeMillis()
    override fun localDateNow(): LocalDate = LocalDate.now()
    override fun localDateTimeNow(): LocalDateTime = LocalDateTime.now()
    override fun zonedDateTimeNow(): ZonedDateTime = ZonedDateTime.now()
}
