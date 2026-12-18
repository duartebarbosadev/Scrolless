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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.scrolless.app.core.model.BlockedHours
import com.scrolless.app.designsystem.theme.ScrollessTheme
import com.scrolless.app.designsystem.tooling.DevicePreviews
import com.scrolless.app.designsystem.util.formatMinutes
import com.scrolless.app.feature.home.R
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle
import kotlinx.coroutines.delay

/**
 * The hours that block shorts whatever the mode: what they are, and their days unless they're every
 * day, or while one is on, when it ends.
 * While [isPaused] nothing is blocked, so it shows the hours as if none were on. Tapping it edits them.
 */
@Composable
internal fun BlockedHoursCard(blockedHours: BlockedHours, isPaused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val now by rememberLocalTime()
    val blockEnd = if (isPaused) null else blockedHours.endOfBlockAt(now)
    val ranges = blockedHours.ranges()
    val locale = LocalConfiguration.current.locales[0]
    val days = formatDays(blockedHours.days, locale)
    val rangesLabel = ranges.joinToString(", ") { (start, end) -> "${start.toLabel()}–${end.toLabel()}" }
    val totalLabel = blockedHours.blockedPerDay.toMinutes().toInt().formatMinutes()
    val status = when {
        blockedHours.isEmpty -> stringResource(R.string.blocked_hours_card_empty)

        // A bare time reads as its next one, so an end further off than that names its day
        blockEnd != null && isADayOrMoreAway(now, blockEnd) -> stringResource(
            R.string.blocked_hours_card_now_until_day,
            blockEnd.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, locale),
            blockEnd.toLocalTime().toLabel(),
        )

        blockEnd != null -> stringResource(R.string.blocked_hours_card_now, blockEnd.toLocalTime().toLabel())

        // Too many ranges to read at a glance become the total a day
        ranges.size <= 2 && blockedHours.isEveryDay -> stringResource(R.string.blocked_hours_card_ranges, rangesLabel)

        ranges.size <= 2 -> stringResource(R.string.blocked_hours_card_ranges_on_days, rangesLabel, days)

        blockedHours.isEveryDay -> stringResource(R.string.blocked_hours_card_total, totalLabel)

        else -> stringResource(R.string.blocked_hours_card_total_on_days, totalLabel, days)
    }
    // Stands out while it's blocking, since that's what explains why shorts are blocked right now
    val blockingNow = blockEnd != null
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

/** Whether [end] is a day or more after [now], so its time alone would read as an earlier one. */
internal fun isADayOrMoreAway(now: LocalDateTime, end: LocalDateTime): Boolean = !end.isBefore(now.plusDays(1))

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
            BlockedHoursCard(blockedHours = BlockedHours.range(LocalTime.of(9, 0), LocalTime.of(17, 0)), isPaused = false, onClick = {})
            BlockedHoursCard(
                blockedHours = BlockedHours.range(LocalTime.of(22, 0), LocalTime.of(7, 0))
                    .onDays(DayOfWeek.entries.toSet() - DayOfWeek.FRIDAY - DayOfWeek.SATURDAY),
                isPaused = false,
                onClick = {},
            )
        }
    }
}
