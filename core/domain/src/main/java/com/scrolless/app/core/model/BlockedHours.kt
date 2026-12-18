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

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * The times of the week when blocked content is closed right away, whatever the mode: the same
 * times of day, in half-hour steps, on the [days] picked.
 *
 * Bit `n` of [mask], for `n` below [SLOTS_PER_DAY], marks the half hour that starts `n * 30` minutes
 * after midnight local time, so `0` blocks nothing. The seven bits above them mark the days that are
 * skipped, Monday first. They're stored as skipped rather than picked so that masks saved before
 * days existed still apply every day.
 *
 * A block that runs past midnight belongs to the day it starts on: with 22:00 to 07:00 on Fridays
 * only, Saturday 03:00 is blocked but Sunday 03:00 isn't.
 */
@JvmInline
value class BlockedHours(val mask: Long) {

    val isEmpty: Boolean
        get() = (mask and ALL_SLOTS_MASK) == 0L

    private val isWholeDay: Boolean
        get() = (mask and ALL_SLOTS_MASK) == ALL_SLOTS_MASK

    /** The days the times apply on. Never empty. */
    val days: Set<DayOfWeek>
        get() = DayOfWeek.entries.filterTo(mutableSetOf()) { isOn(it) }

    val isEveryDay: Boolean
        get() = (mask and ALL_DAYS_MASK) == 0L

    /** The same times, on [days] instead. */
    fun onDays(days: Set<DayOfWeek>): BlockedHours {
        require(days.isNotEmpty()) { "Blocked hours need at least one day" }
        val skipped = DayOfWeek.entries.filterNot { it in days }.fold(0L) { bits, day -> bits or dayBit(day) }
        return BlockedHours((mask and ALL_SLOTS_MASK) or skipped)
    }

    private fun isOn(day: DayOfWeek): Boolean = (mask and dayBit(day)) == 0L

    private fun isBlocked(slot: Int): Boolean = (mask and (1L shl slot.mod(SLOTS_PER_DAY))) != 0L

    fun isBlockedAt(dateTime: LocalDateTime): Boolean {
        val slot = slotOf(dateTime.toLocalTime())
        if (!isBlocked(slot)) return false
        if (isEveryDay) return true
        return isOn(startDayOfBlock(dateTime.dayOfWeek, slot))
    }

    /** The day the block holding [slot] of [day] started on: the day before if it ran past midnight. */
    private fun startDayOfBlock(day: DayOfWeek, slot: Int): DayOfWeek {
        // A block of the whole day has no start, so each day is its own
        if (isWholeDay) return day
        var start = slot
        while (isBlocked(start - 1)) start--
        return if (start < 0) day.minus(1) else day
    }

    /** How long is blocked on each of the [days]. */
    val blockedPerDay: Duration
        get() = SLOT.multipliedBy((mask and ALL_SLOTS_MASK).countOneBits().toLong())

    /** The times blocked in either, on the days of this one. */
    operator fun plus(other: BlockedHours): BlockedHours = BlockedHours(mask or (other.mask and ALL_SLOTS_MASK))

    /** Whether any time of day is blocked in both, whatever their days. */
    fun overlaps(other: BlockedHours): Boolean = (mask and other.mask and ALL_SLOTS_MASK) != 0L

    /**
     * When the block that [dateTime] falls in ends, or `null` if [dateTime] isn't blocked. Blocks of the
     * whole day on days in a row end days later, at midnight after the last of them.
     *
     * A block that never ends, the whole day every day, ends at the start of [dateTime]'s half hour.
     */
    fun endOfBlockAt(dateTime: LocalDateTime): LocalDateTime? {
        if (!isBlockedAt(dateTime)) return null
        val slotStart = slotStartOf(dateTime)
        return (1..SLOTS_PER_WEEK).asSequence()
            .map { slotStart.plusMinutes(it * SLOT_MINUTES.toLong()) }
            .firstOrNull { !isBlockedAt(it) }
            ?: slotStart
    }

    /**
     * Milliseconds from [now] until the next blocked time starts, or `null` if nothing is ever blocked.
     * Blocked times are on the local clock, so a clock change before then moves the next block by an hour.
     *
     * Returns `0` when [now] is already blocked.
     */
    fun millisUntilNextBlocked(now: ZonedDateTime): Long? {
        if (isEmpty) return null
        val localNow = now.toLocalDateTime()
        if (isBlockedAt(localNow)) return 0L

        val slotStart = slotStartOf(localNow)
        // A week and a day reaches a block on any day, even one that started the day before
        val nextBlocked = (1..SLOTS_PER_WEEK + SLOTS_PER_DAY).asSequence()
            .map { slotStart.plusMinutes(it * SLOT_MINUTES.toLong()) }
            .firstOrNull { isBlockedAt(it) }
            ?: return null
        return ChronoUnit.MILLIS.between(now, nextBlocked.atZone(now.zone))
    }

    /**
     * The blocked times of day as continuous ranges from start to end, ordered by start.
     *
     * The end is exclusive, so 20:00 to 06:00 blocks up to 05:59. A range that crosses midnight is
     * kept whole, and blocking the whole day returns 00:00 to 00:00.
     */
    fun ranges(): List<Pair<LocalTime, LocalTime>> {
        if (isEmpty) return emptyList()
        if (isWholeDay) return listOf(LocalTime.MIDNIGHT to LocalTime.MIDNIGHT)

        return (0 until SLOTS_PER_DAY)
            .filter { isBlocked(it) && !isBlocked(it - 1) }
            .map { start ->
                var end = start
                while (isBlocked(end)) end++
                timeOf(start) to timeOf(end)
            }
    }

    companion object {

        /** Blocked times start and end on these steps. */
        const val SLOT_MINUTES = 30
        const val SLOTS_PER_DAY = 24 * 60 / SLOT_MINUTES
        private const val SLOTS_PER_WEEK = 7 * SLOTS_PER_DAY
        private val SLOT = Duration.ofMinutes(SLOT_MINUTES.toLong())
        private const val ALL_SLOTS_MASK = (1L shl SLOTS_PER_DAY) - 1
        private const val ALL_DAYS_MASK = ((1L shl 7) - 1) shl SLOTS_PER_DAY

        val NONE = BlockedHours(0L)

        /**
         * The times from [start] up to [end] (exclusive), across midnight if [end] comes first, every day.
         * Both must fall on a [SLOT_MINUTES] step.
         */
        fun range(start: LocalTime, end: LocalTime): BlockedHours {
            require(start != end) { "A range must end at a different time than it starts" }
            val first = slotOf(start)
            val last = slotOf(end)
            require(timeOf(first) == start && timeOf(last) == end) { "Times must fall on a $SLOT_MINUTES minute step" }
            var mask = 0L
            var slot = first
            while (slot != last) {
                mask = mask or (1L shl slot)
                slot = (slot + 1) % SLOTS_PER_DAY
            }
            return BlockedHours(mask)
        }

        private fun dayBit(day: DayOfWeek): Long = 1L shl (SLOTS_PER_DAY + day.ordinal)

        private fun slotOf(time: LocalTime): Int = (time.hour * 60 + time.minute) / SLOT_MINUTES

        private fun timeOf(slot: Int): LocalTime = LocalTime.MIDNIGHT.plusMinutes(slot.mod(SLOTS_PER_DAY) * SLOT_MINUTES.toLong())

        private fun slotStartOf(dateTime: LocalDateTime): LocalDateTime =
            dateTime.truncatedTo(ChronoUnit.MINUTES).withMinute(dateTime.minute - dateTime.minute % SLOT_MINUTES)
    }
}
