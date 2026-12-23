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

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.core.model.BlockedWindow
import com.scrolless.app.designsystem.theme.ScrollessTheme
import com.scrolless.app.designsystem.tooling.DevicePreviews
import com.scrolless.app.feature.home.R
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.delay

/**
 * The hours that block shorts whatever the mode, summed up in a line: when the block that's on now
 * ends, if it ever does, the rows' times and days, or with rows on different days, how many and when the next starts.
 * While [isPaused] nothing is blocked, so it shows the hours as if none were on. Tapping it edits them.
 */
@Composable
internal fun BlockedHoursCard(blockedHours: BlockedHours, isPaused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val now by rememberLocalTime()
    val locale = LocalConfiguration.current.locales[0]
    val week = remember(locale) { weekDays(locale) }
    val dayNames = DayOfWeek.entries.associateWith { it.shortLabel() }
    fun LocalDateTime.label(showDay: Boolean) =
        if (showDay) "${dayNames.getValue(dayOfWeek)} ${toLocalTime().toLabel()}" else toLocalTime().toLabel()

    val summary = summarize(blockedHours, now, isPaused)
    val status = when (summary) {
        BlockedHoursSummary.Empty -> stringResource(R.string.blocked_hours_card_empty)

        BlockedHoursSummary.AlwaysOn -> stringResource(R.string.blocked_hours_card_always)

        is BlockedHoursSummary.OnUntil -> stringResource(R.string.blocked_hours_card_now, summary.end.label(summary.showDay))

        is BlockedHoursSummary.Times -> {
            val allDay = stringResource(R.string.blocked_hours_card_all_day)
            val times = summary.windows.joinToString(", ") {
                if (it.isAllDay()) allDay else "${it.start.toLabel()}–${it.end.toLabel()}"
            }
            if (summary.days == null) {
                stringResource(R.string.blocked_hours_card_ranges, times)
            } else {
                stringResource(R.string.blocked_hours_card_ranges_on_days, times, formatDays(summary.days, week, dayNames))
            }
        }

        is BlockedHoursSummary.Schedules -> {
            val next = summary.next.label(summary.showDay)
            pluralStringResource(R.plurals.blocked_hours_card_schedules_next, summary.count, summary.count, next)
        }
    }
    // Stands out while it's blocking, since that's what explains why shorts are blocked right now
    val blockingNow = summary is BlockedHoursSummary.OnUntil || summary is BlockedHoursSummary.AlwaysOn
    val accent = MaterialTheme.colorScheme.primary
    val containerColor by animateColorAsState(
        targetValue = if (blockingNow) {
            lerp(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.primaryContainer, 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "blockedHoursCardColor",
    )

    Card(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LockBadge(blockingNow = blockingNow)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.blocked_hours_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (blockingNow) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (blockingNow) FontWeight.SemiBold else null,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * A lock in a circle. While a block is on it fills with the accent colour, and snaps shut with a
 * bounce when the block starts, so it's clear at a glance that shorts are blocked right now.
 */
@Composable
private fun LockBadge(blockingNow: Boolean) {
    val motionScheme = MaterialTheme.motionScheme
    val accent = MaterialTheme.colorScheme.primary
    val badgeColor by animateColorAsState(
        targetValue = if (blockingNow) accent else accent.copy(alpha = 0.12f),
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "lockBadgeColor",
    )
    val lockColor by animateColorAsState(
        targetValue = if (blockingNow) MaterialTheme.colorScheme.onPrimary else accent,
        animationSpec = motionScheme.defaultEffectsSpec(),
        label = "lockColor",
    )
    val snap = remember { Animatable(1f) }
    LaunchedEffect(blockingNow) {
        if (blockingNow) {
            snap.snapTo(LOCK_SNAP_START_SCALE)
            snap.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMediumLow))
        }
    }

    Box(modifier = Modifier.size(LOCK_BADGE_SIZE), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = snap.value
                    scaleY = snap.value
                }
                .background(badgeColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = Icons.Filled.Lock, contentDescription = null, tint = lockColor, modifier = Modifier.size(20.dp))
        }
    }
}

private val LOCK_BADGE_SIZE = 40.dp
private const val LOCK_SNAP_START_SCALE = 0.6f

private fun LocalTime.toLabel(): String = "%02d:%02d".format(hour, minute)

