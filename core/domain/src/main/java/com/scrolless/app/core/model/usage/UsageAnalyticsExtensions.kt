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
package com.scrolless.app.core.model.usage

import com.scrolless.app.core.model.BlockableApp
import com.scrolless.app.core.model.DailyReelCount
import com.scrolless.app.core.model.SessionSegment
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Calculates daily usage totals for each date in the specified range.
 */
fun List<SessionSegment>.calculateDailyTotals(startDate: LocalDate, endDateInclusive: LocalDate): List<DailyUsageTotal> {
    if (endDateInclusive.isBefore(startDate)) return emptyList()

    val segmentsByDate = groupBy { it.startDateTime.toLocalDate() }

    val dayCount = ChronoUnit.DAYS.between(startDate, endDateInclusive).toInt()
    return (0..dayCount).map { offset ->
        val date = startDate.plusDays(offset.toLong())
        val segments = segmentsByDate[date].orEmpty()
        DailyUsageTotal(
            date = date,
            totalMillis = segments.sumOf { it.durationMillis.coerceAtLeast(0L) },
            millisByApp = segments.groupBy { it.app }
                .mapValues { (_, appSegments) -> appSegments.sumOf { it.durationMillis.coerceAtLeast(0L) } }
                .filterValues { it > 0L },
        )
    }
}

/**
 * Average reels per weekday from [startDate] to [endDateInclusive], given the counts of every day
 * ([this] may reach back further than the window).
 *
 * Counting starts on the first day that has any reels, so the days before the reel counter had
 * data don't drag the average down. From then on, days with no reels count as zero. A weekday that
 * has no day in the counted range is missing from the result, and so is everything when there are
 * no reels at all.
 */
fun List<DailyReelCount>.calculateWeekdayReelAverages(startDate: LocalDate, endDateInclusive: LocalDate): Map<DayOfWeek, Double> {
    val firstDayWithReels = minOfOrNull { it.date } ?: return emptyMap()
    val countStart = maxOf(startDate, firstDayWithReels)
    if (endDateInclusive.isBefore(countStart)) return emptyMap()

    val reelsByDate = filter { it.date in countStart..endDateInclusive }
        .groupBy({ it.date }, { it.count })
        .mapValues { (_, counts) -> counts.sum() }
    val dayCount = ChronoUnit.DAYS.between(countStart, endDateInclusive).toInt()
    return (0..dayCount)
        .map { countStart.plusDays(it.toLong()) }
        .groupBy { it.dayOfWeek }
        .mapValues { (_, dates) -> dates.sumOf { reelsByDate[it] ?: 0 }.toDouble() / dates.size }
}

/**
 * Calculates weekday usage averages from a list of daily totals.
 */
fun List<DailyUsageTotal>.calculateWeekdayAverages(startDate: LocalDate, endDateInclusive: LocalDate): List<WeekdayUsageAverage> {
    if (endDateInclusive.isBefore(startDate)) {
        return DayOfWeek.entries.map { WeekdayUsageAverage(it, 0L) }
    }

    val totalsByDate = filter { it.date in startDate..endDateInclusive }
        .associateBy { it.date }

    val dayCount = ChronoUnit.DAYS.between(startDate, endDateInclusive).toInt()
    val dates = (0..dayCount).map { offset -> startDate.plusDays(offset.toLong()) }
    val totalsByWeekday = dates.groupBy(
        keySelector = { it.dayOfWeek },
        valueTransform = { totalsByDate[it] },
    )

    return DayOfWeek.entries.map { dayOfWeek ->
        val totals = totalsByWeekday[dayOfWeek].orEmpty()
        if (totals.isEmpty()) {
            return@map WeekdayUsageAverage(dayOfWeek = dayOfWeek, averageMillis = 0L)
        }
        // Days without usage still count towards the average, so divide by every matching date
        val dayCountForWeekday = totals.size
        val averageMillisByApp = mutableMapOf<BlockableApp, Long>()
        totals.filterNotNull().forEach { daily ->
            daily.millisByApp.forEach { (app, millis) -> averageMillisByApp[app] = (averageMillisByApp[app] ?: 0L) + millis }
        }
        WeekdayUsageAverage(
            dayOfWeek = dayOfWeek,
            averageMillis = totals.sumOf { it?.totalMillis ?: 0L } / dayCountForWeekday,
            averageMillisByApp = averageMillisByApp.mapValues { (_, millis) -> millis / dayCountForWeekday },
        )
    }
}
