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
package com.scrolless.app.core.model

import androidx.compose.runtime.Immutable
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * A time of day that blocks content on some days of the week, like one alarm in a clock app.
 *
 * It runs from [start] up to [end] (exclusive), in [STEP_MINUTES] steps. When [end] comes first it
 * runs past midnight, and belongs to the day it starts on: 22:00 to 07:00 on Fridays blocks Saturday
 * 03:00 but not Friday 03:00. When they're the same it runs a whole day, so 00:00 to 00:00 blocks all
 * of each of its days.
 */
@Immutable
data class BlockedWindow(val start: LocalTime, val end: LocalTime, val days: Set<DayOfWeek>) {

    init {
        require(start.isOnStep() && end.isOnStep()) { "Times must fall on a $STEP_MINUTES minute step" }
        require(days.isNotEmpty()) { "A window needs at least one day" }
    }

    fun isBlockedAt(dateTime: LocalDateTime): Boolean {
        val time = dateTime.toLocalTime()
        val day = dateTime.dayOfWeek
        return if (start < end) {
            time >= start && time < end && day in days
        } else {
            // Past midnight, or a whole day from start, the early hours belong to the day before
            (time >= start && day in days) || (time < end && day.minus(1) in days)
        }
    }

    companion object {

        /** Windows start and end on these steps. */
        const val STEP_MINUTES = 30

        private fun LocalTime.isOnStep() = second == 0 && nano == 0 && minute % STEP_MINUTES == 0
    }
}

/**
 * When blocked content is closed right away, whatever the mode: any time that one of [windows]
 * covers. Windows that overlap simply add up.
 */
@Immutable
data class BlockedHours(val windows: List<BlockedWindow>) {

    val isEmpty: Boolean
        get() = windows.isEmpty()

    fun isBlockedAt(dateTime: LocalDateTime): Boolean = windows.any { it.isBlockedAt(dateTime) }

    /**
     * When the block that [dateTime] falls in ends, or `null` if [dateTime] isn't blocked or the block
     * never ends, the whole day every day. Windows that touch or overlap end together, so the whole
     * day on days in a row ends at midnight after the last of them.
     */
    fun endOfBlockAt(dateTime: LocalDateTime): LocalDateTime? {
        if (!isBlockedAt(dateTime)) return null
        return stepsAfter(stepStartOf(dateTime), STEPS_PER_WEEK).firstOrNull { !isBlockedAt(it) }
    }

    /**
     * When the next block starts after [dateTime], or `null` if none ever does: nothing is blocked,
     * or the whole day is, every day.
     */
    fun nextBlockAfter(dateTime: LocalDateTime): LocalDateTime? {
        if (isEmpty) return null
        val step = Duration.ofMinutes(BlockedWindow.STEP_MINUTES.toLong())
        // A week and a day reaches a block on any day, even one that started the day before
        return stepsAfter(stepStartOf(dateTime), STEPS_PER_WEEK + STEPS_PER_DAY)
            .firstOrNull { isBlockedAt(it) && !isBlockedAt(it - step) }
    }

    /**
     * Milliseconds from [now] until the next block starts, or `null` if nothing is blocked. Blocked
     * times are on the local clock, so a clock change before then moves the next block by an hour.
     *
     * Returns `0` when [now] is already blocked.
     */
    fun millisUntilNextBlocked(now: ZonedDateTime): Long? {
        val localNow = now.toLocalDateTime()
        if (isBlockedAt(localNow)) return 0L
        val next = nextBlockAfter(localNow)?.atZone(now.zone) ?: return null
        // When the clocks go back an hour comes twice, and a start in it is taken as its first pass.
        // If that's already behind, the start still to come is the one in the second pass.
        val upcoming = if (next.isBefore(now)) next.withLaterOffsetAtOverlap() else next
        return ChronoUnit.MILLIS.between(now, upcoming)
    }

    companion object {

        val NONE = BlockedHours(emptyList())

        private const val STEPS_PER_DAY = 24 * 60 / BlockedWindow.STEP_MINUTES
        private const val STEPS_PER_WEEK = 7 * STEPS_PER_DAY

        private fun stepStartOf(dateTime: LocalDateTime): LocalDateTime = dateTime.truncatedTo(ChronoUnit.MINUTES)
            .withMinute(dateTime.minute - dateTime.minute % BlockedWindow.STEP_MINUTES)

        private fun stepsAfter(start: LocalDateTime, count: Int): Sequence<LocalDateTime> =
            (1..count).asSequence().map { start.plusMinutes(it * BlockedWindow.STEP_MINUTES.toLong()) }
    }
}