/** 00:00 to 00:00, all of each of its days. Other windows that end where they start run into the next day, so show their times. */
private fun BlockedWindow.isAllDay() = start == LocalTime.MIDNIGHT && end == LocalTime.MIDNIGHT

/** What the card says about some blocked hours. */
internal sealed interface BlockedHoursSummary {

    data object Empty : BlockedHoursSummary

    /** Blocking now and never stops: the whole day, every day. */
    data object AlwaysOn : BlockedHoursSummary

    /** Blocking now, until [end], which names its day when [showDay]. */
    data class OnUntil(val end: LocalDateTime, val showDay: Boolean) : BlockedHoursSummary

    /** Up to two rows on the same [days], or every day when `null`, listed by their times. */
    data class Times(val windows: List<BlockedWindow>, val days: Set<DayOfWeek>?) : BlockedHoursSummary

    /** Rows too many or too different to list: how many, and when the [next] block starts, which names its day when [showDay]. */
    data class Schedules(val count: Int, val next: LocalDateTime, val showDay: Boolean) : BlockedHoursSummary
}

/** What the card says about [blockedHours] at [now]. While [isPaused] nothing counts as blocking now. */
internal fun summarize(blockedHours: BlockedHours, now: LocalDateTime, isPaused: Boolean): BlockedHoursSummary {
    val windows = blockedHours.windows
    val blockedAtNow = blockedHours.isBlockedAt(now)
    val end = if (blockedAtNow) blockedHours.endOfBlockAt(now) else null
    val days = windows.map { it.days }.distinct().singleOrNull()
    return when {
        blockedHours.isEmpty -> BlockedHoursSummary.Empty

        // The whole day every day, however the rows split it, never ends and has no next start
        blockedAtNow && end == null -> if (isPaused) {
            BlockedHoursSummary.Times(listOf(BlockedWindow(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT, DayOfWeek.entries.toSet())), days = null)
        } else {
            BlockedHoursSummary.AlwaysOn
        }

        // A bare time reads as its next one, so an end further off than that names its day
        end != null && !isPaused -> BlockedHoursSummary.OnUntil(end, showDay = isADayOrMoreAway(now, end))

        days != null && windows.size <= MAX_LISTED_WINDOWS -> BlockedHoursSummary.Times(
            windows = windows.sortedBy { it.start },
            days = days.takeIf { it.size < DayOfWeek.entries.size },
        )

        else -> {
            // Some time isn't blocked, so a block always starts again
            val next = checkNotNull(blockedHours.nextBlockAfter(now))
            BlockedHoursSummary.Schedules(windows.size, next, showDay = isADayOrMoreAway(now, next))
        }
    }
}

/** More rows than this don't fit a line, so the card counts them instead. */
private const val MAX_LISTED_WINDOWS = 2

/** Whether [end] is a day or more after [now], so its time alone would read as an earlier one. */
private fun isADayOrMoreAway(now: LocalDateTime, end: LocalDateTime): Boolean = !end.isBefore(now.plusDays(1))

/** The local time, updated every minute, so anything showing the current hour changes on time. */
@Composable
internal fun rememberLocalTime(): State<LocalDateTime> {
    val now = remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = LocalDateTime.now()
            now.value = current
            delay((60 - current.second) * 1000L - current.nano / 1_000_000)
        }
    }
    return now
}

@DevicePreviews
@Composable
private fun BlockedHoursCardPreview() {
    ScrollessTheme(darkTheme = true) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BlockedHoursCard(blockedHours = BlockedHours.NONE, isPaused = false, onClick = {})
            BlockedHoursCard(
                blockedHours = BlockedHours(listOf(BlockedWindow(LocalTime.of(9, 0), LocalTime.of(17, 0), DayOfWeek.entries.toSet()))),
                isPaused = false,
                onClick = {},
            )
            BlockedHoursCard(
                blockedHours = BlockedHours(
                    listOf(
                        BlockedWindow(
                            LocalTime.of(9, 0), LocalTime.of(18, 0),
                            DayOfWeek.entries.toSet() - DayOfWeek.SATURDAY - DayOfWeek.SUNDAY,
                        ),
                        BlockedWindow(LocalTime.of(23, 0), LocalTime.of(7, 0), DayOfWeek.entries.toSet()),
                    ),
                ),
                isPaused = false,
                onClick = {},
            )
        }
    }
}
