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
package com.scrolless.app.core.data.database

import androidx.room.TypeConverter
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockedWindow
import java.time.DayOfWeek
import java.time.LocalTime
import timber.log.Timber

/**
 * Stores [BlockedHours] as text, one window after another split by `;`, each as `start-end/days`
 * with 24-hour times and the days as ISO numbers, 1 for Monday to 7 for Sunday. 09:00 to 18:00 on
 * weekdays and 23:00 to 07:00 every day is `09:00-18:00/12345;23:00-07:00/1234567`, and no windows
 * is an empty string. Windows keep the order the user put them in.
 *
 * Every settings read goes through here, so text that doesn't parse counts as no blocked hours
 * rather than crashing the app and the service on every start.
 */
class BlockedHoursTypeConverters {
    @TypeConverter
    fun fromBlockedHours(blockedHours: BlockedHours): String = blockedHours.toStoredText()

    @TypeConverter
    fun toBlockedHours(text: String): BlockedHours = try {
        blockedHoursOfStoredText(text)
    } catch (e: RuntimeException) {
        Timber.e(e, "Couldn't read the stored blocked hours \"%s\", using none", text)
        BlockedHours.NONE
    }
}

internal fun BlockedHours.toStoredText(): String = windows.joinToString(WINDOW_SEPARATOR) { window ->
    "${window.start}-${window.end}/" + window.days.sorted().joinToString("") { it.value.toString() }
}

internal fun blockedHoursOfStoredText(text: String): BlockedHours {
    if (text.isEmpty()) return BlockedHours.NONE
    return BlockedHours(
        text.split(WINDOW_SEPARATOR).map { window ->
            val (times, days) = window.split("/")
            val (start, end) = times.split("-")
            BlockedWindow(
                start = LocalTime.parse(start),
                end = LocalTime.parse(end),
                days = days.mapTo(mutableSetOf()) { DayOfWeek.of(it.digitToInt()) },
            )
        },
    )
}

private const val WINDOW_SEPARATOR = ";"
