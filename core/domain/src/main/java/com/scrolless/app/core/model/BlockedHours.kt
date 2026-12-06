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

import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * The times of day when blocked content is closed right away, whatever the mode, in half-hour steps.
 *
 * Bit `n` of [mask] marks the half hour that starts `n * 30` minutes after midnight local time, so
 * `0` blocks nothing.
 */
@JvmInline
value class BlockedHours(val mask: Long) {

    val isEmpty: Boolean
        get() = (mask and ALL_SLOTS_MASK) == 0L

    private val isWholeDay: Boolean
        get() = (mask and ALL_SLOTS_MASK) == ALL_SLOTS_MASK

    private fun isBlocked(slot: Int): Boolean = (mask and (1L shl slot.mod(SLOTS_PER_DAY))) != 0L

    fun isBlockedAt(dateTime: LocalDateTime): Boolean = isBlocked(slotOf(dateTime.toLocalTime()))

    /** How long is blocked each day. */
    val blockedPerDay: Duration
        get() = SLOT.multipliedBy((mask and ALL_SLOTS_MASK).countOneBits().toLong())

    /** The times blocked in either. */
    operator fun plus(other: BlockedHours): BlockedHours = BlockedHours(mask or other.mask)

    /** Whether any time is blocked in both. */
    fun overlaps(other: BlockedHours): Boolean = (mask and other.mask and ALL_SLOTS_MASK) != 0L

    /** When the block that [dateTime] falls in ends, or `null` if [dateTime] isn't blocked. */
    fun endOfBlockAt(dateTime: LocalDateTime): LocalTime? {
        val slot = slotOf(dateTime.toLocalTime())
        if (!isBlocked(slot)) return null
        if (isWholeDay) return timeOf(slot)
        var end = slot
        while (isBlocked(end)) end++
        return timeOf(end)
    }

    /**
     * Milliseconds from [dateTime] until the next blocked time starts, or `null` if nothing is blocked.
     *
     * Returns `0` when [dateTime] is already blocked.
     */
    fun millisUntilNextBlocked(dateTime: LocalDateTime): Long? {
        if (isEmpty) return null
        if (isBlockedAt(dateTime)) return 0L

        val slot = slotOf(dateTime.toLocalTime())
        val nextSlotStart = dateTime.truncatedTo(ChronoUnit.MINUTES)
            .withMinute(dateTime.minute - dateTime.minute % SLOT_MINUTES)
            .plusMinutes(SLOT_MINUTES.toLong())
        val slotsAhead = (0 until SLOTS_PER_DAY).first { isBlocked(slot + 1 + it) }
        return ChronoUnit.MILLIS.between(dateTime, nextSlotStart) + slotsAhead * SLOT.toMillis()
    }

    /**
     * The blocked times as continuous ranges from start to end, ordered by start.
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
        private val SLOT = Duration.ofMinutes(SLOT_MINUTES.toLong())
        private const val ALL_SLOTS_MASK = (1L shl SLOTS_PER_DAY) - 1

        val NONE = BlockedHours(0L)

        /**
         * The times from [start] up to [end] (exclusive), across midnight if [end] comes first.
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

        private fun slotOf(time: LocalTime): Int = (time.hour * 60 + time.minute) / SLOT_MINUTES

        private fun timeOf(slot: Int): LocalTime = LocalTime.MIDNIGHT.plusMinutes(slot.mod(SLOTS_PER_DAY) * SLOT_MINUTES.toLong())
    }
}
