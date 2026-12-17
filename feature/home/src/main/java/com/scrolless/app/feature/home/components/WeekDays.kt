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
package com.scrolless.app.feature.home.components

import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** The seven days in [locale]'s order, from its first day of the week. */
internal fun weekDays(locale: Locale): List<DayOfWeek> {
    val first = WeekFields.of(locale).firstDayOfWeek
    return List(DayOfWeek.entries.size) { first.plus(it.toLong()) }
}

/**
 * [days] as short day names in [locale]'s week order, with three or more days in a row joined into a
 * span: "Mon–Fri", "Sat, Sun", "Mon, Wed, Fri". A span can wrap the end of the week, as in "Fri–Mon".
 */
internal fun formatDays(days: Set<DayOfWeek>, locale: Locale): String {
    val week = weekDays(locale)
    // Start on a day that begins a run, so a run across the end of the week stays whole
    val start = week.indices.firstOrNull { week[it] in days && week[(it + week.size - 1) % week.size] !in days } ?: 0
    val ordered = List(week.size) { week[(start + it) % week.size] }

    val runs = mutableListOf<List<DayOfWeek>>()
    var run = mutableListOf<DayOfWeek>()
    for (day in ordered) {
        if (day in days) {
            run += day
        } else if (run.isNotEmpty()) {
            runs += run
            run = mutableListOf()
        }
    }
    if (run.isNotEmpty()) runs += run

    fun DayOfWeek.label() = getDisplayName(TextStyle.SHORT_STANDALONE, locale)
    return runs.joinToString(", ") { days ->
        if (days.size >= MIN_SPAN_DAYS) "${days.first().label()}–${days.last().label()}" else days.joinToString(", ") { it.label() }
    }
}

/** Fewer days in a row than this are listed one by one, since "Sat–Sun" reads worse than "Sat, Sun". */
private const val MIN_SPAN_DAYS = 3
